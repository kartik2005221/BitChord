package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.Parameters
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.math.min

/**
 * Scrobbling to Last.fm and ListenBrainz.
 *
 * The API key and shared secret are baked in at build time from
 * `local.properties`, as on Android; the session key and the ListenBrainz token
 * come from [DesktopScrobbleSettings], which is what signing in writes.
 */
object DesktopScrobbling {
    private const val LAST_FM_ENDPOINT = "https://ws.audioscrobbler.com/2.0/"
    private const val LISTENBRAINZ_ENDPOINT = "https://api.listenbrainz.org/1/submit-listens"

    private val client = HttpClient(CIO) {
        install(HttpTimeout) { requestTimeoutMillis = 20_000 }
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val outbox = DesktopScrobbleOutbox(
        Path.of(System.getProperty("user.home"), ".bitchord", "scrobble-outbox.json"),
    )
    private val flushRequests = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    init {
        scope.launch {
            while (true) {
                try {
                    outbox.drain(::canSend, ::sendQueued)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DesktopTrackLog.log("Could not read or update the scrobble outbox: ${failure.message}")
                }
                kotlinx.coroutines.withTimeoutOrNull(60_000) { flushRequests.receive() }
            }
        }
    }
    private var activeSongId: String? = null
    private var activeQueueEntry: String? = null
    private var activeStartedAtMs = 0L
    private var timerStartedAtMs = 0L
    private var remainingMs = 0L
    private var scrobbleJob: Job? = null
    private var lastFmScrobbled = false

    /** Whether this build can sign in at all — no key, no login. */
    val canSignInToLastFm: Boolean
        get() = apiKey != null && apiSecret != null

    val lastFmConfigured: Boolean
        get() = apiKey != null && apiSecret != null && sessionKey() != null &&
            DesktopScrobbleSettings.lastfmEnabled.value

    val listenBrainzConfigured: Boolean
        get() = listenBrainzToken() != null && DesktopScrobbleSettings.listenBrainzEnabled.value

    private val apiKey: String?
        get() = property("bitchord.lastfm.key") ?: env("BITCHORD_LASTFM_API_KEY")

    private val apiSecret: String?
        get() = property("bitchord.lastfm.secret") ?: env("BITCHORD_LASTFM_API_SECRET")

    /**
     * The key for the unsigned read API — the Replay's artist genres. Signs
     * nothing, needs no session: baked key, environment, the same ladder the
     * scrobbler climbs.
     */
    internal val lastFmReadApiKey: String?
        get() = apiKey

    private fun sessionKey(): String? =
        DesktopScrobbleSettings.lastfmSessionKey.value.takeIf(String::isNotBlank)
            ?: env("BITCHORD_LASTFM_SESSION_KEY")

    private fun listenBrainzToken(): String? =
        DesktopScrobbleSettings.listenBrainzToken.value.takeIf(String::isNotBlank)
            ?: env("BITCHORD_LISTENBRAINZ_TOKEN")

    /**
     * Signs in with a username and password, the way Android's login alert
     * does: `auth.getMobileSession` trades them for a session key, and the
     * password is never stored.
     */
    suspend fun signInToLastFm(username: String, password: String): Result<String> = runCatching {
        val key = apiKey ?: error("This build has no Last.fm API key")
        val values = linkedMapOf(
            "api_key" to key,
            "method" to "auth.getMobileSession",
            "password" to password,
            "username" to username,
        )
        val body = postLastFm(values)
        val session = Json { ignoreUnknownKeys = true }
            .parseToJsonElement(body).jsonObject["session"]?.jsonObject
            ?: error("Last.fm did not return a session")
        val name = session["name"]?.jsonPrimitive?.contentOrNull ?: username
        val sessionKey = session["key"]?.jsonPrimitive?.contentOrNull
            ?: error("Last.fm did not return a session key")
        DesktopScrobbleSettings.signedInToLastfm(name, sessionKey)
        name
    }

    suspend fun updateNowPlaying(song: Song): Result<Unit> = runCatching {
        if (lastFmConfigured) updateLastFm(song)
        if (listenBrainzConfigured) postListenBrainz(listenBrainzToken()!!, "playing_now", song.artist.forListenBrainz(), song.title,
            song.albumName, song.durationMillis(), 0L)
    }

    suspend fun scrobble(song: Song): Result<Unit> = runCatching {
        enqueue(listensFor(song, System.currentTimeMillis() / 1_000L, includeListenBrainz = true))
    }

    /**
     * A video and its catalogue audio are one listened-to song, so switching
     * versions must not reset the Last.fm threshold or report a duplicate.
     */
    @Synchronized
    fun onVersionSwapped(fromVideoId: String, toVideoId: String) {
        if (activeSongId != fromVideoId) return
        pauseTimerLocked()
        activeSongId = toVideoId
    }

    /** Mirrors Android's thresholded scrobble timer and pause/resume semantics. */
    @Synchronized
    fun onPlaybackStateChanged(state: DesktopPlaybackState) {
        val song = state.song ?: return
        if (song.videoId != activeSongId || song.queueEntryId != activeQueueEntry) {
            scrobbleJob?.cancel()
            activeSongId = song.videoId
            activeQueueEntry = song.queueEntryId
            activeStartedAtMs = System.currentTimeMillis()
            timerStartedAtMs = 0L
            remainingMs = 0L
            lastFmScrobbled = false
        }
        if (!state.isPlaying) {
            pauseTimerLocked()
            return
        }
        if (remainingMs == 0L && !lastFmScrobbled) {
            val durationMs = state.durationMs.takeIf { it > 0 } ?: song.durationMillis()
            if (durationMs > DesktopScrobbleSettings.minDuration.value * 1_000L) {
                remainingMs = min(
                    (durationMs * DesktopScrobbleSettings.delayPercent.value).toLong(),
                    DesktopScrobbleSettings.delaySeconds.value * 1_000L,
                )
            }
        }
        if (remainingMs > 0L && scrobbleJob?.isActive != true) {
            timerStartedAtMs = System.currentTimeMillis()
            val id = song.videoId
            val start = activeStartedAtMs
            val waitMs = remainingMs
            scrobbleJob = scope.launch {
                delay(waitMs)
                val events = synchronized(this@DesktopScrobbling) {
                    if (activeSongId != id || activeStartedAtMs != start || lastFmScrobbled) emptyList()
                    else {
                        lastFmScrobbled = true
                        remainingMs = 0L
                        timerStartedAtMs = 0L
                        listensFor(song, activeStartedAtMs / 1_000L, includeListenBrainz = false)
                    }
                }
                enqueueFromPlayback(events)
            }
        }
    }

    /** Both callbacks use the same start time, so Last.fm gets a single event. */
    @Synchronized
    fun onPlaybackEnded(song: Song) {
        val startedAt = activeStartedAtMs.takeIf { activeSongId == song.videoId } ?: return
        scrobbleJob?.cancel()
        activeSongId = null
        activeQueueEntry = null
        timerStartedAtMs = 0L
        val eligible = song.durationMillis() > DesktopScrobbleSettings.minDuration.value * 1_000L
        val events = listensFor(song, startedAt / 1_000L, includeListenBrainz = true)
            .filter { it.service != DesktopScrobbleService.LAST_FM || eligible || lastFmScrobbled }
        scope.launch { enqueueFromPlayback(events) }
    }

    private fun listensFor(song: Song, timestamp: Long, includeListenBrainz: Boolean) = buildList {
        if (lastFmConfigured && DesktopScrobbleSettings.lastfmScrobble.value) {
            add(DesktopQueuedListen(DesktopScrobbleService.LAST_FM, lastFmAccount(), timestamp,
                song.artist.forLastFm(), song.title, song.albumName, song.durationMillis()))
        }
        if (includeListenBrainz && listenBrainzConfigured) {
            add(DesktopQueuedListen(DesktopScrobbleService.LISTENBRAINZ, credentialId(listenBrainzToken()!!),
                timestamp, song.artist.forListenBrainz(), song.title, song.albumName, song.durationMillis()))
        }
    }

    private fun lastFmAccount(): String = DesktopScrobbleSettings.lastfmUsername.value.trim().lowercase()
        .ifBlank { credentialId(sessionKey().orEmpty()) }

    private fun credentialId(value: String): String =
        java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.toByteArray()))

    private fun canSend(event: DesktopQueuedListen): Boolean = when (event.service) {
        DesktopScrobbleService.LAST_FM -> lastFmConfigured && DesktopScrobbleSettings.lastfmScrobble.value &&
            event.account == lastFmAccount()
        DesktopScrobbleService.LISTENBRAINZ -> listenBrainzConfigured &&
            event.account == credentialId(listenBrainzToken().orEmpty())
    }

    private suspend fun enqueue(events: List<DesktopQueuedListen>) {
        if (events.isEmpty()) return
        outbox.enqueue(events)
        flushRequests.trySend(Unit)
    }

    private suspend fun enqueueFromPlayback(events: List<DesktopQueuedListen>) {
        try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { enqueue(events) }
        } catch (failure: Exception) {
            DesktopTrackLog.log("Could not save a completed listen: ${failure.message}")
        }
    }

    @Synchronized
    private fun pauseTimerLocked() {
        scrobbleJob?.cancel()
        scrobbleJob = null
        if (timerStartedAtMs != 0L) {
            remainingMs = (remainingMs - (System.currentTimeMillis() - timerStartedAtMs)).coerceAtLeast(0L)
            timerStartedAtMs = 0L
        }
    }

    private suspend fun updateLastFm(song: Song) {
        if (!DesktopScrobbleSettings.lastfmNowPlaying.value) return
        val values = linkedMapOf(
            "api_key" to apiKey!!,
            "artist" to song.artist.forLastFm(),
            "method" to "track.updateNowPlaying",
            "sk" to sessionKey()!!,
            "track" to song.title,
        )
        postLastFm(values)
    }

    private suspend fun sendQueued(event: DesktopQueuedListen): Boolean {
        // Recheck the selected account immediately before capturing credentials.
        if (!canSend(event)) return false
        return when (event.service) {
            DesktopScrobbleService.LAST_FM -> {
                val key = sessionKey() ?: return false
                if (lastFmAccount() != event.account) return false
                val values = linkedMapOf(
                    "api_key" to (apiKey ?: return false),
                    "artist" to event.artist,
                    "method" to "track.scrobble",
                    "sk" to key,
                    "timestamp" to event.timestamp.toString(),
                    "track" to event.track,
                )
                val result = Json.parseToJsonElement(postLastFm(values)).jsonObject
                val accepted = result["scrobbles"]?.jsonObject?.get("@attr")?.jsonObject?.get("accepted")
                accepted?.jsonPrimitive?.contentOrNull == "1"
            }
            DesktopScrobbleService.LISTENBRAINZ -> {
                val token = listenBrainzToken() ?: return false
                if (credentialId(token) != event.account) return false
                postListenBrainz(token, "single", event.artist, event.track, event.album,
                    event.durationMs, event.timestamp)
                true
            }
        }
    }

    private fun String.forLastFm(): String =
        if (DesktopScrobbleSettings.lastfmPrimaryArtistOnly.value) primaryArtist() else this

    private fun String.forListenBrainz(): String =
        if (DesktopScrobbleSettings.listenBrainzPrimaryArtistOnly.value) primaryArtist() else this

    private suspend fun postLastFm(values: Map<String, String>): String {
        val signed = values + ("api_sig" to sign(values)) + ("format" to "json")
        val response = client.submitForm(
            url = LAST_FM_ENDPOINT,
            formParameters = Parameters.build {
                signed.forEach { (key, value) -> append(key, value) }
            },
        )
        val body = response.bodyAsText()
        check(response.status.value in 200..299) {
            // Last.fm answers a wrong password with a 403 and a message worth
            // showing, so the body is what the login dialog reports.
            runCatching {
                Json { ignoreUnknownKeys = true }
                    .parseToJsonElement(body).jsonObject["message"]?.jsonPrimitive?.contentOrNull
            }.getOrNull() ?: "Last.fm returned HTTP ${response.status.value}"
        }
        return body
    }

    private suspend fun postListenBrainz(
        token: String,
        listenType: String,
        artist: String,
        track: String,
        album: String?,
        durationMs: Long,
        timestamp: Long,
    ) {
        val isPlayingNow = listenType == "playing_now"
        val response = client.post(LISTENBRAINZ_ENDPOINT) {
            header("Authorization", "Token $token")
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("listen_type", listenType)
                    putJsonArray("payload") {
                        add(
                            buildJsonObject {
                                if (!isPlayingNow) put("listened_at", timestamp)
                                putJsonObject("track_metadata") {
                                    put("artist_name", artist)
                                    put("track_name", track)
                                    album?.let { put("release_name", it) }
                                    putJsonObject("additional_info") {
                                        put("submission_client", "BitChord")
                                        if (isPlayingNow) {
                                            put("position_ms", 0L)
                                            if (durationMs > 0) put("duration_ms", durationMs)
                                        } else if (durationMs > 0) {
                                            put("duration_ms", durationMs)
                                        }
                                    }
                                }
                            },
                        )
                    }
                },
            )
        }
        check(response.status.value in 200..299) { "ListenBrainz returned HTTP ${response.status.value}" }
    }

    private fun sign(values: Map<String, String>): String {
        val input = values.toSortedMap().entries.joinToString(separator = "") { (key, value) -> "$key$value" }
        val digest = MessageDigest.getInstance("MD5")
            .digest((input + apiSecret!!).toByteArray())
        return digest.joinToString(separator = "") { "%02x".format(it) }
    }

    private fun env(name: String): String? = System.getenv(name)?.trim()?.takeIf(String::isNotBlank)

    private fun property(name: String): String? =
        System.getProperty(name)?.trim()?.takeIf(String::isNotBlank)

}
