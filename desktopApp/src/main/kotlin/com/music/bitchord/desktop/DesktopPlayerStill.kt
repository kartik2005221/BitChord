package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.player.PlayerStillSource
import java.net.URI

private val youtubeRendition = Regex("^/(vi|vi_webp)/([A-Za-z0-9_-]{11})/(default|mqdefault|hqdefault|sddefault|hq720|maxresdefault)\\.(jpg|webp)$")
private val youtubeThumbnailHosts = setOf("i.ytimg.com", "i1.ytimg.com", "i2.ytimg.com", "i3.ytimg.com", "i4.ytimg.com", "img.youtube.com")

internal fun desktopPlayerStillSources(song: Song, artworkUrl: String?, size: Int): List<PlayerStillSource> {
    if (artworkUrl.isNullOrBlank()) return emptyList()
    val original = PlayerStillSource(artworkUrl)
    val uri = runCatching { URI(artworkUrl) }.getOrNull() ?: return listOf(original)
    val host = uri.host?.lowercase() ?: return listOf(original)
    if (uri.scheme != "https" || uri.port !in listOf(-1, 443)) return listOf(original)
    if (host.endsWith(".googleusercontent.com") || host == "yt3.ggpht.com") {
        val expanded = artworkUrl.artworkAt(size)
        return if (expanded != null && expanded != artworkUrl) {
            listOf(PlayerStillSource(expanded), original)
        } else listOf(original)
    }
    if (!song.isVideo || host !in youtubeThumbnailHosts) return listOf(original)

    val match = youtubeRendition.matchEntire(uri.path.orEmpty()) ?: return listOf(original)
    val (directory, id, rendition, extension) = match.destructured
    // Keep the provider's own still when it refers to a different video. It can be a
    // separately supplied cover for a matched recording.
    if (id != song.videoId) return listOf(original)
    val base = "https://${uri.host}/$directory/$id"
    return listOf(
        PlayerStillSource("$base/maxresdefault.$extension", minimumWidth = 640),
        PlayerStillSource("$base/hqdefault.$extension", minimumWidth = 320),
        original.copy(minimumWidth = when (rendition) {
            "maxresdefault", "hq720" -> 640
            "hqdefault", "sddefault" -> 320
            else -> 1
        }),
    ).distinctBy(PlayerStillSource::url)
}
