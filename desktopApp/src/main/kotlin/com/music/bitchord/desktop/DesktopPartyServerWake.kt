package com.music.bitchord.desktop

import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Retry only for the lifetime of the caller and never beyond the wake window. */
internal suspend fun awaitPartyServer(
    probe: suspend () -> Pair<Boolean, Long>,
    progress: (elapsedSeconds: Int) -> Unit,
    timeoutMs: Long = 60_000,
    pauseMs: Long = 2_000,
): DesktopListenTogether.ServerStatus {
    val started = TimeSource.Monotonic.markNow()
    val latency = withTimeoutOrNull(timeoutMs) {
        var reply: Pair<Boolean, Long>
        do {
            progress(started.elapsedNow().inWholeSeconds.toInt())
            reply = probe()
            if (!reply.first) delay(pauseMs)
        } while (!reply.first)
        reply.second
    }
    return if (latency == null) DesktopListenTogether.ServerStatus(DesktopListenTogether.Health.OFFLINE)
    else DesktopListenTogether.ServerStatus(DesktopListenTogether.Health.ONLINE, latency)
}
