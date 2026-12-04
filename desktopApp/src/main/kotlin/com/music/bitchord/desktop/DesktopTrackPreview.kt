package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.UiState

/** Uses one loaded snapshot for the visible track list and all three actions. */
@Composable
internal fun DesktopTrackPreview(
    item: BrowseItem,
    load: suspend (BrowseItem) -> Result<DesktopCollection>,
    onDismiss: () -> Unit,
    onPlay: (DesktopCollection, Boolean) -> Unit,
    onSave: (DesktopCollection) -> Unit,
) {
    var retry by remember(item) { mutableStateOf(0) }
    var state by remember(item) { mutableStateOf<UiState<DesktopCollection>>(UiState.Loading) }
    var savedId by remember(item) { mutableStateOf<String?>(null) }
    LaunchedEffect(item, retry) {
        state = UiState.Loading
        state = load(item).fold(
            onSuccess = { UiState.Success(it) },
            onFailure = { UiState.Error(it.message ?: "Could not load the preview") },
        )
    }

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 640, dismissOnEscape = true) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleLarge)
            when (val current = state) {
                UiState.Loading -> CircularProgressIndicator()
                is UiState.Error -> {
                    Text(current.message)
                    TextButton(onClick = { retry++ }) { Text("Retry") }
                }
                is UiState.Success -> {
                    val collection = current.data
                    if (collection.songs.isEmpty()) {
                        Text("No tracks are available.")
                    } else {
                        if (collection.continuation != null) {
                            Text("Showing the first ${collection.songs.size} tracks.")
                        }
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp)) {
                            items(collection.songs) { song ->
                                Column(Modifier.padding(vertical = 6.dp)) {
                                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(onClick = { onPlay(collection, false) }) { Text("Play") }
                            TextButton(onClick = { onPlay(collection, true) }) { Text("Shuffle") }
                            TextButton(
                                enabled = savedId != collection.browseId,
                                onClick = {
                                    onSave(collection)
                                    savedId = collection.browseId
                                },
                            ) { Text(if (savedId == collection.browseId) "Saved" else "Save as playlist") }
                        }
                    }
                }
            }
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    }
}
