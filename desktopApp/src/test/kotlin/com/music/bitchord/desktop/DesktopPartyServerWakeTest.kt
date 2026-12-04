package com.music.bitchord.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class DesktopPartyServerWakeTest {
    @Test
    fun retriesUntilTheServerAnswers() = runBlocking {
        var attempts = 0
        val progress = mutableListOf<Int>()
        val result = awaitPartyServer(
            probe = { (++attempts == 3) to 42L },
            progress = progress::add,
            timeoutMs = 1000,
            pauseMs = 1,
        )
        assertEquals(3, attempts)
        assertEquals(3, progress.size)
        assertEquals(DesktopListenTogether.Health.ONLINE, result.health)
        assertEquals(42L, result.latencyMs)
    }

    @Test
    fun aHungProbeEndsWithOfflineAtTheDeadline() = runBlocking {
        val result = awaitPartyServer(
            probe = { awaitCancellation() },
            progress = {},
            timeoutMs = 50,
        )
        assertEquals(DesktopListenTogether.Health.OFFLINE, result.health)
    }

    @Test
    fun closingTheCallerCancelsAnActiveProbe() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val job = launch {
            awaitPartyServer(
                probe = {
                    entered.complete(Unit)
                    try {
                        awaitCancellation()
                    } finally {
                        cancelled.complete(Unit)
                    }
                },
                progress = {},
            )
        }
        entered.await()
        job.cancelAndJoin()
        cancelled.await()
    }
}
