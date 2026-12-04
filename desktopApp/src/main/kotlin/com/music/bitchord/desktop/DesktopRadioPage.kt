package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.UiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.screens.LocalDesktopCompactHeadings

@Composable
internal fun DesktopRadioPage(
    youtubeEnabled: Boolean,
    signedIn: Boolean,
    state: UiState<List<DesktopRadioSection>>,
    listState: LazyListState,
    onSignIn: () -> Unit,
    onRefresh: () -> Unit,
    accountKey: Any?,
    loadPreview: suspend (BrowseItem) -> Result<DesktopCollection>,
    onPlayPreview: (DesktopCollection, Boolean) -> Unit,
    onSavePreview: (DesktopCollection) -> Unit,
    contentPadding: PaddingValues,
) {
    var preview by remember(accountKey, signedIn, youtubeEnabled) { mutableStateOf<BrowseItem?>(null) }
    var immediateJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(accountKey, signedIn, youtubeEnabled) {
        immediateJob?.cancel()
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
    ) {
        item(key = "radio-title") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    DesktopStrings["radio", "Radio"],
                    style = if (LocalDesktopCompactHeadings.current) MaterialTheme.typography.headlineLarge
                    else MaterialTheme.typography.displayLarge,
                )
                if (youtubeEnabled && signedIn && state is UiState.Success) {
                    TextButton(onClick = onRefresh) { Text(DesktopStrings["refresh", "Refresh"]) }
                }
            }
        }
        when {
            !youtubeEnabled -> item(key = "disabled") {
                RadioStatus(DesktopStrings["d_youtube_disabled", "YouTube Music is disabled"])
            }
            !signedIn -> item(key = "sign-in") {
                RadioStatus(DesktopStrings["d_radio_sign_in", "Sign in to YouTube Music to see your mixes."]) {
                    Button(onClick = onSignIn) { Text(DesktopStrings["sign_in", "Sign in"]) }
                }
            }
            state is UiState.Loading -> item(key = "loading") {
                RadioStatus(DesktopStrings["d_radio_loading", "Loading mixes…"]) { CircularProgressIndicator() }
            }
            state is UiState.Error -> item(key = "error") {
                RadioStatus(state.message) {
                    Button(onClick = onRefresh) { Text(DesktopStrings["retry", "Retry"]) }
                }
            }
            state is UiState.Success && state.data.isEmpty() -> item(key = "empty") {
                RadioStatus(DesktopStrings["mixes_none", "No mixes yet. Keep listening and YouTube Music will make some for you."])
            }
            state is UiState.Success -> items(state.data, key = DesktopRadioSection::key) { section ->
                DesktopShelf(
                    shelf = HomeShelf(section.title, items = section.items),
                    gutter = PAGE_GUTTER,
                    onItemClick = { card, _ ->
                        immediateJob?.cancel()
                        preview = card.radioPlaylist()
                    },
                    onItemPlay = { card ->
                        card.radioPlaylist()?.let { item ->
                            immediateJob?.cancel()
                            immediateJob = scope.launch {
                                loadPreview(item).onSuccess { onPlayPreview(it, false) }
                                    .onFailure { DesktopPlayerHost.showMessage(it.message ?: "Could not open this mix") }
                            }
                        }
                    },
                )
            }
        }
    }
    val opened = preview
    if (opened != null) {
        DesktopTrackPreview(
            item = opened,
            load = loadPreview,
            onDismiss = { preview = null },
            onPlay = { collection, shuffle ->
                preview = null
                onPlayPreview(collection, shuffle)
            },
            onSave = onSavePreview,
        )
    }
}

@Composable
private fun RadioStatus(message: String, action: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        action()
    }
}
