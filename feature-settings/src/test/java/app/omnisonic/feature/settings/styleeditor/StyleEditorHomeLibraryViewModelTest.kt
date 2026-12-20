package app.omnisonic.feature.settings.styleeditor

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import app.omnisonic.core.data.style.FileStyleDerivationStore
import app.omnisonic.core.data.style.StyleAssetSource
import app.omnisonic.core.data.style.StyleMutationCoordinator
import app.omnisonic.core.data.style.StyleProfileResolver
import app.omnisonic.core.data.style.StyleProfileState
import app.omnisonic.core.data.style.StyleProfileStore
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.data.style.StyleRepository
import app.omnisonic.core.model.log.LogSink
import app.omnisonic.core.model.log.OmnisonicLogger
import app.omnisonic.core.model.style.HomeSection
import app.omnisonic.core.model.style.HomeSectionEntry
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleHome
import app.omnisonic.core.model.style.StyleListLayout
import app.omnisonic.core.model.style.StylePages
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import app.omnisonic.style.LibraryList
import app.omnisonic.style.ProfileStyleTokenSource
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * TODO 7c: the Home and Library areas of the style editor. Reorder moves one
 * stored position and saves, hiding moves a row to the Hidden rows section and
 * showing it back restores its position without a reset, the column steppers
 * change only their own list and orientation, stop at the renderable bounds and
 * never offer Songs (D-102), and the first edit of a built-in goes through the
 * D-116 Q6 auto-copy — every write is one coordinator update carrying the
 * revision the screen observed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StyleEditorHomeLibraryViewModelTest {

    @TempDir
    lateinit var tempDir: File

    private val mainDispatcher = UnconfinedTestDispatcher()

    private val logger = OmnisonicLogger(LogSink { _, _, _, _ -> })

    private val alphaDocument = StyleDocument(id = "alpha", name = "Alpha")

    private val betaDocument = StyleDocument(id = "beta", name = "Beta")

    /**
     * The edited user style: four Home rows with FAVORITES hidden in place, and
     * two Library lists — albums landscape already at the renderable maximum.
     */
    private val midDocument = StyleDocument(
        id = "mid",
        name = "Mid",
        home = StyleHome(
            sections = listOf(
                HomeSectionEntry(HomeSection.RECENTLY_PLAYED),
                HomeSectionEntry(HomeSection.RECENTLY_ADDED),
                HomeSectionEntry(HomeSection.MOST_PLAYED),
                HomeSectionEntry(HomeSection.FAVORITES, visible = false),
            ),
        ),
        pages = StylePages(
            albums = StyleListLayout(
                columns = OrientationPair(
                    portrait = 2,
                    landscape = 12,
                ),
            ),
            artists = StyleListLayout(
                columns = OrientationPair(portrait = 4, landscape = 9),
            ),
        ),
    )

    private class MapStyleAssets(private val contents: Map<String, String>) : StyleAssetSource {
        override fun names(): List<String> = contents.keys.toList()
        override fun read(name: String): String? = contents[name]
    }

    private class CountingDataStore(initial: Preferences = emptyPreferences()) :
        DataStore<Preferences> {

        private val state = MutableStateFlow(initial)

        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            val next = transform(state.value)
            state.value = next
            return next
        }
    }

    private class FailingWriteDataStore : DataStore<Preferences> {

        private val state = MutableStateFlow<Preferences>(emptyPreferences())

        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            throw IOException("pointer write failed")
        }
    }

    private class Graph(
        val viewModel: StyleEditorViewModel,
        val store: StyleProfileStore,
        val repository: StyleRepository,
        val tokens: ProfileStyleTokenSource,
        val writes: WriteCounter,
    )

    private class WriteCounter {
        var count = 0
    }

    private fun text(document: StyleDocument): String =
        (StyleWriter.write(document) as StyleWriteResult.Written).text

    private fun stylesDir(): File = File(tempDir, StyleRepository.STYLES_DIRECTORY)

    private fun graph(
        pointer: String? = "mid",
        document: StyleDocument = midDocument,
    ): Graph {
        val writes = WriteCounter()
        val repository = StyleRepository(
            stylesDir = stylesDir(),
            assets = MapStyleAssets(
                mapOf(
                    "alpha.json" to text(alphaDocument),
                    "beta.json" to text(betaDocument),
                ),
            ),
            logger = logger,
            replace = { temp, target ->
                writes.count += 1
                temp.renameTo(target)
            },
        )
        repository.write(document)
        writes.count = 0
        val derivations = FileStyleDerivationStore(File(tempDir, "style-derivations.json"))
        derivations.set("mid", "beta")
        val preferences = pointer?.let {
            mutablePreferencesOf(stringPreferencesKey("style.active_id") to it)
        } ?: emptyPreferences()
        val store = StyleProfileStore(
            dataStore = CountingDataStore(preferences),
            repository = repository,
            resolver = StyleProfileResolver(repository, "alpha", logger),
            logger = logger,
        )
        val coordinator = StyleMutationCoordinator(
            repository = repository,
            profileStore = store,
            derivations = derivations,
            logger = logger,
            defaultStyleId = "alpha",
        )
        val tokenSource = ProfileStyleTokenSource(
            store.activeProfile.map { state -> (state as? StyleProfileState.Resolved)?.document },
        )
        return Graph(
            // The projection is confined to the injected editor dispatcher; tie
            // it to the test dispatcher so virtual time governs the hop.
            viewModel = StyleEditorViewModel(
                store,
                tokenSource,
                repository,
                coordinator,
                mainDispatcher,
            ),
            store = store,
            repository = repository,
            tokens = tokenSource,
            writes = writes,
        )
    }

    private suspend fun loadedHome(graph: Graph): StyleEditorHomeState =
        withTimeout(5_000) { graph.viewModel.homeState.first { it.activeId != null } }

    private suspend fun loadedLibrary(graph: Graph): StyleEditorLibraryState =
        withTimeout(5_000) { graph.viewModel.libraryState.first { it.activeId != null } }

    private suspend fun settledHome(
        graph: Graph,
        predicate: (StyleEditorHomeState) -> Boolean,
    ): StyleEditorHomeState = withTimeout(5_000) {
        graph.viewModel.homeState.first { it.activeId != null && !it.pending && predicate(it) }
    }

    private suspend fun settledLibrary(
        graph: Graph,
        predicate: (StyleEditorLibraryState) -> Boolean,
    ): StyleEditorLibraryState = withTimeout(5_000) {
        graph.viewModel.libraryState.first { it.activeId != null && !it.pending && predicate(it) }
    }

    private fun stored(graph: Graph, id: String): StyleDocument =
        (graph.repository.read(id) as StyleReadResult.Loaded).document

    private fun order(document: StyleDocument): List<HomeSection> =
        document.home.sections.map { it.section }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `moving a home row one position commits once and persists the stored order`() = runTest {
        val graph = graph()
        val before = loadedHome(graph)
        val writesBefore = graph.writes.count

        graph.viewModel.moveHomeSection(HomeSection.MOST_PLAYED, -1)

        val state = settledHome(graph) { rows -> rows.rows[1].section == HomeSection.MOST_PLAYED }
        assertThat(state.failure).isNull()
        assertThat(state.rows.map { it.section }).containsExactly(
            HomeSection.RECENTLY_PLAYED,
            HomeSection.MOST_PLAYED,
            HomeSection.RECENTLY_ADDED,
        ).inOrder()
        assertThat(order(stored(graph, "mid"))).containsExactly(
            HomeSection.RECENTLY_PLAYED,
            HomeSection.MOST_PLAYED,
            HomeSection.RECENTLY_ADDED,
            HomeSection.FAVORITES,
        ).inOrder()
        assertThat(graph.writes.count).isEqualTo(writesBefore + 1)
        assertThat(before.rows.map { it.section }).containsExactly(
            HomeSection.RECENTLY_PLAYED,
            HomeSection.RECENTLY_ADDED,
            HomeSection.MOST_PLAYED,
        ).inOrder()
    }

    @Test
    fun `a move across a hidden stored neighbour is not offered`() = runTest {
        val graph = graph(
            document = midDocument.copy(
                home = StyleHome(
                    sections = listOf(
                        HomeSectionEntry(HomeSection.RECENTLY_PLAYED),
                        HomeSectionEntry(HomeSection.RECENTLY_ADDED, visible = false),
                        HomeSectionEntry(HomeSection.MOST_PLAYED),
                        HomeSectionEntry(HomeSection.FAVORITES),
                    ),
                ),
            ),
        )
        val state = loadedHome(graph)

        // The stored neighbour below RECENTLY_PLAYED is the hidden entry.
        assertThat(state.rows.first { it.section == HomeSection.RECENTLY_PLAYED }.canMoveDown)
            .isFalse()
        // The stored neighbour above MOST_PLAYED is the hidden entry.
        assertThat(state.rows.first { it.section == HomeSection.MOST_PLAYED }.canMoveUp)
            .isFalse()
        // FAVORITES keeps a visible neighbour above it.
        assertThat(state.rows.first { it.section == HomeSection.FAVORITES }.canMoveUp)
            .isTrue()
    }

    @Test
    fun `a move between visible stored neighbours stays offered`() = runTest {
        val graph = graph(
            document = midDocument.copy(
                home = StyleHome(
                    sections = listOf(
                        HomeSectionEntry(HomeSection.RECENTLY_ADDED, visible = false),
                        HomeSectionEntry(HomeSection.RECENTLY_PLAYED),
                        HomeSectionEntry(HomeSection.MOST_PLAYED),
                        HomeSectionEntry(HomeSection.FAVORITES),
                    ),
                ),
            ),
        )
        val state = loadedHome(graph)

        val middle = state.rows.first { it.section == HomeSection.MOST_PLAYED }
        assertThat(middle.canMoveUp).isTrue()
        assertThat(middle.canMoveDown).isTrue()
        // RECENTLY_PLAYED sits directly below the hidden entry.
        assertThat(state.rows.first { it.section == HomeSection.RECENTLY_PLAYED }.canMoveUp)
            .isFalse()
    }

    @Test
    fun `a home move past the start is refused with no write`() = runTest {
        val graph = graph()
        loadedHome(graph)
        val before = stored(graph, "mid")

        graph.viewModel.moveHomeSection(HomeSection.RECENTLY_PLAYED, -1)

        val state = settledHome(graph) { it.failure != null }
        assertThat(state.failure?.kind).isEqualTo(StyleEditorCommandKind.MOVE_SECTION)
        assertThat(state.failure?.message).isNotEmpty()
        assertThat(graph.writes.count).isEqualTo(0)
        assertThat(stored(graph, "mid")).isEqualTo(before)
    }

    @Test
    fun `hiding moves a row to the hidden section and showing it restores its position`() =
        runTest {
            val graph = graph()
            val before = loadedHome(graph)
            assertThat(before.hiddenRows.map { it.section })
                .containsExactly(HomeSection.FAVORITES)

            graph.viewModel.setHomeSectionVisible(HomeSection.MOST_PLAYED, false)

            val hidden = settledHome(graph) { state ->
                state.hiddenRows.any { it.section == HomeSection.MOST_PLAYED }
            }
            assertThat(hidden.rows.map { it.section }).containsExactly(
                HomeSection.RECENTLY_PLAYED,
                HomeSection.RECENTLY_ADDED,
            ).inOrder()
            assertThat(hidden.hiddenRows.map { it.section }).containsExactly(
                HomeSection.MOST_PLAYED,
                HomeSection.FAVORITES,
            ).inOrder()
            // Hiding keeps the stored position, so the document still lists MP third.
            assertThat(order(stored(graph, "mid"))[2]).isEqualTo(HomeSection.MOST_PLAYED)
            assertThat(graph.writes.count).isEqualTo(1)

            graph.viewModel.setHomeSectionVisible(HomeSection.MOST_PLAYED, true)

            val shown = settledHome(graph) { state ->
                state.hiddenRows.none { it.section == HomeSection.MOST_PLAYED }
            }
            assertThat(shown.rows.map { it.section }).containsExactly(
                HomeSection.RECENTLY_PLAYED,
                HomeSection.RECENTLY_ADDED,
                HomeSection.MOST_PLAYED,
            ).inOrder()
            assertThat(shown.failure).isNull()
            // Reversible without a reset: the original stored order is back.
            assertThat(order(stored(graph, "mid"))).containsExactly(
                HomeSection.RECENTLY_PLAYED,
                HomeSection.RECENTLY_ADDED,
                HomeSection.MOST_PLAYED,
                HomeSection.FAVORITES,
            ).inOrder()
            assertThat(graph.writes.count).isEqualTo(2)
        }

    @Test
    fun `the library rows cover every rendered list and never Songs`() = runTest {
        val graph = graph()
        val state = loadedLibrary(graph)

        assertThat(state.rows.map { it.list }).containsExactly(
            LibraryList.ALBUMS,
            LibraryList.ARTISTS,
            LibraryList.GENRES,
            LibraryList.PLAYLISTS,
        ).inOrder()
        assertThat(state.rows.map { it.list }).doesNotContain(LibraryList.SONGS)
        assertThat(state.rows.first { it.list == LibraryList.ALBUMS }.portraitColumns)
            .isEqualTo(2)
        assertThat(state.rows.first { it.list == LibraryList.ALBUMS }.landscapeColumns)
            .isEqualTo(12)
    }

    @Test
    fun `a column stepper applies live to its own group only`() = runTest {
        val graph = graph()
        loadedLibrary(graph)

        graph.viewModel.stepLibraryColumns(
            LibraryList.ARTISTS,
            StyleEditorLibraryOrientation.PORTRAIT,
            1,
        )

        val state = settledLibrary(graph) { library ->
            library.rows.first { it.list == LibraryList.ARTISTS }.portraitColumns == 5
        }
        assertThat(state.failure).isNull()
        val stored = stored(graph, "mid")
        assertThat(stored.pages.artists.columns.portrait).isEqualTo(5)
        assertThat(stored.pages.artists.columns.landscape).isEqualTo(9)
        assertThat(stored.pages.albums).isEqualTo(midDocument.pages.albums)
        // The resolved group the Library screens and the hub read follows the write.
        val tokens = withTimeout(5_000) {
            graph.tokens.tokenFlow.first { it.library.artists.portrait.columns == 5 }
        }
        assertThat(tokens.library.artists.portrait.columns).isEqualTo(5)
        assertThat(tokens.library.albums.portrait.columns).isEqualTo(2)
    }

    @Test
    fun `a stepper at the renderable bound writes nothing`() = runTest {
        val graph = graph()
        val before = loadedLibrary(graph)
        val albums = before.rows.first { it.list == LibraryList.ALBUMS }
        assertThat(albums.canStep(StyleEditorLibraryOrientation.LANDSCAPE, 1)).isFalse()

        graph.viewModel.stepLibraryColumns(
            LibraryList.ALBUMS,
            StyleEditorLibraryOrientation.LANDSCAPE,
            1,
        )

        val state = settledLibrary(graph) { it.pending.not() && it.failure == null }
        assertThat(state.rows.first { it.list == LibraryList.ALBUMS }.landscapeColumns)
            .isEqualTo(12)
        assertThat(graph.writes.count).isEqualTo(0)
        assertThat(stored(graph, "mid").pages.albums.columns.landscape).isEqualTo(12)
    }

    @Test
    fun `a landscape step leaves the portrait value untouched`() = runTest {
        val graph = graph()
        loadedLibrary(graph)

        graph.viewModel.stepLibraryColumns(
            LibraryList.ALBUMS,
            StyleEditorLibraryOrientation.LANDSCAPE,
            -1,
        )

        settledLibrary(graph) { library ->
            library.rows.first { it.list == LibraryList.ALBUMS }.landscapeColumns == 11
        }
        val stored = stored(graph, "mid")
        assertThat(stored.pages.albums.columns.landscape).isEqualTo(11)
        assertThat(stored.pages.albums.columns.portrait).isEqualTo(2)
    }

    @Test
    fun `the first home edit of a built-in goes through the auto-copy`() = runTest {
        val graph = graph(pointer = "alpha")
        loadedHome(graph)

        graph.viewModel.moveHomeSection(HomeSection.FAVORITES, -1)

        val activeId = withTimeout(5_000) {
            graph.store.activeId.first { it != null && it != "alpha" }
        }
        assertThat(activeId).isNotNull()
        val copy = stored(graph, checkNotNull(activeId))
        assertThat(copy.name).isEqualTo("Alpha copy")
        assertThat(order(copy)).containsExactly(
            HomeSection.RECENTLY_PLAYED,
            HomeSection.RECENTLY_ADDED,
            HomeSection.FAVORITES,
            HomeSection.MOST_PLAYED,
        ).inOrder()
        // The built-in asset itself is never written.
        assertThat(order(stored(graph, "alpha")))
            .containsExactlyElementsIn(alphaDocument.home.sections.map { it.section })
            .inOrder()
        assertThat(graph.writes.count).isAtLeast(2)
    }
}
