package com.music.bitchord.desktop

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.StandardOpenOption.CREATE

@Serializable
internal enum class DesktopScrobbleService { LAST_FM, LISTENBRAINZ }

@Serializable
internal data class DesktopQueuedListen(
    val service: DesktopScrobbleService,
    val account: String,
    val timestamp: Long,
    val artist: String,
    val track: String,
    val album: String?,
    val durationMs: Long,
) {
    // Album and duration can be filled in during playback. They do not identify a listen.
    val identity get() = copy(album = null, durationMs = 0L)
}

@Serializable
private data class DesktopScrobbleState(
    val pending: List<DesktopQueuedListen> = emptyList(),
    val sent: List<DesktopQueuedListen> = emptyList(),
)

/** Saves the listen before submission and removes it only after a confirmed response. */
internal class DesktopScrobbleOutbox(private val path: Path) {
    private val lock = Mutex()
    private val sending = Mutex()

    suspend fun enqueue(listens: List<DesktopQueuedListen>) = lock.withLock {
        if (listens.isEmpty()) return@withLock
        withDiskState {
            val old = read()
            val known = (old.pending + old.sent).mapTo(HashSet()) { it.identity }
            val pending = old.pending + listens.filter { known.add(it.identity) }
            if (pending != old.pending) write(old.copy(pending = pending))
        }
    }

    suspend fun drain(
        enabled: (DesktopQueuedListen) -> Boolean,
        send: suspend (DesktopQueuedListen) -> Boolean,
    ) = sending.withLock {
        if (!Files.exists(path)) return@withLock
        FileChannel.open(path.resolveSibling("scrobble-send.lock"), CREATE, WRITE).use { channel ->
            val lease = try { channel.tryLock() } catch (_: OverlappingFileLockException) { null }
            lease?.use { drainPending(enabled, send) }
        }
    }

    private suspend fun drainPending(
        enabled: (DesktopQueuedListen) -> Boolean,
        send: suspend (DesktopQueuedListen) -> Boolean,
    ) {
        val pending = lock.withLock { withDiskState { read().pending } }
        val deferred = mutableSetOf<DesktopScrobbleService>()
        for (listen in pending) {
            if (listen.service in deferred || !enabled(listen)) continue
            val accepted = try {
                send(listen)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            if (accepted) {
                lock.withLock {
                    withDiskState {
                        val state = read()
                        write(state.copy(pending = state.pending - listen, sent = (state.sent + listen).takeLast(512)))
                    }
                }
            } else {
                // Let the other service drain even if one is down.
                deferred += listen.service
            }
        }
    }

    private fun <T> withDiskState(action: () -> T): T {
        Files.createDirectories(path.parent)
        val lockFile = path.resolveSibling("scrobble-state.lock")
        return synchronized(diskStateLock) {
            FileChannel.open(lockFile, CREATE, WRITE).use { channel ->
                channel.lock().use { action() }
            }
        }
    }

    private companion object {
        val diskStateLock = Any()
    }

    private fun read(): DesktopScrobbleState =
        if (Files.exists(path)) Json.decodeFromString(DesktopScrobbleState.serializer(), Files.readString(path)) else DesktopScrobbleState()

    private fun write(state: DesktopScrobbleState) {
        Files.createDirectories(path.parent)
        val temp = Files.createTempFile(path.parent, ".scrobbles-", ".tmp")
        try {
            Files.writeString(temp, Json.encodeToString(DesktopScrobbleState.serializer(), state))
            FileChannel.open(temp, WRITE).use { it.force(true) }
            Files.move(temp, path, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
