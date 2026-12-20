package app.omnisonic.feature.library.home

import app.omnisonic.core.data.db.HomeAlbumRow
import app.omnisonic.core.data.db.HomeSongRow
import app.omnisonic.core.model.style.HomeSection as StyleHomeSection
import app.omnisonic.core.model.style.HomeSectionEntry
import app.omnisonic.core.model.style.StyleHome
import app.omnisonic.style.withSectionMoved
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * TODO 7a: Home composition is the style document's ordered, hideable section
 * list. These tests cover the resolved composition itself and the read model
 * consuming it: a stored reorder or hide applies live, hidden sections are
 * never read, and the three no-content states stay distinct.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeCompositionTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun aCommittedMoveChangesTheOrderTheFeedReads() {
        val stored = StyleHome(
            sections = listOf(
                HomeSectionEntry(StyleHomeSection.RECENTLY_PLAYED),
                HomeSectionEntry(StyleHomeSection.RECENTLY_ADDED),
                HomeSectionEntry(StyleHomeSection.MOST_PLAYED),
                HomeSectionEntry(StyleHomeSection.FAVORITES, visible = false),
            ),
        )
        assertThat(HomeComposition.of(stored).visibleSections).containsExactly(
            StyleHomeSection.RECENTLY_PLAYED,
            StyleHomeSection.RECENTLY_ADDED,
            StyleHomeSection.MOST_PLAYED,
        ).inOrder()

        // TODO 7c's Home row writes this same `:style` transform, so the order
        // the editor commits is the order this composition hands the feed.
        val moved = stored.withSectionMoved(StyleHomeSection.MOST_PLAYED, -1)
        val composition = HomeComposition.of(checkNotNull(moved))

        assertThat(composition.sections).containsExactly(
            StyleHomeSection.RECENTLY_PLAYED,
            StyleHomeSection.MOST_PLAYED,
            StyleHomeSection.RECENTLY_ADDED,
            StyleHomeSection.FAVORITES,
        ).inOrder()
        assertThat(composition.visibleKinds()).containsExactly(
            HomeSectionKind.RECENTLY_PLAYED,
            HomeSectionKind.MOST_PLAYED,
            HomeSectionKind.RECENTLY_ADDED,
        ).inOrder()
    }

    @Test
    fun `the default document composes the four sections in order`() {
        val composition = HomeComposition.DEFAULT

        assertThat(composition.sections).containsExactly(
            StyleHomeSection.RECENTLY_PLAYED,
            StyleHomeSection.RECENTLY_ADDED,
            StyleHomeSection.MOST_PLAYED,
            StyleHomeSection.FAVORITES,
        ).inOrder()
        assertThat(composition.visibleKinds()).hasSize(4)
        assertThat(composition.isEmpty).isFalse()
        assertThat(composition.allHidden).isFalse()
    }

    @Test
    fun `a document with no section is empty rather than all hidden`() {
        val composition = HomeComposition.of(StyleHome(sections = emptyList()))

        assertThat(composition.isEmpty).isTrue()
        assertThat(composition.allHidden).isFalse()
        assertThat(composition.visibleKinds()).isEmpty()
    }

    @Test
    fun `a document whose sections are all hidden is all hidden rather than empty`() {
        val composition = HomeComposition.of(
            StyleHome(
                sections = StyleHomeSection.entries.map { HomeSectionEntry(it, visible = false) },
            ),
        )

        assertThat(composition.isEmpty).isFalse()
        assertThat(composition.allHidden).isTrue()
        assertThat(composition.sections).hasSize(4)
        assertThat(composition.visibleKinds()).isEmpty()
    }

    @Test
    fun `a document with no sections renders the empty state without a read`() = runTest {
        val source = FakeRows()
        val viewModel = HomeViewModel(
            source,
            HomeCompositionSource { flowOf(HomeComposition.of(StyleHome(sections = emptyList()))) },
        )

        assertThat(viewModel.state.value).isEqualTo(HomeFeedState.Empty)
        assertThat(source.requests).isEmpty()
    }

    @Test
    fun `an all-hidden document renders its own state without a read`() = runTest {
        val source = FakeRows()
        val viewModel = HomeViewModel(
            source,
            HomeCompositionSource {
                flowOf(
                    HomeComposition.of(
                        StyleHome(
                            sections = StyleHomeSection.entries.map {
                                HomeSectionEntry(it, visible = false)
                            },
                        ),
                    ),
                )
            },
        )

        assertThat(viewModel.state.value).isEqualTo(HomeFeedState.AllHidden)
        assertThat(source.requests).isEmpty()
    }

    @Test
    fun `a stored reorder reorders the rendered sections live`() = runTest {
        val composition = MutableStateFlow(HomeComposition.DEFAULT)
        val viewModel = HomeViewModel(FakeRows(), HomeCompositionSource { composition })

        assertThat(contentKinds(viewModel)).containsExactly(
            HomeSectionKind.RECENTLY_PLAYED,
            HomeSectionKind.RECENTLY_ADDED,
            HomeSectionKind.MOST_PLAYED,
            HomeSectionKind.FAVORITES,
        ).inOrder()

        composition.value = HomeComposition.of(
            StyleHome(
                sections = listOf(
                    HomeSectionEntry(StyleHomeSection.FAVORITES),
                    HomeSectionEntry(StyleHomeSection.RECENTLY_PLAYED),
                    HomeSectionEntry(StyleHomeSection.MOST_PLAYED),
                    HomeSectionEntry(StyleHomeSection.RECENTLY_ADDED),
                ),
            ),
        )
        runCurrent()

        assertThat(contentKinds(viewModel)).containsExactly(
            HomeSectionKind.FAVORITES,
            HomeSectionKind.RECENTLY_PLAYED,
            HomeSectionKind.MOST_PLAYED,
            HomeSectionKind.RECENTLY_ADDED,
        ).inOrder()
        assertThat(contentOf(viewModel).visibleSections.map { it.items.size })
            .containsExactly(1, 1, 1, 1).inOrder()
    }

    @Test
    fun `a stored hide applies live and the hidden section is never read`() = runTest {
        val composition = MutableStateFlow(HomeComposition.DEFAULT)
        val source = FakeRows()
        val viewModel = HomeViewModel(source, HomeCompositionSource { composition })

        composition.value = HomeComposition.of(
            StyleHome(
                sections = StyleHome.DEFAULT_SECTIONS.map { entry ->
                    if (entry.section == StyleHomeSection.FAVORITES) entry.copy(visible = false) else entry
                },
            ),
        )
        runCurrent()

        val content = contentOf(viewModel)
        assertThat(content.sections.last()).isEqualTo(HomeSection.Hidden(HomeSectionKind.FAVORITES))
        assertThat(source.requests.last()).doesNotContain(HomeSectionKind.FAVORITES)
        assertThat(content.visibleSections.map { it.kind }).containsExactly(
            HomeSectionKind.RECENTLY_PLAYED,
            HomeSectionKind.RECENTLY_ADDED,
            HomeSectionKind.MOST_PLAYED,
        ).inOrder()
    }

    @Test
    fun `a stale refresh cannot apply a hidden section after a newer composition`() = runTest {
        val composition = MutableStateFlow(HomeComposition.DEFAULT)
        val source = GatedRows()
        val viewModel = HomeViewModel(source, HomeCompositionSource { composition })
        assertThat(source.requests).hasSize(1)

        composition.value = HomeComposition.of(
            StyleHome(
                sections = StyleHome.DEFAULT_SECTIONS.map { entry ->
                    if (entry.section == StyleHomeSection.FAVORITES) entry.copy(visible = false) else entry
                },
            ),
        )
        runCurrent()
        assertThat(source.requests).hasSize(2)

        source.gates[1].complete(Unit)
        runCurrent()
        source.gates[0].complete(Unit)
        runCurrent()

        val content = contentOf(viewModel)
        assertThat(content.sections.last()).isEqualTo(HomeSection.Hidden(HomeSectionKind.FAVORITES))
        assertThat(source.requests.last()).doesNotContain(HomeSectionKind.FAVORITES)
    }

    @Test
    fun `a section made visible by a newer composition is not dropped by a stale read`() = runTest {
        val hidden = HomeComposition.of(
            StyleHome(
                sections = StyleHome.DEFAULT_SECTIONS.map { entry ->
                    if (entry.section == StyleHomeSection.FAVORITES) entry.copy(visible = false) else entry
                },
            ),
        )
        val composition = MutableStateFlow(hidden)
        val source = GatedRows()
        val viewModel = HomeViewModel(source, HomeCompositionSource { composition })
        assertThat(source.requests).hasSize(2)

        composition.value = HomeComposition.DEFAULT
        runCurrent()
        assertThat(source.requests).hasSize(3)

        source.gates[2].complete(Unit)
        runCurrent()
        source.gates[1].complete(Unit)
        source.gates[0].complete(Unit)
        runCurrent()

        val favorites = contentOf(viewModel).sections.last()
        assertThat(favorites).isInstanceOf(HomeSection.Rows::class.java)
        assertThat(favorites.kind).isEqualTo(HomeSectionKind.FAVORITES)
    }

    @Test
    fun `row keys stay unique and stable across a reorder`() = runTest {
        val composition = MutableStateFlow(HomeComposition.DEFAULT)
        val viewModel = HomeViewModel(FakeRows(), HomeCompositionSource { composition })
        val before = rowKeysOf(viewModel)

        composition.value = HomeComposition.of(
            StyleHome(
                sections = listOf(
                    HomeSectionEntry(StyleHomeSection.FAVORITES),
                    HomeSectionEntry(StyleHomeSection.RECENTLY_ADDED),
                    HomeSectionEntry(StyleHomeSection.MOST_PLAYED),
                    HomeSectionEntry(StyleHomeSection.RECENTLY_PLAYED),
                ),
            ),
        )
        runCurrent()
        val after = rowKeysOf(viewModel)

        assertThat(after).containsNoDuplicates()
        assertThat(after).containsExactlyElementsIn(before)
    }

    @Test
    fun `the same song may appear in two sections and still keeps one key per row`() {
        val song = homeSongRow("shared")

        val keys = listOf(
            HomeSectionKind.RECENTLY_PLAYED.rowKey(HomeItem.Song(1, "shared", 1, "shared", null, null, null)),
            HomeSectionKind.FAVORITES.rowKey(HomeItem.Song(1, "shared", 1, "shared", null, null, null)),
        )

        assertThat(keys).containsNoDuplicates()
        assertThat(keys[0]).endsWith(song.externalId)
    }

    private fun contentOf(viewModel: HomeViewModel): HomeFeedState.Content =
        viewModel.state.value as HomeFeedState.Content

    private fun contentKinds(viewModel: HomeViewModel): List<HomeSectionKind> =
        contentOf(viewModel).sections.map { it.kind }

    private fun rowKeysOf(viewModel: HomeViewModel): List<String> =
        contentOf(viewModel).visibleSections.flatMap { section ->
            section.items.map { item -> section.kind.rowKey(item) }
        }
}

private class GatedRows : HomeRowsSource {

    val requests = mutableListOf<Set<HomeSectionKind>>()
    val gates = mutableListOf<CompletableDeferred<Unit>>()

    override suspend fun rows(kinds: Set<HomeSectionKind>, limit: Int): HomeRows {
        requests += kinds.toSet()
        val gate = CompletableDeferred<Unit>()
        gates += gate
        gate.await()
        return HomeRows(
            recentlyPlayed = listOf(homeSongRow("played")),
            recentlyAdded = listOf(homeAlbumRow(1)),
            mostPlayed = listOf(homeAlbumRow(2)),
            favorites = listOf(homeSongRow("favorite")),
        )
    }
}

private class FakeRows(
    private val rows: HomeRows = HomeRows(
        recentlyPlayed = listOf(homeSongRow("played")),
        recentlyAdded = listOf(homeAlbumRow(1)),
        mostPlayed = listOf(homeAlbumRow(2)),
        favorites = listOf(homeSongRow("favorite")),
    ),
) : HomeRowsSource {

    val requests = mutableListOf<Set<HomeSectionKind>>()

    override suspend fun rows(kinds: Set<HomeSectionKind>, limit: Int): HomeRows {
        requests += kinds.toSet()
        return rows
    }
}

private fun homeSongRow(externalId: String) = HomeSongRow(
    providerId = 1,
    externalId = externalId,
    songRowId = externalId.hashCode().toLong(),
    title = externalId,
    displayArtist = "Artist",
    albumTitle = "Album",
    imagePath = null,
    eventId = 1,
    playedAtMs = 1_000,
    favoriteAt = 2_000,
)

private fun homeAlbumRow(albumId: Long) = HomeAlbumRow(
    albumId = albumId,
    providerId = 1,
    externalId = "album-$albumId",
    title = "Album $albumId",
    displayArtist = "Artist",
    imagePath = null,
    playCount = 1,
    lastPlayed = 1_000,
)
