package com.music.bitchord.desktop

import com.music.bitchord.data.lyrics.LyricsSource
import java.util.prefs.Preferences
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The source list, as the settings dialog stores it and the lookup reads it back. */
class DesktopLyricsSourceOrderTest {

    @Test
    fun savedProviderChoicesCannotRestoreRetiredSources() {
        val retired = listOf("Musixmatch", "PaxSenix", "PaxSenix: Spotify", "PaxSenix: Musixmatch")
        val prefs = Preferences.userRoot().node("bitchord-test-retired-lyrics-${System.nanoTime()}")
        try {
            val persistence = DesktopPersistence(prefs)
            persistence.saveLyricsSourceOrder(retired + "LRCLIB")
            persistence.saveLyricsEnabledSources((retired + "LRCLIB").toSet())
            assertEquals(setOf("LRCLIB"), persistence.lyricsEnabledSources())
            assertEquals(listOf("LRCLIB"), DesktopLyricsClient.enabledSources(
                persistence.lyricsSourceOrder(), persistence.lyricsEnabledSources(),
            ))
            retired.forEach { assertNull(lyricsSourceNamed(it)) }
        } finally {
            prefs.removeNode()
        }
    }

    @Test
    fun theChainIsTheStoredOrderNarrowedToWhatIsTicked() {
        val order = listOf("BiniLyrics", "LRCLIB", "Genius")
        assertEquals(
            listOf("BiniLyrics", "Genius"),
            DesktopLyricsClient.enabledSources(order, setOf("Genius", "BiniLyrics")),
        )
    }

    @Test
    fun untickingEverythingLeavesNothingToAsk() {
        assertEquals(emptyList(), DesktopLyricsClient.enabledSources(listOf("LRCLIB"), emptySet()))
    }

    @Test
    fun theDesktopOffersThePhonesProvidersInThePhonesOrder() {
        // One provider list for both apps: the lookup is the phone's LyricsRepository.
        val names = DesktopLyricsClient.sources.map { it.name }
        assertEquals(LyricsSource.offered.map { it.label }, names)
        assertTrue(names.all { lyricsSourceNamed(it) != null })
        // The unsynced fallback is last by definition.
        assertEquals("Genius", names.last())
    }

    @Test
    fun everySourceOfferedIsOneTheLookupCanActuallyAsk() {
        // The dialog is built from [sources]; a name in it with no provider behind it is a row that
        // silently does nothing when ticked.
        val order = DesktopLyricsClient.sources.map { it.name }
        assertEquals(order, DesktopLyricsClient.enabledSources(order, order.toSet()))
    }
}
