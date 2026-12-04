package com.music.bitchord.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Desktop equivalent of Android's elapsed-realtime sleep timer. */
object DesktopSleepTimer {
    private val deadlineNs = MutableStateFlow<Long?>(null)
    private const val FADE_DURATION_MS = 30_000L
    private const val FADE_SAMPLE_MS = 100L
    private const val NANOS_PER_MILLISECOND = 1_000_000L

    val minutes = MutableStateFlow<Int?>(null)
    val afterTrack = MutableStateFlow(false)

    fun customMinutes(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 5..720 }

    val presets = listOf(15, 30, 45, 60)

    fun start(minutes: Int) = startAt(minutes, System.nanoTime())

    @Synchronized
    internal fun startAt(minutes: Int, nowNanos: Long) {
        require(minutes > 0) { "Sleep timer duration must be positive" }
        afterTrack.value = false
        this.minutes.value = minutes
        deadlineNs.value = nowNanos + minutes * 60_000L * NANOS_PER_MILLISECOND
    }

    @Synchronized
    fun startAfterTrack() {
        minutes.value = null
        deadlineNs.value = null
        afterTrack.value = true
    }

    @Synchronized
    fun cancel() {
        minutes.value = null
        deadlineNs.value = null
        afterTrack.value = false
    }

    fun remainingMs(): Long? = deadlineNs.value?.let {
        (it - System.nanoTime()).coerceAtLeast(0L) / NANOS_PER_MILLISECOND
    }

    fun isExpired(): Boolean = deadlineNs.value?.let { it - System.nanoTime() <= 0L } ?: false

    /** Replacing or canceling a timer cancels its wait and clears its gain. */
    internal suspend fun watch(
        fadeOut: Boolean,
        setGain: (Float) -> Unit,
        pause: () -> Unit,
        nowNanos: () -> Long = System::nanoTime,
    ) {
        deadlineNs.collectLatest { deadline ->
            if (deadline == null) return@collectLatest
            val fadeMs = if (fadeOut) FADE_DURATION_MS else 0L
            var fading = false
            try {
                while (deadlineNs.value == deadline) {
                    val remainingNanos = deadline - nowNanos()
                    val remainingMs = remainingNanos / NANOS_PER_MILLISECOND
                    if (remainingNanos <= 0L) {
                        if (fadeOut) {
                            fading = true
                            setGain(0f)
                        }
                        expire(deadline, pause)
                        break
                    }
                    if (remainingMs > fadeMs) {
                        delay(remainingMs - fadeMs)
                    } else if (fadeOut) {
                        fading = true
                        setGain((remainingMs.toFloat() / FADE_DURATION_MS).coerceIn(0f, 1f))
                        delay(remainingMs.coerceIn(1L, FADE_SAMPLE_MS))
                    } else {
                        delay(1L)
                    }
                }
            } finally {
                if (fading) setGain(1f)
            }
        }
    }

    @Synchronized
    private fun expire(deadline: Long, pause: () -> Unit) {
        if (deadlineNs.value != deadline) return
        pause()
        cancel()
    }
}
