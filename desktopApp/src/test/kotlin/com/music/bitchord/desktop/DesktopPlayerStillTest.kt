package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopPlayerStillTest {
    private val video = Song("dQw4w9WgXcQ", "Title", "Artist", null, isVideo = true)

    @Test
    fun videoOffersUnsignedRenditionsOnTheSameThumbnailHostWithProviderFallback() {
        val original = "https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg?sqp=old"
        val sources = desktopPlayerStillSources(video, original, 1200)
        assertEquals(
            listOf(
                "https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg",
                "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
                original,
            ),
            sources.map { it.url },
        )
        assertEquals(listOf(640, 320, 1), sources.map { it.minimumWidth })
    }

    @Test
    fun preservesLocalAndProviderArtworkRatherThanSynthesizingYouTubeUrls() {
        val cases = listOf(
            "file:///test/w120-h120.png",
            "https://cover.example/video/w120-h120.png",
            "https://i.ytimg.com.evil.example/vi/dQw4w9WgXcQ/default.jpg",
            "https://i.ytimg.com/vi/jNQXAC9IVRw/default.jpg",
        )
        cases.forEach { url ->
            assertEquals(url, desktopPlayerStillSources(video, url, 1200).single().url)
        }
        val catalogue = "https://lh3.googleusercontent.com/thumb=w120-h120"
        assertEquals(
            listOf("https://lh3.googleusercontent.com/thumb=w1200-h1200", catalogue),
            desktopPlayerStillSources(video.copy(isVideo = false), catalogue, 1200).map { it.url },
        )
        assertEquals(emptyList(), desktopPlayerStillSources(video, null, 1200))
    }
}
