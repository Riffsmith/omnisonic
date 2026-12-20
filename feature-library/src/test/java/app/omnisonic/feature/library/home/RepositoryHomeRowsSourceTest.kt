package app.omnisonic.feature.library.home

import app.omnisonic.core.data.db.HomeAlbumRow
import app.omnisonic.core.data.db.HomeSongRow
import app.omnisonic.core.data.db.ProfileScope
import app.omnisonic.core.data.home.HomeReadAdapter
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test

class RepositoryHomeRowsSourceTest {

    @Test
    fun `only the requested section kinds are read`() = runBlocking<Unit> {
        val adapter = FakeHomeReadAdapter()
        val source = RepositoryHomeRowsSource(adapter) { ProfileScope.Unrestricted }

        source.rows(setOf(HomeSectionKind.FAVORITES), limit = 10)

        assertThat(adapter.calls).containsExactly("favorites")
    }

    @Test
    fun `every read uses the current provider scope`() = runBlocking<Unit> {
        val adapter = FakeHomeReadAdapter()
        val scope = ProfileScope(excludedProviderIds = listOf(4, 9))
        val source = RepositoryHomeRowsSource(adapter) { scope }

        source.rows(HomeSectionKind.entries.toSet(), limit = 10)

        assertThat(adapter.scopes).hasSize(4)
        assertThat(adapter.scopes).containsExactly(scope, scope, scope, scope)
    }

    @Test
    fun `a request larger than the cap is clamped to ten`() = runBlocking<Unit> {
        val adapter = FakeHomeReadAdapter()
        val source = RepositoryHomeRowsSource(adapter) { ProfileScope.Unrestricted }

        source.rows(HomeSectionKind.entries.toSet(), limit = 500)

        assertThat(adapter.limits).containsExactly(10, 10, 10, 10)
    }

    @Test
    fun `an empty kind set reads nothing`() = runBlocking<Unit> {
        val adapter = FakeHomeReadAdapter()
        val source = RepositoryHomeRowsSource(adapter) { ProfileScope.Unrestricted }

        val rows = source.rows(emptySet(), limit = 10)

        assertThat(adapter.calls).isEmpty()
        assertThat(rows).isEqualTo(HomeRows())
    }

    @Test
    fun `an adapter failure surfaces to the caller`() {
        val adapter = FakeHomeReadAdapter().apply { failure = IOException("db closed") }
        val source = RepositoryHomeRowsSource(adapter) { ProfileScope.Unrestricted }

        assertThrows(IOException::class.java) {
            runBlocking { source.rows(setOf(HomeSectionKind.RECENTLY_PLAYED), limit = 10) }
        }
    }
}

private class FakeHomeReadAdapter : HomeReadAdapter {

    val calls = mutableListOf<String>()
    val scopes = mutableListOf<ProfileScope>()
    val limits = mutableListOf<Int>()
    var failure: Throwable? = null

    override suspend fun recentlyPlayedSongs(scope: ProfileScope, limit: Int): List<HomeSongRow> =
        record("recentlyPlayed", scope, limit) { emptyList() }

    override suspend fun recentlyAddedAlbums(scope: ProfileScope, limit: Int): List<HomeAlbumRow> =
        record("recentlyAdded", scope, limit) { emptyList() }

    override suspend fun mostPlayedAlbums(scope: ProfileScope, limit: Int): List<HomeAlbumRow> =
        record("mostPlayed", scope, limit) { emptyList() }

    override suspend fun favoriteSongs(scope: ProfileScope, limit: Int): List<HomeSongRow> =
        record("favorites", scope, limit) { emptyList() }

    private fun <T> record(
        name: String,
        scope: ProfileScope,
        limit: Int,
        result: () -> List<T>,
    ): List<T> {
        calls += name
        scopes += scope
        limits += limit
        failure?.let { throw it }
        return result()
    }
}
