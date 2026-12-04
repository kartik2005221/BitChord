package com.music.bitchord.desktop

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.music.bitchord.data.YtMusicRepository

internal suspend fun loadDesktopLikedMusic(): Result<DesktopCollection> {
    val firstPage = DesktopSearchClient.browse(YtMusicRepository.LIKED_MUSIC)
        .getOrElse { return Result.failure(it) }
    return DesktopSearchClient.completeCollection(firstPage)
}

@Composable
internal fun DesktopLikedDownloadConfirm(
    estimate: DesktopLikedDownloadEstimate,
    budget: DesktopLikedDownloadBudget,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val summary = buildString {
        append("${estimate.tracks} missing songs · about ${likedStorageLabel(estimate.bytes)}")
        append("\nStorage cap ${likedStorageLabel(budget.cap)} · ${likedStorageLabel(budget.free)} free")
        if (estimate.bytes > budget.remaining()) {
            append("\nThe queue will pause when it reaches the cap or the free-space reserve.")
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Keep liked songs downloaded?") },
        text = { Text(summary) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Enable") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
