package com.sonora.musiclocal.ui.util

import android.content.Context
import com.sonora.musiclocal.ui.theme.DynamicCoverColor
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates cover-art dominant palette extraction for both:
 * 1. Continuous edge effects (`EdgeVisualPalette`)
 * 2. Material 3 You dynamic UI theme (`DynamicCoverColor`)
 *
 * Keeps palette state strictly decoupled from overlay window lifecycle so toggling Dynamic UI
 * NEVER destroys, resets, or hides active visual effects or overlays.
 */
@Singleton
class DynamicColorManager @Inject constructor(
  @ApplicationContext private val context: Context,
) {
  private val _coverPalette = MutableStateFlow(EdgeVisualPalette.DefaultSonoraSync)
  val coverPalette: StateFlow<EdgeVisualPalette> = _coverPalette.asStateFlow()

  private val _dynamicThemeColor = MutableStateFlow<DynamicCoverColor?>(null)
  val dynamicThemeColor: StateFlow<DynamicCoverColor?> = _dynamicThemeColor.asStateFlow()

  @Volatile private var lastPaletteUri: String? = "__unset__"
  @Volatile private var lastThemeKey: String? = null

  suspend fun resolveEffectPalette(artworkUri: String?): EdgeVisualPalette {
    if (artworkUri == lastPaletteUri) return _coverPalette.value
    val extracted = CoverPaletteExtractor.extractForUri(context, artworkUri)
    lastPaletteUri = artworkUri
    _coverPalette.value = extracted
    return extracted
  }

  suspend fun resolveThemeColor(songKey: String, artworkUri: String?): DynamicCoverColor {
    val existing = _dynamicThemeColor.value
    if (songKey == lastThemeKey && existing != null) return existing
    val extracted = CoverPaletteExtractor.extractDominantThemeColorForUri(context, artworkUri)
    lastThemeKey = songKey
    _dynamicThemeColor.value = extracted
    return extracted
  }

  fun restoreThemeColor(songKey: String?, seedArgb: Int) {
    if (_dynamicThemeColor.value != null) return
    lastThemeKey = songKey
    _dynamicThemeColor.value = DynamicCoverColor.fromSeedArgb(seedArgb)
  }
}
