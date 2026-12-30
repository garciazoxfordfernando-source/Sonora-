package com.sonora.musiclocal

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.sonora.contract.SonoraSystemCompatibility
import com.sonora.contract.SonoraSystemContract
import com.sonora.contract.SonoraSystemStatus
import com.sonora.musiclocal.domain.model.EffectConfiguration
import com.sonora.musiclocal.domain.model.LibraryTab
import com.sonora.musiclocal.domain.model.MusicalFeature
import com.sonora.musiclocal.domain.model.MusicVisualizationSettings
import com.sonora.musiclocal.domain.model.ThemeMode
import com.sonora.musiclocal.domain.model.VisualizerEffect
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.system.SonoraSystemManager
import com.sonora.musiclocal.ui.components.EffectAnimationEngine
import com.sonora.musiclocal.ui.components.EffectConfigSheetContent
import com.sonora.musiclocal.ui.components.EffectRenderState
import com.sonora.musiclocal.ui.components.EffectRenderer
import com.sonora.musiclocal.ui.util.ScreenShapeGeometry
import com.sonora.musiclocal.ui.screens.ComponentsSettingsScreen
import com.sonora.musiclocal.ui.screens.LibraryScreen
import com.sonora.musiclocal.ui.theme.SonoraTheme
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SonoraSystemAndEqualizer3DTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `sonora without sonora system hides videos tab and keeps music and effects intact`() {
    var selectedTab by mutableStateOf(LibraryTab.SONGS)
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
          selectedTab = selectedTab,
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
          isSonoraSystemAvailable = false,
          onSelectTab = { selectedTab = it },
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
        )
      }
    }

    composeTestRule.onNodeWithTag("tab_songs").assertExists()
    composeTestRule.onNodeWithTag("tab_effects").assertExists()
    composeTestRule.onNodeWithTag("tab_videos").assertDoesNotExist()
    composeTestRule.onNodeWithTag("topbar_more_btn").performClick()
    composeTestRule.onNodeWithTag("menu_open_components_settings").assertExists()
    composeTestRule.onNodeWithTag("menu_open_music_visualization").assertDoesNotExist()
  }

  @Test
  fun `mid-session uninstall callback fires cleanly when compatible state drops`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    var uninstallTriggered = 0
    val manager = SonoraSystemManager(context) { uninstallTriggered++ }
    val compatible = SonoraSystemCompatibility.evaluate(
      isInstalled = true,
      installedVersionCode = 1L,
      installedVersionName = "1.0.0",
      installedProtocolVersion = SonoraSystemContract.PROTOCOL_VERSION,
      isSignatureValid = true,
    )
    val removed = SonoraSystemCompatibility.evaluate(
      isInstalled = false,
      installedVersionCode = null,
      installedVersionName = null,
      installedProtocolVersion = null,
      isSignatureValid = false,
    )

    manager.applySimulatedReportForTest(compatible)
    assertTrue(manager.compatibilityReport.value.canEnableVideoFeatures)
    assertEquals(0, uninstallTriggered)

    manager.applySimulatedReportForTest(removed)
    assertFalse(manager.compatibilityReport.value.canEnableVideoFeatures)
    assertEquals(1, uninstallTriggered)
    manager.dispose()
  }

  @Test
  fun `official uninstall intent targets sonora system package with ACTION_DELETE and fallback`() {
    val intent = SonoraSystemManager.createUninstallIntent()
    assertEquals(Intent.ACTION_DELETE, intent.action)
    assertEquals("package:${SonoraSystemContract.SYSTEM_PACKAGE_NAME}", intent.dataString)
    assertTrue(intent.getBooleanExtra(Intent.EXTRA_RETURN_RESULT, false))

    val fallback = SonoraSystemManager.createAppDetailsSettingsIntent()
    assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, fallback.action)
    assertEquals("package:${SonoraSystemContract.SYSTEM_PACKAGE_NAME}", fallback.dataString)
  }

  @Test
  fun `manifest declares REQUEST_DELETE_PACKAGES for Android 9 plus uninstall requests`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    @Suppress("DEPRECATION")
    val pkgInfo = context.packageManager.getPackageInfo(
      context.packageName,
      PackageManager.GET_PERMISSIONS,
    )
    val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
    assertTrue(permissions.contains(android.Manifest.permission.REQUEST_DELETE_PACKAGES))
  }

  @Test
  fun `onUninstallFlowResult detects actual removal even when installer returns RESULT_CANCELED`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    var midSessionCallbacks = 0
    val manager = SonoraSystemManager(context) { midSessionCallbacks++ }
    val compatible = SonoraSystemCompatibility.evaluate(
      isInstalled = true,
      installedVersionCode = 1L,
      installedVersionName = "1.0.0",
      installedProtocolVersion = SonoraSystemContract.PROTOCOL_VERSION,
      isSignatureValid = true,
    )
    manager.applySimulatedReportForTest(compatible)
    assertTrue(manager.compatibilityReport.value.canEnableVideoFeatures)

    // In Robolectric com.sonora.system is not installed, so even RESULT_CANCELED confirms removal
    manager.onUninstallFlowResult(Activity.RESULT_CANCELED)
    assertFalse(manager.compatibilityReport.value.isInstalled)
    assertFalse(manager.compatibilityReport.value.canEnableVideoFeatures)
    assertTrue(manager.statusNotice.value.orEmpty().contains("desinstalado", ignoreCase = true))
    assertEquals(1, midSessionCallbacks)
    manager.dispose()
  }

  @Test
  fun `components settings screen renders install, update, open videos, and uninstall states`() {
    val notInstalled = SonoraSystemCompatibility.evaluate(
      isInstalled = false,
      installedVersionCode = null,
      installedVersionName = null,
      installedProtocolVersion = null,
      isSignatureValid = false,
    )
    var installClicks = 0
    var uninstallClicks = 0
    var currentReport by mutableStateOf(notInstalled)
    var currentBundled by mutableStateOf(
      com.sonora.musiclocal.system.AddSystemSonoraReport(
        status = com.sonora.musiclocal.system.AddSystemSonoraStatus.READY_TO_INSTALL,
        assetExists = true,
        extractedApkFile = java.io.File.createTempFile("sonora_sys_test", ".apk").apply { deleteOnExit() },
        packageName = SonoraSystemContract.SYSTEM_PACKAGE_NAME,
        bundledVersionCode = 1L,
        bundledVersionName = "1.0.0",
        isSignatureValid = true,
        isCompatibleWithSonora = true,
        canRequestInstall = true,
        userMessage = "APK verificado y listo para instalar.",
      )
    )

    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        ComponentsSettingsScreen(
          report = currentReport,
          bundledApkReport = currentBundled,
          isChecking = false,
          statusNotice = null,
          isVideoPlaybackActive = false,
          onCheckStatus = {},
          onInstallOrUpdate = { installClicks++ },
          onRequestInstallPermission = {},
          onUninstall = { uninstallClicks++ },
          onOpenSystemVideoLibrary = {},
          onBack = {},
        )
      }
    }

    // Estado 0: APK no encontrado -> botón visible y deshabilitado
    composeTestRule.runOnIdle {
      currentBundled = com.sonora.musiclocal.system.AddSystemSonoraReport(
        status = com.sonora.musiclocal.system.AddSystemSonoraStatus.ASSET_MISSING,
        assetExists = false,
        userMessage = "APK no encontrado en la ubicación interna configurada.",
      )
    }
    composeTestRule.onNodeWithTag("add_system_sonora_card").assertExists()
    composeTestRule.onNodeWithTag("add_system_sonora_apk_status").assertExists()
    assertTrue(
      composeTestRule.onAllNodesWithText("APK no encontrado").fetchSemanticsNodes().isNotEmpty()
    )
    composeTestRule.onNodeWithTag("sonora_system_install_btn").assertExists().assertIsNotEnabled()
    composeTestRule.onNodeWithTag("sonora_system_uninstall_btn").assertDoesNotExist()
    composeTestRule.onNodeWithTag("sonora_system_open_videos_btn").assertDoesNotExist()

    // Estado 1: APK encontrado y listo -> botón habilitado y lanza solicitud
    composeTestRule.runOnIdle {
      currentBundled = com.sonora.musiclocal.system.AddSystemSonoraReport(
        status = com.sonora.musiclocal.system.AddSystemSonoraStatus.READY_TO_INSTALL,
        assetExists = true,
        extractedApkFile = java.io.File.createTempFile("sonora_sys_test", ".apk").apply { deleteOnExit() },
        packageName = SonoraSystemContract.SYSTEM_PACKAGE_NAME,
        bundledVersionCode = 1L,
        bundledVersionName = "1.0.0",
        isSignatureValid = true,
        isCompatibleWithSonora = true,
        canRequestInstall = true,
        userMessage = "APK verificado y listo para instalar.",
      )
    }
    assertTrue(
      composeTestRule.onAllNodesWithText("APK encontrado").fetchSemanticsNodes().isNotEmpty()
    )
    composeTestRule.onNodeWithTag("sonora_system_install_btn").assertExists().assertIsEnabled()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.waitForIdle()
    assertEquals(1, installClicks)

    // Estado 1b: Instalación cancelada -> botón sigue habilitado para reintentar
    composeTestRule.runOnIdle {
      currentBundled = currentBundled.copy(
        status = com.sonora.musiclocal.system.AddSystemSonoraStatus.INSTALL_CANCELLED,
        userMessage = "La instalación se canceló. Puedes reintentarlo cuando quieras.",
      )
    }
    composeTestRule.onNodeWithTag("sonora_system_install_btn").assertExists().assertIsEnabled()

    // Estado 1c: APK corrupto -> muestra APK encontrado pero botón deshabilitado
    composeTestRule.runOnIdle {
      currentBundled = currentBundled.copy(
        status = com.sonora.musiclocal.system.AddSystemSonoraStatus.INVALID_OR_CORRUPT_APK,
        isSignatureValid = false,
        isCompatibleWithSonora = false,
        userMessage = "El archivo SonoraSystem.apk está dañado.",
      )
    }
    assertTrue(
      composeTestRule.onAllNodesWithText("APK encontrado").fetchSemanticsNodes().isNotEmpty()
    )
    composeTestRule.onNodeWithTag("sonora_system_install_btn").assertExists().assertIsNotEnabled()

    // Transición a instalado y compatible
    composeTestRule.runOnIdle {
      currentReport = SonoraSystemCompatibility.evaluate(
        isInstalled = true,
        installedVersionCode = 1L,
        installedVersionName = "1.0.0",
        installedProtocolVersion = 1,
        isSignatureValid = true,
      )
      currentBundled = currentBundled.copy(
        status = com.sonora.musiclocal.system.AddSystemSonoraStatus.UP_TO_DATE,
        installedVersionCode = 1L,
        installedVersionName = "1.0.0",
        isSignatureValid = true,
        isCompatibleWithSonora = true,
      )
    }
    composeTestRule.onNodeWithTag("sonora_system_open_videos_btn").assertExists()
    composeTestRule.onNodeWithTag("sonora_system_uninstall_btn").assertExists()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.waitForIdle()
    assertEquals(1, uninstallClicks)

    // Transición a incompatible con actualización disponible en assets
    composeTestRule.runOnIdle {
      currentReport = SonoraSystemCompatibility.evaluate(
        isInstalled = true,
        installedVersionCode = 1L,
        installedVersionName = "0.5.0",
        installedProtocolVersion = 99,
        isSignatureValid = true,
      )
      currentBundled = currentBundled.copy(
        status = com.sonora.musiclocal.system.AddSystemSonoraStatus.UPDATE_AVAILABLE,
        bundledVersionCode = 2L,
        bundledVersionName = "1.0.0",
      )
    }
    composeTestRule.onNodeWithTag("sonora_system_update_btn").assertExists()
    composeTestRule.onNodeWithTag("sonora_system_open_videos_btn").assertDoesNotExist()
  }

  @Test
  fun `effect configuration v2 serializes verticalAnimationIntensity and parses legacy v1`() {
    val cfg = EffectConfiguration(
      effect = VisualizerEffect.EQUALIZER_3D,
      enabledFeatures = setOf(MusicalFeature.BASS, MusicalFeature.MID, MusicalFeature.HIGH),
      intensity = 1.2f,
      glowLevel = 0.8f,
      speedMultiplier = 1.1f,
      verticalAnimationIntensity = 0.25f,
    )
    val serialized = cfg.serialize()
    assertTrue(serialized.startsWith("v3|"))
    val restored = EffectConfiguration.deserialize(VisualizerEffect.EQUALIZER_3D, serialized)
    assertEquals(0.25f, restored.verticalAnimationIntensity, 0.01f)
    assertEquals(cfg.enabledFeatures, restored.enabledFeatures)
    assertEquals(com.sonora.musiclocal.domain.model.VisualizerColorMode.ORIGINAL, restored.colorMode)
    assertEquals(com.sonora.musiclocal.domain.model.Equalizer3DAnimationMode.NORMAL, restored.equalizer3DAnimationMode)

    val legacyV1 = EffectConfiguration.deserialize(
      VisualizerEffect.EQUALIZER_3D,
      "v1|BASS,MID|1.00|0.72|1.00",
    )
    assertEquals(1.0f, legacyV1.verticalAnimationIntensity, 0.01f)
    assertEquals(setOf(MusicalFeature.BASS, MusicalFeature.MID), legacyV1.enabledFeatures)
    assertEquals(com.sonora.musiclocal.domain.model.VisualizerColorMode.ORIGINAL, legacyV1.colorMode)
    assertEquals(com.sonora.musiclocal.domain.model.Equalizer3DAnimationMode.NORMAL, legacyV1.equalizer3DAnimationMode)

    val legacyV2 = EffectConfiguration.deserialize(
      VisualizerEffect.EQUALIZER_3D,
      "v2|BASS,HIGH|1.10|0.65|1.20|0.40",
    )
    assertEquals(0.40f, legacyV2.verticalAnimationIntensity, 0.01f)
    assertEquals(com.sonora.musiclocal.domain.model.VisualizerColorMode.ORIGINAL, legacyV2.colorMode)
    assertEquals(com.sonora.musiclocal.domain.model.Equalizer3DAnimationMode.NORMAL, legacyV2.equalizer3DAnimationMode)

    val nanSafe = EffectConfiguration.deserialize(
      VisualizerEffect.EQUALIZER_3D,
      "v2|BASS|1.00|0.72|1.00|NaN",
    )
    assertTrue(nanSafe.verticalAnimationIntensity.isFinite())
    assertEquals(1.0f, nanSafe.verticalAnimationIntensity, 0.01f)
  }

  @Test
  fun `3d equalizer pillars shift dynamically with audio and participate across intermediate slots`() {
    val engine = EffectAnimationEngine().apply {
      setEffect(VisualizerEffect.EQUALIZER_3D, snapImmediately = true)
    }
    val cfg = EffectConfiguration.defaultFor(VisualizerEffect.EQUALIZER_3D)
    val initialBand = engine.dynamicPillarBandIndex(0, 16, edgeSeed = 0)
    val initialFocus = engine.pillarImpactFocus

    // Step with strong bass/mid/high impacts and transitions
    repeat(40) { frame ->
      engine.step(
        dtSecRaw = 0.016f,
        isPlaying = true,
        config = cfg,
        readRawFeatures = { out ->
          out.bass = if (frame % 10 < 3) 0.95f else 0.25f
          out.mid = 0.65f
          out.high = 0.72f
          out.impact = if (frame % 10 == 0) 0.92f else 0.12f
          out.rhythm = 0.80f
          out.energy = 0.78f
          out.transition = if (frame == 20) 0.85f else 0.15f
          out.melody = 0.6f
          out.melodyPitchNorm = (frame * 0.07f) % 1f
          out.overall = 0.76f
          for (i in out.bands.indices) out.bands[i] = 0.35f + (i % 4) * 0.15f
          for (i in out.segments.indices) out.segments[i] = 0.5f
        },
        hasAudioSession = true,
      )
    }

    assertTrue(engine.pillarBandPhase > 0f)
    assertNotEquals(initialFocus, engine.pillarImpactFocus, 0.001f)
    assertNotEquals(initialBand, engine.dynamicPillarBandIndex(0, 16, edgeSeed = 0))
    // Intermediate / extra pillar (odd index) must have positive audio-correlated energy
    val oddEnergy = engine.dynamicPillarEnergy(3, 16, edgeSeed = 0)
    assertTrue(oddEnergy.isFinite() && oddEnergy > 0.2f)
  }

  @Test
  fun `3d equalizer renders cleanly across 0 25 50 75 100 vertical intensities and all 12 effects`() {
    val bmp = Bitmap.createBitmap(240, 480, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val state = EffectRenderState()
    val geometry = ScreenShapeGeometry(
      widthPx = 240f,
      heightPx = 480f,
      insetLeftPx = 0f,
      insetTopPx = 0f,
      insetRightPx = 0f,
      insetBottomPx = 0f,
      topLeftRadiusPx = 16f,
      topRightRadiusPx = 16f,
      bottomRightRadiusPx = 16f,
      bottomLeftRadiusPx = 16f,
      statusBarHeightPx = 24f,
      navBarHeightPx = 24f,
      bandThicknessPx = 16f,
      glowThicknessPx = 28f,
      lineStrokePx = 3f,
      perimeterLengthPx = 1440f,
      density = 2f,
    )
    val engine = EffectAnimationEngine()

    val frameFeed: (MusicalFeatureState) -> Unit = { out ->
      out.bass = 0.8f
      out.mid = 0.55f
      out.high = 0.65f
      out.impact = 0.75f
      out.vocalActivity = 0.5f
      out.rhythm = 0.7f
      out.melody = 0.6f
      out.energy = 0.72f
      out.overall = 0.68f
      out.endingFadeFactor = 1f
      for (i in out.bands.indices) out.bands[i] = 0.4f + (i % 3) * 0.18f
      for (i in out.segments.indices) out.segments[i] = 0.55f
    }

    // All 12 effects must render cleanly without exceptions
    assertEquals(12, VisualizerEffect.entries.size)
    for (fx in VisualizerEffect.entries) {
      engine.setEffect(fx, snapImmediately = true)
      val cfg = EffectConfiguration.defaultFor(fx)
      engine.step(0.016f, isPlaying = true, config = cfg, readRawFeatures = frameFeed, hasAudioSession = true)
      EffectRenderer.drawUnified(
        canvas = canvas,
        state = state,
        engine = engine,
        geometry = geometry,
        config = cfg,
        primaryArgb = Color.MAGENTA,
        secondaryArgb = Color.CYAN,
        accentArgb = Color.BLUE,
        glowArgb = Color.WHITE,
        syncEnabled = true,
        isPreview = false,
        lightingSettings = MusicVisualizationSettings.Default,
      )
    }

    // 3D Equalizer at 0%, 25%, 50%, 75%, 100% including NaN edge guard
    engine.setEffect(VisualizerEffect.EQUALIZER_3D, snapImmediately = true)
    val levels = listOf(0.0f, 0.25f, 0.50f, 0.75f, 1.0f, Float.NaN)
    for (lvl in levels) {
      val cfg = EffectConfiguration.defaultFor(VisualizerEffect.EQUALIZER_3D).copy(verticalAnimationIntensity = lvl)
      engine.step(0.016f, isPlaying = true, config = cfg, readRawFeatures = frameFeed, hasAudioSession = true)
      // At 0%, analysis & reactive lighting remain active
      assertTrue(engine.smBass > 0f)
      assertTrue(engine.lighting.bassGlow.isFinite())
      EffectRenderer.drawUnified(
        canvas = canvas,
        state = state,
        engine = engine,
        geometry = geometry,
        config = cfg,
        primaryArgb = Color.MAGENTA,
        secondaryArgb = Color.CYAN,
        accentArgb = Color.BLUE,
        glowArgb = Color.WHITE,
        syncEnabled = true,
        isPreview = false,
        lightingSettings = MusicVisualizationSettings.Default,
      )
    }
    bmp.recycle()
  }

  @Test
  fun `effect config sheet shows vertical intensity slider and 0-100 presets only for 3D Equalizer`() {
    var cfg by mutableStateOf(EffectConfiguration.defaultFor(VisualizerEffect.EQUALIZER_3D))
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      SonoraTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        EffectConfigSheetContent(
          effect = VisualizerEffect.EQUALIZER_3D,
          config = cfg,
          isPlaying = false,
          syncEnabled = false,
          activePalette = EdgeVisualPalette.NormalEffect,
          onToggleFeature = {},
          onApplyPreset = {},
          onUpdateTuning = { i, g, s, v ->
            cfg = cfg.copy(
              intensity = i ?: cfg.intensity,
              glowLevel = g ?: cfg.glowLevel,
              speedMultiplier = s ?: cfg.speedMultiplier,
              verticalAnimationIntensity = v ?: cfg.verticalAnimationIntensity,
            )
          },
          onResetDefaults = {},
          onReadFeatures = {},
          onDismiss = {},
        )
      }
    }

    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.onNodeWithTag("effect_vertical_intensity_slider").assertExists()
    composeTestRule.onNodeWithTag("vertical_preset_chip_0").assertExists()
      .performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(0.0f, cfg.verticalAnimationIntensity, 0.001f)
    composeTestRule.onNodeWithTag("vertical_preset_chip_50")
      .performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(0.50f, cfg.verticalAnimationIntensity, 0.001f)
    composeTestRule.onNodeWithTag("vertical_preset_chip_100")
      .performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(1.0f, cfg.verticalAnimationIntensity, 0.001f)
  }

  @Test
  fun `sonora system status labels are localized in Spanish`() {
    assertEquals("Instalado y compatible", SonoraSystemManager.statusBadgeLabel(SonoraSystemStatus.INSTALLED_COMPATIBLE))
    assertEquals("No instalado", SonoraSystemManager.statusBadgeLabel(SonoraSystemStatus.NOT_INSTALLED))
    assertEquals("Protocolo IPC incompatible", SonoraSystemManager.statusBadgeLabel(SonoraSystemStatus.INCOMPATIBLE_PROTOCOL))
  }
}
