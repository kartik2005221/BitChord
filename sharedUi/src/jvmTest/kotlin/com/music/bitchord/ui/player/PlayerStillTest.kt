package com.music.bitchord.ui.player

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class PlayerStillTest {
    @Test
    fun rejectsMissingAndTinyRenditionsBeforeShowingProviderArt() = runBlocking {
        val preferred = PlayerStillSource("preferred", minimumWidth = 640)
        val fallback = PlayerStillSource("fallback", minimumWidth = 320)
        val original = PlayerStillSource("original")
        val providerCover = ImageBitmap(240, 135)
        val attempts = mutableListOf<PlayerStillSource>()

        val still = loadPlayerStill(listOf(preferred, fallback, original)) { source ->
            attempts += source
            when (source) {
                preferred -> null
                fallback -> ImageBitmap(120, 90)
                else -> providerCover
            }
        }

        assertEquals(listOf(preferred, fallback, original), attempts)
        assertSame(providerCover, still)
    }

    @Test
    fun keepsTheDecodedWidescreenResolutionAndSkipsFallbackWhenItIsPresent() = runBlocking {
        val preferred = PlayerStillSource("preferred", minimumWidth = 640)
        val still = ImageBitmap(1200, 675)
        val result = loadPlayerStill(listOf(preferred, PlayerStillSource("fallback"))) {
            assertEquals(preferred, it)
            still
        }
        assertSame(still, result)
    }
}
