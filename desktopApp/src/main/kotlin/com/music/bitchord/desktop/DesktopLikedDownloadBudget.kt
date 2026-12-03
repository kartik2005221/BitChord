package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import java.io.IOException
import java.io.OutputStream

internal const val LIKED_DOWNLOAD_MIB = 1024L * 1024L
internal const val LIKED_DOWNLOAD_DEFAULT_CAP = 5L * 1024 * LIKED_DOWNLOAD_MIB
internal const val LIKED_DOWNLOAD_FREE_RESERVE = 512L * LIKED_DOWNLOAD_MIB

internal data class DesktopLikedDownloadEstimate(val tracks: Int, val bytes: Long)

internal fun estimateLikedDownloadFill(
    songs: List<Song>,
    alreadyDownloaded: Set<String>,
    quality: String,
): DesktopLikedDownloadEstimate {
    val missing = songs.asSequence()
        .filter { it.videoId.isNotBlank() && it.videoId !in alreadyDownloaded && it.localPath == null }
        .distinctBy(Song::videoId)
        .toList()
    val bytesPerSecond = when (quality) {
        "STANDARD" -> 24_000L
        "HIGH" -> 40_000L
        else -> 175_000L
    }
    val totalSeconds = missing.sumOf { song ->
        val parts = song.durationText?.split(':')?.map { it.toLongOrNull() ?: -1L }
        if (parts == null || parts.size !in 2..3 || parts.any { it < 0 }
        ) {
            240L
        } else {
            parts.fold(0L) { seconds, part -> seconds * 60 + part }.takeIf { it in 1..86_400 } ?: 240L
        }
    }
    return DesktopLikedDownloadEstimate(missing.size, totalSeconds * bytesPerSecond)
}

internal data class DesktopLikedDownloadBudget(val cap: Long, val used: Long, val free: Long) {
    /** [used] includes the portion of this transfer already saved on disk. */
    fun remaining(): Long = minOf(cap - used, free - LIKED_DOWNLOAD_FREE_RESERVE).coerceAtLeast(0L)
}

internal class DesktopLikedDownloadLimitReached : IOException(
    "Automatic liked-song download paused because the storage limit or free-space reserve was reached",
)

/** Checks the final audio bytes, including streams with no Content-Length. */
internal class DesktopLikedDownloadOutput(
    private val output: OutputStream,
    private val limit: Long,
) : OutputStream() {
    private var written = 0L

    override fun write(value: Int) {
        reserve(1)
        output.write(value)
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        java.util.Objects.checkFromIndexSize(offset, length, bytes.size)
        reserve(length)
        output.write(bytes, offset, length)
    }

    private fun reserve(length: Int) {
        if (length > limit - written) throw DesktopLikedDownloadLimitReached()
        written += length
    }

    override fun flush() = output.flush()
    override fun close() = output.close()
}

internal fun activeLikedDownloadOwner(): String? {
    if (!DesktopYouTubeAuth.isSignedIn) return null
    val account = DesktopAccounts.activeAccountId() ?: return null
    return DesktopPlaylistPinScope(account, DesktopAccounts.activeProfileId()).downloadOwner
}

internal fun likedStorageLabel(bytes: Long): String = when {
    bytes >= 1024L * LIKED_DOWNLOAD_MIB -> "%.1f GiB".format(bytes / (1024.0 * LIKED_DOWNLOAD_MIB))
    else -> "%.0f MiB".format(bytes / LIKED_DOWNLOAD_MIB.toDouble())
}
