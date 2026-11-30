package com.music.bitchord.desktop

import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.SPOTIFY_MISSING_PREFIX
import com.music.bitchord.data.model.SPOTIFY_PENDING_PREFIX
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.prefs.Preferences

/**
 * A playlist or album asked for as a whole — the record that makes a collection,
 * not just its songs, exist in Downloads. Its [songs] are the page's listing at
 * the moment of the ask, in the order the page listed them (the order to play
 * them in); as files land, each song's copy in the snapshot gains its
 * `localUri`/`localPath`, so the record can play offline by itself.
 */
data class DesktopPlaylistDownload(
    /** The browse id the download was asked for — a `VL…` playlist, an `MPREb…`/`OLAK5uy…` album, a `spotify:playlist:…`. */
    val id: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    /** Billing the page carries — playlists and albums label their rows differently in Downloads. */
    val playlist: Boolean,
    val songs: List<Song>,
    val createdAt: Long,
    val updatedAt: Long,
    internal val pinOwner: String? = null,
)

internal fun List<DesktopPlaylistDownload>.sortedForDownloads(sort: DesktopLibrarySort) = when (sort) {
    DesktopLibrarySort.DATE_ADDED -> sortedByDescending(DesktopPlaylistDownload::createdAt)
    DesktopLibrarySort.DATE_MODIFIED -> sortedByDescending(DesktopPlaylistDownload::updatedAt)
    DesktopLibrarySort.TITLE_ASC -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, DesktopPlaylistDownload::title))
    DesktopLibrarySort.TITLE_DESC -> sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER, DesktopPlaylistDownload::title))
}

/**
 * The store behind playlist-level Downloads, over the same Java-Preferences
 * ground every other desktop store stands on — no database, chunked lines,
 * the songs encoded exactly as the library's own download records are.
 *
 * The per-song files stay owned by the download queue and the library's
 * record list; this store only *claims* them, so a song downloaded by two
 * playlists is one file that two records hold, and the rules about when a
 * file may be deleted can stay pure (see [songsUnclaimedBy]).
 */
object DesktopPlaylistDownloads {

    private val preferences = Preferences.userRoot().node("com.music.bitchord.desktop")
    private val lock = Any()

    /** Everything the store keeps, in the order it was asked for. */
    private const val KEY_RECORDS = "playlist_downloads"

    private val _records = MutableStateFlow(load())
    val records: StateFlow<List<DesktopPlaylistDownload>> = _records.asStateFlow()

    private fun load(): List<DesktopPlaylistDownload> = synchronized(lock) { loadRecords() }

    private fun loadRecords(): List<DesktopPlaylistDownload> =
        DesktopPreferenceChunks.read(preferences, KEY_RECORDS).orEmpty()
            .split('\n')
            .filter(String::isNotBlank)
            .mapNotNull(::decodeRecord)

    private fun save(records: List<DesktopPlaylistDownload>) {
        synchronized(lock) {
            DesktopPreferenceChunks.write(
                preferences,
                KEY_RECORDS,
                records.joinToString("\n") { it.toPreferenceLine() },
            )
        }
        _records.value = records
    }

    /** The record for a page's browse id, when the page has been asked for as a whole. */
    internal fun recordOf(browseId: String, scope: DesktopPlaylistPinScope? = null): DesktopPlaylistDownload? =
        _records.value.firstOrNull { it.id == browseId && it.isVisibleToSpotify(scope) }

    internal fun migrateSpotifyOwner(binding: DesktopSpotifyPinBinding) {
        synchronized(lock) {
            val current = _records.value
            val migrated = migrateSpotifyDownloadOwner(current, binding)
            if (migrated != current) save(migrated)
        }
    }

    /** Save the listing and hydrate retained rows from the current song downloads. */
    fun remember(
        collection: DesktopCollection,
        downloaded: List<Song>,
        pinOwner: String? = null,
    ): DesktopPlaylistDownload {
        val now = System.currentTimeMillis()
        val record: DesktopPlaylistDownload = synchronized(lock) {
            val existing = _records.value.firstOrNull {
                it.sameRecord(collection.browseId, pinOwner) && (pinOwner == null || it.pinOwner == pinOwner)
            }
            val snapshot = playlistDownloadSnapshot(collection, existing?.songs.orEmpty(), downloaded)
            val merged = DesktopPlaylistDownload(
                id = collection.browseId,
                title = collection.title,
                subtitle = collection.subtitle,
                thumbnailUrl = collection.thumbnailUrl,
                playlist = collection.type == BrowseType.PLAYLIST,
                songs = snapshot,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
                pinOwner = pinOwner,
            )
            save(_records.value.filterNot { it.sameRecord(merged.id, pinOwner) } + merged)
            merged
        }
        return record
    }

    /**
     * A file landed for [saved]'s id: every record holding that song takes the
     * saved copy, so its snapshot can play offline without asking the library.
     */
    fun hydrate(saved: Song) {
        synchronized(lock) {
            val records = _records.value
            var touched = false
            val updated = records.map { record ->
                if (record.songs.none { it.videoId == saved.videoId }) {
                    record
                } else {
                    touched = true
                    record.copy(
                        songs = record.songs.map { song ->
                            if (song.videoId == saved.videoId) song.withDownloadedFile(saved) else song
                        },
                    )
                }
            }
            if (touched) save(updated)
        }
    }

    /**
     * The record is thrown away. The answer is the snapshot's songs no other
     * record claims — the caller deletes their files and library records; a
     * song two playlists share, or one saved on its own, stays.
     */
    fun forget(id: String, pinOwner: String? = null): List<Song> {
        synchronized(lock) {
            val record = _records.value.firstOrNull { it.sameRecord(id, pinOwner) }
                ?: return emptyList()
            val rest = _records.value.filterNot { it.sameRecord(id, pinOwner) }
            save(rest)
            return songsUnclaimedBy(record.songs, rest)
        }
    }
}

internal fun DesktopPlaylistDownload.isVisibleToSpotify(scope: DesktopPlaylistPinScope?): Boolean =
    !isSpotifyLikedPlaylist(id) || (scope != null && pinOwner == scope.downloadOwner)

private fun DesktopPlaylistDownload.sameRecord(browseId: String, owner: String?): Boolean =
    id == browseId && (!isSpotifyLikedPlaylist(browseId) || pinOwner == owner)

internal fun migrateSpotifyDownloadOwner(
    records: List<DesktopPlaylistDownload>,
    binding: DesktopSpotifyPinBinding,
): List<DesktopPlaylistDownload> {
    val previous = records.firstOrNull {
        isSpotifyLikedPlaylist(it.id) && it.pinOwner == binding.legacy.downloadOwner
    } ?: return records
    val stable = records.firstOrNull { it.sameRecord(previous.id, binding.account.downloadOwner) }
    val migrated = if (stable == null) previous.copy(pinOwner = binding.account.downloadOwner) else {
        stable.copy(
            songs = mergedSnapshot(previous.songs, stable.songs),
            createdAt = minOf(previous.createdAt, stable.createdAt),
            updatedAt = maxOf(previous.updatedAt, stable.updatedAt),
        )
    }
    return records.mapNotNull {
        when {
            it === previous -> if (stable == null) migrated else null
            it === stable -> migrated
            else -> it
        }
    }
}

private fun Song.withDownloadedFile(downloaded: Song): Song = copy(
    localUri = downloaded.localUri,
    localPath = downloaded.localPath,
    downloadFormat = downloaded.downloadFormat,
    localDateAddedSeconds = downloaded.localDateAddedSeconds,
    localDateModifiedSeconds = downloaded.localDateModifiedSeconds,
)

/** Replace membership only with a proven live playlist listing. */
internal fun DesktopCollection.replacesDownloadMembership(): Boolean =
    type == BrowseType.PLAYLIST && !loading && !savedDownloadSnapshot &&
        initialPageComplete && continuation == null &&
        songs.none { it.videoId.startsWith(SPOTIFY_PENDING_PREFIX) }

internal fun playlistDownloadSnapshot(
    listing: DesktopCollection,
    existing: List<Song>,
    downloaded: List<Song>,
): List<Song> {
    val rows = when {
        listing.replacesDownloadMembership() -> listing.songs
        listing.savedDownloadSnapshot || listing.type == BrowseType.PLAYLIST -> existing
        else -> mergedSnapshot(existing, listing.songs)
    }
    val files = downloaded.associateBy(Song::videoId)
    return rows.map { song -> files[song.videoId]?.let(song::withDownloadedFile) ?: song }
}

internal fun mergedSnapshot(existing: List<Song>, fresh: List<Song>): List<Song> {
    val freshIds = fresh.mapTo(HashSet(), Song::videoId)
    return fresh + existing.filter { it.videoId !in freshIds }
}

/**
 * Downloadable songs in [snapshot] that are neither saved nor in the queue.
 * Unavailable Spotify entries still count toward the listing's membership.
 */
internal fun tracksMissingOffline(
    snapshot: List<Song>,
    downloadedIds: Set<String>,
    activeIds: Set<String>,
): List<Song> = snapshot.filter { song ->
    song.unresolvedSpotifyTrack() == null && song.localUri == null && song.localPath == null &&
        song.videoId !in downloadedIds && song.videoId !in activeIds
}.distinctBy(Song::videoId)

internal data class PlaylistDownloadDelta(
    val missing: List<Song>,
    val toEnqueue: List<Song>,
)

internal fun playlistDownloadDelta(
    snapshot: List<Song>,
    downloadedIds: Set<String>,
    activeIds: Set<String>,
    enqueue: Boolean,
): PlaylistDownloadDelta {
    val missing = tracksMissingOffline(snapshot, downloadedIds, activeIds)
    return PlaylistDownloadDelta(missing, if (enqueue) missing else emptyList())
}

/** The snapshot's songs no other record claims — theirs to delete when the record goes. */
internal fun songsUnclaimedBy(
    snapshot: List<Song>,
    otherRecords: List<DesktopPlaylistDownload>,
): List<Song> {
    val claimed = otherRecords.flatMapTo(HashSet()) { record -> record.songs.map(Song::videoId) }
    return snapshot.filter { it.unresolvedSpotifyTrack() == null && it.videoId !in claimed }
        .distinctBy(Song::videoId)
}

/** The record back as a page — the offline copy of the collection it was asked for. */
internal fun DesktopPlaylistDownload.toCollection(): DesktopCollection = DesktopCollection(
    browseId = id,
    title = title,
    subtitle = subtitle,
    thumbnailUrl = thumbnailUrl,
    type = if (playlist) BrowseType.PLAYLIST else BrowseType.ALBUM,
    songs = songs,
    savedDownloadSnapshot = true,
)

/** The record as a loading placeholder for [DesktopApp.openCollection]. */
internal fun DesktopPlaylistDownload.toBrowseItem(): BrowseItem = BrowseItem(
    browseId = id,
    title = title,
    subtitle = subtitle,
    thumbnailUrl = thumbnailUrl,
    type = if (playlist) BrowseType.PLAYLIST else BrowseType.ALBUM,
)

/** How far a record has come — the arithmetic the Downloads row and the page chip agree on. */
data class DesktopPlaylistDownloadProgress(
    val total: Int,
    val done: Int,
    val active: Int,
) {
    /** Nothing left to ask for: every song the record holds is on disk. */
    val complete: Boolean get() = done >= total
    /** Asked for and not finished — the row shows its progress, not a still state. */
    val downloading: Boolean get() = active > 0 && !complete
}

internal fun offlineProgress(
    snapshot: List<Song>,
    downloadedIds: Set<String>,
    activeIds: Set<String>,
): DesktopPlaylistDownloadProgress {
    fun isDownloaded(song: Song): Boolean =
        song.localUri != null || song.localPath != null || song.videoId in downloadedIds
    val done = snapshot.count(::isDownloaded)
    val active = snapshot.count { it.videoId in activeIds && !isDownloaded(it) }
    return DesktopPlaylistDownloadProgress(
        total = snapshot.size,
        done = done,
        active = active,
    )
}

/**
 * How far a download has come, as the fraction a determinate bar reads — the
 * in-flight songs count toward it (they are on their way, not waiting), it
 * never passes the whole, and a record with nothing in it sits at zero.
 */
internal val DesktopPlaylistDownloadProgress.fraction: Float
    get() = if (total <= 0) 0f else (done + active).coerceIn(0, total).toFloat() / total

internal data class DesktopCollectionDownloadStatus(
    val progress: DesktopPlaylistDownloadProgress,
    val listingComplete: Boolean,
    val savedSnapshot: Boolean,
    val unavailable: Int,
    val matching: Int,
) {
    val label: String get() = when {
        progress.downloading -> "Downloading"
        listingComplete && progress.complete -> "Downloaded"
        else -> "Download remaining"
    }

    val description: String get() = buildList {
        if (savedSnapshot) add("Saved offline snapshot")
        if (listingComplete) add("${progress.done} of ${progress.total} downloaded")
        else add("${progress.done} downloaded · listing incomplete")
        if (progress.active > 0) add("${progress.active} in progress")
        if (unavailable > 0) add("$unavailable unavailable")
        if (matching > 0) add("$matching matching")
    }.joinToString(" · ")
}

internal fun DesktopCollection.downloadStatus(
    downloadedIds: Set<String>,
    activeIds: Set<String>,
): DesktopCollectionDownloadStatus = DesktopCollectionDownloadStatus(
    progress = offlineProgress(songs, downloadedIds, activeIds),
    listingComplete = initialPageComplete && continuation == null,
    savedSnapshot = savedDownloadSnapshot,
    unavailable = songs.count { it.videoId.startsWith(SPOTIFY_MISSING_PREFIX) },
    matching = songs.count { it.videoId.startsWith(SPOTIFY_PENDING_PREFIX) },
)

internal fun DesktopPlaylistDownload.toPreferenceLine(): String = listOf(
    encode(id),
    encode(title),
    encode(subtitle),
    encode(thumbnailUrl.orEmpty()),
    encode(playlist.toString()),
    encode(createdAt.toString()),
    encode(updatedAt.toString()),
    songs.joinToString(";") { song -> encodeSongLine(song) },
    encode(pinOwner.orEmpty()),
).joinToString("#")

internal fun decodeRecord(value: String): DesktopPlaylistDownload? {
    // Only the seven header fields are base64; the eighth is the songs string itself —
    // its song lines are base64 joined by ';' and '|', and '#' never appears in either.
    val parts = value.split("#")
    if (parts.size < 8) return null
    val header = parts.take(7).map(::decode)
    if (header[0].isBlank()) return null
    val songs = parts[7].split(";").filter(String::isNotBlank).mapNotNull(::decodeSongLine)
    return DesktopPlaylistDownload(
        id = header[0],
        title = header[1],
        subtitle = header[2],
        thumbnailUrl = header[3].ifBlank { null },
        playlist = header[4].toBooleanStrictOrNull() ?: true,
        createdAt = header[5].toLongOrNull() ?: 0L,
        updatedAt = header[6].toLongOrNull() ?: 0L,
        songs = songs,
        pinOwner = parts.getOrNull(8)?.let(::decode)?.ifBlank { null },
    )
}

internal fun encodeSongLine(song: Song): String = listOf(
    song.videoId,
    song.title,
    song.artist,
    song.thumbnailUrl.orEmpty(),
    song.durationText.orEmpty(),
    song.artistId.orEmpty(),
    song.albumId.orEmpty(),
    song.albumName.orEmpty(),
    song.localUri.orEmpty(),
    song.localPath.orEmpty(),
    song.isVideo.toString(),
    song.isVideoOrigin.toString(),
    song.setVideoId.orEmpty(),
    song.fromAutoplay.toString(),
    song.localDateAddedSeconds?.toString().orEmpty(),
    song.localDateModifiedSeconds?.toString().orEmpty(),
    song.sourceQuality.orEmpty(),
    song.isExplicit?.toString().orEmpty(),
    song.artists.joinToString(",") { "${encode(it.name)}:${encode(it.browseId.orEmpty())}" },
).joinToString("|", transform = ::encode)

internal fun decodeSongLine(value: String): Song? {
    val fields = value.split("|").map(::decode)
    if (fields.size < 10 || fields[0].isBlank()) return null
    val isVideo = fields.getOrNull(10)?.toBooleanStrictOrNull() ?: false
    return Song(
        videoId = fields[0],
        title = fields[1],
        artist = fields[2],
        thumbnailUrl = fields[3].ifBlank { null },
        durationText = fields[4].ifBlank { null },
        artistId = fields[5].ifBlank { null },
        albumId = fields[6].ifBlank { null },
        albumName = fields[7].ifBlank { null },
        localUri = fields[8].ifBlank { null },
        localPath = fields[9].ifBlank { null },
        isVideo = isVideo,
        isVideoOrigin = fields.getOrNull(11)?.toBooleanStrictOrNull() ?: isVideo,
        setVideoId = fields.getOrNull(12)?.ifBlank { null },
        fromAutoplay = fields.getOrNull(13)?.toBooleanStrictOrNull() ?: false,
        localDateAddedSeconds = fields.getOrNull(14)?.toLongOrNull(),
        localDateModifiedSeconds = fields.getOrNull(15)?.toLongOrNull(),
        sourceQuality = fields.getOrNull(16)?.ifBlank { null },
        isExplicit = fields.getOrNull(17)?.toBooleanStrictOrNull(),
        artists = fields.getOrNull(18).orEmpty().split(',').mapNotNull { credit ->
            val name = decode(credit.substringBefore(':')).takeIf(String::isNotBlank) ?: return@mapNotNull null
            ArtistRef(name, decode(credit.substringAfter(':', "")).ifBlank { null })
        },
    )
}

private fun encode(value: String): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(StandardCharsets.UTF_8))

private fun decode(value: String): String =
    runCatching { String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8) }.getOrDefault("")
