package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp

@Composable
internal fun DesktopSettingsFooter(updater: DesktopUpdateService?, onLicenses: () -> Unit) {
    val state = updater?.state?.collectAsState()?.value
    val canCheck = state != null && state.phase !in setOf(
        UpdatePhase.CHECKING, UpdatePhase.DOWNLOADING, UpdatePhase.VERIFYING, UpdatePhase.INSTALLING,
    )
    val linkStyles = TextLinkStyles(style = SpanStyle(color = DesktopAccent, textDecoration = TextDecoration.Underline))
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = buildAnnotatedString {
                append("BitChord ${DesktopUpdateChecker.currentVersion} · ")
                if (canCheck && updater != null) {
                    withLink(LinkAnnotation.Clickable("check-for-updates", linkStyles) { updater.check() }) {
                        append("Check for updates")
                    }
                } else {
                    append("Check for updates")
                }
                append(" · ")
                withLink(LinkAnnotation.Url("https://github.com/${DesktopUpdateChecker.REPOSITORY}", linkStyles)) {
                    append("GitHub")
                }
                append(" · ")
                withLink(LinkAnnotation.Url("https://discord.gg/pDdKfrdHY6", linkStyles)) {
                    append("Discord")
                }
                append(" · ")
                withLink(LinkAnnotation.Clickable("licenses", linkStyles) { onLicenses() }) {
                    append("Licenses")
                }
            },
            style = MaterialTheme.typography.labelMedium,
            color = DesktopSecondary,
            textAlign = TextAlign.Center,
        )
        if (state != null && state.phase != UpdatePhase.IDLE) {
            Text(
                updateStatus(state),
                style = MaterialTheme.typography.bodySmall,
                color = DesktopSecondary,
                textAlign = TextAlign.Center,
            )
            if (state.release != null) {
                TextButton(onClick = { updater.dialog.value = true }) { Text("View update") }
            }
        }
        Text(
            text = buildAnnotatedString {
                withLink(LinkAnnotation.Url("https://github.com/kartik2005221", linkStyles)) {
                    append("Developer")
                }
                append(" · YouTube Music Backend")
            },
            style = MaterialTheme.typography.labelSmall,
            color = DesktopSecondary,
            textAlign = TextAlign.Center,
        )
    }
}
