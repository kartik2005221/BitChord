package com.music.bitchord.desktop

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.player.NowPlayingScreen
import com.music.bitchord.ui.player.PlayerHost
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.ui.player.PlayerSettingsSource
import com.music.bitchord.ui.player.transportPressMotion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import java.util.UUID
import java.util.prefs.Preferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DesktopPlayerOptionsTest {
    @Test
    fun optionsPersistIndependentlyAndKeepExistingDefaults() {
        val prefs = Preferences.userRoot().node("bitchord-player-options-${UUID.randomUUID()}")
        try {
            val persistence = DesktopPersistence(prefs)
            val options = DesktopPlayerOptions(persistence)
            assertFalse(options.showTotalDuration.value)
            assertFalse(options.hideLyricsPreview.value)
            assertTrue(options.spotifyCanvasEnabled.value)

            options.setShowTotalDuration(true)
            assertFalse(options.hideLyricsPreview.value)
            assertTrue(options.spotifyCanvasEnabled.value)
            options.setHideLyricsPreview(true)
            options.setSpotifyCanvasEnabled(false)

            val reloaded = DesktopPlayerOptions(persistence)
            assertTrue(reloaded.showTotalDuration.value)
            assertTrue(reloaded.hideLyricsPreview.value)
            assertFalse(reloaded.spotifyCanvasEnabled.value)
        } finally {
            prefs.removeNode()
        }
    }

    @Test
    fun spotifyToggleSkipsLookupAndPreviouslyCachedClips() = runBlocking {
        val options = DesktopPlayerSettings.options
        val enabled = options.spotifyCanvasEnabled.value
        val cookie = DesktopSpotifyToken.cookie()
        try {
            DesktopSpotifyToken.setCookie("canvas-test-session")
            val song = Song(UUID.randomUUID().toString(), "Track", "Artist", null)
            val clip = DesktopCanvasArtwork("https://example.invalid/canvas.mp4", source = DesktopCanvasSource.SPOTIFY)
            var requests = 0
            val lookup: suspend (String, String, String?) -> DesktopCanvasArtwork? = { _, _, _ ->
                requests++
                clip
            }

            options.setSpotifyCanvasEnabled(false)
            assertNull(DesktopCanvasClient.lookupSpotify(song, lookup))
            assertEquals(0, requests)

            options.setSpotifyCanvasEnabled(true)
            assertEquals(clip, DesktopCanvasClient.lookupSpotify(song, lookup))
            assertEquals(1, requests)

            options.setSpotifyCanvasEnabled(false)
            assertNull(DesktopCanvasClient.lookupSpotify(song, lookup))
            assertEquals(1, requests)
        } finally {
            options.setSpotifyCanvasEnabled(enabled)
            DesktopSpotifyToken.setCookie(cookie)
        }
    }

    @Test
    fun durationChangesLiveAndFullLyricsRemainAvailableWithPreviewHidden() =
        runDesktopComposeUiTest(width = 1200, height = 820) {
            val showTotal = MutableStateFlow(false)
            val hidePreview = MutableStateFlow(false)
            val host = object : PlayerHost by DesktopPlayerHost {
                override val settings = object : PlayerSettingsSource by DesktopPlayerSettings {
                    override val showTotalDuration = showTotal
                    override val hideLyricsPreview = hidePreview
                    override val reduceAnimation = MutableStateFlow(true)
                    override val reduceDynamicBlur = MutableStateFlow(true)
                    override val animatedCanvas = MutableStateFlow(false)
                }
                @Composable
                override fun rememberRemoteArtworkUrl(song: Song?): String? = null
            }
            PlayerPlatform.install(host)
            val mounted = mutableStateOf(true)
            val song = Song("player-options", "Test track", "Test artist", null)
            try {
                setContent {
                    if (mounted.value) MaterialTheme {
                        val position = remember { PlaybackPosition().apply { report(30_000) } }
                        NowPlayingScreen(
                            song = song, isPlaying = false, isLoading = false, position = position, durationMs = 240_000,
                            audioVersionSwitching = false, qualityUpgraded = false, queue = listOf(song), queueIndex = 0,
                            hasPrevious = false, hasNext = false, repeatMode = 0, shuffleEnabled = false,
                            autoplayEnabled = false, signedIn = false, accountName = null, likeStatus = LikeStatus.INDIFFERENT,
                            onToggleLike = {}, onPlayPause = {}, onNext = {}, onPrevious = {}, onBlockedControl = {},
                            onSeek = {}, onSeekFraction = {}, onToggleShuffle = {}, onCycleRepeat = {}, onToggleAutoplay = {},
                            onJumpTo = {}, onRemoveFromQueue = {}, onMoveInQueue = { _, _ -> }, onClearQueue = {},
                            onOpenMenu = {}, onOpenAlbum = {}, onOpenArtist = { _, _ -> }, onOpenPlaybackSource = {},
                            onListenTogether = {}, lyrics = listOf(LyricLine(1_000, "A distinctive verse")),
                            lyricsSource = null, lyricsProviderStates = emptyMap(), onSelectLyricsProvider = {},
                            lyricsUnavailable = false, lyricsOffsetOpen = false, onDismissLyricsOffset = {},
                            windowWidth = 1200.dp, windowHeight = 820.dp,
                        )
                    }
                }
                onNodeWithText("0:30").assertIsDisplayed()
                onNodeWithText("-3:30").assertIsDisplayed()
                onNodeWithText("A distinctive verse").assertIsDisplayed()
                runOnIdle {
                    showTotal.value = true
                    hidePreview.value = true
                }
                onNodeWithText("0:30").assertIsDisplayed()
                onNodeWithText("4:00").assertIsDisplayed()
                onNodeWithText("-3:30").assertDoesNotExist()
                onNodeWithText("A distinctive verse").assertDoesNotExist()
                onNodeWithContentDescription("Lyrics").performClick()
                mainClock.advanceTimeBy(600)
                onNodeWithText("A distinctive verse").assertIsDisplayed()
            } finally {
                runOnIdle { mounted.value = false }
                waitForIdle()
                PlayerPlatform.install(DesktopPlayerHost)
            }
        }

    @Test
    fun transportGlyphCompressesAndReturnsToFullSizeWithReducedMotion() =
        runDesktopComposeUiTest(width = 150, height = 150) {
            val interaction = MutableInteractionSource()
            val motionEnabled = mutableStateOf(true)
            setContent {
                val enabled by motionEnabled
                Box(Modifier.transportPressMotion(interaction, enabled)) {
                    Box(Modifier.size(40.dp).testTag("transport glyph"))
                }
            }
            fun glyphWidth() = onNodeWithTag("transport glyph").fetchSemanticsNode().boundsInRoot.width

            val fullWidth = glyphWidth()
            val press = PressInteraction.Press(Offset.Zero)
            runOnIdle { assertTrue(interaction.tryEmit(press)) }
            mainClock.advanceTimeBy(200)
            assertTrue(glyphWidth() < fullWidth)

            runOnIdle { assertTrue(interaction.tryEmit(PressInteraction.Release(press))) }
            mainClock.advanceTimeBy(200)
            assertEquals(fullWidth, glyphWidth())
            val secondPress = PressInteraction.Press(Offset.Zero)
            runOnIdle { assertTrue(interaction.tryEmit(secondPress)) }
            mainClock.advanceTimeBy(80)
            runOnIdle { motionEnabled.value = false }
            assertEquals(fullWidth, glyphWidth())
            runOnIdle { assertTrue(interaction.tryEmit(PressInteraction.Release(secondPress))) }
            assertEquals(fullWidth, glyphWidth())
        }
}
