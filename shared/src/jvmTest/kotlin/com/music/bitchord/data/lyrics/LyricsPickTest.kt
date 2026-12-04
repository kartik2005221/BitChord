package com.music.bitchord.data.lyrics

import kotlinx.coroutines.runBlocking
import kotlin.test.assertEquals
import kotlin.test.Test

class LyricsPickTest {

    private fun result(source: LyricsSource, timeMs: Long) =
        LyricsRepository.Result(source, listOf(LyricLine(timeMs = timeMs, text = "line")))

    @Test
    fun `plain lyrics found first do not shadow line-synced ones when syllable sync is preferred`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.YOUTUBE_MUSIC to suspend { result(LyricsSource.YOUTUBE_MUSIC, 0L) },
                LyricsSource.LRCLIB to suspend { result(LyricsSource.LRCLIB, 1_000L) },
            ),
            prioritizeSyllableSync = true,
        )

        assertEquals(LyricsSource.LRCLIB, picked?.source)
    }

    @Test
    fun `plain lyrics are still the answer when nothing is timed`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(LyricsSource.YOUTUBE_MUSIC to suspend { result(LyricsSource.YOUTUBE_MUSIC, 0L) }),
            prioritizeSyllableSync = true,
        )

        assertEquals(LyricsSource.YOUTUBE_MUSIC, picked?.source)
    }
    @Test
    fun firstTimedResultStaysFirstUnlessWordSyncIsPreferred() = runBlocking {
        val line = LyricsRepository.Result(
            LyricsSource.YOUTUBE_MUSIC,
            listOf(LyricLine(timeMs = 0, text = "line", sungUntilMs = 500L)),
        )
        val word = LyricsRepository.Result(
            LyricsSource.BETTER_LYRICS,
            listOf(LyricLine(0, "word", words = listOf(LyricWord(0, 500, "word")))),
        )
        val candidates = listOf(line.source to suspend { line }, word.source to suspend { word })
        assertEquals(line, LyricsRepository.pick(candidates, prioritizeSyllableSync = false))
        assertEquals(word, LyricsRepository.pick(candidates, prioritizeSyllableSync = true))
    }

}
