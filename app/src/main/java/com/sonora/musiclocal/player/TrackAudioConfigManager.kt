package com.sonora.musiclocal.player

import com.sonora.musiclocal.domain.model.SongAudioConfig
import com.sonora.musiclocal.domain.repository.MusicRepository
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

@Singleton
class TrackAudioConfigManager @Inject constructor(
  private val musicRepository: MusicRepository,
  private val audioProcessor: SonoraAudioProcessor,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val lock = Any()

  private val idCache = ConcurrentHashMap<Long, SongAudioConfig>()
  private val uriCache = ConcurrentHashMap<String, SongAudioConfig>()

  private val _configsBySongId = MutableStateFlow<Map<Long, SongAudioConfig>>(emptyMap())
  val configsBySongId: StateFlow<Map<Long, SongAudioConfig>> = _configsBySongId.asStateFlow()

  private val _activeAppliedConfig = MutableStateFlow(SongAudioConfig.defaultFor(-1L))
  val activeAppliedConfig: StateFlow<SongAudioConfig> = _activeAppliedConfig.asStateFlow()

  @Volatile private var activeSongId: Long? = null
  @Volatile private var activeSongUri: String? = null

  init {
    scope.launch {
      musicRepository.getAllSongAudioConfigsFlow().collect { list ->
        val nextMap = HashMap<Long, SongAudioConfig>(list.size)
        list.forEach { cfg ->
          idCache[cfg.songId] = cfg
          if (cfg.stableUri.isNotBlank()) {
            uriCache[cfg.stableUri] = cfg
          }
          nextMap[cfg.songId] = cfg
        }
        _configsBySongId.value = nextMap
      }
    }
  }

  fun onActiveTrackChanged(songId: Long?, stableUri: String? = null) {
    synchronized(lock) {
      activeSongId = songId
      activeSongUri = stableUri
      if (songId == null) {
        val defaultCfg = SongAudioConfig.defaultFor(-1L)
        _activeAppliedConfig.value = defaultCfg
        audioProcessor.applyConfig(defaultCfg, immediate = true)
        return
      }
      val resolved = resolveConfigLocked(songId, stableUri)
      _activeAppliedConfig.value = resolved
      audioProcessor.applyConfig(resolved, immediate = true)
    }
  }

  suspend fun loadConfigForSong(songId: Long, stableUri: String = ""): SongAudioConfig {
    idCache[songId]?.let { return it }
    val fromDb = musicRepository.getSongAudioConfig(songId, stableUri)
    if (!fromDb.isDefault || fromDb.updatedAt > 0L) {
      idCache[songId] = fromDb
      if (fromDb.stableUri.isNotBlank()) {
        uriCache[fromDb.stableUri] = fromDb
      }
    }
    return fromDb
  }

  fun previewConfigIfActive(config: SongAudioConfig) {
    synchronized(lock) {
      val currentId = activeSongId
      val currentUri = activeSongUri
      val matches =
        currentId == config.songId ||
          (!currentUri.isNullOrBlank() && currentUri == config.stableUri)
      if (matches) {
        _activeAppliedConfig.value = config
        audioProcessor.applyConfig(config, immediate = false)
      }
    }
  }

  suspend fun saveConfig(config: SongAudioConfig) {
    val stamped = config.copy(updatedAt = System.currentTimeMillis())
    musicRepository.saveSongAudioConfig(stamped)
    synchronized(lock) {
      idCache[stamped.songId] = stamped
      if (stamped.stableUri.isNotBlank()) {
        uriCache[stamped.stableUri] = stamped
      }
      _configsBySongId.value = _configsBySongId.value + (stamped.songId to stamped)
      val currentId = activeSongId
      val currentUri = activeSongUri
      val matches =
        currentId == stamped.songId ||
          (!currentUri.isNullOrBlank() && currentUri == stamped.stableUri)
      if (matches) {
        _activeAppliedConfig.value = stamped
        audioProcessor.applyConfig(stamped, immediate = false)
      }
    }
  }

  fun revertUnsavedPreview(songId: Long, stableUri: String? = null) {
    synchronized(lock) {
      if (activeSongId == songId || (!stableUri.isNullOrBlank() && activeSongUri == stableUri)) {
        val saved = resolveConfigLocked(songId, stableUri)
        _activeAppliedConfig.value = saved
        audioProcessor.applyConfig(saved, immediate = false)
      }
    }
  }

  private fun resolveConfigLocked(songId: Long, stableUri: String?): SongAudioConfig {
    idCache[songId]?.let { return it }
    if (!stableUri.isNullOrBlank()) {
      uriCache[stableUri]?.let { byUri ->
        val remapped = byUri.copy(songId = songId, stableUri = stableUri)
        idCache[songId] = remapped
        return remapped
      }
    }
    val loaded =
      runCatching {
        runBlocking(Dispatchers.IO) {
          musicRepository.getSongAudioConfig(songId, stableUri)
        }
      }.getOrElse {
        SongAudioConfig.defaultFor(songId = songId, stableUri = stableUri.orEmpty())
      }
    if (!loaded.isDefault || loaded.updatedAt > 0L) {
      idCache[songId] = loaded
      if (loaded.stableUri.isNotBlank()) {
        uriCache[loaded.stableUri] = loaded
      }
    }
    return loaded
  }
}
