package app.omnisonic.core.data

import app.omnisonic.core.data.db.ProfileScope
import app.omnisonic.core.data.db.entity.AlbumEntity
import app.omnisonic.core.data.db.entity.SongEntity
import app.omnisonic.core.data.home.HomeReadAdapter
import app.omnisonic.core.data.home.RoomHomeReadAdapter
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TODO 7a0: the adapter seam over the Home section queries — the fixed cap,
 * the provider scope reaching every section, stable row identity across a
 * refresh, and the truthful empty reads for a library with no data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeReadAdapterTest : DatabaseTestBase() {

    private fun adapter(): HomeReadAdapter = RoomHomeReadAdapter(db)

    @Test
    fun `every section caps at ten rows even when asked for more`() = runDbTest {
        newProvider(1)
        (1..14).forEach { n ->
            newSong(100L + n, 1)
            playEventDao.recordPlay(1, "song-${100L + n}", playedAtMs = n * 1_000L, durationMs = 10)
        }
        (200L..215L).forEach { id ->
            albumDao.upsert(
                AlbumEntity(
                    id = id,
                    providerId = 1,
                    externalId = "alb-$id",
                    title = "Album $id",
                    playCount = (id - 199).toInt(),
                    lastPlayed = id,
                    updatedAt = 1_000,
                ),
            )
        }

        val home = adapter()
        val scope = ProfileScope.Unrestricted

        assertThat(home.recentlyPlayedSongs(scope, limit = 50)).hasSize(HomeReadAdapter.ROW_LIMIT)
        assertThat(home.recentlyAddedAlbums(scope, limit = 50)).hasSize(HomeReadAdapter.ROW_LIMIT)
        assertThat(home.mostPlayedAlbums(scope, limit = 50)).hasSize(HomeReadAdapter.ROW_LIMIT)
        assertThat(HomeReadAdapter.sanitizeLimit(500)).isEqualTo(HomeReadAdapter.ROW_LIMIT)
        assertThat(HomeReadAdapter.sanitizeLimit(0)).isEqualTo(1)
    }

    @Test
    fun `the provider scope applies to all four sections`() = runDbTest {
        newProvider(1)
        newProvider(2)
        newSong(1, 1)
        newSong(2, 2)
        albumDao.upsert(AlbumEntity(id = 10, providerId = 1, externalId = "alb-10", title = "Mine", playCount = 1, lastPlayed = 5, updatedAt = 1_000))
        albumDao.upsert(AlbumEntity(id = 11, providerId = 2, externalId = "alb-11", title = "Hidden", playCount = 9, lastPlayed = 9, updatedAt = 1_000))
        playEventDao.recordPlay(1, "song-1", playedAtMs = 1_000, durationMs = 10)
        playEventDao.recordPlay(2, "song-2", playedAtMs = 2_000, durationMs = 10)
        songDao.setFavorite(1, favorite = true, now = 1_000)
        songDao.setFavorite(2, favorite = true, now = 2_000)

        val home = adapter()
        val scope = ProfileScope(excludedProviderIds = listOf(2))

        assertThat(home.recentlyPlayedSongs(scope, limit = 10).map { it.providerId }).containsExactly(1L)
        assertThat(home.recentlyAddedAlbums(scope, limit = 10).map { it.providerId }).containsExactly(1L)
        assertThat(home.mostPlayedAlbums(scope, limit = 10).map { it.providerId }).containsExactly(1L)
        assertThat(home.favoriteSongs(scope, limit = 10).map { it.providerId }).containsExactly(1L)
    }

    @Test
    fun `row identity stays stable across a refresh`() = runDbTest {
        newProvider(1)
        newSong(60, 1)
        playEventDao.recordPlay(1, "song-60", playedAtMs = 1_000, durationMs = 10)
        songDao.setFavorite(60, favorite = true, now = 2_000)
        albumDao.upsert(AlbumEntity(id = 70, providerId = 1, externalId = "alb-70", title = "Album", playCount = 1, lastPlayed = 3, updatedAt = 1_000))

        val home = adapter()
        val scope = ProfileScope.Unrestricted
        val first = home.recentlyPlayedSongs(scope, limit = 10).map { it.providerId to it.externalId }
        val second = home.recentlyPlayedSongs(scope, limit = 10).map { it.providerId to it.externalId }
        val firstAlbums = home.recentlyAddedAlbums(scope, limit = 10).map { it.albumId to it.externalId }
        val secondAlbums = home.recentlyAddedAlbums(scope, limit = 10).map { it.albumId to it.externalId }
        val firstFavorites = home.favoriteSongs(scope, limit = 10).map { it.providerId to it.externalId }
        val secondFavorites = home.favoriteSongs(scope, limit = 10).map { it.providerId to it.externalId }

        assertThat(second).isEqualTo(first)
        assertThat(secondAlbums).isEqualTo(firstAlbums)
        assertThat(secondFavorites).isEqualTo(firstFavorites)
    }

    @Test
    fun `an empty library returns no rows in any section`() = runDbTest {
        val home = adapter()
        val scope = ProfileScope.Unrestricted

        assertThat(home.recentlyPlayedSongs(scope, limit = 10)).isEmpty()
        assertThat(home.recentlyAddedAlbums(scope, limit = 10)).isEmpty()
        assertThat(home.mostPlayedAlbums(scope, limit = 10)).isEmpty()
        assertThat(home.favoriteSongs(scope, limit = 10)).isEmpty()
    }

    @Test
    fun `a provider row without catalog data still reads empty sections`() = runDbTest {
        newProvider(1)
        val home = adapter()

        assertThat(home.recentlyPlayedSongs(ProfileScope.Unrestricted, limit = 10)).isEmpty()
        assertThat(home.favoriteSongs(ProfileScope.Unrestricted, limit = 10)).isEmpty()
    }
}
