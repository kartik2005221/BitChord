package com.music.bitchord.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class DesktopSidebarPinsUiTest {
    @Test
    fun `both sidebar layouts use one highlight and accept an incremental mouse drag`() {
        for (collapsed in listOf(false, true)) {
            runDesktopComposeUiTest(width = 280, height = 800) {
                val first = DesktopPlaylistPin("pin-a", "First pin", null, null)
                val second = DesktopPlaylistPin("pin-b", "Second pin", null, null)
                val pins = mutableStateOf(listOf(first, second))
                val openedPin = mutableStateOf<DesktopPlaylistPin?>(null)
                val section = mutableStateOf(DesktopDestination.DOWNLOADS)
                var opens = 0
                val moves = mutableListOf<Int>()
                setContent {
                    MaterialTheme {
                        DesktopSidebar(
                            collapsed = collapsed,
                            onToggleCollapse = {},
                            destination = section.value,
                            settingsOpen = false,
                            backLabel = "Back",
                            canGoBack = false,
                            refresh = null,
                            onActionFocusChanged = {},
                            onBack = {},
                            onRefresh = {},
                            accountPlaylists = emptyList(),
                            localPlaylists = emptyList(),
                            pinnedPlaylists = pins.value,
                            onOpenPinnedPlaylist = { openedPin.value = it; opens++ },
                            onUnpinPlaylist = {},
                            onMovePinnedPlaylist = { pin, delta ->
                                moves += delta
                                val reordered = pins.value.toMutableList()
                                val from = reordered.indexOf(pin)
                                reordered.add(from + delta, reordered.removeAt(from))
                                pins.value = reordered
                            },
                            openedPin = openedPin.value,
                            accountName = "",
                            accountAvatar = null,
                            showAccountInSidebar = false,
                            onOpenAccounts = {},
                            onDestinationSelected = {},
                            onOpenAccountPlaylist = {},
                            onOpenLocalPlaylist = {},
                            onOpenSettings = {},
                        )
                    }
                }

                val row = if (collapsed) onNodeWithContentDescription("First pin") else onNodeWithText("First pin")
                for (sectionValue in listOf(DesktopDestination.DOWNLOADS, DesktopDestination.SPOTIFY, DesktopDestination.LIBRARY)) {
                    runOnIdle { section.value = sectionValue; openedPin.value = null }
                    val title = when (sectionValue) {
                        DesktopDestination.DOWNLOADS -> "Downloads"
                        DesktopDestination.SPOTIFY -> "Spotify"
                        else -> "Library"
                    }
                    // Other tests can leave a download count in the section’s label.
                    val hasCount = sectionValue == DesktopDestination.DOWNLOADS
                    val sectionRow = if (collapsed) onNodeWithContentDescription(title, substring = hasCount)
                    else onNodeWithText(title, substring = hasCount)
                    sectionRow.assertIsSelected()
                    row.assertIsNotSelected()
                    row.performMouseInput { click() }
                    row.assertIsSelected()
                    sectionRow.assertIsNotSelected()
                }
                row.performMouseInput {
                    moveTo(center)
                    press()
                    repeat(10) { moveBy(Offset(0f, 4f), delayMillis = 16) }
                    release()
                }
                runOnIdle {
                    assertEquals(listOf(1), moves)
                    assertEquals(listOf(second, first), pins.value)
                    assertEquals(3, opens)
                }
            }
        }
    }
}
