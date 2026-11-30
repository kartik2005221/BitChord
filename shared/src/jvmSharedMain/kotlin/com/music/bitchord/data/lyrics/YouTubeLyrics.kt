package com.music.bitchord.data.lyrics

import com.music.bitchord.data.innertube.Innertube
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Lyrics exposed by YouTube Music's Lyrics tab for the exact playing video. */
object YouTubeMusicLyrics {
    suspend fun lyrics(videoId: String): List<LyricLine>? = withContext(Dispatchers.IO) {
        if (!YOUTUBE_ID.matches(videoId)) return@withContext null
        val next = youtubeLyricsResponse { Innertube.next(videoId) } ?: return@withContext null
        val endpoint = lyricsBrowseEndpoint(next) ?: return@withContext null
        val browseId = endpoint.string("browseId") ?: return@withContext null
        val params = endpoint.string("params")
        youtubeMusicLyrics(
            mobile = { Innertube.browseTimedLyrics(browseId, params) },
            web = { Innertube.browse(browseId, params) },
        )
    }
}

internal fun lyricsBrowseEndpoint(next: JsonObject): JsonObject? =
    next.objectsNamed("tabRenderer").firstNotNullOfOrNull { tab ->
        val title = tab["title"]?.youtubeStrings().orEmpty().joinToString("")
        tab.objectsNamed("browseEndpoint").firstOrNull {
            it.string("browseId")?.let { id ->
                id.startsWith("MPLY") || title.equals("Lyrics", ignoreCase = true)
            } == true
        }
    }

internal suspend fun youtubeMusicLyrics(
    mobile: suspend () -> JsonObject,
    web: suspend () -> JsonObject,
): List<LyricLine>? {
    val mobilePage = youtubeLyricsResponse(mobile)
    mobilePage?.let(::timedLyrics)?.let { return it }
    mobilePage?.let(::plainLyrics)?.let { return it }
    return youtubeLyricsResponse(web)?.let(::plainLyrics)
        ?: mobilePage?.let(::timedLyricsData)?.mapNotNull { row ->
            (row as? JsonObject)?.string("lyricLine")?.trim()?.takeIf(String::isNotEmpty)?.let { LyricLine(0, it) }
        }?.takeIf(List<LyricLine>::isNotEmpty)
}

internal fun timedLyrics(page: JsonObject): List<LyricLine>? =
    timedLyricsData(page)?.mapNotNull { row ->
        val line = row as? JsonObject ?: return@mapNotNull null
        val text = line.string("lyricLine")?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
        val cue = line["cueRange"] as? JsonObject ?: return@mapNotNull null
        val start = cue.string("startTimeMilliseconds")?.toLongOrNull()?.takeIf { it >= 0 }
            ?: return@mapNotNull null
        val end = cue.string("endTimeMilliseconds")?.toLongOrNull()?.takeIf { it > start }
        LyricLine(start, text, sungUntilMs = end)
    }?.sortedBy(LyricLine::timeMs)?.takeIf(List<LyricLine>::hasTimedLyrics)

internal fun plainLyrics(page: JsonObject): List<LyricLine>? =
    page.objectsNamed("musicDescriptionShelfRenderer").firstNotNullOfOrNull { shelf ->
        shelf["description"]?.youtubeStrings()?.joinToString("").orEmpty()
            .lineSequence().map(String::trim).filter(String::isNotEmpty)
            .map { LyricLine(0L, it) }.toList().takeIf(List<LyricLine>::isNotEmpty)
    }

private fun timedLyricsData(page: JsonElement): JsonArray? = when (page) {
    is JsonObject -> (page["timedLyricsData"] as? JsonArray)
        ?: page.values.firstNotNullOfOrNull(::timedLyricsData)
    is JsonArray -> page.firstNotNullOfOrNull(::timedLyricsData)
    else -> null
}

private fun JsonObject.string(name: String): String? = (get(name) as? JsonPrimitive)?.contentOrNull

private suspend fun youtubeLyricsResponse(fetch: suspend () -> JsonObject): JsonObject? =
    try {
        fetch()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

/** Timed YouTube transcript/captions for the exact playing video. */
object YouTubeTranscriptLyrics {
    suspend fun lyrics(videoId: String): List<LyricLine>? = withContext(Dispatchers.IO) {
        if (!YOUTUBE_ID.matches(videoId)) return@withContext null
        val response = youtubeLyricsResponse { Innertube.transcript(videoId) }
            ?: return@withContext null
        response.objectsNamed("transcriptCueRenderer").mapNotNull { cue ->
            val start = (cue["startOffsetMs"] as? JsonPrimitive)?.longOrNull
                ?: return@mapNotNull null
            val text = cue["cue"]?.youtubeStrings()?.joinToString("").orEmpty()
                .trim(' ', '\n', '♪')
            text.takeIf { it.isNotEmpty() }?.let { LyricLine(start, it) }
        }.sortedBy { it.timeMs }.toList().takeIf { it.isNotEmpty() }
    }
}

private val YOUTUBE_ID = Regex("""[A-Za-z0-9_-]{11}""")

private fun JsonElement.objectsNamed(name: String): Sequence<JsonObject> = sequence {
    when (this@objectsNamed) {
        is JsonObject -> for ((key, value) in this@objectsNamed) {
            if (key == name && value is JsonObject) yield(value)
            yieldAll(value.objectsNamed(name))
        }
        is JsonArray -> for (value in this@objectsNamed) yieldAll(value.objectsNamed(name))
        else -> Unit
    }
}

fun JsonElement.youtubeStrings(): List<String> = when (this) {
    is JsonPrimitive -> contentOrNull?.let(::listOf).orEmpty()
    is JsonArray -> flatMap { it.youtubeStrings() }
    is JsonObject -> {
        val direct = (this["text"] as? JsonPrimitive)?.contentOrNull
            ?: (this["simpleText"] as? JsonPrimitive)?.contentOrNull
        direct?.let(::listOf) ?: values.flatMap { it.youtubeStrings() }
    }
}
