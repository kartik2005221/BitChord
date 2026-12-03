package com.music.bitchord.desktop

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UiState
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopRadioPageTest {
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun displaysEachStateAndOpensThePlaylistRatherThanItsTrack() = runDesktopComposeUiTest(width = 720, height = 420) {
        val signedIn = mutableStateOf(false)
        val enabled = mutableStateOf(true)
        val mix = ShelfItem("Mix Test", "For you", null, videoId = "track", browseId = "VLRDmix")
        val state = mutableStateOf<UiState<List<DesktopRadioSection>>>(
            UiState.Success(listOf(DesktopRadioSection("named", "Named mixes", listOf(mix)))),
        )
        val listState = LazyListState()
        var signIns = 0
        var refreshes = 0
        var opened: BrowseItem? = null
        setContent {
            DesktopRadioPage(
                youtubeEnabled = enabled.value,
                signedIn = signedIn.value,
                state = state.value,
                listState = listState,
                onSignIn = { signIns++ },
                onRefresh = { refreshes++ },
                onOpenPlaylist = { opened = it },
                contentPadding = PaddingValues(),
            )
        }

        onNodeWithText("Mix Test").assertDoesNotExist()
        onNodeWithText("Sign in").performClick()
        runOnIdle { assertEquals(1, signIns); enabled.value = false }
        onNodeWithText("YouTube Music is disabled").assertIsDisplayed()
        runOnIdle { enabled.value = true; signedIn.value = true }
        onNodeWithText("Mix Test").performClick()
        runOnIdle {
            assertEquals(BrowseItem("VLRDmix", "Mix Test", "For you", null, BrowseType.PLAYLIST), opened)
            state.value = UiState.Loading
        }
        onNodeWithText("Loading mixes…").assertIsDisplayed()
        runOnIdle { state.value = UiState.Error("Offline") }
        onNodeWithText("Offline").assertIsDisplayed()
        onNodeWithText("Retry").performClick()
        runOnIdle { assertEquals(1, refreshes); state.value = UiState.Success(emptyList()) }
        onNodeWithText("No mixes yet.", substring = true).assertIsDisplayed()
    }
}
