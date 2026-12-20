package app.omnisonic.feature.settings.styleeditor

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import app.omnisonic.core.data.style.FileStyleDerivationStore
import app.omnisonic.core.data.style.StyleAssetSource
import app.omnisonic.core.data.style.StyleDerivationStore
import app.omnisonic.core.data.style.StyleMutationCoordinator
import app.omnisonic.core.data.style.StyleProfileResolver
import app.omnisonic.core.data.style.StyleProfileState
import app.omnisonic.core.data.style.StyleProfileStore
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.data.style.StyleRepository
import app.omnisonic.core.model.log.LogSink
import app.omnisonic.core.model.log.OmnisonicLogger
import app.omnisonic.core.model.style.ColorContrast
import app.omnisonic.core.model.style.ColorPalette
import app.omnisonic.core.model.style.ColorSource
import app.omnisonic.core.model.style.CornerRoundness
import app.omnisonic.core.model.style.QualityTier
import app.omnisonic.core.model.style.StyleApp
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleEffects
import app.omnisonic.core.model.style.StyleFontFamilies
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import app.omnisonic.style.ProfileStyleTokenSource
import app.omnisonic.style.StyleTokenResolver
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
 * The Appearance area state (D-117, TODO 5c): the three cards read one resolved
 * document, every write is exactly one `commitEdit` through the 5a0 coordinator
 * (the D-116 Q6 auto-copy for a built-in), a per-field reset restores only that
 * field's merged base and is absent while the base equals the value, and every
 * failure keeps its typed shape so the screen never claims success.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StyleEditorAppearanceViewModelTest {

    @TempDir
    lateinit var tempDir: File

    private val mainDispatcher = UnconfinedTestDispatcher()

    private val logger = OmnisonicLogger(LogSink { _, _, _, _ -> })

    private val alphaDocument = StyleDocument(
        id = "alpha",
        name = "Alpha",
        app = StyleApp(cornerScale = CornerRoundness.DEFAULT),
    )

    private val betaDocument = StyleDocument(
        id = "beta",
        name = "Beta",
        app = StyleApp(
            cornerScale = CornerRoundness.LARGE,
            fontFamilies = StyleFontFamilies(title = "serif"),
            effects = StyleEffects(quality = QualityTier.HIGH),
        ),
    )

    private val midDocument = StyleDocument(
        id = "mid",
        name = "Mid",
        app = StyleApp(
            cornerScale = CornerRoundness.EXTRA_LARGE,
            fontFamilies = StyleFontFamilies(title = "monospace", nav = "sans-serif"),
            effects = StyleEffects(quality = QualityTier.LOW),
        ),
    )

    private class MapStyleAssets(private val contents: Map<String, String>) : StyleAssetSource {

        override fun names(): List<String> = contents.keys.toList()

        override fun read(name: String): String? = contents[name]
    }

    private class CountingDataStore(initial: Preferences = emptyPreferences()) :
        DataStore<Preferences> {

        var writes = 0
            private set

        private val state = MutableStateFlow(initial)

        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            writes += 1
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

    private fun graph(
        dataStore: DataStore<Preferences> = CountingDataStore(),
        failWrites: () -> Boolean = { false },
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
                if (failWrites()) false else temp.renameTo(target)
            },
        )
        repository.write(midDocument)
        writes.count = 0
        val derivations = FileStyleDerivationStore(File(tempDir, "style-derivations.json"))
        derivations.set("mid", "beta")
        val store = StyleProfileStore(
            dataStore = dataStore,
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

    private suspend fun loaded(graph: Graph): StyleEditorAppearanceState =
        withTimeout(5_000) { graph.viewModel.appearanceState.first { it.activeId != null } }

    private suspend fun settled(graph: Graph): StyleEditorAppearanceState =
        withTimeout(5_000) {
            graph.viewModel.appearanceState.first {
                it.activeId != null && it.pendingField == null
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
    fun `a built-in is its own base so no Appearance field offers a reset`(): Unit = runTest {
        val graph = graph()

        val state = loaded(graph)

        assertThat(state.activeId).isEqualTo("alpha")
        assertThat(state.cornerScale).isEqualTo(CornerRoundness.DEFAULT)
        assertThat(state.fontFamilies).isEqualTo(StyleFontFamilies())
        assertThat(state.effectsQuality).isEqualTo(QualityTier.AUTO)
        assertThat(state.previewTokens).isEqualTo(StyleTokenResolver.resolve(alphaDocument))
        assertThat(StyleEditorAppearanceField.entries.any(state::canReset)).isFalse()
        assertThat(state.failure).isNull()
    }

    @Test
    fun `one font role edit auto-copies the built-in once and changes only that role`(): Unit =
        runTest {
            val graph = graph()
            loaded(graph)

            graph.viewModel.setFontFamily(StyleEditorFontRole.TITLE, "serif")

            val changed = withTimeout(5_000) {
                graph.viewModel.appearanceState.first {
                    it.activeId != null && it.activeId != "alpha" && it.pendingField == null
                }
            }
            assertThat(changed.failure).isNull()
            assertThat(changed.fontFamilies).isEqualTo(StyleFontFamilies(title = "serif"))
            val copyId = checkNotNull(changed.activeId)
            assertThat(stored(graph, copyId).app.fontFamilies)
                .isEqualTo(StyleFontFamilies(title = "serif"))
            assertThat(stored(graph, copyId).app.cornerScale).isEqualTo(CornerRoundness.DEFAULT)
            assertThat(stored(graph, "alpha")).isEqualTo(alphaDocument)
            assertThat(graph.writes.count).isEqualTo(2)
            assertThat(stylesDir().listFiles()?.map { it.name })
                .containsExactly("$copyId.json", "mid.json")
            assertThat(withTimeout(5_000) { graph.store.activeId.first() }).isEqualTo(copyId)
        }

    @Test
    fun `an unchanged selection writes nothing`(): Unit = runTest {
        val graph = graph()
        loaded(graph)

        graph.viewModel.setCornerScale(CornerRoundness.DEFAULT)
        graph.viewModel.setEffectsQuality(QualityTier.AUTO)
        graph.viewModel.setFontFamily(StyleEditorFontRole.BODY, null)

        val state = settled(graph)
        assertThat(state.activeId).isEqualTo("alpha")
        assertThat(graph.writes.count).isEqualTo(0)
        assertThat(stylesDir().listFiles()?.map { it.name }).containsExactly("mid.json")
    }

    @Test
    fun `a per-field reset restores only that field from the derivation base`(): Unit = runTest {
        val graph = graph(
            dataStore = CountingDataStore(
                mutablePreferencesOf(stringPreferencesKey("style.active_id") to "mid"),
            ),
        )
        val initial = loaded(graph)
        assertThat(initial.activeId).isEqualTo("mid")
        assertThat(initial.canReset(StyleEditorAppearanceField.CORNER_SCALE)).isTrue()
        assertThat(initial.canReset(StyleEditorAppearanceField.FONT_TITLE)).isTrue()

        graph.viewModel.resetAppearanceField(StyleEditorAppearanceField.CORNER_SCALE)

        val reset = withTimeout(5_000) {
            graph.viewModel.appearanceState.first {
                it.pendingField == null && it.cornerScale == CornerRoundness.LARGE
            }
        }
        assertThat(reset.failure).isNull()
        assertThat(reset.canReset(StyleEditorAppearanceField.CORNER_SCALE)).isFalse()
        assertThat(reset.canReset(StyleEditorAppearanceField.FONT_TITLE)).isTrue()
        assertThat(reset.fontFamilies).isEqualTo(midDocument.app.fontFamilies)
        assertThat(reset.effectsQuality).isEqualTo(QualityTier.LOW)
        val storedMid = stored(graph, "mid")
        assertThat(storedMid.app.cornerScale).isEqualTo(CornerRoundness.LARGE)
        assertThat(storedMid.app.fontFamilies).isEqualTo(midDocument.app.fontFamilies)
        assertThat(storedMid.app.effects.quality).isEqualTo(QualityTier.LOW)
        assertThat(graph.writes.count).isEqualTo(1)
    }

    @Test
    fun `a per-field reset records undo and undo restores the pre-reset value`(): Unit = runTest {
        val graph = graph(
            dataStore = CountingDataStore(
                mutablePreferencesOf(stringPreferencesKey("style.active_id") to "mid"),
            ),
        )
        loaded(graph)

        graph.viewModel.resetAppearanceField(StyleEditorAppearanceField.CORNER_SCALE)

        val reset = withTimeout(5_000) {
            graph.viewModel.appearanceState.first {
                it.pendingField == null && it.cornerScale == CornerRoundness.LARGE
            }
        }
        assertThat(reset.failure).isNull()
        assertThat(withTimeout(5_000) { graph.viewModel.hubState.first { it.undoAvailable } })
            .isNotNull()

        graph.viewModel.undo()

        val restored = withTimeout(5_000) {
            graph.viewModel.appearanceState.first {
                it.cornerScale == CornerRoundness.EXTRA_LARGE && it.pendingField == null
            }
        }
        assertThat(restored.failure).isNull()
        assertThat(stored(graph, "mid").app.cornerScale).isEqualTo(CornerRoundness.EXTRA_LARGE)
    }

    @Test
    fun `a failed write stays typed and leaves the value and the built-in untouched`(): Unit =
        runTest {
            var failing = false
            val graph = graph(failWrites = { failing })
            loaded(graph)
            failing = true

            graph.viewModel.setEffectsQuality(QualityTier.HIGH)

            val failed = withTimeout(5_000) {
                graph.viewModel.appearanceState.first {
                    it.failure != null && it.pendingField == null
                }
            }
            val failure = checkNotNull(failed.failure)
            assertThat(failure.field).isEqualTo(StyleEditorAppearanceField.EFFECTS_QUALITY)
            assertThat(failure.kind).isEqualTo(StyleEditorAppearanceFailureKind.FAILED)
            assertThat(failure.styleId).isEqualTo("alpha")
            assertThat(failure.message).isNotEmpty()
            assertThat(failed.activeId).isEqualTo("alpha")
            assertThat(failed.effectsQuality).isEqualTo(QualityTier.AUTO)
            assertThat(stored(graph, "alpha")).isEqualTo(alphaDocument)
            assertThat(stylesDir().listFiles()?.map { it.name }).containsExactly("mid.json")
        }

    @Test
    fun `an invalid seed is refused at its document path with no write`(): Unit = runTest {
        val graph = graph()
        loaded(graph)

        graph.viewModel.setSeedColor("not-a-colour")

        val failed = withTimeout(5_000) {
            graph.viewModel.appearanceState.first { it.failure != null }
        }
        val failure = checkNotNull(failed.failure)
        assertThat(failure.field).isEqualTo(StyleEditorAppearanceField.SEED_COLOR)
        assertThat(failure.kind).isEqualTo(StyleEditorAppearanceFailureKind.REJECTED)
        assertThat(failure.message).contains("app.seedColor")
        assertThat(failed.activeId).isEqualTo("alpha")
        assertThat(graph.writes.count).isEqualTo(0)
        assertThat(stored(graph, "alpha")).isEqualTo(alphaDocument)
        assertThat(stylesDir().listFiles()?.map { it.name }).containsExactly("mid.json")
    }

    @Test
    fun `a valid seed writes only that field through one committed edit`(): Unit = runTest {
        val graph = graph()
        loaded(graph)

        graph.viewModel.setSeedColor("#112233")

        val changed = withTimeout(5_000) {
            graph.viewModel.appearanceState.first {
                it.activeId != null && it.activeId != "alpha" && it.pendingField == null
            }
        }
        assertThat(changed.failure).isNull()
        val copyId = checkNotNull(changed.activeId)
        val copy = stored(graph, copyId)
        assertThat(copy.app.seedColor).isEqualTo("#112233")
        assertThat(copy.app.colorSource).isEqualTo(ColorSource.SYSTEM)
        assertThat(copy.app.colorPalette).isEqualTo(ColorPalette.TONAL_SPOT)
        assertThat(copy.app.colorContrast).isEqualTo(ColorContrast.STANDARD)
        assertThat(copy.app.cornerScale).isEqualTo(CornerRoundness.DEFAULT)
        assertThat(stored(graph, "alpha")).isEqualTo(alphaDocument)
        assertThat(graph.writes.count).isEqualTo(2)
    }

    @Test
    fun `colour source palette and contrast each write only their own field`(): Unit = runTest {
        val graph = graph()
        loaded(graph)
        graph.viewModel.pick("mid")
        withTimeout(5_000) {
            graph.viewModel.appearanceState.first {
                it.activeId == "mid" && it.pendingField == null
            }
        }
        graph.writes.count = 0

        graph.viewModel.setColorSource(ColorSource.SEED)
        withTimeout(5_000) {
            graph.viewModel.appearanceState.first {
                it.pendingField == null && it.colorSource == ColorSource.SEED
            }
        }
        graph.viewModel.setColorPalette(ColorPalette.VIBRANT)
        withTimeout(5_000) {
            graph.viewModel.appearanceState.first {
                it.pendingField == null && it.colorPalette == ColorPalette.VIBRANT
            }
        }
        graph.viewModel.setColorContrast(ColorContrast.HIGH)
        withTimeout(5_000) {
            graph.viewModel.appearanceState.first {
                it.pendingField == null && it.colorContrast == ColorContrast.HIGH
            }
        }

        val storedMid = stored(graph, "mid")
        assertThat(storedMid.app.colorSource).isEqualTo(ColorSource.SEED)
        assertThat(storedMid.app.colorPalette).isEqualTo(ColorPalette.VIBRANT)
        assertThat(storedMid.app.colorContrast).isEqualTo(ColorContrast.HIGH)
        assertThat(storedMid.app.seedColor).isEqualTo(midDocument.app.seedColor)
        assertThat(storedMid.app.cornerScale).isEqualTo(CornerRoundness.EXTRA_LARGE)
        assertThat(graph.writes.count).isEqualTo(3)
    }

    @Test
    fun `a colour field reset restores only that field from the base`(): Unit = runTest {
        val graph = graph()
        loaded(graph)
        graph.viewModel.pick("mid")
        val initial = withTimeout(5_000) {
            graph.viewModel.appearanceState.first {
                it.activeId == "mid" && it.pendingField == null
            }
        }
        assertThat(initial.canReset(StyleEditorAppearanceField.COLOR_PALETTE)).isFalse()

        graph.viewModel.setColorPalette(ColorPalette.VIBRANT)
        val changed = withTimeout(5_000) {
            graph.viewModel.appearanceState.first {
                it.pendingField == null && it.colorPalette == ColorPalette.VIBRANT
            }
        }
        assertThat(changed.canReset(StyleEditorAppearanceField.COLOR_PALETTE)).isTrue()

        graph.viewModel.resetAppearanceField(StyleEditorAppearanceField.COLOR_PALETTE)

        val reset = withTimeout(5_000) {
            graph.viewModel.appearanceState.first {
                it.pendingField == null && it.colorPalette == ColorPalette.TONAL_SPOT
            }
        }
        assertThat(reset.failure).isNull()
        assertThat(reset.canReset(StyleEditorAppearanceField.COLOR_PALETTE)).isFalse()
        assertThat(stored(graph, "mid").app.colorPalette).isEqualTo(ColorPalette.TONAL_SPOT)
        assertThat(stored(graph, "mid").app.cornerScale)
            .isEqualTo(CornerRoundness.EXTRA_LARGE)
    }

    @Test
    fun `an external switch repaints every card and the preview`(): Unit = runTest {
        val graph = graph()
        loaded(graph)

        graph.viewModel.pick("beta")

        val switched = withTimeout(5_000) {
            graph.viewModel.appearanceState.first {
                it.activeId == "beta" && it.pendingField == null
            }
        }
        assertThat(switched.cornerScale).isEqualTo(CornerRoundness.LARGE)
        assertThat(switched.fontFamilies).isEqualTo(StyleFontFamilies(title = "serif"))
        assertThat(switched.effectsQuality).isEqualTo(QualityTier.HIGH)
        assertThat(switched.previewTokens).isEqualTo(StyleTokenResolver.resolve(betaDocument))
        assertThat(switched.canReset(StyleEditorAppearanceField.CORNER_SCALE)).isFalse()
    }

    @Test
    fun `an external switch to a derived user style offers its field resets`(): Unit = runTest {
        val graph = graph()
        loaded(graph)

        graph.viewModel.pick("mid")

        val switched = withTimeout(5_000) {
            graph.viewModel.appearanceState.first {
                it.activeId == "mid" && it.pendingField == null
            }
        }
        assertThat(switched.canReset(StyleEditorAppearanceField.CORNER_SCALE)).isTrue()
        assertThat(switched.canReset(StyleEditorAppearanceField.FONT_TITLE)).isTrue()
        assertThat(switched.canReset(StyleEditorAppearanceField.FONT_BODY)).isFalse()
        assertThat(switched.canReset(StyleEditorAppearanceField.EFFECTS_QUALITY)).isTrue()
    }
}
