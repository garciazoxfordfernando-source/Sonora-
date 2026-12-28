package com.sonora.musiclocal.player

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@Singleton
class SleepTimerManager @Inject constructor() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val _remainingMs = MutableStateFlow<Long?>(null)
  val remainingMs: StateFlow<Long?> = _remainingMs.asStateFlow()

  private var timerJob: Job? = null

  fun start(minutes: Int, onExpire: () -> Unit) {
    if (minutes <= 0) {
      cancel()
      return
    }
    timerJob?.cancel()
    val totalMs = minutes * 60_000L
    _remainingMs.value = totalMs

    timerJob =
      scope.launch {
        var left = totalMs
        while (left > 0L) {
          delay(1_000L)
          left = (left - 1_000L).coerceAtLeast(0L)
          _remainingMs.value = left
        }
        _remainingMs.value = null
        onExpire()
      }
  }

  fun cancel() {
    timerJob?.cancel()
    timerJob = null
    _remainingMs.value = null
  }
}
