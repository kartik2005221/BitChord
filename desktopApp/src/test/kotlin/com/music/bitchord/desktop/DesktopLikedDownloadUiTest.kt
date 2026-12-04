package com.music.bitchord.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class DesktopLikedDownloadUiTest {
    @Test
    fun showsTheFirstFillEstimateBeforeEnabling() = runDesktopComposeUiTest {
        var enabled = 0
        var dismissed = 0
        setContent {
            MaterialTheme {
                DesktopLikedDownloadConfirm(
                    estimate = DesktopLikedDownloadEstimate(274, 700L * LIKED_DOWNLOAD_MIB),
                    budget = DesktopLikedDownloadBudget(LIKED_DOWNLOAD_DEFAULT_CAP, 0L, LIKED_DOWNLOAD_FREE_RESERVE),
                    onDismiss = { dismissed++ },
                    onConfirm = { enabled++ },
                )
            }
        }
        onNodeWithText("274 missing songs", substring = true).assertExists()
        onNodeWithText("Storage cap", substring = true).assertExists()
        onNodeWithText("The queue will pause", substring = true).assertExists()
        runOnIdle { assertEquals(0, enabled) }
        onNodeWithText("Cancel").performClick()
        runOnIdle { assertEquals(1, dismissed) }
        onNodeWithText("Enable").performClick()
        runOnIdle { assertEquals(1, enabled) }
    }
}
