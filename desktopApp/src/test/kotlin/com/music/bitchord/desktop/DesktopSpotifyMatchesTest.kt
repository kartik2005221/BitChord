package com.music.bitchord.desktop

import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.spotify.SpotifyTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class DesktopSpotifyMatchesTest {
    private val track = SpotifyTrack("spotify-id", "Şımarık", "Tarkan", "Album", 180100, null)
    private val match = Song(
        "abcdefghijk", "Simarik", "Tarkan", null, durationText = "3:00",
        artists = listOf(ArtistRef("Tarkan", "artist-id")), albumName = "Album",
    )

    @Test
    fun duplicateOccurrencesAndRestartReuseTheSameValidatedRecording() = withCache { cache ->
        val requests = AtomicInteger()
        val resolver = DesktopSpotifyMatches(cache) {
            requests.incrementAndGet()
            delay(25)
            match
        }
        val background = async { resolver.resolve(track) }
        val foreground = async { resolver.resolve(track.copy(durationMs = 180000)) }
        assertEquals(match, background.await())
        assertEquals(match, foreground.await())
        assertEquals(1, requests.get())

        val restarted = DesktopSpotifyMatches(cache) { error("Unexpected network lookup") }
        assertEquals(match, restarted.resolve(track))
        assertEquals(match, restarted.resolve(track.copy(imageUrl = "different-artwork")))
        assertEquals(match, resolver.resolve(track.copy(album = "Different release")))
        assertEquals(2, requests.get())
    }

    @Test
    fun transientFailuresAndCancellationDoNotBecomeCachedMisses() = withCache { cache ->
        val requests = AtomicInteger()
        val resolver = DesktopSpotifyMatches(cache) {
            when (requests.incrementAndGet()) {
                1 -> throw IOException("search unavailable")
                2 -> throw CancellationException("page closed")
                else -> match
            }
        }
        assertFailsWith<IOException> { resolver.resolve(track) }
        assertFailsWith<CancellationException> { resolver.resolve(track) }
        assertEquals(match, resolver.resolve(track))
        assertEquals(3, requests.get())
    }

    @Test
    fun successfulMissExpiresAndOldMatcherVersionsAreIgnored() = withCache { cache ->
        var timestamp = 1_000L
        val requests = AtomicInteger()
        val resolver = DesktopSpotifyMatches(cache, now = { timestamp }) {
            if (requests.incrementAndGet() == 1) null else match
        }
        assertNull(resolver.resolve(track))
        val restarted = DesktopSpotifyMatches(cache, now = { timestamp }) { error("Unexpected lookup") }
        assertNull(restarted.resolve(track))
        timestamp += 60 * 60 * 1000
        assertEquals(match, resolver.resolve(track))

        val currentFile = Files.list(cache).use { it.toList().single() }
        Files.move(currentFile, cache.resolve("old-" + currentFile.fileName))
        assertEquals(match, resolver.resolve(track))
        assertEquals(3, requests.get())
    }

    @Test
    fun rejectsWrongArtistAndVersionAndPrefersTheRequestedAlbumOnATie() {
        val cover = match.copy(artist = "Someone else")
        val live = match.copy(title = "Simarik (Live)")
        val otherAlbum = match.copy(albumName = "Compilation")
        assertNull(spotifyRecordingMatch(track, listOf(cover, live)))
        assertEquals(match, spotifyRecordingMatch(track, listOf(otherAlbum, cover, match, live)))
    }

    private fun withCache(test: suspend kotlinx.coroutines.CoroutineScope.(Path) -> Unit) = runBlocking {
        val directory = Files.createTempDirectory("spotify-matches")
        try {
            test(directory)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
