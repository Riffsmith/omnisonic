package app.omnisonic.core.data.sync

import app.omnisonic.core.data.DatabaseTestBase
import app.omnisonic.core.data.db.entity.AlbumEntity
import app.omnisonic.core.data.db.entity.ArtistEntity
import app.omnisonic.core.data.db.entity.SongEntity
import app.omnisonic.core.data.db.entity.SyncStatusEntity
import app.omnisonic.core.data.json.JsonText
import app.omnisonic.core.data.network.NetworkMonitor
import app.omnisonic.core.data.network.NetworkState
import app.omnisonic.core.data.network.ProviderStatusTracker
import app.omnisonic.provider.api.AlbumListType
import app.omnisonic.provider.api.AllowAllRunGate
import app.omnisonic.provider.api.MediaProvider
import app.omnisonic.provider.api.ProviderAlbum
import app.omnisonic.provider.api.ProviderAlbumDetails
import app.omnisonic.provider.api.ProviderAlbumRequest
import app.omnisonic.provider.api.ProviderArtist
import app.omnisonic.provider.api.ProviderAuthException
import app.omnisonic.provider.api.ProviderBookmark
import app.omnisonic.provider.api.ProviderCapabilities
import app.omnisonic.provider.api.ProviderRunGate
import app.omnisonic.provider.api.ProviderStatus
import app.omnisonic.provider.api.ProviderTraits
import app.omnisonic.provider.api.ProviderDirectory
import app.omnisonic.provider.api.ProviderGenre
import app.omnisonic.provider.api.ProviderMediaType
import app.omnisonic.provider.api.ProviderPlaylist
import app.omnisonic.provider.api.ProviderPlaylistEntry
import app.omnisonic.provider.api.ProviderPlaylistSummary
import app.omnisonic.provider.api.ProviderRadio
import app.omnisonic.provider.api.ProviderSong
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class FakeMediaProvider : MediaProvider {

    val artists = mutableListOf<ProviderArtist>()
    val albumPages = mutableMapOf<Int, List<ProviderAlbum>>()
    val requestedOffsets = mutableListOf<Int>()
    val albumDetails = mutableMapOf<String, ProviderAlbumDetails>()
    val directories = mutableMapOf<String, ProviderDirectory>()
    val genres = mutableListOf<ProviderGenre>()
    val radios = mutableListOf<ProviderRadio>()
    val playlists = mutableListOf<ProviderPlaylistSummary>()
    val playlistDetails = mutableMapOf<String, ProviderPlaylist>()
    val bookmarks = mutableListOf<ProviderBookmark>()
    var albumFetchCount = 0

    override suspend fun probe(): ProviderCapabilities = ProviderCapabilities()

    override suspend fun listArtists(): List<ProviderArtist> = artists.toList()

    override suspend fun browseDirectory(externalId: String): ProviderDirectory =
        directories.getValue(externalId)

    override suspend fun getAlbum(albumExternalId: String): ProviderAlbumDetails? {
        albumFetchCount += 1
        return albumDetails[albumExternalId]
    }

    override suspend fun songDetails(externalId: String): ProviderSong? = null

    override suspend fun listAlbums(request: ProviderAlbumRequest): List<ProviderAlbum> {
        requestedOffsets += request.offset
        return albumPages[request.offset].orEmpty()
    }

    override suspend fun listGenres(): List<ProviderGenre> = genres.toList()

    override suspend fun listRadios(): List<ProviderRadio> = radios.toList()

    override suspend fun listPlaylists(): List<ProviderPlaylistSummary> = playlists.toList()

    override suspend fun getPlaylist(playlistExternalId: String): ProviderPlaylist? = playlistDetails[playlistExternalId]

    override suspend fun listBookmarks(): List<ProviderBookmark> = bookmarks.toList()

    override suspend fun searchArtists(query: String, offset: Int, count: Int): List<ProviderArtist> = emptyList()

    override suspend fun searchAlbums(query: String, offset: Int, count: Int): List<ProviderAlbum> = emptyList()

    override suspend fun searchSongs(query: String, offset: Int, count: Int): List<ProviderSong> = emptyList()

    override fun streamUrl(externalId: String, maxBitRateKbps: Int?, format: String?): String? = null

    override fun coverArtUrl(imageId: String?, sizePx: Int?): String? = null

    override fun downloadUrl(externalId: String, maxBitRateKbps: Int?, format: String?): String? = null

    override suspend fun submitPlays(externalId: String, timestamps: List<Long>): Int = timestamps.size

    override suspend fun sendNowPlaying(externalId: String, playedMs: Long): Boolean = false

    override suspend fun setFavorite(mediaType: ProviderMediaType, externalId: String, favorite: Boolean): Boolean = false

    override suspend fun setUserRating(mediaType: ProviderMediaType, externalId: String, rating: Int): Boolean = false

    override suspend fun saveBookmark(externalId: String, positionMs: Long): Boolean = false

    override suspend fun deleteBookmark(externalId: String): Boolean = false

    override suspend fun similarSongs(externalId: String, count: Int): List<ProviderSong> = emptyList()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubsonicLibrarySyncerTest : DatabaseTestBase() {

    private class AlwaysOnlineMonitor : NetworkMonitor {
        override fun current(): NetworkState = NetworkState(connected = true, wifi = true)
    }

    private fun syncer(
        provider: MediaProvider,
        nowMs: () -> Long = { 7_000L },
        traits: ProviderTraits = ProviderTraits(),
        runGate: ProviderRunGate = AllowAllRunGate,
        onAuthFailed: suspend (Long) -> Unit = {},
        onAuthSucceeded: suspend (Long) -> Unit = {},
        onProgress: (LibrarySyncProgress) -> Unit = {},
    ) = SubsonicLibrarySyncer(
        db,
        provider,
        providerId = 1L,
        traits = traits,
        runGate = runGate,
        nowMs = nowMs,
        onAuthFailed = onAuthFailed,
        onAuthSucceeded = onAuthSucceeded,
        onProgress = onProgress,
    )

    private fun statusTracker() = ProviderStatusTracker(db, AlwaysOnlineMonitor())

    @Test
    fun `cancelling the sync records no failed sync status`() = runDbTest {
        newProvider(id = 1)
        val hangingProvider = object : MediaProvider by FakeMediaProvider() {
            override suspend fun listArtists(): List<ProviderArtist> = awaitCancellation()
        }
        coroutineScope {
            val job = launch { syncer(hangingProvider).runFullSync() }

            job.cancelAndJoin()

            assertThat(syncStatusDao.selectByProvider(1)).isNull()
        }
    }

    @Test
    fun `offline run gate blocks the sync before any read or write`() = runDbTest {
        newProvider(id = 1)
        val outcome = syncer(
            FakeMediaProvider(),
            runGate = ProviderRunGate { ProviderStatus.OFFLINE },
        ).runFullSync()

        assertThat(outcome.blockedBy).isEqualTo(ProviderStatus.OFFLINE)
        assertThat(outcome.albumsProcessed).isEqualTo(0)
        assertThat(syncStatusDao.selectByProvider(1)).isNull()
        assertThat(artistDao.selectAll()).isEmpty()
    }

    @Test
    fun `needs-wifi run gate blocks the sync with a typed status`() = runDbTest {
        newProvider(id = 1)
        val outcome = syncer(
            FakeMediaProvider(),
            runGate = ProviderRunGate { ProviderStatus.NEEDS_WIFI },
        ).runDiffSync()

        assertThat(outcome.blockedBy).isEqualTo(ProviderStatus.NEEDS_WIFI)
        assertThat(syncStatusDao.selectByProvider(1)).isNull()
    }

    @Test
    fun `providers without library sync skip politely`() = runDbTest {
        newProvider(id = 1)
        val outcome = syncer(
            FakeMediaProvider(),
            traits = ProviderTraits(hasLibrarySync = false),
        ).runFullSync()

        assertThat(outcome.skippedNoLibrarySync).isTrue()
        assertThat(outcome.blockedBy).isNull()
        assertThat(outcome.albumsProcessed).isEqualTo(0)
        assertThat(syncStatusDao.selectByProvider(1)).isNull()
        assertThat(artistDao.selectAll()).isEmpty()
    }

    @Test
    fun `full sync merges server fields while preserving local playback state`() = runDbTest {
        newProvider(id = 1)
        artistDao.upsert(
            ArtistEntity(
                id = 10, providerId = 1, externalId = "art-1", title = "Old name",
                playCount = 5, isFavorite = true, favoriteAt = 111, updatedAt = 1_000,
            ),
        )
        albumDao.upsert(
            AlbumEntity(
                id = 20, providerId = 1, externalId = "alb-1", title = "Old title",
                playCount = 3, userRating = 4, updatedAt = 1_000,
            ),
        )
        songDao.upsert(
            SongEntity(
                id = 30, providerId = 1, externalId = "song-1", albumId = 20, title = "Old song title",
                playCount = 7, userRating = 4, isFavorite = true, favoriteAt = 222,
                resumeMs = 1_000, replayGainTrack = -1.5, windowStartMs = 500,
                sampleRate = 44_100, updatedAt = 1_000,
            ),
        )
        songDao.upsert(
            SongEntity(
                id = 31, providerId = 1, externalId = "song-3", albumId = 20, title = "Unbookmarked",
                // Stamped by an earlier sync run so this run's prune sees it as vanished.
                resumeMs = 9_000, lastSeenSyncId = 1, updatedAt = 1_000,
            ),
        )

        val provider = FakeMediaProvider().apply {
            artists += ProviderArtist(externalId = "art-1", title = "Alpha", albumCount = 2, songCount = 5)
            albumPages[0] = listOf(
                ProviderAlbum(externalId = "alb-1", title = "Nik", artistExternalId = "art-1",
                    artistName = "Alpha", year = 1980, songCount = 2, genres = listOf("rock"), createdAtMs = 1_000),
            )
            albumDetails["alb-1"] = ProviderAlbumDetails(
                album = albumPages.getValue(0).single(),
                songs = listOf(
                    ProviderSong(externalId = "song-1", title = "Bodhisattva", artistExternalId = "art-1",
                        artistName = "Alpha", trackNo = 1, discNo = 1, year = 1973, genre = "rock",
                        durationMs = 191_000, filePath = "sd/b.flac", codec = "flac", bitrateKbps = 1000),
                    ProviderSong(externalId = "song-2", title = "Rikki", artistExternalId = "art-1",
                        trackNo = 2, durationMs = 260_000, filePath = "sd/r.flac", codec = "flac"),
                ),
            )
            genres += ProviderGenre(externalId = "rock", songCount = 9, albumCount = 2)
            radios += ProviderRadio(externalId = "radio-1", name = "Jazz 24", streamUrl = "https://j.example/s")
            playlists += ProviderPlaylistSummary(externalId = "pl-1", name = "Fireside", songCount = 1)
            playlistDetails["pl-1"] = ProviderPlaylist(
                summary = ProviderPlaylistSummary(externalId = "pl-1", name = "Fireside", songCount = 1),
                entries = listOf(
                    ProviderPlaylistEntry(externalId = "song-1", title = "Bodhisattva", durationMs = 191_000),
                ),
            )
            bookmarks += ProviderBookmark(entryExternalId = "song-1", positionMs = 42_000)
        }

        val outcome = syncer(provider).runFullSync()

        assertThat(outcome.albumsProcessed).isEqualTo(1)
        val artist = artistDao.selectByProviderAndExternal(1, "art-1")!!
        assertThat(artist.id).isEqualTo(10)
        assertThat(artist.title).isEqualTo("Alpha")
        assertThat(artist.albumCount).isEqualTo(2)
        assertThat(artist.playCount).isEqualTo(5)
        assertThat(artist.isFavorite).isTrue()

        val album = albumDao.selectByProviderAndExternal(1, "alb-1")!!
        assertThat(album.id).isEqualTo(20)
        assertThat(album.title).isEqualTo("Nik")
        assertThat(album.genresJson?.let { JsonText.decodeStringList(it) }).containsExactly("rock")
        assertThat(album.playCount).isEqualTo(3)
        assertThat(album.userRating).isEqualTo(4)

        val song1 = songDao.selectByProviderAndExternal(1, "song-1")!!
        assertThat(song1.id).isEqualTo(30)
        assertThat(song1.title).isEqualTo("Bodhisattva")
        assertThat(song1.albumId).isEqualTo(20)
        assertThat(song1.playCount).isEqualTo(7)
        assertThat(song1.userRating).isEqualTo(4)
        assertThat(song1.isFavorite).isTrue()
        // The server bookmark carries no timestamp, so the local resume state wins.
        assertThat(song1.resumeMs).isEqualTo(1_000)
        assertThat(song1.replayGainTrack).isEqualTo(-1.5)
        assertThat(song1.windowStartMs).isEqualTo(500)
        assertThat(song1.sampleRate).isEqualTo(44_100)
        assertThat(song1.codec).isEqualTo("flac")
        assertThat(song1.bitrateKbps).isEqualTo(1000)
        assertThat(song1.genresJson?.let { JsonText.decodeStringList(it) }).containsExactly("rock")

        val song2 = songDao.selectByProviderAndExternal(1, "song-2")!!
        assertThat(song2.albumId).isEqualTo(20)
        assertThat(song2.trackNo).isEqualTo(2)
        // song-3 is no longer on the server; its local resume point tombstones
        // it instead of letting the prune delete it (D-9).
        val song3 = songDao.selectByProviderAndExternal(1, "song-3")!!
        assertThat(song3.missingOnServer).isTrue()
        assertThat(song3.resumeMs).isEqualTo(9_000)

        assertThat(songArtistDao.selectBySong(30).single().artistId).isEqualTo(10)
        assertThat(albumArtistDao.selectByAlbum(20).single().artistId).isEqualTo(10)

        val playlist = playlistDao.selectByProvider(1).single()
        assertThat(playlist.title).isEqualTo("Fireside")
        assertThat(playlist.entryCount).isEqualTo(1)
        val entry = playlistEntryDao.selectByPlaylist(playlist.id).single()
        assertThat(entry.position).isEqualTo(0)
        assertThat(entry.songId).isEqualTo(30)

        assertThat(genreDao.selectByProvider(1).single().songCount).isEqualTo(9)
        assertThat(internetRadioDao.selectByProvider(1).single().streamUrl).isEqualTo("https://j.example/s")

        val status = syncStatusDao.selectByProvider(1)!!
        assertThat(status.lastSyncResult).isEqualTo(SubsonicLibrarySyncer.RESULT_OK)
        assertThat(status.lastFullSyncAt).isEqualTo(7_000)
        assertThat(status.lastSyncCount).isEqualTo(1)
    }

    @Test
    fun `diff sync processes only newer albums and stops at older pages`() = runDbTest {
        newProvider(id = 1)
        syncStatusDao.upsert(
            SyncStatusEntity(id = 0, providerId = 1, lastDiffSyncAt = 5_000, lastSyncResult = 1),
        )

        val provider = FakeMediaProvider().apply {
            albumPages[0] = listOf(
                ProviderAlbum(externalId = "alb-new", title = "Fresh", createdAtMs = 9_000),
                ProviderAlbum(externalId = "alb-old", title = "Stale", createdAtMs = 1_000),
            )
            albumDetails["alb-new"] = ProviderAlbumDetails(ProviderAlbum(externalId = "alb-new", title = "Fresh"))
            directories["alb-new"] = ProviderDirectory(externalId = "alb-new")
        }

        val outcome = syncer(provider).runDiffSync()

        assertThat(outcome.albumsProcessed).isEqualTo(1)
        assertThat(provider.requestedOffsets).containsExactly(0, 0)
        assertThat(albumDao.selectByProvider(1).map { it.externalId }).containsExactly("alb-new")

        val status = syncStatusDao.selectByProvider(1)!!
        assertThat(status.lastDiffSyncAt).isEqualTo(7_000)
        assertThat(status.lastSyncResult).isEqualTo(SubsonicLibrarySyncer.RESULT_OK)
    }

    @Test
    fun `diff sync uses the newest watermark when the full sync is older`() = runDbTest {
        newProvider(id = 1)
        syncStatusDao.upsert(
            SyncStatusEntity(
                id = 0,
                providerId = 1,
                lastFullSyncAt = 3_000,
                lastDiffSyncAt = 5_000,
                lastSyncResult = 1,
            ),
        )

        val provider = FakeMediaProvider().apply {
            albumPages[0] = listOf(
                ProviderAlbum(externalId = "alb-new", title = "Fresh", createdAtMs = 9_000),
                ProviderAlbum(externalId = "alb-mid", title = "Middle", createdAtMs = 4_000),
                ProviderAlbum(externalId = "alb-old", title = "Stale", createdAtMs = 1_000),
            )
            albumDetails["alb-new"] = ProviderAlbumDetails(ProviderAlbum(externalId = "alb-new", title = "Fresh"))
            directories["alb-new"] = ProviderDirectory(externalId = "alb-new")
        }

        val outcome = syncer(provider).runDiffSync()

        assertThat(outcome.albumsProcessed).isEqualTo(1)
        assertThat(albumDao.selectByProvider(1).map { it.externalId }).containsExactly("alb-new")
    }

    @Test
    fun `diff sync with no prior watermark walks everything like a full sync`() = runDbTest {
        newProvider(id = 1)
        val provider = FakeMediaProvider().apply {
            albumPages[0] = listOf(
                ProviderAlbum(externalId = "alb-a", title = "A", createdAtMs = 1),
                ProviderAlbum(externalId = "alb-b", title = "B", createdAtMs = 2),
            )
            albumDetails["alb-a"] = ProviderAlbumDetails(ProviderAlbum(externalId = "alb-a", title = "A"))
            albumDetails["alb-b"] = ProviderAlbumDetails(ProviderAlbum(externalId = "alb-b", title = "B"))
            directories["alb-a"] = ProviderDirectory(externalId = "alb-a")
            directories["alb-b"] = ProviderDirectory(externalId = "alb-b")
        }

        val outcome = syncer(provider).runDiffSync()

        assertThat(outcome.albumsProcessed).isEqualTo(2)
        assertThat(provider.requestedOffsets).containsExactly(0)
        assertThat(albumDao.selectByProvider(1)).hasSize(2)
    }

    @Test
    fun `failed sync records failure status and rethrows`() = runDbTest {
        newProvider(id = 1)
        val provider = FakeMediaProvider()
        val failing = object : MediaProvider by provider {
            override suspend fun listArtists(): List<app.omnisonic.provider.api.ProviderArtist> =
                throw IllegalStateException("boom")
        }

        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking { syncer(failing).runFullSync() }
        }

        val status = syncStatusDao.selectByProvider(1)!!
        assertThat(status.lastSyncResult).isEqualTo(SubsonicLibrarySyncer.RESULT_FAILED)
        assertThat(status.lastSyncMessage).isEqualTo("boom")
        assertThat(status.lastFullSyncAt).isNull()
    }

    @Test
    fun `auth failure marks the provider auth failed and rethrows`() = runDbTest {
        newProvider(id = 1)
        val tracker = statusTracker()
        val failing = object : MediaProvider by FakeMediaProvider() {
            override suspend fun listArtists(): List<ProviderArtist> =
                throw ProviderAuthException("code=40 Wrong username or password")
        }

        assertThrows(ProviderAuthException::class.java) {
            kotlinx.coroutines.runBlocking {
                syncer(
                    failing,
                    onAuthFailed = tracker::markAuthFailed,
                    onAuthSucceeded = tracker::clearAuthFailed,
                ).runFullSync()
            }
        }

        assertThat(tracker.check(1)).isEqualTo(ProviderStatus.AUTH_FAILED)
    }

    @Test
    fun `successful sync clears a prior auth failure`() = runDbTest {
        newProvider(id = 1)
        val tracker = statusTracker()
        tracker.markAuthFailed(1)
        assertThat(tracker.check(1)).isEqualTo(ProviderStatus.AUTH_FAILED)

        syncer(
            FakeMediaProvider(),
            onAuthFailed = tracker::markAuthFailed,
            onAuthSucceeded = tracker::clearAuthFailed,
        ).runFullSync()

        assertThat(tracker.check(1)).isEqualTo(ProviderStatus.OK)
    }

    @Test
    fun `generic sync failure does not mark auth failed`() = runDbTest {
        newProvider(id = 1)
        val tracker = statusTracker()
        val failing = object : MediaProvider by FakeMediaProvider() {
            override suspend fun listArtists(): List<ProviderArtist> =
                throw IllegalStateException("network outage")
        }

        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking {
                syncer(
                    failing,
                    onAuthFailed = tracker::markAuthFailed,
                    onAuthSucceeded = tracker::clearAuthFailed,
                ).runFullSync()
            }
        }

        assertThat(tracker.check(1)).isEqualTo(ProviderStatus.OK)
    }

    @Test
    fun `full sync pages until the server returns a short page`() = runDbTest {
        newProvider(id = 1)
        val pageSize = ProviderAlbumRequest.DEFAULT_PAGE_SIZE
        val pageOne = (0 until pageSize).map { index ->
            ProviderAlbum(externalId = "alb-$index", title = "Album $index")
        }
        val provider = FakeMediaProvider().apply {
            albumPages[0] = pageOne
            albumPages[pageSize] = listOf(ProviderAlbum(externalId = "alb-last", title = "Last"))
            pageOne.forEach { album ->
                albumDetails[album.externalId] = ProviderAlbumDetails(album)
                directories[album.externalId] = ProviderDirectory(externalId = album.externalId)
            }
            albumDetails["alb-last"] = ProviderAlbumDetails(ProviderAlbum(externalId = "alb-last", title = "Last"))
            directories["alb-last"] = ProviderDirectory(externalId = "alb-last")
        }

        val outcome = syncer(provider).runFullSync()

        assertThat(outcome.albumsProcessed).isEqualTo(pageSize + 1)
        assertThat(provider.requestedOffsets).containsExactly(0, pageSize)
        assertThat(albumDao.selectByProvider(1)).hasSize(pageSize + 1)
        // One getAlbum per album, never two requests per album.
        assertThat(provider.albumFetchCount).isEqualTo(pageSize + 1)
    }

    @Test
    fun `sync computes romanized titles and sort keys`() = runDbTest {
        newProvider(id = 1)
        val provider = FakeMediaProvider().apply {
            artists += ProviderArtist(externalId = "art-1", title = "Björk")
            albumPages[0] = listOf(ProviderAlbum(externalId = "alb-1", title = "Björk Greatest"))
            albumDetails["alb-1"] = ProviderAlbumDetails(
                album = ProviderAlbum(externalId = "alb-1", title = "Björk Greatest"),
                songs = listOf(ProviderSong(externalId = "song-1", title = "Jöhansson")),
            )
        }

        syncer(provider).runFullSync()

        val artist = artistDao.selectByProviderAndExternal(1, "art-1")!!
        assertThat(artist.sortTitle).isEqualTo("bjork")
        val album = albumDao.selectByProviderAndExternal(1, "alb-1")!!
        assertThat(album.sortTitle).isEqualTo("bjork greatest")
        val song = songDao.selectByProviderAndExternal(1, "song-1")!!
        assertThat(song.sortTitle).isEqualTo("johansson")
    }

    @Test
    fun `full sync publishes ordered phases with per-album progress`() = runDbTest {
        newProvider(id = 1)
        val progress = mutableListOf<LibrarySyncProgress>()
        val provider = FakeMediaProvider().apply {
            albumPages[0] = listOf(
                ProviderAlbum(externalId = "alb-a", title = "A"),
                ProviderAlbum(externalId = "alb-b", title = "B"),
            )
            albumDetails["alb-a"] = ProviderAlbumDetails(ProviderAlbum(externalId = "alb-a", title = "A"))
            albumDetails["alb-b"] = ProviderAlbumDetails(ProviderAlbum(externalId = "alb-b", title = "B"))
        }

        syncer(provider, onProgress = progress::add).runFullSync()

        assertThat(progress.map { it.phase }).containsExactly(
            LibrarySyncPhase.ARTISTS,
            LibrarySyncPhase.ALBUMS_SONGS,
            LibrarySyncPhase.ALBUMS_SONGS,
            LibrarySyncPhase.ALBUMS_SONGS,
            LibrarySyncPhase.ALBUMS_SONGS,
            LibrarySyncPhase.GENRES,
            LibrarySyncPhase.RADIOS,
            LibrarySyncPhase.PLAYLISTS,
            LibrarySyncPhase.BOOKMARKS,
            LibrarySyncPhase.PRUNE,
            LibrarySyncPhase.DONE,
        ).inOrder()
        val albumSteps = progress.filter { it.phase == LibrarySyncPhase.ALBUMS_SONGS }
        assertThat(albumSteps.last().itemsDone).isEqualTo(2)
        assertThat(albumSteps.last().itemsTotal).isEqualTo(2)
        assertThat(albumSteps.last().fraction).isEqualTo(1f)
        val done = progress.last()
        assertThat(done.outcome).isEqualTo(LibrarySyncOutcome.COMPLETED)
        assertThat(done.finishedAt).isNotNull()
        assertThat(done.providerId).isEqualTo(1L)
    }

    @Test
    fun `blocked sync publishes a terminal blocked phase`() = runDbTest {
        newProvider(id = 1)
        val progress = mutableListOf<LibrarySyncProgress>()

        syncer(
            FakeMediaProvider(),
            runGate = ProviderRunGate { ProviderStatus.OFFLINE },
            onProgress = progress::add,
        ).runFullSync()

        assertThat(progress).hasSize(1)
        assertThat(progress.single().phase).isEqualTo(LibrarySyncPhase.BLOCKED)
        assertThat(progress.single().outcome).isEqualTo(LibrarySyncOutcome.BLOCKED)
        assertThat(progress.single().message).isEqualTo("blocked: OFFLINE")
    }

    @Test
    fun `failed sync publishes a terminal failed phase`() = runDbTest {
        newProvider(id = 1)
        val progress = mutableListOf<LibrarySyncProgress>()
        val failing = object : MediaProvider by FakeMediaProvider() {
            override suspend fun listArtists(): List<ProviderArtist> = throw IllegalStateException("boom")
        }

        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking {
                syncer(failing, onProgress = progress::add).runFullSync()
            }
        }

        val failed = progress.last()
        assertThat(failed.phase).isEqualTo(LibrarySyncPhase.FAILED)
        assertThat(failed.outcome).isEqualTo(LibrarySyncOutcome.FAILED)
        assertThat(failed.message).isEqualTo("boom")
    }
}
