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
import app.omnisonic.core.model.style.ControlButtonStyle
import app.omnisonic.core.model.style.ControlButtonSize
import app.omnisonic.core.model.style.NowPlayingBlock
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.StyleCompactPlayer
import app.omnisonic.core.model.style.StyleControlButton
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleExpandedPlayer
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.core.model.style.StyleTemplatePlaceholder
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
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
 * The now-playing layout editor (TODO 8f2): reorder commits once and persists,
 * insert adds exactly one allowed block, hiding is reversible and can never
 * hide CONTROLS, the D-110 selected block/button reset restores only the
 * selected entry and keeps siblings, an edit on a built-in goes through the
 * D-116 Q6 auto-copy, and the 8b template slots drive the committed insert.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StyleEditorNowPlayingViewModelTest {

    @TempDir
    lateinit var tempDir: File

    private val mainDispatcher = UnconfinedTestDispatcher()

    private val logger = OmnisonicLogger(LogSink { _, _, _, _ -> })

    private val alphaDocument = StyleDocument(id = "alpha", name = "Alpha")

    /**
     * The derivation base used by the reset cases: its compact composition hides
     * TITLE and outlines PREVIOUS, and its portrait play/pause is SMALL — so a
     * reset has a real base entry to restore without touching siblings.
     */
    private val betaDocument = StyleDocument(
        id = "beta",
        name = "Beta",
        nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(
                blocks = listOf(
                    NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                    NowPlayingBlock(NowPlayingBlockKind.TITLE, visible = false),
                    NowPlayingBlock(NowPlayingBlockKind.SUBTITLE),
                    NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                    NowPlayingBlock(NowPlayingBlockKind.PROGRESS),
                ),
                buttons = listOf(
                    StyleControlButton(PlayerAction.PREVIOUS, style = ControlButtonStyle.OUTLINED),
                    StyleControlButton(PlayerAction.PLAY_PAUSE),
                    StyleControlButton(PlayerAction.NEXT),
                ),
            ),
            expanded = OrientationPair(
                portrait = StyleExpandedPlayer(
                    buttons = listOf(
                        StyleControlButton(PlayerAction.SHUFFLE),
                        StyleControlButton(PlayerAction.PREVIOUS),
                        StyleControlButton(
                            action = PlayerAction.PLAY_PAUSE,
                            size = ControlButtonSize.SMALL,
                        ),
                        StyleControlButton(PlayerAction.NEXT),
                        StyleControlButton(PlayerAction.REPEAT),
                    ),
                ),
                landscape = StyleExpandedPlayer(),
            ),
        ),
    )

    /** The edited user style; its third compact button is a sibling edit to keep. */
    private val midDocument = StyleDocument(
        id = "mid",
        name = "Mid",
        nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(
                buttons = listOf(
                    StyleControlButton(PlayerAction.PREVIOUS),
                    StyleControlButton(PlayerAction.PLAY_PAUSE),
                    StyleControlButton(PlayerAction.NEXT, style = ControlButtonStyle.TEXT),
                ),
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
        val writes: WriteCounter,
    )

    private class WriteCounter {
        var count = 0
    }

    private fun text(document: StyleDocument): String =
        (StyleWriter.write(document) as StyleWriteResult.Written).text

    private fun stylesDir(): File = File(tempDir, StyleRepository.STYLES_DIRECTORY)

    private fun graph(pointer: String? = "mid", failWrites: () -> Boolean = { false }): Graph {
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
                if (failWrites()) false else temp.renameTo(target)
            },
        )
        repository.write(midDocument)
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
            writes = writes,
        )
    }

    private suspend fun loaded(graph: Graph): StyleEditorNowPlayingState =
        withTimeout(5_000) { graph.viewModel.nowPlayingState.first { it.activeId != null } }

    private suspend fun settled(
        graph: Graph,
        predicate: (StyleEditorNowPlayingState) -> Boolean,
    ): StyleEditorNowPlayingState = withTimeout(5_000) {
        graph.viewModel.nowPlayingState.first {
            it.activeId != null && !it.pending && predicate(it)
        }
    }

    private fun stored(graph: Graph, id: String): StyleDocument =
        (graph.repository.read(id) as StyleReadResult.Loaded).document

    private fun kinds(document: StyleDocument, surface: StyleEditorPlayerSurface): List<NowPlayingBlockKind> =
        document.playerSnapshot(surface).blocks.map { it.kind }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `moving a block commits once and persists the new stored order`(): Unit = runTest {
        val graph = graph()
        val before = loaded(graph)
        val writesBefore = graph.writes.count

        graph.viewModel.moveNowPlayingBlock(NowPlayingBlockKind.ARTWORK, 1)

        val state = settled(graph) {
            it.blocks.firstOrNull()?.kind == NowPlayingBlockKind.TITLE
        }
        assertThat(state.failure).isNull()
        assertThat(kinds(stored(graph, "mid"), StyleEditorPlayerSurface.COMPACT))
            .containsExactly(
                NowPlayingBlockKind.TITLE,
                NowPlayingBlockKind.ARTWORK,
                NowPlayingBlockKind.SUBTITLE,
                NowPlayingBlockKind.CONTROLS,
                NowPlayingBlockKind.PROGRESS,
            )
            .inOrder()
        assertThat(graph.writes.count).isEqualTo(writesBefore + 1)
        assertThat(before.blocks.first().kind).isEqualTo(NowPlayingBlockKind.ARTWORK)
    }

    @Test
    fun `a move past the start is refused with no write`(): Unit = runTest {
        val graph = graph()
        loaded(graph)
        val before = stored(graph, "mid")

        graph.viewModel.moveNowPlayingBlock(NowPlayingBlockKind.ARTWORK, -1)

        val state = settled(graph) { it.failure != null }
        assertThat(state.failure?.kind).isEqualTo(StyleEditorCommandKind.MOVE_BLOCK)
        assertThat(state.failure?.message).isNotEmpty()
        assertThat(graph.writes.count).isEqualTo(0)
        assertThat(stored(graph, "mid")).isEqualTo(before)
    }

    @Test
    fun `compact never offers QUEUE or LYRICS and a forced insert is rejected before persistence`(): Unit =
        runTest {
            val graph = graph()
            val before = loaded(graph)
            // T8A-03: the compact bar has no secondary row, so the editor must
            // not offer kinds whose resolved actions nobody paints.
            assertThat(before.insertableKinds).isEmpty()
            val beforeDocument = stored(graph, "mid")

            graph.viewModel.insertNowPlayingBlock(NowPlayingBlockKind.QUEUE)

            val state = settled(graph) { it.failure != null }
            assertThat(state.failure?.kind).isEqualTo(StyleEditorCommandKind.INSERT_BLOCK)
            assertThat(state.failure?.message).contains("not supported in the compact player")
            assertThat(graph.writes.count).isEqualTo(0)
            assertThat(stored(graph, "mid")).isEqualTo(beforeDocument)
        }

    @Test
    fun `a forced compact LYRICS insert is rejected before persistence`(): Unit = runTest {
        val graph = graph()
        val before = loaded(graph)
        // T8A-03: compact has no secondary row or art/lyrics host, so LYRICS is
        // never offered; the QUEUE case above covers the parallel kind.
        assertThat(before.insertableKinds).doesNotContain(NowPlayingBlockKind.LYRICS)
        val beforeDocument = stored(graph, "mid")
        withTimeout(5_000) { graph.viewModel.hubState.first { it.activeStyleName != null } }

        graph.viewModel.insertNowPlayingBlock(NowPlayingBlockKind.LYRICS)

        val state = settled(graph) { it.failure != null }
        assertThat(state.failure?.kind).isEqualTo(StyleEditorCommandKind.INSERT_BLOCK)
        assertThat(state.failure?.message).contains("not supported in the compact player")
        assertThat(graph.writes.count).isEqualTo(0)
        assertThat(stored(graph, "mid")).isEqualTo(beforeDocument)
        assertThat(graph.viewModel.hubState.value.undoAvailable).isFalse()
    }

    @Test
    fun `a forced compact top bar slot insert is rejected at nowPlaying compact topBar`(): Unit =
        runTest {
            val graph = graph()
            loaded(graph)
            val beforeDocument = stored(graph, "mid")
            withTimeout(5_000) {
                graph.viewModel.hubState.first { it.activeStyleName != null }
            }

            // T8A-02: the compact editor offers only the two text-block slots,
            // but a programmatic insert must still fail typed at the schema
            // boundary instead of persisting an unpainted compact top bar.
            graph.viewModel.insertTemplatePlaceholder(
                surface = StyleEditorPlayerSurface.COMPACT,
                slot = StyleEditorTextSlot.TOP_BAR_TITLE,
                caret = 0,
                placeholder = StyleTemplatePlaceholder.ARTIST,
            )

            val failure = withTimeout(5_000) {
                graph.viewModel.templateInsertFailureFlow.first { it != null }
            }
            assertThat(failure?.kind).isEqualTo(StyleEditorCommandKind.INSERT_TEMPLATE)
            assertThat(failure?.message).contains("nowPlaying.compact.topBar")
            assertThat(graph.writes.count).isEqualTo(0)
            assertThat(stored(graph, "mid")).isEqualTo(beforeDocument)
            assertThat(graph.viewModel.hubState.value.undoAvailable).isFalse()
        }

    @Test
    fun `insert of a kind already present is refused with no write`(): Unit = runTest {
        val graph = graph()
        loaded(graph)
        val before = stored(graph, "mid")

        graph.viewModel.insertNowPlayingBlock(NowPlayingBlockKind.TITLE)

        val state = settled(graph) { it.failure != null }
        assertThat(state.failure?.kind).isEqualTo(StyleEditorCommandKind.INSERT_BLOCK)
        assertThat(graph.writes.count).isEqualTo(0)
        assertThat(stored(graph, "mid")).isEqualTo(before)
    }

    @Test
    fun `hiding a block is reversible and lists it in the hidden section`(): Unit = runTest {
        val graph = graph()
        loaded(graph)

        graph.viewModel.setNowPlayingBlockVisible(NowPlayingBlockKind.SUBTITLE, false)

        val hidden = settled(graph) {
            it.hiddenBlocks.any { block -> block.kind == NowPlayingBlockKind.SUBTITLE }
        }
        assertThat(hidden.failure).isNull()
        assertThat(hidden.blocks.map { it.kind }).doesNotContain(NowPlayingBlockKind.SUBTITLE)
        assertThat(
            stored(graph, "mid").playerSnapshot(StyleEditorPlayerSurface.COMPACT)
                .blocks.first { it.kind == NowPlayingBlockKind.SUBTITLE }.visible,
        ).isFalse()

        graph.viewModel.setNowPlayingBlockVisible(NowPlayingBlockKind.SUBTITLE, true)

        val shown = settled(graph) {
            it.hiddenBlocks.isEmpty() && it.blocks.any { block -> block.kind == NowPlayingBlockKind.SUBTITLE }
        }
        assertThat(shown.failure).isNull()
        assertThat(
            stored(graph, "mid").playerSnapshot(StyleEditorPlayerSurface.COMPACT)
                .blocks.first { it.kind == NowPlayingBlockKind.SUBTITLE }.visible,
        ).isTrue()
        assertThat(graph.writes.count).isEqualTo(2)
    }

    @Test
    fun `hiding the controls block is refused and keeps the essential invariant`(): Unit = runTest {
        val graph = graph()
        loaded(graph)
        val before = stored(graph, "mid")

        graph.viewModel.setNowPlayingBlockVisible(NowPlayingBlockKind.CONTROLS, false)

        val state = settled(graph) { it.failure != null }
        assertThat(state.failure?.kind).isEqualTo(StyleEditorCommandKind.SET_BLOCK_VISIBLE)
        assertThat(state.failure?.message).contains("CONTROLS")
        assertThat(graph.writes.count).isEqualTo(0)
        // The stored document still decodes, so the D-90 invariant was never broken.
        assertThat(stored(graph, "mid")).isEqualTo(before)
        assertThat(
            stored(graph, "mid").playerSnapshot(StyleEditorPlayerSurface.COMPACT)
                .blocks.first { it.kind == NowPlayingBlockKind.CONTROLS }.visible,
        ).isTrue()
    }

    @Test
    fun `per-block reset restores only the selected block and keeps its sibling`(): Unit = runTest {
        val graph = graph()
        loaded(graph)
        graph.viewModel.selectNowPlayingSurface(StyleEditorPlayerSurface.EXPANDED_PORTRAIT)
        settled(graph) { it.surface == StyleEditorPlayerSurface.EXPANDED_PORTRAIT }

        graph.viewModel.setNowPlayingBlockVisible(NowPlayingBlockKind.TITLE, false)
        settled(graph) { state -> state.hiddenBlocks.any { it.kind == NowPlayingBlockKind.TITLE } }
        graph.viewModel.setNowPlayingBlockVisible(NowPlayingBlockKind.SUBTITLE, false)
        val edited = settled(graph) { state ->
            state.hiddenBlocks.map { it.kind }.containsAll(
                listOf(NowPlayingBlockKind.TITLE, NowPlayingBlockKind.SUBTITLE),
            )
        }
        assertThat(
            edited.hiddenBlocks.first { it.kind == NowPlayingBlockKind.TITLE }.canReset,
        ).isTrue()

        graph.viewModel.resetNowPlayingBlock(NowPlayingBlockKind.TITLE)

        val reset = settled(graph) { state ->
            state.blocks.any { it.kind == NowPlayingBlockKind.TITLE } &&
                state.hiddenBlocks.any { it.kind == NowPlayingBlockKind.SUBTITLE }
        }
        assertThat(reset.failure).isNull()
        val portrait = stored(graph, "mid")
            .playerSnapshot(StyleEditorPlayerSurface.EXPANDED_PORTRAIT)
        assertThat(portrait.blocks.first { it.kind == NowPlayingBlockKind.TITLE }.visible).isTrue()
        assertThat(portrait.blocks.first { it.kind == NowPlayingBlockKind.SUBTITLE }.visible).isFalse()
    }

    @Test
    fun `per-button reset restores only the selected button and keeps sibling slots`(): Unit = runTest {
        val graph = graph()
        val loadedState = loaded(graph)
        assertThat(loadedState.buttons.first { it.index == 0 }.canReset).isTrue()

        graph.viewModel.resetNowPlayingButton(0)

        val state = settled(graph) { it.buttons.firstOrNull()?.canReset == false }
        assertThat(state.failure).isNull()
        val buttons = stored(graph, "mid")
            .playerSnapshot(StyleEditorPlayerSurface.COMPACT)
            .buttons
        assertThat(buttons[0]).isEqualTo(
            betaDocument.nowPlaying.compact.buttons[0],
        )
        assertThat(buttons[2].style).isEqualTo(ControlButtonStyle.TEXT)
        assertThat(graph.writes.count).isEqualTo(1)
    }

    @Test
    fun `a layout edit on a built-in copies it first and leaves the built-in untouched`(): Unit =
        runTest {
            val graph = graph(pointer = null)
            loaded(graph)

            graph.viewModel.moveNowPlayingBlock(NowPlayingBlockKind.ARTWORK, 1)

            val state = settled(graph) { it.activeId != null && it.activeId != "alpha" }
            assertThat(state.failure).isNull()
            val copyId = checkNotNull(state.activeId)
            assertThat(copyId).isNotEqualTo("alpha")
            assertThat(stored(graph, "alpha")).isEqualTo(alphaDocument)
            assertThat(
                kinds(stored(graph, copyId), StyleEditorPlayerSurface.COMPACT).first(),
            ).isEqualTo(NowPlayingBlockKind.TITLE)
            assertThat(graph.writes.count).isEqualTo(2)
            assertThat(withTimeout(5_000) { graph.store.activeId.first() }).isEqualTo(copyId)
        }

    @Test
    fun `the template slots drive the committed insert at the shown caret`(): Unit = runTest {
        val graph = graph()
        val state = loaded(graph)
        // T8A-02: the compact surface has no fixed top-bar slots to edit.
        assertThat(state.textSlots.map { it.slot }).containsExactly(
            StyleEditorTextSlot.TEXT_TITLE,
            StyleEditorTextSlot.TEXT_SUBTITLE,
        ).inOrder()
        val title = state.textSlots.first { it.slot == StyleEditorTextSlot.TEXT_TITLE }
        assertThat(title.template).isEqualTo("%title%")

        graph.viewModel.insertTemplatePlaceholder(
            StyleEditorPlayerSurface.COMPACT,
            StyleEditorTextSlot.TEXT_TITLE,
            title.template.length,
            StyleTemplatePlaceholder.ALBUM,
        )

        val updated = settled(graph) { it.failure == null && it.textSlots.first { slot ->
            slot.slot == StyleEditorTextSlot.TEXT_TITLE
        }.template == "%title%%album%" }
        assertThat(updated.failure).isNull()
        val storedText = stored(graph, "mid")
            .playerSnapshot(StyleEditorPlayerSurface.COMPACT)
            .text
        assertThat(storedText.title.template).isEqualTo("%title%%album%")
        assertThat(graph.writes.count).isEqualTo(1)
    }

    @Test
    fun `a failed layout write stays typed and changes nothing`(): Unit = runTest {
        var failing = false
        val graph = graph(failWrites = { failing })
        loaded(graph)
        failing = true

        graph.viewModel.moveNowPlayingBlock(NowPlayingBlockKind.TITLE, -1)

        val state = withTimeout(5_000) {
            graph.viewModel.nowPlayingState.first { it.failure != null && !it.pending }
        }
        assertThat(state.failure?.kind).isEqualTo(StyleEditorCommandKind.MOVE_BLOCK)
        assertThat(state.failure?.message).isNotEmpty()
        assertThat(stored(graph, "mid")).isEqualTo(midDocument)
    }

    @Test
    fun `the now playing screen reset restores the section, keeps the app section and records one undo`(): Unit =
        runTest {
            val graph = graph()
            loaded(graph)

            graph.viewModel.setNowPlayingBlockVisible(NowPlayingBlockKind.SUBTITLE, false)
            val edited = settled(graph) {
                it.hiddenBlocks.any { block -> block.kind == NowPlayingBlockKind.SUBTITLE }
            }
            assertThat(edited.canResetScreen).isTrue()
            val appBefore = stored(graph, "mid").app
            val writesBefore = graph.writes.count

            graph.viewModel.resetNowPlayingScreen()

            val reset = settled(graph) { !it.canResetScreen }
            assertThat(reset.failure).isNull()
            val after = stored(graph, "mid")
            assertThat(after.nowPlaying).isEqualTo(betaDocument.nowPlaying)
            assertThat(after.app).isEqualTo(appBefore)
            assertThat(graph.writes.count).isEqualTo(writesBefore + 1)
            assertThat(
                withTimeout(5_000) { graph.viewModel.hubState.first { it.undoAvailable } }
                    .undoAvailable,
            ).isTrue()
        }

    @Test
    fun `the now playing screen reset is not offered when the section already matches the base`(): Unit =
        runTest {
            val graph = graph()
            // mid's base is beta and its compact buttons already differ, so reset
            // mid's section first through a real edit + reset to reach the base.
            val state = loaded(graph)
            assertThat(state.canResetScreen).isTrue()

            graph.viewModel.resetNowPlayingScreen()

            val reset = settled(graph) { !it.canResetScreen }
            assertThat(reset.failure).isNull()
            assertThat(stored(graph, "mid").nowPlaying).isEqualTo(betaDocument.nowPlaying)
            assertThat(graph.viewModel.nowPlayingState.value.canResetScreen).isFalse()
        }

    @Test
    fun `the now playing screen reset is stale after an external write between observation and click`(): Unit =
        runTest {
            val graph = graph()
            val observed = loaded(graph)
            assertThat(observed.canResetScreen).isTrue()
            val external = midDocument.copy(
                nowPlaying = midDocument.nowPlaying.copy(
                    compact = midDocument.nowPlaying.compact.copy(
                        buttons = midDocument.nowPlaying.compact.buttons.reversed(),
                    ),
                ),
            )
            val externalText = text(external)
            val file = File(stylesDir(), "mid.json")
            file.writeText(externalText, Charsets.UTF_8)
            val writesBefore = graph.writes.count
            val undoBefore = graph.viewModel.sessionUndoCount.value

            // No repository.changes emission: the screen still shows the observed
            // revision, so the reset must refuse instead of resetting a document
            // it never displayed.
            graph.viewModel.resetNowPlayingScreen()

            val state = withTimeout(5_000) {
                graph.viewModel.nowPlayingState.first { !it.pending && (it.failure != null || !it.canResetScreen) }
            }
            assertThat(state.failure?.kind).isEqualTo(StyleEditorCommandKind.RESET_SCREEN)
            assertThat(state.failure?.message).contains("style changed")
            assertThat(file.readText(Charsets.UTF_8)).isEqualTo(externalText)
            assertThat(graph.writes.count).isEqualTo(writesBefore)
            assertThat(graph.viewModel.sessionUndoCount.value).isEqualTo(undoBefore)
            assertThat(state.blocks.map { it.kind }).isEqualTo(observed.blocks.map { it.kind })
            assertThat(state.hiddenBlocks.map { it.kind })
                .isEqualTo(observed.hiddenBlocks.map { it.kind })
            assertThat(state.pending).isFalse()
        }

    @Test
    fun `remaining time toggles and resets only the selected expanded surface`(): Unit = runTest {
        val graph = graph()
        loaded(graph)
        graph.viewModel.selectNowPlayingSurface(StyleEditorPlayerSurface.EXPANDED_PORTRAIT)
        val before = settled(graph) { it.surface == StyleEditorPlayerSurface.EXPANDED_PORTRAIT }
        assertThat(before.showRemainingTime).isTrue()
        assertThat(before.canResetShowRemainingTime).isFalse()
        val writesBefore = graph.writes.count

        graph.viewModel.setShowRemainingTime(false)

        val off = settled(graph) {
            !it.showRemainingTime && !it.pending
        }
        assertThat(off.failure).isNull()
        val storedOff = stored(graph, "mid")
        assertThat(storedOff.nowPlaying.expanded.portrait.progress.showRemainingTime).isFalse()
        assertThat(storedOff.nowPlaying.expanded.landscape.progress.showRemainingTime).isTrue()
        assertThat(storedOff.nowPlaying.compact.progress.showRemainingTime).isFalse()
        assertThat(off.canResetShowRemainingTime).isTrue()
        assertThat(graph.writes.count).isEqualTo(writesBefore + 1)

        graph.viewModel.resetShowRemainingTime()

        val restored = settled(graph) { it.showRemainingTime && !it.pending }
        assertThat(restored.failure).isNull()
        assertThat(restored.canResetShowRemainingTime).isFalse()
        assertThat(stored(graph, "mid").nowPlaying.expanded.portrait.progress.showRemainingTime).isTrue()
        assertThat(stored(graph, "mid").nowPlaying.expanded.landscape.progress.showRemainingTime).isTrue()
        assertThat(graph.writes.count).isEqualTo(writesBefore + 2)
    }

    @Test
    fun `compact never offers remaining time and the forced command writes nothing`(): Unit = runTest {
        val graph = graph()
        val state = loaded(graph)
        assertThat(state.surface).isEqualTo(StyleEditorPlayerSurface.COMPACT)
        assertThat(state.canResetShowRemainingTime).isFalse()
        val writesBefore = graph.writes.count

        graph.viewModel.setShowRemainingTime(true)

        val after = withTimeout(5_000) {
            graph.viewModel.nowPlayingState.first { !it.pending }
        }
        assertThat(after.failure).isNull()
        assertThat(graph.writes.count).isEqualTo(writesBefore)
        assertThat(stored(graph, "mid").nowPlaying.compact.progress.showRemainingTime).isFalse()
    }

    @Test
    fun `a remaining time write is stale after an external edit between observation and click`(): Unit =
        runTest {
            val graph = graph()
            loaded(graph)
            graph.viewModel.selectNowPlayingSurface(StyleEditorPlayerSurface.EXPANDED_PORTRAIT)
            val observed = settled(graph) {
                it.surface == StyleEditorPlayerSurface.EXPANDED_PORTRAIT
            }
            assertThat(observed.showRemainingTime).isTrue()
            val external = midDocument.copy(
                nowPlaying = midDocument.nowPlaying.copy(
                    compact = midDocument.nowPlaying.compact.copy(
                        buttons = midDocument.nowPlaying.compact.buttons.reversed(),
                    ),
                ),
            )
            val externalText = text(external)
            val file = File(stylesDir(), "mid.json")
            file.writeText(externalText, Charsets.UTF_8)
            val writesBefore = graph.writes.count

            graph.viewModel.setShowRemainingTime(false)

            val state = withTimeout(5_000) {
                graph.viewModel.nowPlayingState.first { !it.pending && it.failure != null }
            }
            assertThat(state.failure?.kind).isEqualTo(StyleEditorCommandKind.SET_SHOW_REMAINING_TIME)
            assertThat(state.failure?.message).contains("style changed")
            assertThat(file.readText(Charsets.UTF_8)).isEqualTo(externalText)
            assertThat(graph.writes.count).isEqualTo(writesBefore)
        }
}
