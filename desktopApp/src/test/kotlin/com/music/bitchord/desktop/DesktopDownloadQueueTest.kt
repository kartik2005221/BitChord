package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The download queue's bookkeeping.
 *
 * The transfer itself is not exercised — that reaches the network and writes to the listener's own
 * Music folder — so these pin the part that decides what is queued, in what order, and what a
 * cancel does to it.
 */
class DesktopDownloadQueueTest {

    private fun song(id: String) = Song(videoId = id, title = "Track $id", artist = "Artist", thumbnailUrl = "")

    @AfterTest
    fun tearDown() {
        DesktopDownloadQueue.cancelAll()
    }

    @Test
    fun `a track is queued once however many times it is asked for`() {
        DesktopDownloadQueue.enqueue(song("a"))
        DesktopDownloadQueue.enqueue(song("a"))
        assertEquals(1, DesktopDownloadQueue.active.value.count { it.key == "a" })
    }

    @Test
    fun `the queue keeps the order it was asked in`() {
        listOf("a", "b", "c").forEach { DesktopDownloadQueue.enqueue(song(it)) }
        val order = DesktopDownloadQueue.active.value.values
            .sortedBy(DesktopDownloadItem::sequence)
            .map { it.song.videoId }
        assertEquals(listOf("a", "b", "c"), order.take(3))
    }

    @Test
    fun `a cancelled track leaves the manager rather than sitting in it`() {
        DesktopDownloadQueue.enqueue(song("gone"))
        assertTrue("gone" in DesktopDownloadQueue.active.value)
        DesktopDownloadQueue.cancel("gone")
        assertFalse("gone" in DesktopDownloadQueue.active.value)
    }

    @Test
    fun `cancel all empties the queue`() {
        listOf("a", "b", "c").forEach { DesktopDownloadQueue.enqueue(song(it)) }
        DesktopDownloadQueue.cancelAll()
        assertTrue(DesktopDownloadQueue.active.value.isEmpty())
    }

    @Test
    fun `workers cannot restore rows from earlier requests after cancel all`() {
        repeat(24) {
            listOf("a", "b", "c", "d").forEach { DesktopDownloadQueue.enqueue(song(it)) }
            DesktopDownloadQueue.cancelAll()
            assertTrue(DesktopDownloadQueue.active.value.isEmpty())
        }
    }

    @Test
    fun `unliking drops only that owner's automatic request even if a worker has claimed it`() = runBlocking {
        val track = song("unliked")
        DesktopDownloadQueue.enqueueLiked(track, "original-owner")
        DesktopDownloadQueue.cancelLiked("different-owner", track.videoId)
        assertEquals("original-owner", DesktopDownloadQueue.active.value[track.videoId]?.likedOwner)

        DesktopDownloadQueue.cancelLiked("original-owner", track.videoId)
        DesktopDownloadQueue.retry(track.videoId)
        assertFalse(track.videoId in DesktopDownloadQueue.active.value)
    }

    @Test
    fun `reconciling removes stale failed automatic requests and keeps valid and manual requests`() = runBlocking {
        val owner = "unavailable-profile"
        val removed = song("removed-like")
        val current = song("current-like")
        val manual = song("downloaded-manually").copy(localPath = "already-local")
        DesktopDownloadQueue.enqueueLiked(removed, owner)
        withTimeout(5_000L) {
            DesktopDownloadQueue.active.first { it[removed.videoId]?.state is DesktopDownloadState.Failed }
        }
        DesktopDownloadQueue.enqueueLiked(current, owner)
        DesktopDownloadQueue.enqueue(manual)

        DesktopDownloadQueue.reconcileLiked(owner, setOf(current.videoId))
        assertFalse(removed.videoId in DesktopDownloadQueue.active.value)
        assertEquals(owner, DesktopDownloadQueue.active.value[current.videoId]?.likedOwner)
        assertTrue(manual.videoId in DesktopDownloadQueue.active.value)
    }

    @Test
    fun `a manual request for the same track survives unliking`() {
        val track = song("both-requests").copy(localPath = "already-local")
        DesktopDownloadQueue.enqueueLiked(track, "owner")
        DesktopDownloadQueue.enqueue(track)
        DesktopDownloadQueue.cancelLiked("owner", track.videoId)

        val item = DesktopDownloadQueue.active.value.getValue(track.videoId)
        assertEquals(null, item.likedOwner)
        assertEquals(track, item.song)
    }

    @Test
    fun `a blank id is not something that can be downloaded`() {
        DesktopDownloadQueue.enqueue(song(""))
        assertFalse("" in DesktopDownloadQueue.active.value)
    }

    @Test
    fun `the summary line says what the queue is doing`() {
        assertEquals("Nothing downloading", summary(total = 0, failed = 0, busy = false))
        assertEquals("1 track", summary(total = 1, failed = 0, busy = true))
        assertEquals("4 tracks", summary(total = 4, failed = 0, busy = true))
        assertEquals("1 download failed", summary(total = 1, failed = 1, busy = false))
        assertEquals("3 downloads failed", summary(total = 3, failed = 3, busy = false))
        // Still going, so the count is what matters rather than the failures behind it.
        assertEquals("5 tracks", summary(total = 5, failed = 1, busy = true))
    }

    @Test
    fun `four transfers run at once, matching Android`() {
        assertEquals(4, DesktopDownloadQueue.WORKERS)
    }
}
