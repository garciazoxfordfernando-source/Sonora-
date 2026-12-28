package com.sonora.musiclocal.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@OptIn(UnstableApi::class)
@Singleton
class AudioSessionHolder @Inject constructor() {
  private val _audioSessionId = MutableStateFlow(C.AUDIO_SESSION_ID_UNSET)
  val audioSessionId: StateFlow<Int> = _audioSessionId.asStateFlow()

  fun updateSessionId(sessionId: Int) {
    _audioSessionId.value = sessionId
  }
}
