package app.omnisonic.feature.library.home

import app.omnisonic.core.data.db.HomeAlbumRow
import app.omnisonic.core.data.db.HomeSongRow
import app.omnisonic.core.data.db.ProfileScope
import app.omnisonic.core.data.home.HomeReadAdapter
import javax.inject.Inject

/**
 * The Home row surface the read model consumes. Decouples the read model from
 * Room so plain JVM tests can fake the rows, and keeps one seam for the
 * current-provider scope.
 */
interface HomeRowsSource {

    suspend fun rows(kinds: Set<HomeSectionKind>, limit: Int): HomeRows
}

/** Rows for the requested section kinds; a hidden kind is never read. */
data class HomeRows(
    val recentlyPlayed: List<HomeSongRow> = emptyList(),
    val recentlyAdded: List<HomeAlbumRow> = emptyList(),
    val mostPlayed: List<HomeAlbumRow> = emptyList(),
    val favorites: List<HomeSongRow> = emptyList(),
)

/**
 * The current provider scope for Home reads, following the app's existing
 * `ProfileScope` visibility seam. A scope names providers to exclude; Home
 * never infers a scope from the row data it already returned.
 */
fun interface HomeProviderScope {

    suspend fun current(): ProfileScope
}

/**
 * Production [HomeRowsSource]: reads only the requested kinds through the
 * local [HomeReadAdapter], each under the current provider scope and the fixed
 * [HomeReadAdapter.ROW_LIMIT] cap.
 */
class RepositoryHomeRowsSource @Inject constructor(
    private val adapter: HomeReadAdapter,
    private val providerScope: HomeProviderScope,
) : HomeRowsSource {

    override suspend fun rows(kinds: Set<HomeSectionKind>, limit: Int): HomeRows {
        val scope: ProfileScope = providerScope.current()
        val cap = HomeReadAdapter.sanitizeLimit(limit)
        return HomeRows(
            recentlyPlayed = if (HomeSectionKind.RECENTLY_PLAYED in kinds) {
                adapter.recentlyPlayedSongs(scope, cap)
            } else {
                emptyList()
            },
            recentlyAdded = if (HomeSectionKind.RECENTLY_ADDED in kinds) {
                adapter.recentlyAddedAlbums(scope, cap)
            } else {
                emptyList()
            },
            mostPlayed = if (HomeSectionKind.MOST_PLAYED in kinds) {
                adapter.mostPlayedAlbums(scope, cap)
            } else {
                emptyList()
            },
            favorites = if (HomeSectionKind.FAVORITES in kinds) {
                adapter.favoriteSongs(scope, cap)
            } else {
                emptyList()
            },
        )
    }
}
