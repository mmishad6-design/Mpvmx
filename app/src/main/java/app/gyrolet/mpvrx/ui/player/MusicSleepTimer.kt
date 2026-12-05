/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import android.content.Context
import android.os.SystemClock
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.ui.components.AppToast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.koin.core.context.GlobalContext

/** A session-scoped sleep timer for music playback (never video or audiobooks). */
internal object MusicSleepTimer {
  data class Timer(val deadlineElapsedRealtime: Long, val remainingSeconds: Int)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val _timer = MutableStateFlow<Timer?>(null)
  val timer = _timer.asStateFlow()
  private val _sleepAtSongEnd = MutableStateFlow(false)
  val sleepAtSongEnd = _sleepAtSongEnd.asStateFlow()
  // Generation of the EOF already consumed by the end-of-song timer, so the
  // activity and the service (the two EOF owners) never both act on one EOF.
  @Volatile private var sleepTimerEofGeneration: Long? = null
  @Volatile private var started = false

  private fun ensureStarted() {
    if (started) return
    synchronized(this) {
      if (started) return
      started = true
      scope.launch {
        while (isActive) {
          val activeTimer = _timer.value
          val item = PlaybackSession.state.value.currentItem
          val state = PlaybackSession.state.value
          if (item == null || item.audiobook != null || !item.isDefinitelyAudioOnly() ||
            state.phase in setOf(PlaybackPhase.IDLE, PlaybackPhase.STOPPING, PlaybackPhase.ERROR)
          ) {
            // The timer (timed and end-of-song alike) only applies to music. Switching
            // to a video/audiobook, or playback ending, clears both.
            _timer.value = null
            _sleepAtSongEnd.value = false
          } else if (activeTimer != null) {
            val remaining = ((activeTimer.deadlineElapsedRealtime - SystemClock.elapsedRealtime() + 999) / 1000)
              .coerceAtLeast(0).toInt()
            if (remaining == 0) {
              _timer.value = null
              PlaybackSession.setPropertyBoolean("pause", true)
            } else if (remaining != activeTimer.remainingSeconds) {
              _timer.value = activeTimer.copy(remainingSeconds = remaining)
            }
          }
          delay(250)
        }
      }
    }
  }

  private fun finishSleepTimer() {
    PlaybackSession.setPropertyBoolean("pause", true)
    runCatching { GlobalContext.get().get<Context>() }.getOrNull()?.let { context ->
      AppToast.makeText(context, R.string.toast_sleep_timer_ended, AppToast.LENGTH_SHORT).show()
    }
  }

  fun setTimer(minutes: Int) {
    val item = PlaybackSession.state.value.currentItem ?: return
    if (item.audiobook != null || !item.isDefinitelyAudioOnly() || minutes !in 1..240) return
    ensureStarted()
    // Timed and end-of-song are mutually exclusive (upstream clears both in
    // clearSleepTimerLocked); arming one disarms the other.
    _sleepAtSongEnd.value = false
    val seconds = minutes * 60
    _timer.value = Timer(SystemClock.elapsedRealtime() + seconds * 1000L, seconds)
  }

  fun startSleepTimerAtSongEnd() {
    val item = PlaybackSession.state.value.currentItem ?: return
    if (item.audiobook != null || !item.isDefinitelyAudioOnly()) return
    ensureStarted()
    _timer.value = null
    // A fresh end-of-song intent must not be deduped away by a previous song's EOF.
    sleepTimerEofGeneration = null
    val state = PlaybackSession.state.value
    val alreadyAtEof =
      state.phase != PlaybackPhase.LOADING &&
        PlaybackSession.getPropertyBoolean("eof-reached") == true &&
        PlaybackSession.getPropertyDouble("duration")?.let { duration ->
          duration > 0 && (PlaybackSession.getPropertyDouble("time-pos") ?: 0.0) >= duration - 2.0
        } == true
    if (alreadyAtEof) {
      sleepTimerEofGeneration = state.generation
      finishSleepTimer()
    } else {
      _sleepAtSongEnd.value = true
    }
  }

  /**
   * Runs before repeat or queue advance in both EOF owners. Returns true when this
   * EOF is consumed by the end-of-song timer (the caller must stop EOF processing).
   */
  fun handleEndOfSong(generation: Long): Boolean {
    if (!PlaybackSession.isCurrentGeneration(generation)) return false
    // The other EOF owner already consumed this EOF (including across an owner handoff).
    if (sleepTimerEofGeneration == generation) return true
    if (!_sleepAtSongEnd.value) return false
    _sleepAtSongEnd.value = false
    sleepTimerEofGeneration = generation
    finishSleepTimer()
    return true
  }

  fun clearTimer() {
    _timer.value = null
    _sleepAtSongEnd.value = false
  }
}
