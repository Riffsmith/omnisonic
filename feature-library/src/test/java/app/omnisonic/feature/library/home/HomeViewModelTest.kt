package app.omnisonic.feature.library.home

import app.omnisonic.core.data.db.HomeAlbumRow
import app.omnisonic.core.data.db.HomeSongRow
import app.omnisonic.core.data.home.HomeReadAdapter
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial read resolves the four section kinds in Home order`() = runTest {
        val viewModel = HomeViewModel(FakeHomeRowsSource(rows = fullRows()))

        val content = viewModel.state.value as HomeFeedState.Content

        assertThat(content.sections.map { it.kind }).containsExactly(
            HomeSectionKind.RECENTLY_PLAYED,
            HomeSectionKind.RECENTLY_ADDED,
            HomeSectionKind.MOST_PLAYED,
            HomeSectionKind.FAVORITES,
        ).inOrder()
        assertThat(content.visibleSections.map { it.items.size }).containsExactly(1, 1, 1, 1).inOrder()
        assertThat(content.isEmpty).isFalse()
    }

    @Test
    fun `a section with no rows stays an empty section inside content`() = runTest {
        val viewModel = HomeViewModel(
            FakeHomeRowsSource(
                rows = HomeRows(
                    recentlyPlayed = listOf(songRow("s1")),
                    favorites = listOf(songRow("s2")),
                ),
            ),
        )

        val content = viewModel.state.value as HomeFeedState.Content
        val sections = content.visibleSections.associateBy { it.kind }

        assertThat(sections.getValue(HomeSectionKind.RECENTLY_ADDED).isEmpty).isTrue()
        assertThat(sections.getValue(HomeSectionKind.MOST_PLAYED).isEmpty).isTrue()
        assertThat(sections.getValue(HomeSectionKind.RECENTLY_PLAYED).isEmpty).isFalse()
        assertThat(content.isEmpty).isFalse()
    }

    @Test
    fun `no rows in any visible section resolves to the empty feed state`() = runTest {
        val viewModel = HomeViewModel(FakeHomeRowsSource(rows = HomeRows()))

        assertThat(viewModel.state.value).isEqualTo(HomeFeedState.Empty)
    }

    @Test
    fun `hiding every section resolves to all hidden without another read`() = runTest {
        val source = FakeHomeRowsSource(rows = fullRows())
        val viewModel = HomeViewModel(source)

        viewModel.setVisibleSections(emptySet())

        assertThat(viewModel.state.value).isEqualTo(HomeFeedState.AllHidden)
        assertThat(source.requests).hasSize(1)
    }

    @Test
    fun `a hidden section is reported hidden and leaves the visible sections`() = runTest {
        val viewModel = HomeViewModel(FakeHomeRowsSource(rows = fullRows()))

        viewModel.setVisibleSections(setOf(HomeSectionKind.RECENTLY_PLAYED, HomeSectionKind.FAVORITES))

        val content = viewModel.state.value as HomeFeedState.Content
        assertThat(content.visibleSections.map { it.kind }).containsExactly(
            HomeSectionKind.RECENTLY_PLAYED,
            HomeSectionKind.FAVORITES,
        ).inOrder()
        assertThat(content.sections.filterIsInstance<HomeSection.Hidden>().map { it.kind })
            .containsExactly(HomeSectionKind.RECENTLY_ADDED, HomeSectionKind.MOST_PLAYED).inOrder()
    }

    @Test
    fun `a failed read resolves to error and refresh recovers`() = runTest {
        val source = FakeHomeRowsSource(rows = fullRows(), failure = IOException("catalog unavailable"))
        val viewModel = HomeViewModel(source)

        assertThat(viewModel.state.value).isEqualTo(HomeFeedState.Error)

        source.failure = null
        viewModel.refresh()

        assertThat(viewModel.state.value).isInstanceOf(HomeFeedState.Content::class.java)
    }

    @Test
    fun `loading is published before the first rows arrive`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val source = FakeHomeRowsSource(rows = fullRows(), gate = gate)
        val viewModel = HomeViewModel(source)

        assertThat(viewModel.state.value).isEqualTo(HomeFeedState.Loading)

        gate.complete(Unit)
        runCurrent()

        assertThat(viewModel.state.value).isInstanceOf(HomeFeedState.Content::class.java)
    }

    @Test
    fun `a refresh keeps item keys stable`() = runTest {
        val source = FakeHomeRowsSource(rows = fullRows())
        val viewModel = HomeViewModel(source)
        val before = keysOf(viewModel)

        viewModel.refresh()
        val after = keysOf(viewModel)

        assertThat(after).isEqualTo(before)
        assertThat(after).containsNoDuplicates()
    }

    @Test
    fun `rows are requested at the fixed cap of ten`() = runTest {
        val source = FakeHomeRowsSource(rows = fullRows())

        HomeViewModel(source)

        assertThat(source.requests.single().limit).isEqualTo(HomeReadAdapter.ROW_LIMIT)
        assertThat(HomeReadAdapter.ROW_LIMIT).isEqualTo(10)
    }

    @Test
    fun `an unchanged visibility set does not read again`() = runTest {
        val source = FakeHomeRowsSource(rows = fullRows())
        val viewModel = HomeViewModel(source)

        viewModel.setVisibleSections(HomeSectionKind.entries.toSet())

        assertThat(source.requests).hasSize(1)
    }

    @Test
    fun `a provider scope change is not inferred by the read model`() = runTest {
        val source = FakeHomeRowsSource(rows = fullRows())
        val viewModel = HomeViewModel(source)
        viewModel.setVisibleSections(setOf(HomeSectionKind.FAVORITES))

        viewModel.refresh()

        assertThat(source.requests.last().kinds).containsExactly(HomeSectionKind.FAVORITES)
        assertThat(viewModel.state.value).isInstanceOf(HomeFeedState.Content::class.java)
    }

    private fun keysOf(viewModel: HomeViewModel): List<String> =
        (viewModel.state.value as HomeFeedState.Content).visibleSections
            .flatMap { section -> section.items.map { it.key } }
}

private data class HomeRequest(val kinds: Set<HomeSectionKind>, val limit: Int)

private class FakeHomeRowsSource(
    var rows: HomeRows = HomeRows(),
    var failure: Throwable? = null,
    var gate: CompletableDeferred<Unit>? = null,
) : HomeRowsSource {

    val requests = mutableListOf<HomeRequest>()

    override suspend fun rows(kinds: Set<HomeSectionKind>, limit: Int): HomeRows {
        requests += HomeRequest(kinds.toSet(), limit)
        gate?.await()
        failure?.let { throw it }
        return rows
    }
}

private fun songRow(
    externalId: String,
    songRowId: Long = externalId.hashCode().toLong(),
    playedAtMs: Long = 1_000,
) = HomeSongRow(
    providerId = 1,
    externalId = externalId,
    songRowId = songRowId,
    title = externalId,
    displayArtist = "Artist",
    albumTitle = "Album",
    imagePath = null,
    eventId = songRowId,
    playedAtMs = playedAtMs,
    favoriteAt = null,
)

private fun albumRow(albumId: Long) = HomeAlbumRow(
    albumId = albumId,
    providerId = 1,
    externalId = "alb-$albumId",
    title = "Album $albumId",
    displayArtist = "Artist",
    imagePath = null,
    playCount = 1,
    lastPlayed = 1_000,
)

private fun fullRows() = HomeRows(
    recentlyPlayed = listOf(songRow("s1", playedAtMs = 3_000)),
    recentlyAdded = listOf(albumRow(1)),
    mostPlayed = listOf(albumRow(2)),
    favorites = listOf(songRow("s2").copy(favoriteAt = 2_000)),
)
