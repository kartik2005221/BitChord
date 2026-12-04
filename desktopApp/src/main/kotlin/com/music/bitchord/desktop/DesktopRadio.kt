package com.music.bitchord.desktop

import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UiState
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class DesktopRadioSection(val key: String, val title: String, val items: List<ShelfItem>)

private val namedMixes = listOf("my supermix", "discover mix", "new release mix", "replay mix", "archive mix", "liked music")
private val moodSupermix = Regex("""^(.+?)\s+supermix$""", RegexOption.IGNORE_CASE)
private val radioPlaylistId = Regex("""(?:VL|PL|RD)[A-Za-z0-9_-]+""")
private val numberedMix = Regex("""^(.+?)\s+mix\s*(\d+)$""", RegexOption.IGNORE_CASE)

internal fun ShelfItem.radioPlaylist(): BrowseItem? {
    val playlistId = browseId?.takeIf(radioPlaylistId::matches) ?: return null
    return BrowseItem(
        browseId = if (playlistId.startsWith("VL")) playlistId else "VL$playlistId",
        title = title,
        subtitle = subtitle,
        thumbnailUrl = thumbnailUrl,
        type = BrowseType.PLAYLIST,
    )
}

internal fun desktopRadioSections(
    shown: List<ShelfItem>,
    english: List<ShelfItem>,
): List<DesktopRadioSection> {
    val englishTitles = english.mapNotNull { item ->
        item.radioPlaylist()?.browseId?.let { it to item.title.trim() }
    }.toMap()
    val playlists = shown.mapNotNull { item ->
        item.radioPlaylist()?.let { item.copy(browseId = it.browseId, videoId = null, isVideo = false) }
    }.distinctBy(ShelfItem::browseId)
    val stations = mutableListOf<Pair<Int, ShelfItem>>()
    val yours = mutableListOf<ShelfItem>()
    val moods = linkedMapOf<String, Pair<String, MutableList<Triple<Int, ShelfItem, String>>>>()
    playlists.forEach { item ->
        val title = englishTitles[item.browseId] ?: item.title.trim()
        val station = namedMixes.indexOf(title.lowercase())
        val supermix = moodSupermix.matchEntire(title)
        val numbered = numberedMix.matchEntire(title)
        val number = numbered?.groupValues?.get(2)?.toIntOrNull()
        val mood = supermix?.groupValues?.get(1)
            ?: numbered?.groupValues?.get(1)?.takeIf { number != null && !it.equals("My", ignoreCase = true) }
        when {
            station >= 0 -> stations += station to item
            mood != null -> {
                moods.getOrPut(mood.lowercase()) { mood to mutableListOf() }.second += Triple(number ?: 0, item, title)
            }
            else -> yours += item
        }
    }
    return buildList {
        if (stations.isNotEmpty()) {
            add(DesktopRadioSection("named", DesktopStrings["d_radio_named_mixes", "Named mixes"], stations.sortedBy { it.first }.map { it.second }))
        }
        if (yours.isNotEmpty()) {
            add(DesktopRadioSection("yours", DesktopStrings["mixes_yours", "Your Mixes"], yours))
        }
        moods.forEach { (key, group) ->
            val (mood, entries) = group
            val sorted = entries.sortedBy { it.first }
            val translated = sorted.any { (_, item, englishTitle) -> item.title.trim() != englishTitle }
            val heading = if (translated) {
                val numberedTitles = sorted.filter { it.first > 0 }.map { it.second.title.trim() }
                val firstTitle = sorted.first().second.title.trim()
                val common = numberedTitles.reduceOrNull { prefix, next -> prefix.commonPrefixWith(next) } ?: firstTitle
                common.trimEnd { !it.isLetter() }.takeIf { it.length >= 2 } ?: firstTitle
            } else mood
            add(DesktopRadioSection("mood:$key", heading, sorted.map { it.second }))
        }
    }
}

/** Only a request still bound to the visible account, tab and refresh may publish a result. */
internal suspend fun loadDesktopRadio(
    language: String,
    isCurrent: () -> Boolean,
    request: suspend (String) -> Result<List<ShelfItem>>,
): UiState<List<DesktopRadioSection>>? = coroutineScope {
    if (!isCurrent()) return@coroutineScope null
    val shown = async { request(language) }
    val english = if (language.startsWith("en", ignoreCase = true)) null else async { request("en") }
    val result = shown.await()
    if (result.isFailure) english?.cancel()
    val sections = result.map { desktopRadioSections(it, english?.await()?.getOrNull().orEmpty()) }
    currentCoroutineContext().ensureActive()
    if (!isCurrent()) return@coroutineScope null
    sections.fold(
        onSuccess = { UiState.Success(it) },
        onFailure = { UiState.Error(DesktopStrings["d_radio_load_failed", "Could not load your mixes."]) },
    )
}
