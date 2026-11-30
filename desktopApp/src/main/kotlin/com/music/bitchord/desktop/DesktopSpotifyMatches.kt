package com.music.bitchord.desktop

import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.spotify.SpotifyTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import java.text.Normalizer
import java.util.HexFormat
import java.util.concurrent.atomic.AtomicInteger

/** Reuse validated recording matches across playlist loads and app restarts. */
internal class DesktopSpotifyMatches(
    private val directory: Path,
    private val now: () -> Long = System::currentTimeMillis,
    private val search: suspend (SpotifyTrack) -> Song?,
) {
    private val locks = List(64) { Mutex() }
    private val writes = AtomicInteger()

    suspend fun resolve(track: SpotifyTrack): Song? = withContext(Dispatchers.IO) {
        // Episodes and device-local Spotify files have no catalogue recording to match.
        if (track.id.startsWith("spotify:")) return@withContext null
        val key = keyFor(track)
        locks[Math.floorMod(key.hashCode(), locks.size)].withLock {
            val path = directory.resolve(key)
            val cached = read(path)
            if (cached != null) return@withLock cached.song

            val match = search(track)
            write(path, match)
            match
        }
    }

    private data class Cached(val song: Song?)

    private fun read(path: Path): Cached? {
        val line = try {
            Files.readString(path)
        } catch (_: IOException) {
            return null
        }
        val timestamp = line.substringBefore('\n').toLongOrNull() ?: return null
        val songLine = line.substringAfter('\n', missingDelimiterValue = "?")
        if (songLine.isEmpty()) return Cached(null).takeIf { now() - timestamp in 0 until MISS_TTL_MS }
        return decodeSongLine(songLine)?.takeIf { DesktopSearchClient.isVideoId(it.videoId) }?.let(::Cached)
    }

    private fun write(path: Path, song: Song?) {
        if (song != null && !DesktopSearchClient.isVideoId(song.videoId)) return
        try {
            Files.createDirectories(directory)
            val staged = Files.createTempFile(directory, "write-", ".tmp")
            try {
                Files.writeString(staged, "${now()}\n${song?.let(::encodeSongLine).orEmpty()}")
                Files.move(staged, path, ATOMIC_MOVE, REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(staged)
            }
            if (writes.getAndIncrement() % 128 == 0) trim()
        } catch (_: IOException) {
            // Caching is optional. A filesystem failure still leaves the lookup result usable.
        }
    }

    private fun trim() {
        Files.list(directory).use { files ->
            files.filter { it.fileName.toString().startsWith("$MATCH_VERSION-") }
                .map { it to Files.getLastModifiedTime(it) }
                .sorted(compareByDescending<Pair<Path, FileTime>> { it.second })
                .skip(MAX_CACHED_ENTRIES)
                .forEach { Files.deleteIfExists(it.first) }
        }
    }

    private fun keyFor(track: SpotifyTrack): String {
        val fingerprint = listOf(track.id, track.title, track.artist, track.album.orEmpty(), (track.durationMs / 1000).toString())
            .map { Normalizer.normalize(it.trim(), Normalizer.Form.NFC) }
            .joinToString("") { "${it.length}:$it" }
        val digest = MessageDigest.getInstance("SHA-256").digest(fingerprint.toByteArray())
        return "$MATCH_VERSION-${HexFormat.of().formatHex(digest)}"
    }

    companion object {
        // Bump when the identity inputs, comparator or encoded result change.
        private const val MATCH_VERSION = "1"
        private const val MISS_TTL_MS = 30L * 60 * 1000
        private const val MAX_CACHED_ENTRIES = 10_000L

        val instance: DesktopSpotifyMatches by lazy {
            DesktopSpotifyMatches(DesktopMediaCache.directory.resolveSibling("spotify-matches")) { track ->
                val query = "${track.title} ${track.artist}".trim()
                val candidates = DesktopSearchClient.search(query).getOrThrow().mapNotNull { result ->
                    when (result) {
                        is SearchResult.Track -> result.song
                        is SearchResult.TopTrack -> result.song
                        else -> null
                    }
                }
                spotifyRecordingMatch(track, candidates)
            }
        }
    }
}

/** Prefer the specified album when two candidates have equal recording confidence. */
internal fun spotifyRecordingMatch(track: SpotifyTrack, candidates: List<Song>): Song? {
    val album = track.album?.trim()?.takeIf(String::isNotEmpty)
    val ordered = if (album == null) candidates else candidates.sortedByDescending {
        album.equals(it.albumName?.trim(), ignoreCase = true)
    }
    return DesktopTrackMatcher.best(ordered, track.asPendingSong())
}
