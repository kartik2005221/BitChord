package com.music.bitchord.desktop

import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsRepository
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.lyrics.withBackgroundVocals
import com.music.bitchord.data.lyrics.hasTimedLyrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import java.util.concurrent.ConcurrentHashMap

/** A track's lyrics and which provider they came from, by its label. */
data class DesktopLyrics(val source: String, val lines: List<LyricLine>) {
    val plainText: String get() = lines.joinToString("\n") { it.text }
    val wordSynced: Boolean get() = lines.any(LyricLine::isWordSynced)
}

/**
 * The desktop's lyrics lookup.
 *
 * The providers, the race between them and the parsing are the phone's own
 * [LyricsRepository], shared from `:shared`. What stays here is the desktop's
 * settings — which providers are ticked, in what order, stored by label — and
 * the one source only a desktop has: the words inside a local file.
 */
object DesktopLyricsClient {
    private const val CACHE_TTL_MS = 12L * 60L * 60L * 1_000L

    /** Keys the settings screen writes and this reads. */
    internal const val KEY_SYNCED_LYRICS = "synced_lyrics"
    internal const val KEY_PRIORITIZE_SYLLABLES = "prioritize_syllable_lyrics"
    internal const val KEY_LYRICS_BLUR = "lyrics_blur"
    internal const val KEY_LYRICS_SOURCES = "lyrics_sources"

    /**
     * Which sources have ever been put in front of the listener; see
     * [DesktopPersistence.lyricsEnabledSources].
     */
    internal const val KEY_LYRICS_SOURCES_SEEN = "lyrics_sources_seen"
    internal const val KEY_LYRICS_ORDER = "lyrics_source_order"

    /** One lyric database, as the settings screen needs to describe it. */
    internal data class Source(val name: String, val detail: String, val wordSynced: Boolean)

    /** Every provider the phone has, in the order it asks them out of the box. */
    internal val sources: List<Source> = LyricsSource.offered.map { Source(it.label, it.detail, it.wordSynced) }

    /** The sources that will actually be asked, in the order they are asked. */
    internal fun enabledSources(order: List<String>, enabled: Set<String>): List<String> =
        order.filter { it in enabled }

    private data class NetworkKey(
        val videoId: String,
        val title: String,
        val artist: String,
        val album: String?,
        val durationMs: Long,
        val sources: List<LyricsSource>,
        val prioritizeWords: Boolean,
    )

    private class Cached(val createdAt: Long, val lyrics: DesktopLyrics)

    private val cache = ConcurrentHashMap<NetworkKey, Cached>()

    /**
     * The track's lyrics from the configured providers — or, with [only], from that one provider,
     * which is how the player's provider picker asks for a specific source's answer.
     */
    suspend fun lookup(
        song: Song,
        durationMs: Long = song.durationMillis(),
        only: String? = null,
        onEmbedded: (DesktopLyrics) -> Unit = {},
    ): Result<DesktopLyrics> {
        val persistence = DesktopPersistence()
        // Off in Settings means no lookup at all rather than a lookup nobody sees.
        if (!persistence.boolean(KEY_SYNCED_LYRICS, true)) {
            return Result.failure(IllegalStateException("Synced lyrics are switched off"))
        }
        val asked = if (only == null) {
            enabledSources(persistence.lyricsSourceOrder(), persistence.lyricsEnabledSources())
                .mapNotNull(::lyricsSourceNamed)
        } else {
            listOfNotNull(lyricsSourceNamed(only))
        }
        val local = if (only == null) withContext(Dispatchers.IO) {
            embedded(song)?.let { DesktopLyrics("Downloaded", it) }
        } else null
        if (local != null) onEmbedded(local)
        if (local != null && local.lines.hasTimedLyrics()) return Result.success(local)
        if (asked.isEmpty() || durationMs <= 0L) {
            return local?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException(if (asked.isEmpty()) "No lyrics sources are enabled" else "Lyrics unavailable"))
        }

        val prioritizeWords = persistence.boolean(KEY_PRIORITIZE_SYLLABLES, false)
        val key = NetworkKey(song.videoId, song.title, song.artist, song.albumName, durationMs, asked, prioritizeWords)
        val cached = cache[key]?.takeIf { System.currentTimeMillis() - it.createdAt < CACHE_TTL_MS }?.lyrics
        val online = cached ?: LyricsRepository.lyrics(
            videoId = song.videoId,
            title = song.title,
            artist = song.artist,
            durationMs = durationMs,
            album = song.albumName,
            sources = asked.toSet(),
            order = asked,
            prioritizeSyllableSync = prioritizeWords,
        )?.let { found ->
            DesktopLyrics(found.source.label, found.lines).also { cache[key] = Cached(System.currentTimeMillis(), it) }
        }
        return preferredEmbeddedLyrics(local, online)?.let { Result.success(it) }
            ?: Result.failure(IllegalStateException("Lyrics unavailable"))
    }

    /** The words inside the file this track plays from, when it plays from one. */
    private fun embedded(song: Song): List<LyricLine>? {
        val path = song.localPath?.let { runCatching { java.nio.file.Paths.get(it) }.getOrNull() }
            ?: song.localUri?.let { runCatching { java.nio.file.Paths.get(java.net.URI(it)) }.getOrNull() }
            ?: return null
        val raw = DesktopEmbeddedLyrics.read(path) ?: return null
        // The same last pass the network sources get, as on the phone.
        return DesktopEmbeddedLyrics.linesOf(raw)?.withBackgroundVocals()
    }
}

internal fun preferredEmbeddedLyrics(local: DesktopLyrics?, online: DesktopLyrics?): DesktopLyrics? = when {
    local == null || online?.lines?.hasTimedLyrics() == true && !local.lines.hasTimedLyrics() -> online
    else -> local
}
