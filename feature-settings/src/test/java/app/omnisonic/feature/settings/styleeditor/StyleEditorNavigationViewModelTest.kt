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
import app.omnisonic.core.model.style.NavTab
import app.omnisonic.core.model.style.NavigationType
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleNavigation
import app.omnisonic.core.model.style.StyleTabEntry
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import app.omnisonic.style.ProfileStyleTokenSource
import com.google.common.truth.Truth.assertThat
import java.io.File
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

@OptIn(ExperimentalCoroutinesApi::class)
class StyleEditorNavigationViewModelTest {

    @TempDir
    lateinit var tempDir: File

    private val mainDispatcher = UnconfinedTestDispatcher()
    private val logger = OmnisonicLogger(LogSink { _, _, _, _ -> })

    private val baseDocument = StyleDocument(id = "base", name = "Base")

    private val midDocument = StyleDocument(id = "mid", name = "Mid")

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

    private class Graph(
        val viewModel: StyleEditorViewModel,
        val repository: StyleRepository,
    ) {
        var writes: Int = 0
    }

    private fun text(document: StyleDocument): String =
        (StyleWriter.write(document) as StyleWriteResult.Written).text

    private fun graph(document: StyleDocument = midDocument): Graph {
        val writes = intArrayOf(0)
        val repository = StyleRepository(
            stylesDir = File(tempDir, StyleRepository.STYLES_DIRECTORY),
            assets = MapStyleAssets(mapOf("base.json" to text(baseDocument))),
            logger = logger,
            replace = { temp, target ->
                writes[0] += 1
                temp.renameTo(target)
            },
        )
        repository.write(document)
        writes[0] = 0
        val derivations = FileStyleDerivationStore(File(tempDir, "style-derivations.json"))
        derivations.set("mid", "base")
        val store = StyleProfileStore(
            dataStore = CountingDataStore(
                mutablePreferencesOf(stringPreferencesKey("style.active_id") to "mid"),
            ),
            repository = repository,
            resolver = StyleProfileResolver(repository, "base", logger),
            logger = logger,
        )
        val coordinator = StyleMutationCoordinator(
            repository = repository,
            profileStore = store,
            derivations = derivations,
            logger = logger,
            defaultStyleId = "base",
        )
        val tokenSource = ProfileStyleTokenSource(
            store.activeProfile.map { state -> (state as? StyleProfileState.Resolved)?.document },
        )
        val result = Graph(
            StyleEditorViewModel(store, tokenSource, repository, coordinator, mainDispatcher),
            repository,
        )
        result.writes = writes[0]
        return result
    }

    private suspend fun loaded(graph: Graph): StyleEditorNavigationState =
        withTimeout(5_000) {
            graph.viewModel.navigationState.first { it.activeId != null }
        }

    private suspend fun settled(
        graph: Graph,
        predicate: (StyleEditorNavigationState) -> Boolean,
    ): StyleEditorNavigationState = withTimeout(5_000) {
        graph.viewModel.navigationState.first { it.activeId != null && !it.pending && predicate(it) }
    }

    private fun stored(graph: Graph): StyleDocument =
        (graph.repository.read("mid") as StyleReadResult.Loaded).document

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `default navigation state mirrors the shipped shell`() = runTest {
        val graph = graph()
        val state = loaded(graph)

        assertThat(state.rows.map { it.tab }).containsExactly(
            NavTab.HOME,
            NavTab.LIBRARY,
            NavTab.SEARCH,
            NavTab.SETTINGS,
        ).inOrder()
        assertThat(state.hiddenRows).isEmpty()
        assertThat(state.navigation).isEqualTo(StyleNavigation())
        assertThat(state.canResetNavigation).isFalse()
    }

    @Test
    fun `portrait rail is refused before any write with the shared message`() = runTest {
        val graph = graph()
        loaded(graph)

        graph.viewModel.setNavigationType(
            StyleEditorNavigationOrientation.PORTRAIT,
            NavigationType.NAVIGATION_RAIL,
        )

        val state = settled(graph) { it.failure != null }
        assertThat(state.failure?.message)
            .isEqualTo("navigation.type.portrait: Rail is only available in landscape")
        assertThat(stored(graph).navigation.type.portrait).isEqualTo(NavigationType.BOTTOM_BAR)
    }

    @Test
    fun `tab moves never cross a hidden neighbour and hide show keeps stored position`() = runTest {
        val custom = midDocument.copy(
            navigation = StyleNavigation(
                tabs = listOf(
                    StyleTabEntry(NavTab.LIBRARY),
                    StyleTabEntry(NavTab.HOME),
                    StyleTabEntry(NavTab.SEARCH, visible = false),
                    StyleTabEntry(NavTab.SETTINGS),
                ),
            ),
        )
        val graph = graph(custom)
        val state = loaded(graph)

        assertThat(state.rows.first { it.tab == NavTab.HOME }.canMoveDown).isFalse()
        assertThat(state.rows.first { it.tab == NavTab.SETTINGS }.canMoveUp).isFalse()

        graph.viewModel.moveNavigationTab(NavTab.HOME, 1)
        assertThat(settled(graph) { !it.pending }.rows.map { it.tab }).containsExactly(
            NavTab.LIBRARY,
            NavTab.HOME,
            NavTab.SETTINGS,
        ).inOrder()

        graph.viewModel.setNavigationTabVisible(NavTab.HOME, false)
        val hidden = settled(graph) { s -> s.hiddenRows.any { it.tab == NavTab.HOME } }
        assertThat(hidden.hiddenRows.map { it.tab })
            .containsAtLeast(NavTab.SEARCH, NavTab.HOME)
        assertThat(stored(graph).navigation.tabs.map { it.tab }).containsExactly(
            NavTab.LIBRARY,
            NavTab.HOME,
            NavTab.SEARCH,
            NavTab.SETTINGS,
        ).inOrder()

        graph.viewModel.setNavigationTabVisible(NavTab.HOME, true)
        val shown = settled(graph) { s -> s.rows.any { it.tab == NavTab.HOME } }
        assertThat(shown.rows.map { it.tab }).containsExactly(
            NavTab.LIBRARY,
            NavTab.HOME,
            NavTab.SETTINGS,
        ).inOrder()
        assertThat(shown.failure).isNull()
    }

    @Test
    fun `hiding settings warns blocks and respects persisted suppression`() = runTest {
        val graph = graph()
        loaded(graph)

        graph.viewModel.setNavigationTabVisible(NavTab.SETTINGS, false)

        val warning = settled(graph) { it.hideSettingsWarningVisible }
        assertThat(warning.navigation.tabs.first { it.tab == NavTab.SETTINGS }.visible).isTrue()
        assertThat(stored(graph).navigation).isEqualTo(StyleNavigation())

        graph.viewModel.dismissHideSettingsWarning(doNotShowAgain = true)
        val suppressed = settled(graph) { it.hideSettingsWarningSuppressed }
        assertThat(suppressed.hideSettingsWarningVisible).isFalse()

        graph.viewModel.setNavigationTabVisible(NavTab.SETTINGS, false)
        val inline = settled(graph) { it.hideSettingsInlineWarning }
        assertThat(inline.navigation.tabs.first { it.tab == NavTab.SETTINGS }.visible).isTrue()

        graph.viewModel.setLibrarySettingsShortcut(true)
        settled(graph) { it.navigation.settingsShortcut.library }
        graph.viewModel.setNavigationTabVisible(NavTab.SETTINGS, false)
        val hidden = settled(graph) { s ->
            s.hiddenRows.any { it.tab == NavTab.SETTINGS }
        }
        assertThat(hidden.failure).isNull()
        assertThat(stored(graph).navigation.tabs.first { it.tab == NavTab.SETTINGS }.visible)
            .isFalse()

        graph.viewModel.setLibrarySettingsShortcut(false)
        val refused = settled(graph) { it.failure != null }
        assertThat(refused.failure?.message).contains("Settings must stay reachable")
        assertThat(stored(graph).navigation.settingsShortcut.library).isTrue()
    }

    @Test
    fun `chrome fields commit and reset per field and as a section`() = runTest {
        val graph = graph()
        loaded(graph)

        graph.viewModel.setNavigationType(
            StyleEditorNavigationOrientation.LANDSCAPE,
            NavigationType.BOTTOM_BAR,
        )
        settled(graph) { it.navigation.type.landscape == NavigationType.BOTTOM_BAR }

        graph.viewModel.setNavigationInverted(true)
        graph.viewModel.setNavigationTransparency(0.4f)
        graph.viewModel.setFloatingBarEnabled(true)
        graph.viewModel.setFloatingBarFullWidth(true)
        graph.viewModel.setFloatingBarHorizontalPadding(24f)
        graph.viewModel.setStatusBarProtectionEnabled(true)
        graph.viewModel.setStatusBarTransparency(0.25f)
        graph.viewModel.setNavigationBarProtectionEnabled(true)
        graph.viewModel.setNavigationBarTransparency(0.75f)

        val changed = settled(graph) { state ->
            state.navigation.inverted && state.navigation.transparency == 0.4f &&
                state.navigation.floatingBar.horizontalPaddingDp == 24f &&
                state.navigation.navigationBar.transparency == 0.75f
        }
        assertThat(changed.canResetNavigation).isTrue()
        val stored = stored(graph).navigation
        assertThat(stored.type.landscape).isEqualTo(NavigationType.BOTTOM_BAR)
        assertThat(stored.floatingBar.enabled).isTrue()
        assertThat(stored.floatingBar.fullWidth).isTrue()
        assertThat(stored.statusBar.enabled).isTrue()
        assertThat(stored.statusBar.transparency).isEqualTo(0.25f)
        assertThat(stored.navigationBar.enabled).isTrue()

        graph.viewModel.resetNavigationField(StyleEditorNavigationField.INVERTED)
        settled(graph) { !it.navigation.inverted }
        assertThat(stored(graph).navigation.transparency).isEqualTo(0.4f)

        graph.viewModel.resetNavigationScreen()
        val reset = settled(graph) { it.navigation == StyleNavigation() }
        assertThat(reset.canResetNavigation).isFalse()
        assertThat(stored(graph).navigation).isEqualTo(StyleNavigation())
    }

    @Test
    fun `floating padding and transparency keep their bounds and reset tabs restores base`() =
        runTest {
            val graph = graph(
                midDocument.copy(
                    navigation = StyleNavigation(
                        tabs = listOf(
                            StyleTabEntry(NavTab.LIBRARY),
                            StyleTabEntry(NavTab.HOME),
                            StyleTabEntry(NavTab.SEARCH, visible = false),
                            StyleTabEntry(NavTab.SETTINGS),
                        ),
                    ),
                ),
            )
            loaded(graph)

            graph.viewModel.setFloatingBarHorizontalPadding(99f)
            graph.viewModel.setNavigationTransparency(5f)
            val bounded = settled(graph) {
                it.navigation.floatingBar.horizontalPaddingDp == 32f &&
                    it.navigation.transparency == 1f
            }
            assertThat(bounded.failure).isNull()

            graph.viewModel.resetNavigationTabs()
            val tabsReset = settled(graph) { state ->
                state.navigation.tabs == StyleNavigation().tabs
            }
            assertThat(tabsReset.canResetTabs).isFalse()
            assertThat(tabsReset.navigation.transparency).isEqualTo(1f)
        }
}
