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
import app.omnisonic.core.model.style.QualityTier
import app.omnisonic.core.model.style.StyleApp
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleEffects
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import app.omnisonic.style.BackdropLayerType
import app.omnisonic.style.DefaultBackdropStacks
import app.omnisonic.style.EffectsQuality
import app.omnisonic.style.ProfileStyleTokenSource
import app.omnisonic.style.StyleTokenResolver
import app.omnisonic.style.renderPlan
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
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
 * The Now playing background card (TODO 8e2, D-13/D-101): the absent
 * background is the shipped default stack, every preset writes only
 * `nowPlaying.background` and round-trips to the exact stack 8e1's renderer
 * resolves, reset restores the derivation base's background, degradation is
 * reported instead of hidden, the one legibility consumer writes only its
 * field, and a failed write keeps its typed shape.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StyleEditorBackgroundViewModelTest {

    @TempDir
    lateinit var tempDir: File

    private val mainDispatcher = UnconfinedTestDispatcher()

    private val logger = OmnisonicLogger(LogSink { _, _, _, _ -> })

    private val alphaDocument = StyleDocument(id = "alpha", name = "Alpha")

    private val betaDocument = StyleDocument(id = "beta", name = "Beta")

    /** A built-in whose background is a real, non-null art stack. */
    private val betaArtDocument = StyleDocument(
        id = "beta-art",
        name = "Beta Art",
        nowPlaying = StyleNowPlaying(
            background = StyleEditorBackgroundPreset.ART_BLURRED.document(),
        ),
    )

    private val midDocument = StyleDocument(
        id = "mid",
        name = "Mid",
        app = StyleApp(effects = StyleEffects(quality = QualityTier.LOW)),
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
        val replaceThreads: MutableList<String>,
        val readThreads: MutableList<String>,
    )

    private class WriteCounter {
        var count = 0
    }

    private fun text(document: StyleDocument): String =
        (StyleWriter.write(document) as StyleWriteResult.Written).text

    private fun stylesDir(): File = File(tempDir, StyleRepository.STYLES_DIRECTORY)

    private fun graph(
        pointer: String? = null,
        failWrites: () -> Boolean = { false },
        recordDerivation: Boolean = true,
        derivationBase: String = "beta",
        // T8R-E6: makes one specific file's read throw, for the Unreadable shape.
        readFailureFor: String? = null,
        // Tied to the test dispatcher so `runTest`'s virtual time governs the hop.
        ioDispatcher: CoroutineDispatcher = mainDispatcher,
    ): Graph {
        val writes = WriteCounter()
        val replaceThreads = mutableListOf<String>()
        val readThreads = mutableListOf<String>()
        val repository = StyleRepository(
            stylesDir = stylesDir(),
            assets = MapStyleAssets(
                mapOf(
                    "alpha.json" to text(alphaDocument),
                    "beta.json" to text(betaDocument),
                    "beta-art.json" to text(betaArtDocument),
                ),
            ),
            logger = logger,
            replace = { temp, target ->
                replaceThreads += Thread.currentThread().name
                writes.count += 1
                if (failWrites()) false else temp.renameTo(target)
            },
            readText = { file ->
                if (readFailureFor != null && file.name == "$readFailureFor.json") {
                    throw IOException("unreadable test file")
                }
                readThreads += Thread.currentThread().name
                file.readText(Charsets.UTF_8)
            },
        )
        repository.write(midDocument)
        writes.count = 0
        val derivations = FileStyleDerivationStore(File(tempDir, "style-derivations.json"))
        if (recordDerivation) derivations.set("mid", derivationBase)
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
            viewModel = StyleEditorViewModel(store, tokenSource, repository, coordinator, ioDispatcher),
            store = store,
            repository = repository,
            writes = writes,
            replaceThreads = replaceThreads,
            readThreads = readThreads,
        )
    }

    private suspend fun loaded(graph: Graph): StyleEditorBackgroundState =
        withTimeout(5_000) { graph.viewModel.backgroundState.first { it.activeId != null } }

    private suspend fun settled(
        graph: Graph,
        predicate: (StyleEditorBackgroundState) -> Boolean,
    ): StyleEditorBackgroundState =
        withTimeout(5_000) {
            graph.viewModel.backgroundState.first {
                it.activeId != null && it.pendingField == null && predicate(it)
            }
        }

    private fun stored(graph: Graph, id: String): StyleDocument =
        (graph.repository.read(id) as StyleReadResult.Loaded).document

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `an absent background keeps the default stack`(): Unit = runTest {
        val graph = graph()

        val state = loaded(graph)

        assertThat(state.activeId).isEqualTo("alpha")
        assertThat(state.background).isNull()
        assertThat(state.selectedPreset).isEqualTo(StyleEditorBackgroundPreset.SUBTLE)
        assertThat(state.resolvedStack).isEqualTo(DefaultBackdropStacks.SUBTLE)
        assertThat(state.canResetBackground).isFalse()
        assertThat(state.failure).isNull()
    }

    @Test
    fun `selecting a preset writes only the background field`(): Unit = runTest {
        val graph = graph(pointer = "mid")
        loaded(graph)

        for (preset in StyleEditorBackgroundPreset.entries) {
            val before = stored(graph, "mid")
            val writesBefore = graph.writes.count

            graph.viewModel.setBackgroundPreset(preset)
            val state = settled(graph) { it.selectedPreset == preset }

            assertThat(state.failure).isNull()
            val after = stored(graph, "mid")
            assertThat(after).isEqualTo(
                before.copy(nowPlaying = before.nowPlaying.copy(background = preset.document())),
            )
            assertThat(after.app).isEqualTo(before.app)
            assertThat(after.pages).isEqualTo(before.pages)
            assertThat(after.home).isEqualTo(before.home)
            val changed = before.nowPlaying.background != preset.document()
            assertThat(graph.writes.count).isEqualTo(writesBefore + if (changed) 1 else 0)
        }
    }

    @Test
    fun `each selectable preset round-trips through the writer to the resolved stack`(): Unit =
        runTest {
            val graph = graph(pointer = "mid")
            loaded(graph)

            for (preset in StyleEditorBackgroundPreset.entries) {
                graph.viewModel.setBackgroundPreset(preset)
                settled(graph) { it.selectedPreset == preset }

                val storedDocument = stored(graph, "mid")
                assertThat(storedDocument.nowPlaying.background).isEqualTo(preset.document())
                assertThat(StyleTokenResolver.resolve(storedDocument).effects.backdropStack)
                    .isEqualTo(preset.stack())
            }
        }

    @Test
    fun `an unchanged preset writes nothing`(): Unit = runTest {
        val graph = graph()
        loaded(graph)

        graph.viewModel.setBackgroundPreset(StyleEditorBackgroundPreset.SUBTLE)

        val state = settled(graph) { it.selectedPreset == StyleEditorBackgroundPreset.SUBTLE }
        assertThat(state.selectedPreset).isEqualTo(StyleEditorBackgroundPreset.SUBTLE)
        assertThat(graph.writes.count).isEqualTo(0)
        assertThat(stylesDir().listFiles()?.map { it.name }).containsExactly("mid.json")
    }

    @Test
    fun `reset restores the default background`(): Unit = runTest {
        val graph = graph(pointer = "mid")
        loaded(graph)

        graph.viewModel.setBackgroundPreset(StyleEditorBackgroundPreset.ART_BLURRED)
        val selected = settled(graph) {
            it.selectedPreset == StyleEditorBackgroundPreset.ART_BLURRED
        }
        assertThat(selected.canResetBackground).isTrue()
        assertThat(selected.baseBackground).isNull()

        graph.viewModel.resetBackground()

        val reset = settled(graph) { it.selectedPreset == StyleEditorBackgroundPreset.SUBTLE }
        assertThat(reset.failure).isNull()
        assertThat(reset.canResetBackground).isFalse()
        assertThat(stored(graph, "mid").nowPlaying.background).isNull()
    }

    @Test
    fun `a preset whose layers the renderer cannot fully draw is marked, never hidden`() {
        val apiLevel = 29
        val quality = QualityTier.AUTO

        val degraded = StyleEditorBackgroundPreset.entries
            .filter { it.degradedLayerTypes(quality, apiLevel).isNotEmpty() }

        assertThat(degraded).containsExactly(StyleEditorBackgroundPreset.ART_BLURRED)
        assertThat(StyleEditorBackgroundPreset.ART_BLURRED.degradedLayerTypes(quality, apiLevel))
            .contains(BackdropLayerType.BLUR)
        assertThat(StyleEditorBackgroundPreset.SOLID.degradedLayerTypes(quality, apiLevel)).isEmpty()

        StyleEditorBackgroundPreset.entries.forEach { preset ->
            val plan = preset.stack().renderPlan(EffectsQuality.LOW, apiLevel)
            // Every selectable preset still paints something, and anything the
            // plan drops is exactly the documented API-floor degradation.
            assertThat(plan.paints).isNotEmpty()
            assertThat(plan.unsupported.all { !it.supportedOn(apiLevel) }).isTrue()
            assertThat(preset.isRenderable(apiLevel)).isTrue()

            // At a fully capable level and tier nothing is dropped: no preset
            // exposes a layer kind the renderer has no paint path for.
            val full = preset.stack().renderPlan(EffectsQuality.HIGH, 34)
            assertThat(full.unsupported).isEmpty()
            assertThat(full.paints.map { it.layer }).containsExactlyElementsIn(preset.stack().layers)
        }
    }

    @Test
    fun `the legibility shield writes only the legibility field`(): Unit = runTest {
        val graph = graph(pointer = "mid")
        val initial = loaded(graph)
        assertThat(initial.legibilityShield).isTrue()

        graph.viewModel.setLegibilityShield(false)

        val state = settled(graph) { !it.legibilityShield }
        assertThat(state.failure).isNull()
        val storedDocument = stored(graph, "mid")
        assertThat(storedDocument.app.effects.legibilityShield).isFalse()
        assertThat(storedDocument.app.effects.copy(legibilityShield = true))
            .isEqualTo(midDocument.app.effects)
        assertThat(storedDocument.nowPlaying).isEqualTo(midDocument.nowPlaying)
        assertThat(graph.writes.count).isEqualTo(1)
    }

    @Test
    fun `selecting a preset on a built-in copies it first and leaves the built-in untouched`(): Unit =
        runTest {
            val graph = graph()
            loaded(graph)

            graph.viewModel.setBackgroundPreset(StyleEditorBackgroundPreset.SOLID)

            val state = settled(graph) { it.activeId != "alpha" }
            assertThat(state.failure).isNull()
            val copyId = checkNotNull(state.activeId)
            assertThat(copyId).isNotEqualTo("alpha")
            assertThat(stored(graph, "alpha")).isEqualTo(alphaDocument)
            assertThat(stored(graph, copyId).nowPlaying.background)
                .isEqualTo(StyleEditorBackgroundPreset.SOLID.document())
            assertThat(graph.writes.count).isEqualTo(2)
            assertThat(withTimeout(5_000) { graph.store.activeId.first() }).isEqualTo(copyId)
        }

    @Test
    fun `a failed background write stays typed and changes nothing`(): Unit = runTest {
        var failing = false
        val graph = graph(pointer = "mid", failWrites = { failing })
        loaded(graph)
        failing = true

        graph.viewModel.setBackgroundPreset(StyleEditorBackgroundPreset.SOLID)

        val state = withTimeout(5_000) {
            graph.viewModel.backgroundState.first {
                it.failure != null && it.pendingField == null
            }
        }
        val failure = checkNotNull(state.failure)
        assertThat(failure.field).isEqualTo(StyleEditorBackgroundField.PRESET)
        assertThat(failure.kind).isEqualTo(StyleEditorAppearanceFailureKind.FAILED)
        assertThat(failure.styleId).isEqualTo("mid")
        assertThat(failure.message).isNotEmpty()
        assertThat(state.selectedPreset).isEqualTo(StyleEditorBackgroundPreset.SUBTLE)
        assertThat(stored(graph, "mid")).isEqualTo(midDocument)
    }

    @Test
    fun `a missing derivation base requires an explicit base choice and writes nothing`(): Unit =
        runTest {
            val graph = graph(pointer = "mid", recordDerivation = false)
            val state = loaded(graph)

            assertThat(state.baseChoiceRequired).isTrue()
            assertThat(state.canResetBackground).isFalse()
            assertThat(state.recordedBaseId).isNull()
            assertThat(state.resetBaseChoices.map { it.id })
                .containsExactly("alpha", "beta", "beta-art")

            graph.viewModel.setBackgroundPreset(StyleEditorBackgroundPreset.ART_BLURRED)
            settled(graph) { it.selectedPreset == StyleEditorBackgroundPreset.ART_BLURRED }
            val writesBefore = graph.writes.count

            graph.viewModel.resetBackground()

            assertThat(graph.writes.count).isEqualTo(writesBefore)
            assertThat(stored(graph, "mid").nowPlaying.background)
                .isEqualTo(StyleEditorBackgroundPreset.ART_BLURRED.document())
        }

    @Test
    fun `choosing a base explicitly restores that base's background`(): Unit = runTest {
        val graph = graph(pointer = "mid", recordDerivation = false)
        loaded(graph)
        graph.viewModel.setBackgroundPreset(StyleEditorBackgroundPreset.SOLID)
        settled(graph) { it.selectedPreset == StyleEditorBackgroundPreset.SOLID }

        val writesBefore = graph.writes.count
        val undoBefore = graph.viewModel.sessionUndoCount.value

        graph.viewModel.resetBackgroundTo("beta-art")

        val state = settled(graph) {
            it.background == StyleEditorBackgroundPreset.ART_BLURRED.document()
        }
        assertThat(state.failure).isNull()
        assertThat(stored(graph, "mid").nowPlaying.background)
            .isEqualTo(StyleEditorBackgroundPreset.ART_BLURRED.document())
        // Choosing a base restores content; it does not invent derivation metadata.
        assertThat(state.baseChoiceRequired).isTrue()
        // A genuinely different base writes exactly once and records one Undo entry.
        assertThat(graph.writes.count).isEqualTo(writesBefore + 1)
        assertThat(graph.viewModel.sessionUndoCount.value).isEqualTo(undoBefore + 1)

        // T8R-E5: re-selecting the base the document now carries is a no-op.
        graph.viewModel.resetBackgroundTo("beta-art")
        assertThat(graph.writes.count).isEqualTo(writesBefore + 1)
        assertThat(graph.viewModel.sessionUndoCount.value).isEqualTo(undoBefore + 1)
        assertThat(graph.viewModel.backgroundState.value.failure).isNull()
    }

    @Test
    fun `recorded art-base metadata restores the art background in one reset`(): Unit = runTest {
        val graph = graph(pointer = "mid", derivationBase = "beta-art")
        loaded(graph)
        graph.viewModel.setBackgroundPreset(StyleEditorBackgroundPreset.SOLID)
        settled(graph) { it.selectedPreset == StyleEditorBackgroundPreset.SOLID }

        graph.viewModel.resetBackground()

        val reset = settled(graph) {
            it.selectedPreset == StyleEditorBackgroundPreset.ART_BLURRED
        }
        assertThat(reset.failure).isNull()
        assertThat(reset.baseChoiceRequired).isFalse()
        assertThat(reset.canResetBackground).isFalse()
        assertThat(stored(graph, "mid").nowPlaying.background)
            .isEqualTo(StyleEditorBackgroundPreset.ART_BLURRED.document())
        assertThat(StyleTokenResolver.resolve(stored(graph, "mid")).effects.backdropStack)
            .isEqualTo(StyleEditorBackgroundPreset.ART_BLURRED.stack())

        val writesBefore = graph.writes.count
        graph.viewModel.resetBackground()
        assertThat(graph.writes.count).isEqualTo(writesBefore)
    }

    @Test
    fun `an explicit base that already matches the stored background performs no write`(): Unit =
        runTest {
            // T8R-E5: a metadata-less user style whose stored background is
            // already the chosen base's background. Before the fix the membership
            // check passed and `commitEdit` rewrote the file plus an Undo entry.
            val graph = graph(pointer = "mid", recordDerivation = false)
            graph.repository.write(
                midDocument.copy(
                    nowPlaying = StyleNowPlaying(
                        background = StyleEditorBackgroundPreset.ART_BLURRED.document(),
                    ),
                ),
            )
            val writesBefore = graph.writes.count
            val bytesBefore = File(stylesDir(), "mid.json").readText()
            val undoBefore = graph.viewModel.sessionUndoCount.value
            val state = loaded(graph)
            assertThat(state.baseChoiceRequired).isTrue()
            assertThat(state.canResetBackground).isFalse()

            graph.viewModel.resetBackgroundTo("beta-art")

            assertThat(graph.writes.count).isEqualTo(writesBefore)
            assertThat(File(stylesDir(), "mid.json").readText()).isEqualTo(bytesBefore)
            assertThat(graph.viewModel.sessionUndoCount.value).isEqualTo(undoBefore)
            // The no-op never published a pending reset, and it did not fail.
            assertThat(graph.viewModel.backgroundState.value.pendingField).isNull()
            assertThat(graph.viewModel.backgroundState.value.failure).isNull()
        }

    @Test
    fun `a recorded base that no longer exists offers choices instead of a dead end`(): Unit =
        runTest {
            // T8R-E6: deleted built-in id — metadata exists, the document does not.
            val graph = graph(pointer = "mid", derivationBase = "missing-base")
            val state = loaded(graph)

            assertThat(state.recordedBaseUnreadable).isTrue()
            assertThat(state.recordedBaseId).isEqualTo("missing-base")
            assertThat(state.baseChoiceRequired).isFalse()
            assertThat(state.canResetBackground).isFalse()
            assertThat(state.resetBaseChoices.map { it.id })
                .containsExactly("alpha", "beta", "beta-art")

            val writesBefore = graph.writes.count
            graph.viewModel.resetBackground()
            assertThat(graph.writes.count).isEqualTo(writesBefore)
            // The recorded entry itself is never cleared or rewritten.
            assertThat(state.recordedBaseId).isEqualTo("missing-base")
        }

    @Test
    fun `a recorded base whose file is not a regular file is unreadable`(): Unit = runTest {
        // T8R-E6: damaged file — a directory where the style file should be.
        val graph = graph(pointer = "mid", derivationBase = "damaged-base")
        File(stylesDir(), "damaged-base.json").mkdirs()
        val state = loaded(graph)

        assertThat(state.recordedBaseUnreadable).isTrue()
        assertThat(state.canResetBackground).isFalse()
        assertThat(state.resetBaseChoices.map { it.id })
            .containsExactly("alpha", "beta", "beta-art")
        assertThat(graph.writes.count).isEqualTo(0)
    }

    @Test
    fun `a recorded base whose document is rejected is unreadable`(): Unit = runTest {
        // T8R-E6: the file reads but does not decode.
        val graph = graph(pointer = "mid", derivationBase = "rejected-base")
        File(stylesDir(), "rejected-base.json").writeText("{ \"id\": 1 }", Charsets.UTF_8)
        val state = loaded(graph)

        assertThat(state.recordedBaseUnreadable).isTrue()
        assertThat(state.canResetBackground).isFalse()
        assertThat(state.resetBaseChoices).isNotEmpty()
        assertThat(graph.writes.count).isEqualTo(0)
    }

    @Test
    fun `a read failure during the base lookup is unreadable, not a missing base`(): Unit =
        runTest {
            // T8R-E6: the read throws (IOException), so the base is not "absent".
            val graph = graph(
                pointer = "mid",
                derivationBase = "throwing-base",
                readFailureFor = "throwing-base",
            )
            val state = loaded(graph)

            assertThat(state.recordedBaseUnreadable).isTrue()
            assertThat(state.baseChoiceRequired).isFalse()
            assertThat(state.canResetBackground).isFalse()
            assertThat(state.resetBaseChoices).isNotEmpty()
            assertThat(graph.writes.count).isEqualTo(0)
        }

    @Test
    fun `choosing a base from an unreadable record restores content, not metadata`(): Unit =
        runTest {
            val graph = graph(pointer = "mid", derivationBase = "missing-base")
            loaded(graph)
            graph.viewModel.setBackgroundPreset(StyleEditorBackgroundPreset.SOLID)
            settled(graph) { it.selectedPreset == StyleEditorBackgroundPreset.SOLID }
            val writesBefore = graph.writes.count
            val undoBefore = graph.viewModel.sessionUndoCount.value

            graph.viewModel.resetBackgroundTo("beta-art")

            val state = settled(graph) {
                it.background == StyleEditorBackgroundPreset.ART_BLURRED.document()
            }
            assertThat(state.failure).isNull()
            assertThat(graph.writes.count).isEqualTo(writesBefore + 1)
            assertThat(graph.viewModel.sessionUndoCount.value).isEqualTo(undoBefore + 1)
            // Content is restored; the recorded (unreadable) base stays recorded.
            assertThat(state.recordedBaseUnreadable).isTrue()
            assertThat(state.recordedBaseId).isEqualTo("missing-base")

            graph.viewModel.resetBackgroundTo("beta-art")
            assertThat(graph.writes.count).isEqualTo(writesBefore + 1)
            assertThat(graph.viewModel.sessionUndoCount.value).isEqualTo(undoBefore + 1)
        }

    @Test
    fun `background commits and reads run off the calling thread`(): Unit = runBlocking {
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "editor-io")
        }
        val io = executor.asCoroutineDispatcher()
        try {
            val graph = graph(pointer = "mid", ioDispatcher = io)
            loaded(graph)
            graph.replaceThreads.clear()
            graph.readThreads.clear()

            graph.viewModel.setBackgroundPreset(StyleEditorBackgroundPreset.SOLID)
            settled(graph) { it.selectedPreset == StyleEditorBackgroundPreset.SOLID }

            assertThat(graph.replaceThreads).isNotEmpty()
            assertThat(graph.replaceThreads.all { it.startsWith("editor-io") }).isTrue()

            // A pending-field change reruns only the background combine, so these
            // reads are the background-state snapshot path.
            graph.readThreads.clear()
            graph.viewModel.setLegibilityShield(false)
            settled(graph) { !it.legibilityShield }

            assertThat(graph.readThreads).isNotEmpty()
            assertThat(graph.readThreads.all { it.startsWith("editor-io") }).isTrue()
        } finally {
            executor.shutdownNow()
        }
    }
}
