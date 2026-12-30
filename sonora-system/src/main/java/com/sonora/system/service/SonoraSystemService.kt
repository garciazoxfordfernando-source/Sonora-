package com.sonora.system.service

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Process
import com.sonora.contract.ISonoraSystemCallback
import com.sonora.contract.ISonoraSystemService
import com.sonora.contract.SonoraSignatureVerifier
import com.sonora.contract.SonoraSystemContract
import com.sonora.system.BuildConfig
import com.sonora.system.data.MediaContinuityEntity
import com.sonora.system.data.SystemVideoDatabase
import com.sonora.system.engine.SmartAudioIntelligence
import com.sonora.system.engine.SmartMusicLibrary
import com.sonora.system.engine.SonoraSystemSessionBridge
import com.sonora.system.engine.SystemVideoClassifier
import kotlinx.coroutines.runBlocking

/**
 * Servicio IPC bajo demanda de Sonora System.
 * No permanece ejecutándose permanentemente en segundo plano.
 * Valida estrictamente identidad y firma SHA-256 del proceso llamante en cada petición.
 * Incluye caché temporal (2 s) para evitar consultas repetitivas a Room durante sondeos IPC.
 */
class SonoraSystemService : Service() {

  @Volatile private var cachedVideoSummary: String = ""
  @Volatile private var cachedVideoSummaryAtMs: Long = 0L
  @Volatile private var cachedIntelSummary: String = ""
  @Volatile private var cachedIntelSummaryAtMs: Long = 0L

  private val binder = object : ISonoraSystemService.Stub() {

    private fun enforceTrustedCaller() {
      val callingUid = Binder.getCallingUid()
      if (callingUid == Process.myUid()) return
      val trusted =
        SonoraSignatureVerifier.verifyCallingUid(
          context = this@SonoraSystemService,
          callingUid = callingUid,
          expectedPackageName = SonoraSystemContract.SONORA_PACKAGE_NAME,
        )
      if (!trusted) {
        throw SecurityException("Cliente IPC no autorizado para Sonora System (uid=$callingUid)")
      }
    }

    override fun getProtocolVersion(): Int {
      enforceTrustedCaller()
      return SonoraSystemContract.PROTOCOL_VERSION
    }

    override fun getSystemVersionCode(): Long {
      enforceTrustedCaller()
      return BuildConfig.VERSION_CODE.toLong()
    }

    override fun getSystemVersionName(): String {
      enforceTrustedCaller()
      return BuildConfig.VERSION_NAME
    }

    override fun getCapabilitiesCsv(): String {
      enforceTrustedCaller()
      return SonoraSystemContract.ALL_CAPABILITIES.joinToString(",")
    }

    override fun getVideoLibrarySummaryJson(): String {
      enforceTrustedCaller()
      val now = System.currentTimeMillis()
      val cached = cachedVideoSummary
      if (cached.isNotEmpty() && now - cachedVideoSummaryAtMs < SUMMARY_CACHE_TTL_MS) {
        return cached
      }
      val dao = SystemVideoDatabase.get(this@SonoraSystemService).videoDao()
      return runBlocking {
        val total = dao.countAll()
        val music = dao.countMusicVideos()
        "{\"totalVideos\":$total,\"musicVideos\":$music}".also {
          cachedVideoSummary = it
          cachedVideoSummaryAtMs = now
        }
      }
    }

    override fun classifyVideo(
      uriString: String?,
      displayName: String?,
      mimeType: String?,
      durationMs: Long,
      sizeBytes: Long,
    ): String {
      enforceTrustedCaller()
      val res =
        SystemVideoClassifier.classifyBySignals(
          uriString = uriString.orEmpty(),
          displayName = displayName.orEmpty(),
          mimeType = mimeType ?: "video/*",
          durationMs = durationMs.coerceAtLeast(0L),
          sizeBytes = sizeBytes.coerceAtLeast(0L),
        )
      return SystemVideoClassifier.toJson(res)
    }

    override fun isVideoPlaybackActive(): Boolean {
      enforceTrustedCaller()
      return SonoraSystemSessionBridge.isPlaybackActive
    }

    override fun copyAudioVisualSnapshot(outSnapshot: FloatArray?): Boolean {
      enforceTrustedCaller()
      if (outSnapshot == null) return false
      return SonoraSystemSessionBridge.copyLatestSnapshot(outSnapshot)
    }

    override fun registerCallback(callback: ISonoraSystemCallback?) {
      enforceTrustedCaller()
      if (callback != null) {
        SonoraSystemSessionBridge.registerCallback(callback)
      }
    }

    override fun unregisterCallback(callback: ISonoraSystemCallback?) {
      enforceTrustedCaller()
      if (callback != null) {
        SonoraSystemSessionBridge.unregisterCallback(callback)
      }
    }

    override fun notifyControlCommand(command: String?, argument: String?): Boolean {
      enforceTrustedCaller()
      if (command.isNullOrBlank()) return false
      return SonoraSystemSessionBridge.dispatchCommand(command, argument.orEmpty())
    }

    override fun getIntelligenceSummaryJson(): String {
      enforceTrustedCaller()
      val now = System.currentTimeMillis()
      val cached = cachedIntelSummary
      if (cached.isNotEmpty() && now - cachedIntelSummaryAtMs < SUMMARY_CACHE_TTL_MS) {
        return cached
      }
      val db = SystemVideoDatabase.get(this@SonoraSystemService)
      return runBlocking {
        val videos = db.videoDao().getAll()
        val health = SmartMusicLibrary.analyzeLibrary(videos)
        val analyzedCount = db.intelligenceDao().countProfiles()
        val historyCount = db.intelligenceDao().countHistory()
        val continuityCount = db.intelligenceDao().countContinuity()
        buildString {
          append("{")
          append("\"totalVideos\":").append(health.totalItems).append(",")
          append("\"duplicateCount\":").append(health.duplicateCount).append(",")
          append("\"problemCount\":").append(health.unreadableOrIncomplete.size).append(",")
          append("\"analyzedCount\":").append(analyzedCount).append(",")
          append("\"playHistoryCount\":").append(historyCount).append(",")
          append("\"continuityCount\":").append(continuityCount)
          append("}")
        }.also {
          cachedIntelSummary = it
          cachedIntelSummaryAtMs = now
        }
      }
    }

    override fun getMediaContinuityJson(mediaUri: String?): String {
      enforceTrustedCaller()
      if (mediaUri.isNullOrBlank()) return "{}"
      val dao = SystemVideoDatabase.get(this@SonoraSystemService).intelligenceDao()
      return runBlocking {
        val entry = dao.getContinuity(mediaUri) ?: return@runBlocking "{}"
        val escTitle = entry.title.replace("\\", "\\\\").replace("\"", "\\\"")
        val escUri = entry.mediaUri.replace("\\", "\\\\").replace("\"", "\\\"")
        "{\"mediaUri\":\"$escUri\",\"title\":\"$escTitle\",\"positionMs\":${entry.positionMs},\"durationMs\":${entry.durationMs},\"updatedAtMs\":${entry.updatedAtMs}}"
      }
    }

    override fun saveMediaContinuity(
      mediaUri: String?,
      title: String?,
      positionMs: Long,
      durationMs: Long,
    ): Boolean {
      enforceTrustedCaller()
      if (mediaUri.isNullOrBlank()) return false
      val safePos = positionMs.coerceAtLeast(0L)
      val safeDur = durationMs.coerceAtLeast(0L)
      val dao = SystemVideoDatabase.get(this@SonoraSystemService).intelligenceDao()
      return runBlocking {
        dao.upsertContinuity(
          MediaContinuityEntity(
            mediaUri = mediaUri,
            title = title.orEmpty(),
            mediaType = "VIDEO",
            positionMs = safePos,
            durationMs = safeDur,
            updatedAtMs = System.currentTimeMillis(),
          )
        )
        cachedIntelSummaryAtMs = 0L
        true
      }
    }

    override fun analyzeAudioMetadataJson(
      uriString: String?,
      title: String?,
      artist: String?,
      album: String?,
      durationMs: Long,
      avgBass: Float,
      avgMid: Float,
      avgHigh: Float,
      avgEnergy: Float,
      tempoBpm: Float,
      vocalRatio: Float,
    ): String {
      enforceTrustedCaller()
      val profile =
        SmartAudioIntelligence.analyze(
          uri = uriString.orEmpty(),
          title = title.orEmpty(),
          artist = artist.orEmpty(),
          album = album.orEmpty(),
          durationMs = durationMs.coerceAtLeast(0L),
          avgBass = avgBass,
          avgMid = avgMid,
          avgHigh = avgHigh,
          avgEnergy = avgEnergy,
          tempoBpm = tempoBpm,
          vocalRatio = vocalRatio,
        )
      return SmartAudioIntelligence.toJson(profile)
    }
  }

  override fun onBind(intent: Intent?): IBinder? {
    if (intent?.action != SonoraSystemContract.ACTION_BIND_MEDIA_ENGINE) return null
    return binder
  }

  override fun onUnbind(intent: Intent?): Boolean = false

  companion object {
    private const val SUMMARY_CACHE_TTL_MS = 2_000L
  }
}
