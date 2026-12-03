package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/** Where a track is between "not on this computer" and "on it". */
sealed interface DesktopDownloadState {

    /** Accepted, waiting for the one in front of it. */
    data object Queued : DesktopDownloadState

    /** [fraction] is 0f until the length is known, which is the first thing asked for. */
    data class Running(val fraction: Float) : DesktopDownloadState

    data class Failed(val reason: String) : DesktopDownloadState
}

/** One row of the downloads manager. */
data class DesktopDownloadItem(
    val song: Song,
    val state: DesktopDownloadState,
    /** The order it was asked for in, which is the order the queue reaches it in. */
    val sequence: Long,
    internal val likedOwner: String? = null,
    internal val hasManualRequest: Boolean = false,
)

/**
 * The download queue, and what came out of it.
 *
 * Android's `Downloads` split, kept: [active] is what is happening now and lives only in memory,
 * because a transfer interrupted by the process dying did not happen; what exists on disk is the
 * files themselves, which the library scan finds on its own.
 *
 * [WORKERS] run at once, each pulling from the same queue, so one slow track does not hold up the
 * rest and a release asked for as a whole arrives in the order it was asked for.
 */
object DesktopDownloadQueue {

    /** How many transfers run at once. Android's `DownloadService` uses the same number. */
    internal const val WORKERS = 4

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val sequence = AtomicLong(0)

    /** Asked for, not yet claimed by a worker. Insertion-ordered, which is queue order. */
    private val pending = LinkedHashMap<String, DesktopDownloadItem>()

    /** Claimed by a worker; the job is attached once it exists. */
    private data class Transfer(val sequence: Long, val job: Job? = null)
    private val running = LinkedHashMap<String, Transfer>()

    private var workers = 0

    private val _active = MutableStateFlow<Map<String, DesktopDownloadItem>>(emptyMap())

    /** Everything queued, running or just failed, keyed by videoId. */
    val active: StateFlow<Map<String, DesktopDownloadItem>> = _active

    private val _finished = MutableSharedFlow<Song>(extraBufferCapacity = 64)

    /** Tracks that reached disk, for the library to record. */
    val finished: SharedFlow<Song> = _finished

    /**
     * Adds [song] to the queue, unless it is already in it.
     *
     * A second tap on a track already queued or running is a no-op rather than a second transfer:
     * the row it would produce is the same row.
     */
    fun enqueue(song: Song) = enqueue(song, likedOwner = null)

    internal fun enqueueLiked(song: Song, owner: String) = enqueue(song, likedOwner = owner)

    private fun enqueue(song: Song, likedOwner: String?) {
        val id = song.videoId
        if (id.isBlank()) return
        synchronized(lock) {
            if (id in pending || id in running) {
                val current = _active.value[id]
                if (likedOwner == null && current?.likedOwner != null) {
                    _active.update { it + (id to current.copy(hasManualRequest = true)) }
                }
                return
            }
            if (likedOwner != null && _active.value.values.any {
                it.likedOwner != null && it.state !is DesktopDownloadState.Failed
            }) return
            val item = DesktopDownloadItem(song, DesktopDownloadState.Queued, sequence.incrementAndGet(), likedOwner)
            pending[id] = item
            _active.update { it + (id to item) }
        }
        ensureWorkers()
    }

    fun enqueueAll(songs: List<Song>) = songs.forEach(::enqueue)

    /**
     * Drops [videoId] from the queue, or stops it if it is one of the ones running.
     *
     * Dropping it from [running] is what makes this safe in the gap between a track being dequeued
     * and its job existing: a cancel landing in that window finds no job to stop, but [onRunning]
     * then finds the id it was told to run is no longer wanted and stops it on arrival.
     */
    fun cancel(videoId: String) {
        synchronized(lock) {
            pending.remove(videoId)
            val transfer = running.remove(videoId)
            _active.update { it - videoId }
            transfer?.job?.cancel()
            DesktopDownloadManager.cancel(videoId)
        }
    }

    internal fun cancelLiked(owner: String) = cancelLikedWhere(owner) { true }

    internal fun cancelLiked(owner: String, videoId: String) = cancelLikedWhere(owner) { it == videoId }

    internal fun reconcileLiked(owner: String, currentVideoIds: Set<String>) =
        cancelLikedWhere(owner) { it !in currentVideoIds }

    private fun cancelLikedWhere(owner: String, remove: (String) -> Boolean) {
        synchronized(lock) {
            val removed = _active.value.values.filter { it.likedOwner == owner && remove(it.song.videoId) }
            removed.forEach {
                cancel(it.song.videoId)
                if (it.hasManualRequest) enqueue(it.song)
            }
        }
    }

    fun cancelAll() {
        synchronized(lock) {
            _active.value.keys.toList().forEach(::cancel)
        }
    }

    /** Drops the finished and failed rows, leaving whatever is still going. */
    fun clearFinished() {
        synchronized(lock) {
            _active.update { current ->
                current.filterValues { it.state !is DesktopDownloadState.Failed }
            }
        }
    }

    /** Puts a failed track back at the end of the queue. */
    fun retry(videoId: String) {
        synchronized(lock) {
            val item = _active.value[videoId] ?: return
            if (videoId in pending || videoId in running) return
            enqueue(item.song, item.likedOwner.takeUnless { item.hasManualRequest })
        }
    }

    private fun ensureWorkers() {
        val toStart = synchronized(lock) {
            val wanted = minOf(WORKERS, pending.size + running.size)
            val starting = (wanted - workers).coerceAtLeast(0)
            workers += starting
            starting
        }
        repeat(toStart) { scope.launch { work() } }
    }

    private suspend fun work() {
        try {
            while (kotlin.coroutines.coroutineContext.isActive) {
                val item = takeNext() ?: return
                if (!onRunning(item, currentJob())) continue
                val result = runCatching {
                    val reportProgress: (Long, Long?) -> Unit = { downloaded, total ->
                        val fraction = if (total != null && total > 0L) {
                            (downloaded.toDouble() / total).toFloat().coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        updateRow(item, DesktopDownloadState.Running(fraction))
                    }
                    val owner = item.likedOwner
                    if (owner != null) {
                        DesktopDownloadManager.downloadLiked(item.song, owner, reportProgress)
                    } else {
                        DesktopDownloadManager.download(item.song, onProgress = reportProgress)
                    }
                }
                onIdle(item)
                result.fold(
                    onSuccess = { outcome ->
                        outcome.fold(
                            onSuccess = { saved ->
                                updateRow(item, null)
                                _finished.tryEmit(saved)
                            },
                            onFailure = { failed(item, it) },
                        )
                    },
                    onFailure = { failed(item, it) },
                )
            }
        } finally {
            synchronized(lock) { workers-- }
            ensureWorkers()
        }
    }

    private fun failed(item: DesktopDownloadItem, cause: Throwable) {
        if (cause is kotlinx.coroutines.CancellationException) return
        val reason = cause.message?.takeIf(String::isNotBlank) ?: "The download did not finish"
        if (updateRow(item, DesktopDownloadState.Failed(reason))) {
            DesktopTrackLog.log("download failed for '${item.song.title}' — $reason")
        }
    }

    /** A stale callback must never change a cancelled row or a newer request for its song. */
    private fun updateRow(item: DesktopDownloadItem, state: DesktopDownloadState?): Boolean =
        synchronized(lock) {
            val id = item.song.videoId
            val current = _active.value
            val row = current[id]?.takeIf { it.sequence == item.sequence } ?: return@synchronized false
            _active.value = if (state == null) current - id else current + (id to row.copy(state = state))
            true
        }

    /**
     * The next track to fetch, or null when the queue is empty.
     *
     * Claims it as running under the same lock that removed it, so there is no instant where a
     * track is in neither the queue nor the running slot and a [cancel] for it would quietly do
     * nothing.
     */
    private fun takeNext(): DesktopDownloadItem? = synchronized(lock) {
        val entry = pending.entries.firstOrNull() ?: return null
        pending.remove(entry.key)
        running[entry.key] = Transfer(entry.value.sequence)
        entry.value
    }

    private fun onRunning(item: DesktopDownloadItem, job: Job?): Boolean = synchronized(lock) {
        val id = item.song.videoId
        val transfer = running[id]?.takeIf { it.sequence == item.sequence } ?: return@synchronized false
        running[id] = transfer.copy(job = job)
        updateRow(item, DesktopDownloadState.Running(0f))
    }

    private fun onIdle(item: DesktopDownloadItem) {
        synchronized(lock) {
            val id = item.song.videoId
            if (running[id]?.sequence == item.sequence) running.remove(id)
        }
    }

    private suspend fun currentJob(): Job? = kotlin.coroutines.coroutineContext[Job]
}
