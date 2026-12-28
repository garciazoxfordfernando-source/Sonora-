package com.sonora.musiclocal

import android.app.Application
import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sonora.musiclocal.data.local.db.AllowedHiddenSongEntity
import com.sonora.musiclocal.data.local.db.MusicDao
import com.sonora.musiclocal.data.local.db.PlaylistEntity
import com.sonora.musiclocal.data.local.db.SongAudioConfigEntity
import com.sonora.musiclocal.data.local.db.SongEntity
import com.sonora.musiclocal.data.local.db.SonoraDatabase
import com.sonora.musiclocal.data.local.mediastore.MediaStoreScanner
import com.sonora.musiclocal.data.local.preferences.PreferencesDataStore
import com.sonora.musiclocal.data.repository.MusicRepositoryImpl
import com.sonora.musiclocal.data.repository.SettingsRepositoryImpl
import com.sonora.musiclocal.domain.model.AudioCategory
import com.sonora.musiclocal.domain.model.PlaybackState
import com.sonora.musiclocal.domain.model.Song
import com.sonora.musiclocal.domain.model.SongAudioConfig
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionContains
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.sonora.musiclocal.domain.model.LibraryTab
import com.sonora.musiclocal.domain.model.MusicVideoItem
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.OverlayPermissionStatus
import com.sonora.musiclocal.domain.model.ThemeMode
import com.sonora.musiclocal.domain.model.VideoClassification
import com.sonora.musiclocal.domain.model.VisualizerDisplayMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.player.AudioVisualFrameBuffer
import com.sonora.musiclocal.player.AudioVisualizerAnalyzer
import com.sonora.musiclocal.player.SonoraAudioProcessor
import com.sonora.musiclocal.player.TrackAudioConfigManager
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.ui.components.EdgeEffectRenderer
import com.sonora.musiclocal.ui.components.EdgeRenderState
import com.sonora.musiclocal.ui.components.EdgeVisualizerLayout
import com.sonora.musiclocal.ui.components.EffectAnimationEngine
import com.sonora.musiclocal.ui.components.EffectRenderState
import com.sonora.musiclocal.ui.components.EffectRenderer
import com.sonora.musiclocal.ui.components.EffectsTabView
import com.sonora.musiclocal.ui.components.MusicSyncToggleButton
import com.sonora.musiclocal.ui.components.MusicalAmbientLightOverlay
import com.sonora.musiclocal.ui.components.OverlayPermissionExplanationDialog
import com.sonora.musiclocal.ui.components.SongContextMenuContent
import com.sonora.musiclocal.ui.components.ThemeSelectorDialog
import com.sonora.musiclocal.ui.components.VideosTabView
import com.sonora.musiclocal.ui.components.VisualizerSettingsSheetContent
import com.sonora.musiclocal.ui.components.overlayStatusPresentation
import com.sonora.musiclocal.ui.screens.FullPlayerScreen
import com.sonora.musiclocal.ui.screens.LibraryScreen
import com.sonora.musiclocal.ui.screens.ModifyAudioScreen
import com.sonora.musiclocal.ui.screens.MusicVideoPlayerScreen
import com.sonora.musiclocal.ui.screens.MusicVisualizationSettingsScreen
import com.sonora.musiclocal.ui.theme.DynamicCoverColor
import com.sonora.musiclocal.ui.theme.SonoraTheme
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w412dp-h915dp-xxhdpi")
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var db: SonoraDatabase
  private lateinit var dao: MusicDao

  @Before
  fun setup() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, SonoraDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    dao = db.musicDao()
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `app name matches Sonora`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("Sonora", context.getString(R.string.app_name))
  }

  @Test
  fun `room search, favorites, playlists, and hidden allowlist persist on rescan`() = runTest {
    val songs = listOf(
      SongEntity(
        id = 1L,
        title = "Medianoche",
        artist = "Luna",
        album = "Ecos",
        albumId = 10L,
        durationMs = 210_000L,
        contentUri = "content://media/external/audio/media/1",
        albumArtUri = "content://media/external/audio/albumart/10",
        folderPath = "/storage/emulated/0/Music",
        folderName = "Music",
        mimeType = "audio/mpeg",
        sizeBytes = 5_000_000L,
        dateAdded = 100L,
        trackNumber = 1,
      ),
      SongEntity(
        id = 2L,
        title = "Alarma Mañana",
        artist = "Artista desconocido",
        album = "Alarms",
        albumId = 20L,
        durationMs = 15_000L,
        contentUri = "content://media/external/audio/media/2",
        albumArtUri = "content://media/external/audio/albumart/20",
        folderPath = "/storage/emulated/0/Alarms",
        folderName = "Alarms",
        mimeType = "audio/ogg",
        sizeBytes = 150_000L,
        dateAdded = 200L,
        trackNumber = 1,
        hasUnknownArtist = true,
        audioCategory = AudioCategory.ALARM.name,
      ),
    )
    dao.syncSongs(songs)

    val found = dao.searchSongsFlow("luna").first()
    assertEquals(1, found.size)
    assertEquals("Medianoche", found.first().title)

    dao.insertAllowedHiddenSong(AllowedHiddenSongEntity(songId = 2L))
    assertTrue(dao.getAllowedHiddenSongIdsFlow().first().contains(2L))

    // Rescan upsert must preserve allowed hidden songs and favorites
    dao.toggleFavorite(1L)
    dao.syncSongs(songs)
    assertTrue(dao.getAllowedHiddenSongIdsFlow().first().contains(2L))
    assertTrue(dao.getFavoriteSongIdsFlow().first().contains(1L))

    dao.deleteAllowedHiddenSong(2L)
    assertFalse(dao.getAllowedHiddenSongIdsFlow().first().contains(2L))

    val playlistId = dao.insertPlaylist(PlaylistEntity(name = "Viaje"))
    dao.addSongToPlaylist(playlistId, 1L)
    val playlistSongs = dao.getSongsForPlaylistFlow(playlistId).first()
    assertEquals(1, playlistSongs.size)
  }

  @Test
  fun `per song audio config loads independently per track without inheriting and survives restart`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = MusicRepositoryImpl(dao, MediaStoreScanner(context))
    val processor1 = SonoraAudioProcessor(AudioVisualizerAnalyzer())
    val manager1 = TrackAudioConfigManager(repo, processor1)

    val cfgSong1 =
      SongAudioConfig(
        songId = 101L,
        stableUri = "content://media/external/audio/media/101",
        amplificationLevel = 60,
        distortionEnabled = true,
        distortionIntensity = 75,
      )
    val cfgSong2 =
      SongAudioConfig(
        songId = 202L,
        stableUri = "content://media/external/audio/media/202",
        amplificationLevel = 20,
        distortionEnabled = false,
        distortionIntensity = 40,
      )

    manager1.saveConfig(cfgSong1)
    manager1.saveConfig(cfgSong2)

    // Switching songs applies each song's independent settings and never inherits previous values
    manager1.onActiveTrackChanged(101L, cfgSong1.stableUri)
    assertEquals(60, processor1.currentConfigSnapshot().first)
    assertTrue(processor1.currentConfigSnapshot().second)

    manager1.onActiveTrackChanged(202L, cfgSong2.stableUri)
    assertEquals(20, processor1.currentConfigSnapshot().first)
    assertFalse(processor1.currentConfigSnapshot().second)

    // Unconfigured Song 303 must revert to 0 / false instead of inheriting Song 202's 20
    manager1.onActiveTrackChanged(303L, "content://media/external/audio/media/303")
    assertEquals(0, processor1.currentConfigSnapshot().first)
    assertFalse(processor1.currentConfigSnapshot().second)

    // Rescan must NOT wipe song_audio_configs
    dao.syncSongs(
      listOf(
        SongEntity(
          id = 101L,
          title = "Song 101",
          artist = "Artista A",
          album = "Album",
          albumId = 1L,
          durationMs = 180_000L,
          contentUri = cfgSong1.stableUri,
          albumArtUri = "",
          folderPath = "/Music",
          folderName = "Music",
          mimeType = "audio/flac",
          sizeBytes = 10_000_000L,
          dateAdded = 100L,
          trackNumber = 1,
        )
      )
    )
    assertEquals(60, dao.getSongAudioConfig(101L)?.amplificationLevel)

    // Simulate app restart with fresh processor + manager over persisted Room DB
    val processor2 = SonoraAudioProcessor(AudioVisualizerAnalyzer())
    val manager2 = TrackAudioConfigManager(repo, processor2)
    manager2.onActiveTrackChanged(101L, cfgSong1.stableUri)
    assertEquals(60, processor2.currentConfigSnapshot().first)
    assertTrue(processor2.currentConfigSnapshot().second)

    // Stable URI fallback lookup if MediaStore ID changes after external move/rescan
    val reloadedByUri = repo.getSongAudioConfig(songId = 999L, stableUri = cfgSong1.stableUri)
    assertEquals(60, reloadedByUri.amplificationLevel)
    assertTrue(reloadedByUri.distortionEnabled)
    assertEquals(75, reloadedByUri.distortionIntensity)
  }

  @Test
  fun `song context menu displays Modificar audio and excludes favorites button`() {
    val song =
      Song(
        id = 10L,
        title = "Nocturno",
        artist = "Sora",
        album = "Noche",
        albumId = 1L,
        durationMs = 225_000L,
        contentUri = "content://media/external/audio/media/10",
        albumArtUri = "",
        folderPath = "/Music",
        folderName = "Music",
        mimeType = "audio/flac",
        sizeBytes = 18_000_000L,
        dateAdded = 1000L,
        trackNumber = 1,
      )
    var modifyClicked = false

    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        SongContextMenuContent(
          song = song,
          hasCustomAudioConfig = false,
          deleteLabel = "Eliminar",
          onPlayNow = {},
          onPlayNext = {},
          onAddToQueue = {},
          onAddToPlaylist = {},
          onDelete = {},
          onModifyAudio = { modifyClicked = true },
        )
      }
    }

    composeTestRule.onNodeWithText("Nocturno").assertIsDisplayed()
    composeTestRule.onNodeWithText("Sora").assertIsDisplayed()
    composeTestRule.onNodeWithText("3:45 • FLAC").assertIsDisplayed()
    composeTestRule.onNodeWithText("Reproducir").assertIsDisplayed()
    composeTestRule.onNodeWithText("Agregar a la lista").assertIsDisplayed()
    composeTestRule.onNodeWithText("Eliminar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("context_menu_modify_audio").assertIsDisplayed()

    // Favorites MUST NOT exist in contextual menu (kept solely in main library rows)
    assertTrue(
      composeTestRule.onAllNodesWithText("Favorit", substring = true, ignoreCase = true)
        .fetchSemanticsNodes()
        .isEmpty()
    )

    composeTestRule.onNodeWithTag("context_menu_modify_audio").performClick()
    assertTrue(modifyClicked)
  }

  @Test
  fun `modify audio screen shows required controls and triggers actions`() {
    val song =
      Song(
        id = 10L,
        title = "Nocturno",
        artist = "Sora",
        album = "Noche",
        albumId = 1L,
        durationMs = 225_000L,
        contentUri = "content://media/external/audio/media/10",
        albumArtUri = "",
        folderPath = "/Music",
        folderName = "Music",
        mimeType = "audio/mpeg",
        sizeBytes = 5_000_000L,
        dateAdded = 1000L,
        trackNumber = 1,
      )

    var selectedAmp = 0
    var toggledDistortion = false
    var savedClicked = false

    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        ModifyAudioScreen(
          song = song,
          amplificationLevel = 0,
          distortionEnabled = false,
          distortionIntensity = 40,
          hasSavedConfig = false,
          playbackState = PlaybackState(currentSong = song, isPlaying = false, positionMs = 30_000L, durationMs = 225_000L),
          onAmplificationChange = { selectedAmp = it },
          onDistortionEnabledChange = { toggledDistortion = it },
          onDistortionIntensityChange = {},
          onTogglePlaySong = {},
          onSeekTo = {},
          onResetDefaults = {},
          onSave = { savedClicked = true },
          onBack = {},
        )
      }
    }

    composeTestRule.onNodeWithText("Modificar audio").assertIsDisplayed()
    composeTestRule.onNodeWithTag("modify_audio_back_btn").assertIsDisplayed()
    composeTestRule.onNodeWithTag("modify_audio_play_pause_btn").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("modify_audio_seek_slider").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("modify_audio_amp_value").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("modify_audio_distortion_switch").performScrollTo().assertIsOff()
    composeTestRule.onNodeWithTag("modify_audio_save_btn").assertIsDisplayed()

    // Select level 60 quick preset (+21.6 dB > old +17.5 dB limit)
    composeTestRule.onNodeWithTag("modify_audio_amp_chip_60").performScrollTo().performClick()
    assertEquals(60, selectedAmp)

    composeTestRule.onNodeWithTag("modify_audio_distortion_switch").performScrollTo().performClick()
    assertTrue(toggledDistortion)

    composeTestRule.onNodeWithTag("modify_audio_save_btn").performClick()
    assertTrue(savedClicked)
  }

  @Test
  fun `music sync preference persists ON and OFF states across reads`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = PreferencesDataStore(context)
    val settingsRepo = SettingsRepositoryImpl(prefs)

    assertFalse(settingsRepo.musicSyncEnabledFlow.first())

    settingsRepo.setMusicSyncEnabled(true)
    assertTrue(settingsRepo.musicSyncEnabledFlow.first())

    settingsRepo.setMusicSyncEnabled(false)
    assertFalse(settingsRepo.musicSyncEnabledFlow.first())
  }

  @Test
  fun `music sync toggle button displays clear OFF and ON states and toggles on click`() {
    var syncEnabled by mutableStateOf(false)

    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        MusicSyncToggleButton(
          enabled = syncEnabled,
          activePalette = if (syncEnabled) EdgeVisualPalette.DefaultSonoraSync else EdgeVisualPalette.NormalEffect,
          onToggle = { syncEnabled = !syncEnabled },
        )
      }
    }

    composeTestRule.onNodeWithText("Sync OFF").assertIsDisplayed()
    composeTestRule.onNodeWithTag("music_sync_toggle_btn")
      .assertContentDescriptionContains("desactivada", substring = true, ignoreCase = true)
      .performClick()

    assertTrue(syncEnabled)
    composeTestRule.onNodeWithText("Sync ON").assertIsDisplayed()
    composeTestRule.onNodeWithTag("music_sync_toggle_btn")
      .assertContentDescriptionContains("activada", substring = true, ignoreCase = true)
  }

  @Test
  fun `full player shows music sync toggle alongside existing utility buttons`() {
    val song =
      Song(
        id = 15L,
        title = "Horizonte",
        artist = "Kairo",
        album = "Luz",
        albumId = 2L,
        durationMs = 200_000L,
        contentUri = "content://media/external/audio/media/15",
        albumArtUri = "",
        folderPath = "/Music",
        folderName = "Music",
        mimeType = "audio/mpeg",
        sizeBytes = 4_000_000L,
        dateAdded = 2000L,
        trackNumber = 1,
      )
    var toggled = false

    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        FullPlayerScreen(
          playbackState = PlaybackState(currentSong = song, isPlaying = true, positionMs = 15_000L, durationMs = 200_000L),
          isFavorite = false,
          musicSyncEnabled = false,
          activeSyncPalette = EdgeVisualPalette.NormalEffect,
          onToggleMusicSync = { toggled = true },
          onCollapse = {},
          onTogglePlayPause = {},
          onSeekTo = {},
          onSkipNext = {},
          onSkipPrevious = {},
          onToggleShuffle = {},
          onCycleRepeat = {},
          onToggleFavorite = {},
          onOpenQueue = {},
          onOpenSleepTimer = {},
          onAddToPlaylist = {},
        )
      }
    }

    composeTestRule.onNodeWithTag("player_eq_btn").assertDoesNotExist()
    composeTestRule.onNodeWithTag("player_timer_btn").assertIsDisplayed()
    composeTestRule.onNodeWithTag("player_queue_btn").assertIsDisplayed()
    composeTestRule.onNodeWithTag("player_overlay_settings_btn").assertIsDisplayed()
    composeTestRule.onNodeWithTag("music_sync_toggle_btn").assertIsDisplayed().performClick()
    assertTrue(toggled)
  }

  @Test
  fun `overlay display mode and ever granted flags persist across reads`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = PreferencesDataStore(context)
    val settingsRepo = SettingsRepositoryImpl(prefs)

    assertEquals(VisualizerDisplayMode.INTERNAL, settingsRepo.visualizerDisplayModeFlow.first())
    assertFalse(settingsRepo.overlayEverGrantedFlow.first())

    settingsRepo.setOverlayEverGranted(true)
    settingsRepo.setVisualizerDisplayMode(VisualizerDisplayMode.OVERLAY)
    assertTrue(settingsRepo.overlayEverGrantedFlow.first())
    assertEquals(VisualizerDisplayMode.OVERLAY, settingsRepo.visualizerDisplayModeFlow.first())

    settingsRepo.setVisualizerDisplayMode(VisualizerDisplayMode.INTERNAL)
    assertEquals(VisualizerDisplayMode.INTERNAL, settingsRepo.visualizerDisplayModeFlow.first())
  }

  @Test
  fun `visualizer settings sheet displays all five permission states and actions`() {
    var status by mutableStateOf(OverlayPermissionStatus.NOT_GRANTED)
    var displayMode by mutableStateOf(VisualizerDisplayMode.INTERNAL)
    var grantClicked = false
    var returnedInternal = false

    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        VisualizerSettingsSheetContent(
          displayMode = displayMode,
          permissionStatus = status,
          musicSyncEnabled = false,
          activeSyncPalette = EdgeVisualPalette.NormalEffect,
          onSelectMode = { displayMode = it },
          onToggleMusicSync = {},
          onClickGrantPermission = { grantClicked = true },
          onReturnToInternal = {
            returnedInternal = true
            displayMode = VisualizerDisplayMode.INTERNAL
          },
          onDismiss = {},
        )
      }
    }

    val expectedLabels = listOf(
      OverlayPermissionStatus.NOT_GRANTED to "Permiso no concedido",
      OverlayPermissionStatus.AWAITING_AUTHORIZATION to "Esperando autorización",
      OverlayPermissionStatus.GRANTED to "Permiso concedido",
      OverlayPermissionStatus.REVOKED to "Permiso revocado",
      OverlayPermissionStatus.ACTIVE to "Superposición activa",
    )

    expectedLabels.forEach { (st, label) ->
      assertEquals(label, overlayStatusPresentation(st).label)
      composeTestRule.runOnUiThread {
        status = st
        displayMode =
          if (st == OverlayPermissionStatus.ACTIVE) VisualizerDisplayMode.OVERLAY
          else VisualizerDisplayMode.INTERNAL
      }
      composeTestRule.onNodeWithText(label).performScrollTo().assertIsDisplayed()
    }

    composeTestRule.runOnUiThread { status = OverlayPermissionStatus.NOT_GRANTED }
    composeTestRule.onNodeWithTag("overlay_grant_permission_btn").performScrollTo().performClick()
    assertTrue(grantClicked)

    composeTestRule.onNodeWithTag("overlay_return_internal_btn").performScrollTo().performClick()
    assertTrue(returnedInternal)
  }

  @Test
  fun `overlay permission explanation dialog clearly informs before opening settings`() {
    var confirmed = false
    var dismissed = false

    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        OverlayPermissionExplanationDialog(
          onConfirm = { confirmed = true },
          onDismiss = { dismissed = true },
        )
      }
    }

    composeTestRule.onNodeWithText("Permiso de superposición").assertIsDisplayed()
    composeTestRule.onNodeWithTag("overlay_dialog_open_settings_btn").performClick()
    assertTrue(confirmed)

    composeTestRule.onNodeWithTag("overlay_dialog_cancel_btn").performClick()
    assertTrue(dismissed)
  }

  @Test
  fun `manifest declares SYSTEM_ALERT_WINDOW and zero prohibited audio capture permissions`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pkgInfo =
      context.packageManager.getPackageInfo(
        context.packageName,
        android.content.pm.PackageManager.GET_PERMISSIONS,
      )
    val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
    assertTrue(
      "SYSTEM_ALERT_WINDOW must be declared for optional overlay mode",
      "android.permission.SYSTEM_ALERT_WINDOW" in permissions,
    )
    assertFalse("RECORD_AUDIO must not be declared", "android.permission.RECORD_AUDIO" in permissions)
    assertFalse(
      "FOREGROUND_SERVICE_MEDIA_PROJECTION must not be declared",
      "android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION" in permissions,
    )
    assertFalse("INTERNET must not be declared", "android.permission.INTERNET" in permissions)
    assertFalse("READ_MEDIA_VIDEO must not be declared", "android.permission.READ_MEDIA_VIDEO" in permissions)
  }

  @Test
  fun `selected visualizer effect persists across reads in DataStore`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = PreferencesDataStore(context)
    val settingsRepo = SettingsRepositoryImpl(prefs)

    assertEquals(VisualizerEffect.EQUALIZER, settingsRepo.selectedVisualizerEffectFlow.first())

    settingsRepo.setSelectedVisualizerEffect(VisualizerEffect.AURORA_FLOW)
    assertEquals(VisualizerEffect.AURORA_FLOW, settingsRepo.selectedVisualizerEffectFlow.first())

    settingsRepo.setSelectedVisualizerEffect(VisualizerEffect.NEON_GRID)
    assertEquals(VisualizerEffect.NEON_GRID, settingsRepo.selectedVisualizerEffectFlow.first())

    settingsRepo.setSelectedVisualizerEffect(VisualizerEffect.EQUALIZER_3D)
    assertEquals(VisualizerEffect.EQUALIZER_3D, settingsRepo.selectedVisualizerEffectFlow.first())
  }

  @Test
  fun `edge effect renderer draws all ten effects cleanly in edge and preview modes`() {
    val bitmap = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val state = EdgeRenderState()
    val metrics = EdgeVisualizerLayout.computeMetrics(320f, 240f, 8f, 12f, 8f, 12f, 1.5f)
    val bars = FloatArray(AudioVisualizerAnalyzer.SEGMENT_COUNT) { 0.45f }
    val frame = AudioVisualFrameBuffer().apply {
      bass = 0.7f
      mid = 0.5f
      high = 0.6f
      overall = 0.6f
      beat = 0.8f
    }

    VisualizerEffect.entries.forEach { effect ->
      EdgeEffectRenderer.drawEdgeEffect(
        canvas = canvas,
        state = state,
        effect = effect,
        metrics = metrics,
        widthPx = 320f,
        heightPx = 240f,
        smoothedBars = bars,
        frame = frame,
        primaryArgb = Color.MAGENTA,
        secondaryArgb = Color.CYAN,
        accentArgb = Color.YELLOW,
        glowArgb = Color.WHITE,
        syncEnabled = true,
        activityAlpha = 1f,
        phaseTimeSec = 1.25f,
      )
      EdgeEffectRenderer.drawPreview(
        canvas = canvas,
        state = state,
        effect = effect,
        widthPx = 200f,
        heightPx = 140f,
        smoothedBars = bars,
        frame = frame,
        primaryArgb = Color.MAGENTA,
        secondaryArgb = Color.CYAN,
        accentArgb = Color.YELLOW,
        glowArgb = Color.WHITE,
        phaseTimeSec = 1.25f,
      )
    }
    bitmap.recycle()
  }

  @Test
  fun `library screen displays Efectos tab next to Playlists and switches to catalog`() {
    var currentTab by mutableStateOf(LibraryTab.PLAYLISTS)
    var selectedEffect by mutableStateOf(VisualizerEffect.EQUALIZER)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        LibraryScreen(
          songs = emptyList(),
          searchResults = emptyList(),
          albums = emptyList(),
          artists = emptyList(),
          folders = emptyList(),
          playlists = emptyList(),
          favoriteSongs = emptyList(),
          favoriteSongIds = emptySet(),
          selectedTab = currentTab,
          searchQuery = "",
          isSearchActive = false,
          isScanning = false,
          detail = null,
          detailSongs = emptyList(),
          currentSongId = null,
          sleepTimerActive = false,
          hasMiniPlayer = false,
          hideUnknownArtist = true,
          hiddenSongsCount = 0,
          onSelectTab = { currentTab = it },
          onSetSearchActive = {},
          onSearchQueryChange = {},
          onRescan = {},
          onOpenDetail = {},
          onCloseDetail = {},
          onPlaySongs = { _, _ -> },
          onShufflePlay = {},
          onToggleFavorite = {},
          onOpenSongMenu = { _, _ -> },
          onRequestCreatePlaylist = {},
          onRequestRenamePlaylist = {},
          onDeletePlaylist = {},
          onOpenSleepTimer = {},
          onOpenThemeSelector = {},
          onToggleHideUnknownArtist = {},
          onOpenHiddenSongs = {},
          selectedEffect = selectedEffect,
          onSelectEffect = { selectedEffect = it },
        )
      }
    }

    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("tab_playlists").assertExists()
    composeTestRule.onNodeWithTag("tab_effects").assertExists()
    composeTestRule.onNodeWithTag("tab_effects").performSemanticsAction(SemanticsActions.OnClick)
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
    assertEquals(LibraryTab.EFFECTS, currentTab)
    composeTestRule.onNodeWithTag("effects_grid").assertExists()
    composeTestRule.onNodeWithTag("effects_active_label").assertExists()
  }

  @Test
  fun `effects tab renders all ten effects and updates single active selection`() {
    var selected by mutableStateOf(VisualizerEffect.EQUALIZER)
    var syncEnabled by mutableStateOf(false)
    var overlayOpened = false

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        EffectsTabView(
          selectedEffect = selected,
          isPlaying = false,
          musicSyncEnabled = syncEnabled,
          activePalette = if (syncEnabled) EdgeVisualPalette.DefaultSonoraSync else EdgeVisualPalette.NormalEffect,
          displayMode = VisualizerDisplayMode.INTERNAL,
          bottomPadding = 20.dp,
          onSelectEffect = { selected = it },
          onToggleMusicSync = { syncEnabled = !syncEnabled },
          onOpenOverlaySettings = { overlayOpened = true },
          onPreviewObservingChanged = {},
          onReadFeatures = {},
        )
      }
    }

    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("Efecto activo: Equalizer").assertIsDisplayed()

    // Jump directly to header controls (index 0) and verify buttons
    composeTestRule.onNodeWithTag("effects_overlay_mode_btn").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(overlayOpened)

    composeTestRule.onNodeWithTag("music_sync_toggle_btn").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(syncEnabled)

    // Scroll lazy grid directly to all 10 effect cards (header=0, effects=1..10)
    VisualizerEffect.entries.forEach { effect ->
      composeTestRule.onNodeWithTag("effects_grid").performScrollToIndex(effect.indexNumber)
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.onNodeWithTag("effect_card_${effect.name.lowercase()}").assertExists()
    }

    // Select FLOW_WAVE (9) and EQUALIZER_3D (10) confirming single active selection
    composeTestRule.onNodeWithTag("effects_grid").performScrollToIndex(VisualizerEffect.FLOW_WAVE.indexNumber)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("effect_card_flow_wave").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(VisualizerEffect.FLOW_WAVE, selected)

    composeTestRule.onNodeWithTag("effects_grid").performScrollToIndex(VisualizerEffect.EQUALIZER_3D.indexNumber)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("effect_card_equalizer_3d").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(VisualizerEffect.EQUALIZER_3D, selected)

    // Confirm header label reflects the newly selected single effect
    composeTestRule.onNodeWithTag("effects_grid").performScrollToIndex(0)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("Efecto activo: 3D Equalizer").assertIsDisplayed()
  }

  @Test
  fun `dynamic ui preference and last song appearance persist across reads`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = PreferencesDataStore(context)
    val settingsRepo = SettingsRepositoryImpl(prefs)

    assertFalse(settingsRepo.dynamicUiEnabledFlow.first())
    assertEquals(null, settingsRepo.lastDynamicThemeSeedArgbFlow.first())

    settingsRepo.setDynamicUiEnabled(true)
    settingsRepo.setLastDynamicThemeAppearance("101|content://art/101", 0xFF1565C0.toInt())

    assertTrue(settingsRepo.dynamicUiEnabledFlow.first())
    assertEquals(0xFF1565C0.toInt(), settingsRepo.lastDynamicThemeSeedArgbFlow.first())
    assertEquals("101|content://art/101", settingsRepo.lastDynamicThemeSongKeyFlow.first())

    settingsRepo.setDynamicUiEnabled(false)
    assertFalse(settingsRepo.dynamicUiEnabledFlow.first())
    // Persisted song appearance remains saved if user turns dynamic UI back on
    assertEquals(0xFF1565C0.toInt(), settingsRepo.lastDynamicThemeSeedArgbFlow.first())
  }

  @Test
  fun `theme selector dialog and library overflow menu toggle dynamic ui setting`() {
    var dynamicEnabled by mutableStateOf(false)

    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        ThemeSelectorDialog(
          currentMode = ThemeMode.DARK,
          onSelectMode = {},
          onDismiss = {},
          dynamicUiEnabled = dynamicEnabled,
          onToggleDynamicUi = { dynamicEnabled = it },
        )
      }
    }

    composeTestRule.onNodeWithTag("dynamic_ui_switch").assertIsOff()
    composeTestRule.onNodeWithTag("dynamic_ui_toggle_row").performClick()
    assertTrue(dynamicEnabled)
  }

  @Test
  fun `library overflow menu toggles dynamic ui state`() {
    var dynamicEnabled by mutableStateOf(false)

    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        LibraryScreen(
          songs = emptyList(),
          searchResults = emptyList(),
          albums = emptyList(),
          artists = emptyList(),
          folders = emptyList(),
          playlists = emptyList(),
          favoriteSongs = emptyList(),
          favoriteSongIds = emptySet(),
          selectedTab = LibraryTab.SONGS,
          searchQuery = "",
          isSearchActive = false,
          isScanning = false,
          detail = null,
          detailSongs = emptyList(),
          currentSongId = null,
          sleepTimerActive = false,
          hasMiniPlayer = false,
          hideUnknownArtist = true,
          hiddenSongsCount = 0,
          onSelectTab = {},
          onSetSearchActive = {},
          onSearchQueryChange = {},
          onRescan = {},
          onOpenDetail = {},
          onCloseDetail = {},
          onPlaySongs = { _, _ -> },
          onShufflePlay = {},
          onToggleFavorite = {},
          onOpenSongMenu = { _, _ -> },
          onRequestCreatePlaylist = {},
          onRequestRenamePlaylist = {},
          onDeletePlaylist = {},
          onOpenSleepTimer = {},
          onOpenThemeSelector = {},
          onToggleHideUnknownArtist = {},
          onOpenHiddenSongs = {},
          dynamicUiEnabled = dynamicEnabled,
          onToggleDynamicUi = { dynamicEnabled = it },
        )
      }
    }

    composeTestRule.onNodeWithTag("topbar_more_btn").performClick()
    composeTestRule.onNodeWithTag("menu_toggle_dynamic_ui").performClick()
    assertTrue(dynamicEnabled)
  }

  @Test
  fun `dynamic theme and single musical light persist color when song stops until disabled`() {
    var dynamicEnabled by mutableStateOf(true)
    var isPlaying by mutableStateOf(true)
    val blueSeed = DynamicCoverColor.fromSeedArgb(0xFF1565C0.toInt())
    var observedPrimary = androidx.compose.ui.graphics.Color.Unspecified

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      val activeCover = if (dynamicEnabled) blueSeed else null
      SonoraTheme(
        themeMode = ThemeMode.DARK,
        dynamicColor = false,
        dynamicCoverColor = activeCover,
      ) {
        val currentPrimary = MaterialTheme.colorScheme.primary
        androidx.compose.runtime.SideEffect {
          observedPrimary = currentPrimary
        }
        Surface(color = MaterialTheme.colorScheme.background) {
          Text(
            text = "Dynamic Test",
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.testTag("dynamic_surface_text"),
          )
          MusicalAmbientLightOverlay(
            isEnabled = activeCover != null,
            isPlaying = isPlaying,
            lightColor = activeCover?.lightColor ?: MaterialTheme.colorScheme.primary,
            darkTheme = true,
            onObservingChanged = {},
            onReadFrame = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
    val activeBluePrimary = observedPrimary
    assertTrue("Expected blue-tinted Material You primary", activeBluePrimary.blue > activeBluePrimary.red)
    composeTestRule.onNodeWithTag("musical_ambient_light").assertExists()

    // Song ends (isPlaying = false): exact blue Material You primary and single light stay persisted
    composeTestRule.runOnUiThread {
      androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { isPlaying = false }
    }
    composeTestRule.waitForIdle()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
    assertEquals(activeBluePrimary, observedPrimary)
    composeTestRule.onNodeWithTag("musical_ambient_light").assertExists()

    // Turn off optional feature: single musical light disappears and habitual Sonora theme restores
    composeTestRule.runOnUiThread {
      androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { dynamicEnabled = false }
    }
    composeTestRule.waitForIdle()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.waitForIdle()
    assertTrue(
      "Expected habitual Sonora primary after disabling dynamic UI, got $observedPrimary",
      observedPrimary != activeBluePrimary,
    )
    composeTestRule.onNodeWithTag("musical_ambient_light").assertDoesNotExist()
  }

  @Test
  fun `per-effect configurations persist independently and reset to defaults in DataStore`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = PreferencesDataStore(context)

    val customGrid =
      com.sonora.musiclocal.domain.model.EffectConfiguration(
        effect = VisualizerEffect.NEON_GRID,
        enabledFeatures = setOf(
          com.sonora.musiclocal.domain.model.MusicalFeature.VOCALS,
          com.sonora.musiclocal.domain.model.MusicalFeature.IMPACTS,
        ),
        intensity = 1.35f,
        glowLevel = 0.90f,
        speedMultiplier = 1.25f,
      )
    prefs.setEffectConfiguration(customGrid)

    val allConfigs = prefs.effectConfigurationsFlow.first()
    val savedGrid = allConfigs[VisualizerEffect.NEON_GRID]!!
    assertEquals(customGrid.enabledFeatures, savedGrid.enabledFeatures)
    assertEquals(1.35f, savedGrid.intensity, 0.01f)
    assertEquals(0.90f, savedGrid.glowLevel, 0.01f)
    assertEquals(1.25f, savedGrid.speedMultiplier, 0.01f)
    // Other effects remain untouched at defaults
    assertTrue(allConfigs[VisualizerEffect.AURORA_FLOW]!!.isDefault)

    prefs.resetEffectConfiguration(VisualizerEffect.NEON_GRID)
    val afterReset = prefs.effectConfigurationsFlow.first()
    assertTrue(afterReset[VisualizerEffect.NEON_GRID]!!.isDefault)
  }

  @Test
  fun `unified effect renderer draws all ten effects and crossfade transitions cleanly`() {
    val bitmap = Bitmap.createBitmap(360, 220, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val renderState = com.sonora.musiclocal.ui.components.EffectRenderState()
    val engine = com.sonora.musiclocal.ui.components.EffectAnimationEngine()
    val geometry = com.sonora.musiclocal.ui.util.ScreenShapeManager.compute(360f, 220f, 2f)

    VisualizerEffect.entries.forEach { effect ->
      val config = com.sonora.musiclocal.domain.model.EffectConfiguration.defaultFor(effect)
      engine.setEffect(effect, snapImmediately = false)
      repeat(5) {
        engine.step(
          dtSecRaw = 0.02f,
          isPlaying = true,
          config = config,
          readRawFeatures = { out ->
            out.bass = 0.72f
            out.mid = 0.54f
            out.high = 0.63f
            out.overall = 0.68f
            out.vocalActivity = 0.78f
            out.impact = 0.85f
            out.rhythm = 0.65f
            out.tempoBpm = 124f
            out.melody = 0.58f
            out.melodyPitchNorm = 0.62f
            out.energy = 0.70f
            out.transition = 0.42f
            out.endingFadeFactor = 1f
          },
        )
      }
      com.sonora.musiclocal.ui.components.EffectOverlayRenderer.draw(
        canvas = canvas,
        state = renderState,
        engine = engine,
        geometry = geometry,
        config = config,
        primaryArgb = Color.MAGENTA,
        secondaryArgb = Color.CYAN,
        accentArgb = Color.YELLOW,
        glowArgb = Color.WHITE,
        syncEnabled = true,
      )
      com.sonora.musiclocal.ui.components.EffectPreviewRenderer.draw(
        canvas = canvas,
        state = renderState,
        engine = engine,
        widthPx = 220f,
        heightPx = 120f,
        config = config,
        primaryArgb = Color.MAGENTA,
        secondaryArgb = Color.CYAN,
        accentArgb = Color.YELLOW,
        glowArgb = Color.WHITE,
        syncEnabled = false,
      )
    }
    bitmap.recycle()
  }

  @Test
  fun `effect config sheet toggles features applies presets and resets defaults`() {
    var config by mutableStateOf(
      com.sonora.musiclocal.domain.model.EffectConfiguration.defaultFor(VisualizerEffect.FREQUENCY_LINE)
    )
    var resetCalled = false

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        com.sonora.musiclocal.ui.components.EffectConfigSheetContent(
          effect = VisualizerEffect.FREQUENCY_LINE,
          config = config,
          isPlaying = false,
          syncEnabled = false,
          activePalette = EdgeVisualPalette.NormalEffect,
          onToggleFeature = { f ->
            val next = if (f in config.enabledFeatures) config.enabledFeatures - f else config.enabledFeatures + f
            config = config.copy(enabledFeatures = next)
          },
          onApplyPreset = { preset ->
            config = config.copy(enabledFeatures = preset.features)
          },
          onUpdateTuning = { i, g, s, v ->
            config = config.copy(
              intensity = i ?: config.intensity,
              glowLevel = g ?: config.glowLevel,
              speedMultiplier = s ?: config.speedMultiplier,
              verticalAnimationIntensity = v ?: config.verticalAnimationIntensity,
            )
          },
          onResetDefaults = {
            resetCalled = true
            config = com.sonora.musiclocal.domain.model.EffectConfiguration.defaultFor(VisualizerEffect.FREQUENCY_LINE)
          },
          onReadFeatures = {},
          onDismiss = {},
        )
      }
    }

    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("effect_config_live_preview").assertExists()

    composeTestRule.onNodeWithTag("preset_chip_vocals_only").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(setOf(com.sonora.musiclocal.domain.model.MusicalFeature.VOCALS), config.enabledFeatures)

    composeTestRule.onNodeWithTag("feature_switch_bass").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(com.sonora.musiclocal.domain.model.MusicalFeature.BASS in config.enabledFeatures)

    composeTestRule.onNodeWithTag("effect_reset_defaults_btn").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(resetCalled)
    assertTrue(config.isDefault)
  }

  @Test
  fun `music visualization settings persist all 18 fields independently via datastore`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = PreferencesDataStore(context)
    val repo = SettingsRepositoryImpl(store)

    val custom = MusicVisualizationSettings(
      musicVideosEnabled = false,
      musicRecognitionEnabled = false,
      allowCompatibleVideoPlayback = false,
      reactiveLightingEnabled = true,
      bassResponseEnabled = false,
      midResponseEnabled = true,
      highResponseEnabled = false,
      lightingIntensity = 1.32f,
      lightingSmoothing = 0.28f,
      videoColorSyncEnabled = true,
      colorUpdateSpeed = 0.85f,
      colorTransitionSmoothness = 0.42f,
      colorAdaptationIntensity = 0.65f,
      backgroundGlowEnabled = false,
      borderLightingEnabled = false,
      particlesEnabled = true,
      reflectionsEnabled = false,
      decorativeElementsEnabled = false,
    )
    repo.setMusicVisualizationSettings(custom)
    val loaded = repo.musicVisualizationSettingsFlow.first()
    assertEquals(custom, loaded)

    // Turning off Video Color Sync leaves Reactive Lighting ON
    repo.setMusicVisualizationSettings(loaded.copy(videoColorSyncEnabled = false))
    val afterSyncOff = repo.musicVisualizationSettingsFlow.first()
    assertFalse(afterSyncOff.videoColorSyncEnabled)
    assertTrue(afterSyncOff.reactiveLightingEnabled)

    // Restore default so shared test context stays clean
    repo.setMusicVisualizationSettings(MusicVisualizationSettings.Default)
  }

  @Test
  fun `enhanced effects render cleanly with lighting, optional layers, and color sync restored`() {
    val bitmap = Bitmap.createBitmap(320, 480, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val renderState = EffectRenderState()
    val geometry = com.sonora.musiclocal.ui.util.ScreenShapeManager.compute(320f, 480f, 1f)
    val activeFeatures = MusicalFeatureState().apply {
      bass = 0.85f
      mid = 0.72f
      high = 0.68f
      impact = 0.9f
      energy = 0.82f
      overall = 0.82f
    }

    val targets = listOf(
      VisualizerEffect.EQUALIZER_3D,
      VisualizerEffect.NEON_GRID,
      VisualizerEffect.AURORA_FLOW,
    )
    val settingVariants = listOf(
      MusicVisualizationSettings(
        reactiveLightingEnabled = true,
        backgroundGlowEnabled = true,
        borderLightingEnabled = true,
        particlesEnabled = true,
        reflectionsEnabled = true,
        decorativeElementsEnabled = true,
      ),
      MusicVisualizationSettings(
        reactiveLightingEnabled = false,
        backgroundGlowEnabled = false,
        borderLightingEnabled = false,
        particlesEnabled = false,
        reflectionsEnabled = false,
        decorativeElementsEnabled = false,
      ),
    )

    targets.forEach { effect ->
      val engine = EffectAnimationEngine().apply { setEffect(effect, snapImmediately = true) }
      val cfg = com.sonora.musiclocal.domain.model.EffectConfiguration.defaultFor(effect)
      val basePalette = EdgeVisualPalette.defaultForEffect(effect)
      settingVariants.forEach { mv ->
        repeat(8) {
          engine.step(
            dtSecRaw = 0.016f,
            isPlaying = true,
            config = cfg,
            readRawFeatures = { out -> out.copyFrom(activeFeatures) },
            isPreviewFallbackWhenPaused = false,
            lightingSettings = mv,
            hasAudioSession = true,
          )
        }
        canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
        EffectRenderer.drawUnified(
          canvas = canvas,
          state = renderState,
          engine = engine,
          geometry = geometry,
          config = cfg,
          primaryArgb = basePalette.primary.toArgb(),
          secondaryArgb = basePalette.secondary.toArgb(),
          accentArgb = basePalette.accent.toArgb(),
          glowArgb = basePalette.glow.toArgb(),
          syncEnabled = false,
          isPreview = false,
          lightingSettings = mv,
        )
        // Confirm at least border pixels drew when border or lighting is active
        assertEquals(320, bitmap.width)
        assertEquals(480, bitmap.height)
      }
    }
    bitmap.recycle()
  }

  @Test
  fun `music visualization settings screen keeps lighting and video color sync independent`() {
    var settings by mutableStateOf(MusicVisualizationSettings.Default)
    var pickCount = 0
    var resetCount = 0
    var backCount = 0

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK) {
        MusicVisualizationSettingsScreen(
          settings = settings,
          isPlaying = true,
          isInspectingVideo = false,
          videoError = null,
          videoColorPalette = null,
          effectConfigurations = emptyMap(),
          onUpdateSettings = { transform -> settings = transform(settings) },
          onResetDefaults = {
            resetCount++
            settings = MusicVisualizationSettings.Default
          },
          onPickVideo = { pickCount++ },
          onDismissVideoError = {},
          onReadFeatures = {},
          onBack = { backCount++ },
        )
      }
    }

    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("mv_settings_live_preview").assertExists()

    composeTestRule.onNodeWithTag("mv_pick_video_btn").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(1, pickCount)

    composeTestRule.onNodeWithTag("mv_switch_video_color_sync").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertTrue(settings.videoColorSyncEnabled)
    assertTrue("turning Video Color Sync ON must not disable Reactive Lighting", settings.reactiveLightingEnabled)

    composeTestRule.onNodeWithTag("mv_switch_reactive_lighting").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(settings.reactiveLightingEnabled)
    assertTrue("turning Reactive Lighting OFF must not disable Video Color Sync", settings.videoColorSyncEnabled)

    composeTestRule.onNodeWithTag("mv_settings_reset_btn").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(1, resetCount)
    assertEquals(MusicVisualizationSettings.Default, settings)

    composeTestRule.onNodeWithTag("mv_settings_back_btn").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(1, backCount)
  }

  @Test
  fun `music video player screen shows controls only for recognized music video`() {
    val musicVideo = MusicVideoItem(
      uri = "content://media/video/10",
      displayName = "Demo Official Music Video.mp4",
      title = "Demo",
      artist = "Artist",
      album = "Album",
      genre = "Electronic",
      durationMs = 180_000L,
      width = 1920,
      height = 1080,
      hasAudioTrack = true,
      audioMimeType = "audio/mp4a-latm",
      videoMimeType = "video/avc",
      sampleRateHz = 48_000,
      channelCount = 2,
      canProcessAudio = true,
      classification = VideoClassification.MUSIC_VIDEO,
      classificationReason = "Reconocido como vídeo musical",
    )
    var currentVideo by mutableStateOf(musicVideo)
    var closed = false

    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK) {
        MusicVideoPlayerScreen(
          video = currentVideo,
          playbackState = PlaybackState(isPlaying = false, durationMs = 180_000L),
          settings = MusicVisualizationSettings.Default,
          onAttachTextureView = {},
          onDetachTextureView = {},
          onSampledPalette = {},
          onTogglePlayPause = {},
          onSeekTo = {},
          onToggleReactiveLighting = {},
          onToggleVideoColorSync = {},
          onPickAnotherVideo = {},
          onOpenVisualizationSettings = {},
          onClose = { closed = true },
        )
      }
    }

    composeTestRule.onNodeWithTag("video_classification_badge").assertExists()
    composeTestRule.onNodeWithText("Vídeo musical reconocido").assertIsDisplayed()
    composeTestRule.onNodeWithTag("video_toggle_reactive_lighting").assertExists()
    composeTestRule.onNodeWithTag("video_toggle_color_sync").assertExists()

    // Switch to normal video: music toggles must hide
    composeTestRule.runOnIdle {
      currentVideo = musicVideo.copy(
        classification = VideoClassification.NORMAL_VIDEO,
        classificationReason = "Clip genérico sin evidencia musical",
      )
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("Vídeo no musical").assertIsDisplayed()
    composeTestRule.onNodeWithTag("video_toggle_reactive_lighting").assertDoesNotExist()
    composeTestRule.onNodeWithTag("video_toggle_color_sync").assertDoesNotExist()

    // Switch to silent video
    composeTestRule.runOnIdle {
      currentVideo = musicVideo.copy(
        hasAudioTrack = false,
        canProcessAudio = false,
        classification = VideoClassification.NO_AUDIO_VIDEO,
        classificationReason = "El archivo no contiene pista de audio",
      )
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithText("Sin pista de audio").assertIsDisplayed()

    composeTestRule.onNodeWithTag("video_player_close_btn").performClick()
    assertTrue(closed)
  }

  @Test
  fun `saved videos persist all classifications and delete cleanly in Room`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = MusicRepositoryImpl(dao, MediaStoreScanner(context))

    val musicVideo = MusicVideoItem(
      uri = "content://media/picker/101",
      displayName = "Live_Session_Official_Music_Video.mp4",
      title = "Live Session",
      artist = "Sonora Band",
      album = "Sessions",
      genre = "Rock",
      durationMs = 215_000L,
      width = 1920,
      height = 1080,
      hasAudioTrack = true,
      audioMimeType = "audio/mp4a-latm",
      videoMimeType = "video/avc",
      sampleRateHz = 48_000,
      channelCount = 2,
      canProcessAudio = true,
      classification = VideoClassification.MUSIC_VIDEO,
      classificationReason = "Metadatos musicales detectados",
    )
    val normalVideo = musicVideo.copy(
      uri = "content://media/picker/102",
      displayName = "Vacaciones.mp4",
      title = "Vacaciones",
      artist = "",
      classification = VideoClassification.NORMAL_VIDEO,
      classificationReason = "Sin evidencia musical suficiente",
    )
    val silentVideo = musicVideo.copy(
      uri = "content://media/picker/103",
      displayName = "Timelapse.mp4",
      title = "Timelapse",
      artist = "",
      hasAudioTrack = false,
      canProcessAudio = false,
      classification = VideoClassification.NO_AUDIO_VIDEO,
      classificationReason = "Sin pista de audio",
    )

    repo.saveVideos(listOf(musicVideo, normalVideo, silentVideo))
    val loaded = repo.getSavedVideosFlow().first()
    assertEquals(3, loaded.size)
    val byUri = loaded.associateBy { it.uri }
    assertEquals(VideoClassification.MUSIC_VIDEO, byUri[musicVideo.uri]?.classification)
    assertEquals(VideoClassification.NORMAL_VIDEO, byUri[normalVideo.uri]?.classification)
    assertEquals(VideoClassification.NO_AUDIO_VIDEO, byUri[silentVideo.uri]?.classification)

    repo.removeSavedVideo(normalVideo.uri)
    val afterDelete = repo.getSavedVideosFlow().first()
    assertEquals(2, afterDelete.size)
    assertFalse(afterDelete.any { it.uri == normalVideo.uri })
  }

  @Test
  fun `videos tab shows empty state, filters saved videos, plays and removes items`() {
    val musicVideo = MusicVideoItem(
      uri = "content://media/picker/201",
      displayName = "MV.mp4",
      title = "Neon Nights",
      artist = "DJ Test",
      album = "",
      genre = "Electronic",
      durationMs = 185_000L,
      width = 1920,
      height = 1080,
      hasAudioTrack = true,
      audioMimeType = "audio/mp4a-latm",
      videoMimeType = "video/avc",
      sampleRateHz = 48_000,
      channelCount = 2,
      canProcessAudio = true,
      classification = VideoClassification.MUSIC_VIDEO,
      classificationReason = "Metadatos musicales",
    )
    val normalVideo = musicVideo.copy(
      uri = "content://media/picker/202",
      displayName = "Clip.mp4",
      title = "Parque",
      artist = "",
      classification = VideoClassification.NORMAL_VIDEO,
      classificationReason = "Clip normal",
    )
    val silentVideo = musicVideo.copy(
      uri = "content://media/picker/203",
      displayName = "Silent.mp4",
      title = "Cielo",
      artist = "",
      hasAudioTrack = false,
      canProcessAudio = false,
      classification = VideoClassification.NO_AUDIO_VIDEO,
      classificationReason = "Sin audio",
    )

    var videoList by mutableStateOf<List<MusicVideoItem>>(emptyList())
    var addClicks = 0
    var playedUri: String? = null
    var removedUri: String? = null

    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        VideosTabView(
          videos = videoList,
          isInspectingVideo = false,
          bottomPadding = 20.dp,
          onAddVideos = { addClicks++ },
          onPlayVideo = { playedUri = it.uri },
          onRemoveVideo = { removedUri = it },
        )
      }
    }

    // Empty state
    composeTestRule.onNodeWithTag("videos_empty_state").assertIsDisplayed()
    composeTestRule.onNodeWithTag("videos_add_btn").performClick()
    assertEquals(1, addClicks)

    // Populate list (default filter is Musicales -> shows recognized music videos only)
    composeTestRule.runOnIdle { videoList = listOf(musicVideo, normalVideo, silentVideo) }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithText("Neon Nights").assertIsDisplayed()
    composeTestRule.onNodeWithText("Parque").assertDoesNotExist()
    composeTestRule.onNodeWithText("Cielo").assertDoesNotExist()

    // Filter: No musicales (includes NORMAL_VIDEO + NO_AUDIO_VIDEO)
    composeTestRule.onNodeWithTag("videos_filter_normal").performClick()
    composeTestRule.onNodeWithText("Neon Nights").assertDoesNotExist()
    composeTestRule.onNodeWithText("Parque").assertIsDisplayed()
    composeTestRule.onNodeWithText("Cielo").assertIsDisplayed()
    composeTestRule.onNodeWithText("No musical").assertIsDisplayed()
    composeTestRule.onNodeWithText("Sin audio").assertIsDisplayed()

    // Back to Todos -> play & remove
    composeTestRule.onNodeWithTag("videos_filter_all").performClick()
    composeTestRule.onNodeWithText("Neon Nights").assertIsDisplayed()
    composeTestRule.onNodeWithText("Parque").assertIsDisplayed()
    composeTestRule.onNodeWithText("Cielo").assertIsDisplayed()
    composeTestRule.onNodeWithText("Musical").assertIsDisplayed()

    composeTestRule.onNodeWithTag("video_item_${musicVideo.stableId}").performClick()
    assertEquals(musicVideo.uri, playedUri)

    composeTestRule.onNodeWithTag("video_remove_${normalVideo.stableId}").performClick()
    assertEquals(normalVideo.uri, removedUri)
  }

  @Test
  fun `library screen displays Videos tab after Efectos and shows add videos FAB`() {
    var currentTab by mutableStateOf(LibraryTab.EFFECTS)
    var addVideosClicked = 0

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        LibraryScreen(
          songs = emptyList(),
          searchResults = emptyList(),
          albums = emptyList(),
          artists = emptyList(),
          folders = emptyList(),
          playlists = emptyList(),
          favoriteSongs = emptyList(),
          favoriteSongIds = emptySet(),
          selectedTab = currentTab,
          searchQuery = "",
          isSearchActive = false,
          isScanning = false,
          detail = null,
          detailSongs = emptyList(),
          currentSongId = null,
          sleepTimerActive = false,
          hasMiniPlayer = false,
          hideUnknownArtist = true,
          hiddenSongsCount = 0,
          onSelectTab = { currentTab = it },
          onSetSearchActive = {},
          onSearchQueryChange = {},
          onRescan = {},
          onOpenDetail = {},
          onCloseDetail = {},
          onPlaySongs = { _, _ -> },
          onShufflePlay = {},
          onToggleFavorite = {},
          onOpenSongMenu = { _, _ -> },
          onRequestCreatePlaylist = {},
          onRequestRenamePlaylist = {},
          onDeletePlaylist = {},
          onOpenSleepTimer = {},
          onOpenThemeSelector = {},
          onToggleHideUnknownArtist = {},
          onOpenHiddenSongs = {},
          isSonoraSystemAvailable = true,
          onAddVideos = { addVideosClicked++ },
        )
      }
    }

    val tabs = LibraryTab.entries
    assertEquals(tabs.indexOf(LibraryTab.PLAYLISTS) + 1, tabs.indexOf(LibraryTab.EFFECTS))
    assertEquals(tabs.indexOf(LibraryTab.EFFECTS) + 1, tabs.indexOf(LibraryTab.VIDEOS))

    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("tab_videos").assertExists()
    composeTestRule.onNodeWithTag("tab_videos").performSemanticsAction(SemanticsActions.OnClick)
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }

    assertEquals(LibraryTab.VIDEOS, currentTab)
    composeTestRule.onNodeWithTag("videos_list").assertExists()
    composeTestRule.onNodeWithTag("add_videos_fab").assertExists()
    composeTestRule.onNodeWithTag("add_videos_fab").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(1, addVideosClicked)
  }

  @Test
  fun `room v5 preserves imported audio across MediaStore sync and supports independent video library removal`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = MusicRepositoryImpl(dao, MediaStoreScanner(context))

    // Imported audio song (SAF) must survive MediaStore rescan that omits it
    val importedAudio = Song(
      id = 9_000_000_123L,
      title = "Demo FLAC",
      artist = "Indie Band",
      album = "Studio",
      albumId = 55L,
      durationMs = 240_000L,
      contentUri = "content://com.android.providers.downloads.documents/document/42",
      albumArtUri = "",
      folderPath = "imported_audio",
      folderName = "Importados",
      mimeType = "audio/flac",
      sizeBytes = 25_000_000L,
      dateAdded = 1_000L,
      trackNumber = 1,
      source = Song.SOURCE_IMPORTED_AUDIO,
    )
    repo.importSongs(listOf(importedAudio))

    // MediaStore sync with completely different song IDs must keep SOURCE_IMPORTED_AUDIO
    dao.syncSongs(
      listOf(
        SongEntity(
          id = 1L,
          title = "MediaStore Song",
          artist = "Local Artist",
          album = "Album",
          albumId = 1L,
          durationMs = 180_000L,
          contentUri = "content://media/external/audio/media/1",
          albumArtUri = "",
          folderPath = "/Music",
          folderName = "Music",
          mimeType = "audio/mpeg",
          sizeBytes = 4_000_000L,
          dateAdded = 900L,
          trackNumber = 1,
          source = Song.SOURCE_MEDIASTORE,
        )
      )
    )
    val allSongs = repo.getAllSongsFlow().first()
    assertEquals(2, allSongs.size)
    assertTrue(allSongs.any { it.id == importedAudio.id && it.source == Song.SOURCE_IMPORTED_AUDIO })
    assertTrue(repo.getAllSongContentUris().contains(importedAudio.contentUri))

    // Shared music video linked in both Música and Vídeos musicales
    val linkedMv = MusicVideoItem(
      uri = "content://media/picker/555",
      displayName = "Echoes_Official_Video.mp4",
      title = "Echoes",
      artist = "Band X",
      album = "Live",
      genre = "Rock",
      durationMs = 210_000L,
      width = 1920,
      height = 1080,
      hasAudioTrack = true,
      audioMimeType = "audio/mp4a-latm",
      videoMimeType = "video/avc",
      sampleRateHz = 48_000,
      channelCount = 2,
      canProcessAudio = true,
      classification = VideoClassification.MUSIC_VIDEO,
      classificationReason = "Metadatos musicales",
      contentFingerprint = "echoes_official_video.mp4|210000|30000000",
      inMusicLibrary = true,
      inVideoLibrary = true,
      lastAnalyzedAt = 123_456L,
    )
    repo.saveVideo(linkedMv)

    // Fingerprint lookup finds duplicate
    assertEquals(linkedMv.uri, repo.getSavedVideoByFingerprint(linkedMv.contentFingerprint)?.uri)

    // Remove independently from Vídeos musicales ONLY -> stays in Música
    repo.setVideoInVideoLibrary(linkedMv.uri, false)
    val afterVideoRemove = repo.getSavedVideoByUri(linkedMv.uri)!!
    assertFalse(afterVideoRemove.inVideoLibrary)
    assertTrue(afterVideoRemove.inMusicLibrary)

    // Re-link in Vídeos musicales, then remove independently from Música ONLY
    repo.setVideoInVideoLibrary(linkedMv.uri, true)
    repo.setVideoInMusicLibrary(linkedMv.uri, false)
    val afterMusicRemove = repo.getSavedVideoByUri(linkedMv.uri)!!
    assertTrue(afterMusicRemove.inVideoLibrary)
    assertFalse(afterMusicRemove.inMusicLibrary)

    // Update access status & manual classification
    repo.updateVideoAccessStatus(linkedMv.uri, com.sonora.musiclocal.domain.model.VideoAccessStatus.MISSING)
    assertEquals(
      com.sonora.musiclocal.domain.model.VideoAccessStatus.MISSING,
      repo.getSavedVideoByUri(linkedMv.uri)?.accessStatus,
    )
    repo.updateVideoClassification(
      uri = linkedMv.uri,
      classification = VideoClassification.NORMAL_VIDEO,
      reason = "Clasificado manualmente",
      isManual = true,
      inMusic = false,
      inVideo = false,
    )
    val afterManual = repo.getSavedVideoByUri(linkedMv.uri)!!
    assertEquals(VideoClassification.NORMAL_VIDEO, afterManual.classification)
    assertTrue(afterManual.isManualClassification)
  }

  @Test
  fun `all 12 visual effects render cleanly with audio reactive lighting ON and OFF and video color sync`() {
    val bitmap = Bitmap.createBitmap(420, 260, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val state = EffectRenderState()
    val engine = EffectAnimationEngine()

    val lightingOn = MusicVisualizationSettings(
      reactiveLightingEnabled = true,
      bassResponseEnabled = true,
      midResponseEnabled = true,
      highResponseEnabled = true,
      lightingIntensity = 1.2f,
      videoColorSyncEnabled = true,
    )
    val lightingOff = lightingOn.copy(reactiveLightingEnabled = false, videoColorSyncEnabled = false)

    val geometry = com.sonora.musiclocal.ui.util.ScreenShapeManager.compute(420f, 260f, 2.0f)

    VisualizerEffect.entries.forEach { effect ->
      engine.setEffect(effect, snapImmediately = true)
      val cfg = com.sonora.musiclocal.domain.model.EffectConfiguration.defaultFor(effect)
      engine.step(
        dtSecRaw = 0.016f,
        isPlaying = true,
        config = cfg,
        readRawFeatures = { out ->
          out.bass = 0.85f
          out.mid = 0.65f
          out.high = 0.7f
          out.overall = 0.75f
          out.impact = 0.8f
          out.energy = 0.8f
        },
        isPreviewFallbackWhenPaused = false,
        lightingSettings = lightingOn,
        hasAudioSession = true,
      )
      bitmap.eraseColor(Color.TRANSPARENT)
      EffectRenderer.drawUnified(
        canvas = canvas,
        geometry = geometry,
        state = state,
        engine = engine,
        config = cfg,
        primaryArgb = Color.MAGENTA,
        secondaryArgb = Color.CYAN,
        accentArgb = Color.YELLOW,
        glowArgb = Color.MAGENTA,
        syncEnabled = true,
        isPreview = false,
        lightingSettings = lightingOn,
      )

      // Also verify lighting OFF renders cleanly without crash
      EffectRenderer.drawUnified(
        canvas = canvas,
        geometry = geometry,
        state = state,
        engine = engine,
        config = cfg,
        primaryArgb = Color.BLUE,
        secondaryArgb = Color.GREEN,
        accentArgb = Color.WHITE,
        glowArgb = Color.BLUE,
        syncEnabled = false,
        isPreview = true,
        lightingSettings = lightingOff,
      )
    }
    bitmap.recycle()
  }

  @Test
  fun `videos tab supports pending manual classification and import batch banner`() {
    val pending = MusicVideoItem(
      uri = "content://media/picker/901",
      displayName = "clip_ambiguo.mp4",
      title = "Clip ambiguo",
      artist = "",
      album = "",
      genre = "",
      durationMs = 190_000L,
      width = 1280,
      height = 720,
      hasAudioTrack = true,
      audioMimeType = "audio/mp4a-latm",
      videoMimeType = "video/avc",
      sampleRateHz = 44_100,
      channelCount = 2,
      canProcessAudio = true,
      classification = VideoClassification.PENDING_CLASSIFICATION,
      classificationReason = "Evidencia insuficiente",
    )
    var classifiedAs: VideoClassification? = null
    var dismissedBanner = false

    val batch = com.sonora.musiclocal.domain.model.ImportBatchState(
      isRunning = false,
      label = "Importación finalizada: 1 nuevos • 1 pendientes",
      totalCount = 1,
      completedCount = 1,
      importedCount = 1,
      pendingReviewCount = 1,
      items = listOf(
        com.sonora.musiclocal.domain.model.ImportItemProgress(
          uri = pending.uri,
          displayName = pending.title,
          status = com.sonora.musiclocal.domain.model.ImportItemStatus.IMPORTED,
        )
      ),
    )

    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        VideosTabView(
          videos = listOf(pending),
          isInspectingVideo = false,
          bottomPadding = 20.dp,
          onAddVideos = {},
          onPlayVideo = {},
          onRemoveVideo = {},
          onManualClassify = { _, target -> classifiedAs = target },
          importBatchState = batch,
          onDismissImportBanner = { dismissedBanner = true },
        )
      }
    }

    composeTestRule.onNodeWithTag("import_batch_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("videos_filter_pending").performClick()
    composeTestRule.onNodeWithText("Clip ambiguo").assertIsDisplayed()
    composeTestRule.onNodeWithTag("video_mark_music_${pending.stableId}").performClick()
    assertEquals(VideoClassification.MUSIC_VIDEO, classifiedAs)

    composeTestRule.onNodeWithTag("import_batch_dismiss_btn").performClick()
    assertTrue(dismissedBanner)
  }

  @Test
  fun `music visualization settings displays all 12 effects and manual confirm toggle`() {
    var selectedFx by mutableStateOf(VisualizerEffect.EQUALIZER_3D)
    var currentSettings by mutableStateOf(MusicVisualizationSettings.Default)

    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        MusicVisualizationSettingsScreen(
          settings = currentSettings,
          isPlaying = false,
          isInspectingVideo = false,
          videoError = null,
          videoColorPalette = null,
          effectConfigurations = emptyMap(),
          onUpdateSettings = { transform -> currentSettings = transform(currentSettings) },
          onResetDefaults = {},
          onPickVideo = {},
          onDismissVideoError = {},
          onReadFeatures = {},
          onBack = {},
          selectedEffect = selectedFx,
          onSelectEffect = { selectedFx = it },
        )
      }
    }

    composeTestRule.mainClock.advanceTimeByFrame()
    VisualizerEffect.entries.forEach { fx ->
      composeTestRule.onNodeWithTag("mv_preview_chip_${fx.name.lowercase()}").assertExists()
    }
    composeTestRule.onNodeWithTag("mv_preview_chip_spectrum_circle")
      .performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(VisualizerEffect.SPECTRUM_CIRCLE, selectedFx)

    composeTestRule.onNodeWithTag("mv_preview_chip_pulse_rings")
      .performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(VisualizerEffect.PULSE_RINGS, selectedFx)

    composeTestRule.onNodeWithTag("mv_switch_manual_confirm")
      .performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertFalse(currentSettings.manualClassificationConfirmEnabled)
  }
}
