package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DesktopLikedDownloadBudgetTest {
    private fun song(id: String, duration: String?) =
        Song(videoId = id, title = id, artist = "Artist", thumbnailUrl = null, durationText = duration)

    @Test fun estimateCountsOnlyMissingDistinctTracks() {
        val tracks = listOf(song("a", "3:30"), song("a", "3:30"), song("b", "bad:05"), song("c", "4:00"))
        val estimate = estimateLikedDownloadFill(tracks, setOf("c"), "HIGH")
        assertEquals(DesktopLikedDownloadEstimate(2, (210L + 240L) * 40_000), estimate)
    }

    @Test fun theSmallerOfTheCapAndDiskReserveLimitsTheTransfer() {
        val reserve = LIKED_DOWNLOAD_FREE_RESERVE
        assertEquals(10L, DesktopLikedDownloadBudget(52, 42, reserve + 100).remaining())
        assertEquals(4L, DesktopLikedDownloadBudget(52, 42, reserve + 4).remaining())
        assertEquals(0L, DesktopLikedDownloadBudget(52, 42, reserve - 1).remaining())
    }

    @Test fun unknownLengthCannotWritePastTheBudget() {
        val sink = ByteArrayOutputStream()
        DesktopLikedDownloadOutput(sink, limit = 4L).use { bounded ->
            bounded.write(byteArrayOf(1, 2, 3))
            assertFailsWith<DesktopLikedDownloadLimitReached> { bounded.write(byteArrayOf(4, 5)) }
            assertEquals(3, sink.size())
            bounded.write(4)
            assertFailsWith<DesktopLikedDownloadLimitReached> { bounded.write(5) }
        }
        assertEquals(listOf<Byte>(1, 2, 3, 4), sink.toByteArray().toList())
    }
}
