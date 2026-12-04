package com.music.bitchord.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class DesktopPlayerOptions(private val persistence: DesktopPersistence = DesktopPersistence()) {
    private val totalDuration = MutableStateFlow(persistence.boolean(SHOW_TOTAL_DURATION, false))
    private val hiddenLyricsPreview = MutableStateFlow(persistence.boolean(HIDE_LYRICS_PREVIEW, false))
    private val spotify = MutableStateFlow(persistence.boolean(SPOTIFY_CANVAS, true))

    val showTotalDuration = totalDuration.asStateFlow()
    val hideLyricsPreview = hiddenLyricsPreview.asStateFlow()
    val spotifyCanvasEnabled = spotify.asStateFlow()

    fun setShowTotalDuration(enabled: Boolean) {
        persistence.saveBoolean(SHOW_TOTAL_DURATION, enabled)
        totalDuration.value = enabled
    }

    fun setHideLyricsPreview(hidden: Boolean) {
        persistence.saveBoolean(HIDE_LYRICS_PREVIEW, hidden)
        hiddenLyricsPreview.value = hidden
    }

    fun setSpotifyCanvasEnabled(enabled: Boolean) {
        persistence.saveBoolean(SPOTIFY_CANVAS, enabled)
        spotify.value = enabled
    }

    private companion object {
        const val SHOW_TOTAL_DURATION = "show_total_duration"
        const val HIDE_LYRICS_PREVIEW = "hide_lyrics_preview"
        const val SPOTIFY_CANVAS = "spotify_canvas_enabled"
    }
}
