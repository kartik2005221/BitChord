package com.music.bitchord.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.LinkAnnotation
import java.nio.file.Files
import java.util.UUID
import java.util.prefs.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DesktopSettingsFooterTest {
    @Test
    fun footerKeepsLinksAndAttributionAndCanOpenLicenses() = runDesktopComposeUiTest {
        val licensesOpened = mutableStateOf(false)
        setContent {
            MaterialTheme {
                DesktopSettingsFooter(updater = null) { licensesOpened.value = true }
            }
        }
        val footer = onNodeWithText(footerText)
        val links = footer.fetchSemanticsNode().config[SemanticsProperties.Text].single()
            .getLinkAnnotations(0, footerText.length).map { it.item }
        assertEquals(
            listOf("https://github.com/${DesktopUpdateChecker.REPOSITORY}", "https://discord.gg/pDdKfrdHY6"),
            links.filterIsInstance<LinkAnnotation.Url>().map { it.url },
        )
        footer.performFirstLinkClick { (it.item as? LinkAnnotation.Clickable)?.tag == "licenses" }
        runOnIdle { assertTrue(licensesOpened.value) }
        onNodeWithText("Developer · YouTube Music Backend").assertExists()
    }

    @Test
    fun footerPerformsAManualCheckAndCanOpenTheAvailableUpdate() {
        val preferences = Preferences.userRoot().node("com.music.bitchord.test/${UUID.randomUUID()}")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val cache = Files.createTempDirectory("desktop-settings-footer")
        try {
            val release = DesktopUpdateChecker.Release("9.8.7", "", "", false, null, null)
            val updater = DesktopUpdateService(
                installation = UpdateInstallation(UpdateFormat.UNKNOWN),
                discover = { _, _ -> release },
                persistence = DesktopPersistence(preferences),
                directory = cache,
                scope = scope,
            )
            runDesktopComposeUiTest {
                setContent { MaterialTheme { DesktopSettingsFooter(updater) {} } }
                onNodeWithText(footerText)
                    .performFirstLinkClick { (it.item as? LinkAnnotation.Clickable)?.tag == "check-for-updates" }
                waitUntil(timeoutMillis = 5000) { updater.state.value.release == release }
                onNodeWithText("View update").performClick()
                runOnIdle { assertTrue(updater.dialog.value) }
            }
        } finally {
            scope.cancel()
            cache.toFile().deleteRecursively()
            preferences.removeNode()
        }
    }

    private val footerText = "BitChord ${DesktopUpdateChecker.currentVersion} · Check for updates · GitHub · Discord · Licenses"
}
