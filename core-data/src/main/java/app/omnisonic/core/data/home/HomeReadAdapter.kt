package app.omnisonic.core.data.home

import app.omnisonic.core.data.db.HomeAlbumRow
import app.omnisonic.core.data.db.HomeSongRow
import app.omnisonic.core.data.db.OmnisonicDatabase
import app.omnisonic.core.data.db.ProfileScope
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Read-only Home adapter (D-99/D-111) over the existing local catalog: recent
 * plays, recently added albums, most played albums and favorite songs. Every
 * read is local Room SQL — no provider client is reachable from this seam, so
 * a Home refresh works offline and never issues a server request.
 *
 * Each read is capped at [ROW_LIMIT] (D-111's fixed cap); a caller-supplied
 * limit is clamped rather than trusted. Rows carry their provider and entity
 * identity, so a consumer can key them stably and never has to guess which
 * provider a row belongs to.
 */
interface HomeReadAdapter {

    suspend fun recentlyPlayedSongs(scope: ProfileScope, limit: Int): List<HomeSongRow>

    suspend fun recentlyAddedAlbums(scope: ProfileScope, limit: Int): List<HomeAlbumRow>

    suspend fun mostPlayedAlbums(scope: ProfileScope, limit: Int): List<HomeAlbumRow>

    suspend fun favoriteSongs(scope: ProfileScope, limit: Int): List<HomeSongRow>

    companion object {
        /** D-111 fixed Home section cap. */
        const val ROW_LIMIT = 10

        fun sanitizeLimit(limit: Int): Int = limit.coerceIn(1, ROW_LIMIT)
    }
}

@Singleton
class RoomHomeReadAdapter @Inject constructor(
    private val db: OmnisonicDatabase,
) : HomeReadAdapter {

    override suspend fun recentlyPlayedSongs(scope: ProfileScope, limit: Int): List<HomeSongRow> =
        db.playEventDao().homeRecentPlayedSongs(scope, HomeReadAdapter.sanitizeLimit(limit))

    override suspend fun recentlyAddedAlbums(scope: ProfileScope, limit: Int): List<HomeAlbumRow> =
        db.albumDao().homeRecentlyAddedAlbums(scope, HomeReadAdapter.sanitizeLimit(limit))

    override suspend fun mostPlayedAlbums(scope: ProfileScope, limit: Int): List<HomeAlbumRow> =
        db.albumDao().homeMostPlayedAlbums(scope, HomeReadAdapter.sanitizeLimit(limit))

    override suspend fun favoriteSongs(scope: ProfileScope, limit: Int): List<HomeSongRow> =
        db.songDao().homeFavoriteSongs(scope, HomeReadAdapter.sanitizeLimit(limit))
}
