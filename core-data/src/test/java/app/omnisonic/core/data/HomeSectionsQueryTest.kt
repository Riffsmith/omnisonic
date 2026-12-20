package app.omnisonic.core.data

import app.omnisonic.core.data.db.ProfileScope
import app.omnisonic.core.data.db.entity.AlbumEntity
import app.omnisonic.core.data.db.entity.SongEntity
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TODO 7a0 (D-111): the four Home section reads over the local catalog —
 * their entity type, ordering, deduplication, tie-breaks, cap and provider
 * scope. Seeded history/browse rows only; no provider client is involved.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeSectionsQueryTest : DatabaseTestBase() {

    @Test
    fun `recently played keeps one row per song at its latest play`() = runDbTest {
        playEventDao.recordPlay(1, "song-1", playedAtMs = 1_000, durationMs = 10)
        playEventDao.recordPlay(1, "song-1", playedAtMs = 5_000, durationMs = 10)
        playEventDao.recordPlay(1, "song-2", playedAtMs = 3_000, durationMs = 10)

        val rows = playEventDao.homeRecentPlayedSongs(ProfileScope.Unrestricted, limit = 10)

        assertThat(rows.map { it.externalId }).containsExactly("song-1", "song-2").inOrder()
        assertThat(rows.single { it.externalId == "song-1" }.playedAtMs).isEqualTo(5_000L)
        assertThat(rows).hasSize(2)
    }

    @Test
    fun `recently played orders equal timestamps by event id descending`() = runDbTest {
        playEventDao.recordPlay(1, "song-1", playedAtMs = 2_000, durationMs = 10)
        playEventDao.recordPlay(1, "song-2", playedAtMs = 2_000, durationMs = 10)

        val rows = playEventDao.homeRecentPlayedSongs(ProfileScope.Unrestricted, limit = 10)

        assertThat(rows.map { it.externalId }).containsExactly("song-2", "song-1").inOrder()
        assertThat(rows.map { it.eventId }).containsExactly(2L, 1L).inOrder()
    }

    @Test
    fun `recently played ignores skips and caps at the requested ten`() = runDbTest {
        repeat(12) { n ->
            playEventDao.recordPlay(1, "song-$n", playedAtMs = (n + 1) * 1_000L, durationMs = 10)
        }
        playEventDao.recordSkip(1, "skip-1", playedAtMs = 20_000, durationMs = 10)

        val rows = playEventDao.homeRecentPlayedSongs(ProfileScope.Unrestricted, limit = 10)

        assertThat(rows).hasSize(10)
        assertThat(rows.first().externalId).isEqualTo("song-11")
        assertThat(rows.map { it.externalId }).doesNotContain("skip-1")
    }

    @Test
    fun `recently played excludes a provider outside the scope`() = runDbTest {
        playEventDao.recordPlay(1, "song-1", playedAtMs = 1_000, durationMs = 10)
        playEventDao.recordPlay(2, "song-2", playedAtMs = 2_000, durationMs = 10)

        val rows = playEventDao.homeRecentPlayedSongs(
            ProfileScope(excludedProviderIds = listOf(2)),
            limit = 10,
        )

        assertThat(rows.map { it.externalId }).containsExactly("song-1")
        assertThat(rows.single().providerId).isEqualTo(1L)
    }

    @Test
    fun `recently played joins the song and album display columns`() = runDbTest {
        newProvider(1)
        val album = newAlbum(7, 1, title = "Neon Sky")
        songDao.upsert(
            SongEntity(
                id = 100,
                providerId = 1,
                externalId = "song-100",
                albumId = album.id,
                title = "Song A",
                displayArtist = "Artist A",
                imagePath = "img-1",
                updatedAt = 1_000,
            ),
        )
        playEventDao.recordPlay(1, "song-100", playedAtMs = 5_000, durationMs = 10)

        val row = playEventDao.homeRecentPlayedSongs(ProfileScope.Unrestricted, limit = 10).single()

        assertThat(row.songRowId).isEqualTo(100L)
        assertThat(row.title).isEqualTo("Song A")
        assertThat(row.displayArtist).isEqualTo("Artist A")
        assertThat(row.albumTitle).isEqualTo("Neon Sky")
        assertThat(row.imagePath).isEqualTo("img-1")
    }

    @Test
    fun `recently added orders by local row id and never by server updatedAt`() = runDbTest {
        newProvider(1)
        albumDao.upsert(
            AlbumEntity(
                id = 10,
                providerId = 1,
                externalId = "alb-10",
                title = "Inserted first",
                updatedAt = 9_000_000,
            ),
        )
        albumDao.upsert(
            AlbumEntity(
                id = 11,
                providerId = 1,
                externalId = "alb-11",
                title = "Inserted second",
                updatedAt = 1_000,
            ),
        )

        val rows = albumDao.homeRecentlyAddedAlbums(ProfileScope.Unrestricted, limit = 10)

        assertThat(rows.map { it.albumId }).containsExactly(11L, 10L).inOrder()
        assertThat(rows.map { it.title }).containsExactly("Inserted second", "Inserted first").inOrder()
    }

    @Test
    fun `recently added caps at ten and honors the provider scope`() = runDbTest {
        newProvider(1)
        newProvider(2)
        (10L..21L).forEach { id ->
            newAlbum(id, 1, title = "Album $id")
        }
        newAlbum(100, 2, title = "Other provider")

        val capped = albumDao.homeRecentlyAddedAlbums(ProfileScope.Unrestricted, limit = 10)
        val scoped = albumDao.homeRecentlyAddedAlbums(
            ProfileScope(excludedProviderIds = listOf(2)),
            limit = 10,
        )

        assertThat(capped).hasSize(10)
        assertThat(capped.first().albumId).isEqualTo(100L)
        assertThat(scoped).hasSize(10)
        assertThat(scoped.first().albumId).isEqualTo(21L)
        assertThat(scoped.map { it.providerId }).doesNotContain(2L)
    }

    @Test
    fun `most played orders by count then last played then id and omits unplayed`() = runDbTest {
        newProvider(1)
        albumDao.upsert(AlbumEntity(id = 20, providerId = 1, externalId = "a20", title = "Count 3 early", playCount = 3, lastPlayed = 100, updatedAt = 1_000))
        albumDao.upsert(AlbumEntity(id = 21, providerId = 1, externalId = "a21", title = "Count 3 late", playCount = 3, lastPlayed = 200, updatedAt = 1_000))
        albumDao.upsert(AlbumEntity(id = 22, providerId = 1, externalId = "a22", title = "Never last played", playCount = 5, lastPlayed = null, updatedAt = 1_000))
        albumDao.upsert(AlbumEntity(id = 23, providerId = 1, externalId = "a23", title = "Never played", playCount = 0, lastPlayed = 900, updatedAt = 1_000))
        albumDao.upsert(AlbumEntity(id = 24, providerId = 1, externalId = "a24", title = "Tie low id", playCount = 2, lastPlayed = 50, updatedAt = 1_000))
        albumDao.upsert(AlbumEntity(id = 25, providerId = 1, externalId = "a25", title = "Tie high id", playCount = 2, lastPlayed = 50, updatedAt = 1_000))

        val rows = albumDao.homeMostPlayedAlbums(ProfileScope.Unrestricted, limit = 10)

        assertThat(rows.map { it.albumId }).containsExactly(22L, 21L, 20L, 25L, 24L).inOrder()
        assertThat(rows.map { it.albumId }).doesNotContain(23L)
    }

    @Test
    fun `most played caps at ten rows`() = runDbTest {
        newProvider(1)
        (10L..21L).forEach { id ->
            albumDao.upsert(
                AlbumEntity(
                    id = id,
                    providerId = 1,
                    externalId = "alb-$id",
                    title = "Album $id",
                    playCount = (id - 9).toInt(),
                    lastPlayed = id * 100,
                    updatedAt = 1_000,
                ),
            )
        }

        val rows = albumDao.homeMostPlayedAlbums(ProfileScope.Unrestricted, limit = 10)

        assertThat(rows).hasSize(10)
        assertThat(rows.first().albumId).isEqualTo(21L)
        assertThat(rows.last().albumId).isEqualTo(12L)
    }

    @Test
    fun `favorite songs order favoriteAt with nulls last then id descending`() = runDbTest {
        newProvider(1)
        newSong(30, 1)
        newSong(31, 1)
        newSong(32, 1)
        songDao.upsert(
            SongEntity(
                id = 33,
                providerId = 1,
                externalId = "song-33",
                title = "No favorite stamp",
                isFavorite = true,
                favoriteAt = null,
                updatedAt = 1_000,
            ),
        )
        songDao.setFavorite(30, favorite = true, now = 1_000)
        songDao.setFavorite(31, favorite = true, now = 3_000)
        songDao.setFavorite(32, favorite = true, now = 2_000)

        val rows = songDao.homeFavoriteSongs(ProfileScope.Unrestricted, limit = 10)

        assertThat(rows.map { it.songRowId }).containsExactly(31L, 32L, 30L, 33L).inOrder()
        assertThat(rows.last().favoriteAt).isNull()
    }

    @Test
    fun `favorite songs exclude non-favorites and providers outside the scope`() = runDbTest {
        newProvider(1)
        newProvider(2)
        newSong(40, 1)
        newSong(41, 2)
        newSong(42, 1)
        songDao.setFavorite(40, favorite = true, now = 1_000)
        songDao.setFavorite(41, favorite = true, now = 2_000)

        val all = songDao.homeFavoriteSongs(ProfileScope.Unrestricted, limit = 10)
        val scoped = songDao.homeFavoriteSongs(
            ProfileScope(excludedProviderIds = listOf(2)),
            limit = 10,
        )

        assertThat(all.map { it.songRowId }).containsExactly(41L, 40L).inOrder()
        assertThat(scoped.map { it.songRowId }).containsExactly(40L)
        assertThat(scoped.map { it.songRowId }).doesNotContain(42L)
    }

    @Test
    fun `favorite rows resolve the album title through the songs to albums link`() = runDbTest {
        newProvider(1)
        val album = newAlbum(7, 1, title = "Neon Sky")
        newSong(50, 1, albumId = album.id, title = "Song A")
        songDao.setFavorite(50, favorite = true, now = 1_000)

        val row = songDao.homeFavoriteSongs(ProfileScope.Unrestricted, limit = 10).single()

        assertThat(row.title).isEqualTo("Song A")
        assertThat(row.albumTitle).isEqualTo("Neon Sky")
        assertThat(row.eventId).isNull()
        assertThat(row.playedAtMs).isNull()
    }
}
