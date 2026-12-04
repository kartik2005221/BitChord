package com.music.bitchord.desktop

import kotlinx.coroutines.runBlocking
import kotlin.io.path.createTempDirectory
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopScrobbleOutboxTest {

    @Test
    fun offlineFailurePersistsAcrossRestartAndEachServiceDrainsIndependently() = runBlocking {
        val path = createTempDirectory("scrobble-outbox").resolve("outbox.json")
        val lastFm = listen(DesktopScrobbleService.LAST_FM)
        val brainz = listen(DesktopScrobbleService.LISTENBRAINZ)
        val initial = DesktopScrobbleOutbox(path)
        initial.enqueue(listOf(lastFm, brainz, lastFm.copy(durationMs = 10_000)))
        val firstAccepted = mutableListOf<DesktopQueuedListen>()
        initial.drain({ true }) {
            if (it == lastFm) throw IOException("Offline for Last.fm")
            firstAccepted += it
            true
        }
        assertEquals(listOf(brainz), firstAccepted)

        val reopened = DesktopScrobbleOutbox(path)
        reopened.enqueue(listOf(brainz))
        val accepted = mutableListOf<DesktopQueuedListen>()
        reopened.drain({ it.account == "other account" }) { error("wrong account") }
        reopened.drain({ true }) { accepted += it; true }
        DesktopScrobbleOutbox(path).drain({ true }) { error("sent twice") }
        assertEquals(listOf(lastFm), accepted)
        path.parent.toFile().deleteRecursively()
        Unit
    }

    private fun listen(service: DesktopScrobbleService) =
        DesktopQueuedListen(service, "account", 1_700_000_000, "Artist", "Track", null, 2_000)
}
