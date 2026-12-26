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
import app.omnisonic.core.model.style.CompactPlayerSize
import app.omnisonic.core.model.style.StyleColorChoice
import app.omnisonic.core.model.style.StyleColorRole
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import app.omnisonic.core.model.style.ThumbnailRotation
import app.omnisonic.core.model.style.ThumbnailShape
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
 * The Compact player card (UI spec 06 §7): every Tier A field commits one
 * write, boundary steps are refused without a write, per-field reset restores
 * only that field and is offered only when it differs from the base, stale
 * revisions and bad custom hex stay typed without a write, built-ins auto-copy,
 * and the state follows the selected surface.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StyleEditorCompactViewModelTest {

    @TempDir
    lateinit var tempDir: File

    private val mainDispatcher = UnconfinedTestDispatcher()

    private val logger = OmnisonicLogger(LogSink { _, _, _, _ -> })

    private val alphaDocument = StyleDocument(id = "alpha", name = "Alpha")

    private val betaDocument = StyleDocument(id = "beta", name = "Beta")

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

    private fun graph(pointer: String? = "mid"): Graph {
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

    private suspend fun loaded(graph: Graph): StyleEditorCompactState =
        withTimeout(5_000) { graph.viewModel.compactState.first { it.activeId != null } }

    private suspend fun settled(
        graph: Graph,
        predicate: (StyleEditorCompactState) -> Boolean,
    ): StyleEditorCompactState = withTimeout(5_000) {
        graph.viewModel.compactState.first {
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
    fun `size and margins commit one write each and reset restores only the field`(): Unit = runTest {
        val graph = graph()
        val initial = loaded(graph)
        assertThat(initial.geometry.size).isEqualTo(CompactPlayerSize.DEFAULT)
        assertThat(initial.canReset(StyleEditorCompactField.SIZE)).isFalse()

        graph.viewModel.setCompactSize(CompactPlayerSize.LARGE)
        val resized = settled(graph) { it.geometry.size == CompactPlayerSize.LARGE }
        assertThat(resized.failure).isNull()
        assertThat(resized.canReset(StyleEditorCompactField.SIZE)).isTrue()
        assertThat(graph.writes.count).isEqualTo(1)

        graph.viewModel.stepCompactMargin(StyleEditorCompactField.MARGIN_TOP, 1)
        val margined = settled(graph) { it.geometry.margins.top == 4f }
        assertThat(margined.failure).isNull()
        assertThat(margined.canReset(StyleEditorCompactField.MARGIN_TOP)).isTrue()
        assertThat(graph.writes.count).isEqualTo(2)

        graph.viewModel.resetCompactField(StyleEditorCompactField.MARGIN_TOP)
        val reset = settled(graph) { it.geometry.margins.top == 0f }
        assertThat(reset.failure).isNull()
        assertThat(reset.geometry.size).isEqualTo(CompactPlayerSize.LARGE)
        assertThat(stored(graph, "mid").nowPlaying.compact.geometry.margins.top).isEqualTo(0f)
        assertThat(stored(graph, "mid").nowPlaying.compact.geometry.size)
            .isEqualTo(CompactPlayerSize.LARGE)
    }

    @Test
    fun `boundary steps and unchanged selections perform no write`(): Unit = runTest {
        val graph = graph()
        loaded(graph)

        graph.viewModel.stepCompactMargin(StyleEditorCompactField.MARGIN_TOP, -1)
        graph.viewModel.stepCompactCornerRadius(-1)
        graph.viewModel.stepCompactThumbnailCorner(0)
        graph.viewModel.setCompactSize(CompactPlayerSize.DEFAULT)
        graph.viewModel.setCompactThumbnailShape(ThumbnailShape.ROUNDED)
        graph.viewModel.setCompactThumbnailRotation(ThumbnailRotation.NONE)
        graph.viewModel.setCompactButtonColorRole(null)
        graph.viewModel.setCompactProgressInvert(false)

        assertThat(graph.writes.count).isEqualTo(0)
        assertThat(graph.viewModel.compactState.value.pendingField).isNull()
        assertThat(graph.viewModel.compactState.value.failure).isNull()
    }

    @Test
    fun `corner radius left handed and thumbnail fields commit and reset`(): Unit = runTest {
        val graph = graph()
        loaded(graph)

        graph.viewModel.stepCompactCornerRadius(1)
        val corner = settled(graph) { it.geometry.cornerRadiusDp == 4f }
        assertThat(corner.failure).isNull()

        graph.viewModel.setCompactLeftHanded(true)
        val handed = settled(graph) { it.geometry.leftHanded }
        assertThat(handed.failure).isNull()
        assertThat(stored(graph, "mid").nowPlaying.compact.buttons)
            .isEqualTo(StyleDocument(id = "mid", name = "Mid").nowPlaying.compact.buttons)

        graph.viewModel.setCompactThumbnailShape(ThumbnailShape.CIRCLE)
        settled(graph) { it.thumbnail.shape == ThumbnailShape.CIRCLE }

        graph.viewModel.stepCompactThumbnailCorner(1)
        val steppedCorner = settled(graph) { it.thumbnail.cornerPercent == 5f }
        assertThat(steppedCorner.failure).isNull()
        assertThat(steppedCorner.canReset(StyleEditorCompactField.THUMBNAIL_CORNER)).isTrue()

        graph.viewModel.setCompactThumbnailClickToggle(true)
        settled(graph) { it.thumbnail.clickTogglesPlayPause }
        graph.viewModel.setCompactThumbnailShowPause(true)
        settled(graph) { it.thumbnail.showPauseButton }
        graph.viewModel.setCompactThumbnailRotation(ThumbnailRotation.FAST)
        settled(graph) { it.thumbnail.rotation == ThumbnailRotation.FAST }

        graph.viewModel.resetCompactField(StyleEditorCompactField.THUMBNAIL_CORNER)
        val resetCorner = settled(graph) { it.thumbnail.cornerPercent == null }
        assertThat(resetCorner.failure).isNull()
        assertThat(resetCorner.thumbnail.shape).isEqualTo(ThumbnailShape.CIRCLE)
        assertThat(resetCorner.thumbnail.rotation).isEqualTo(ThumbnailRotation.FAST)
    }

    @Test
    fun `button and progress colours commit by role and valid custom hex`(): Unit = runTest {
        val graph = graph()
        loaded(graph)

        graph.viewModel.setCompactButtonColorRole(StyleColorRole.PRIMARY)
        val role = settled(graph) { it.buttonColor == StyleColorChoice(StyleColorRole.PRIMARY) }
        assertThat(role.failure).isNull()
        assertThat(role.canReset(StyleEditorCompactField.BUTTON_COLOR)).isTrue()

        graph.viewModel.setCompactButtonColorHex("#112233")
        val hex = settled(graph) {
            it.buttonColor == StyleColorChoice(StyleColorRole.CUSTOM, "#112233")
        }
        assertThat(hex.failure).isNull()

        graph.viewModel.setCompactProgressColorRole(StyleColorRole.SECONDARY)
        settled(graph) { it.progressColor == StyleColorChoice(StyleColorRole.SECONDARY) }

        graph.viewModel.setCompactProgressInvert(true)
        settled(graph) { it.progressInvertColors }

        graph.viewModel.resetCompactField(StyleEditorCompactField.BUTTON_COLOR)
        val resetButton = settled(graph) { it.buttonColor == null }
        assertThat(resetButton.failure).isNull()
        assertThat(resetButton.progressColor).isEqualTo(StyleColorChoice(StyleColorRole.SECONDARY))
        assertThat(resetButton.progressInvertColors).isTrue()

        graph.viewModel.resetCompactField(StyleEditorCompactField.PROGRESS_COLOR)
        val resetProgress = settled(graph) { it.progressColor == null }
        assertThat(resetProgress.failure).isNull()
        assertThat(resetProgress.progressInvertColors).isTrue()
    }

    @Test
    fun `invalid and incomplete custom hex is refused with a typed failure and no write`(): Unit =
        runTest {
            val graph = graph()
            loaded(graph)
            val before = stored(graph, "mid")

            graph.viewModel.setCompactButtonColorHex("#12")
            val invalidButton = graph.viewModel.compactState.value
            assertThat(invalidButton.failure?.kind)
                .isEqualTo(StyleEditorAppearanceFailureKind.REJECTED)
            assertThat(invalidButton.failure?.field)
                .isEqualTo(StyleEditorCompactField.BUTTON_COLOR_HEX)
            assertThat(invalidButton.failure?.message).contains("#RRGGBB")

            graph.viewModel.setCompactProgressColorHex("red")
            val invalidProgress = graph.viewModel.compactState.value
            assertThat(invalidProgress.failure?.field)
                .isEqualTo(StyleEditorCompactField.PROGRESS_COLOR_HEX)

            graph.viewModel.setCompactButtonColorRole(StyleColorRole.CUSTOM)
            val customWithoutHex = graph.viewModel.compactState.value
            assertThat(customWithoutHex.failure?.field)
                .isEqualTo(StyleEditorCompactField.BUTTON_COLOR_ROLE)

            assertThat(graph.writes.count).isEqualTo(0)
            assertThat(stored(graph, "mid")).isEqualTo(before)
        }

    @Test
    fun `seek steppers step by five inside their bounds and reset`(): Unit = runTest {
        val graph = graph()
        loaded(graph)

        graph.viewModel.stepCompactSeekBack(-1)
        val back = settled(graph) { it.seek.backSeconds == 5 }
        assertThat(back.failure).isNull()
        assertThat(back.canReset(StyleEditorCompactField.SEEK_BACK)).isTrue()

        graph.viewModel.stepCompactSeekForward(1)
        val forward = settled(graph) { it.seek.forwardSeconds == 15 }
        assertThat(forward.failure).isNull()

        val writesBefore = graph.writes.count
        graph.viewModel.stepCompactSeekBack(-1)
        assertThat(graph.writes.count).isEqualTo(writesBefore)

        graph.viewModel.resetCompactField(StyleEditorCompactField.SEEK_BACK)
        val reset = settled(graph) { it.seek.backSeconds == 10 }
        assertThat(reset.failure).isNull()
        assertThat(reset.seek.forwardSeconds).isEqualTo(15)
    }

    @Test
    fun `a stale compact write is refused with a typed failure and no write`(): Unit = runTest {
        val graph = graph()
        loaded(graph)
        val file = File(stylesDir(), "mid.json")
        val externalText = text(midDocument.copy(name = "Externally renamed"))
        file.writeText(externalText, Charsets.UTF_8)
        val writesBefore = graph.writes.count

        graph.viewModel.setCompactSize(CompactPlayerSize.LARGE)

        val state = withTimeout(5_000) {
            graph.viewModel.compactState.first { it.failure != null }
        }
        assertThat(state.failure?.kind).isEqualTo(StyleEditorAppearanceFailureKind.STALE)
        assertThat(state.failure?.message).contains("style changed")
        assertThat(graph.writes.count).isEqualTo(writesBefore)
        assertThat(file.readText(Charsets.UTF_8)).isEqualTo(externalText)
    }

    @Test
    fun `a compact edit on a built-in copies it first and leaves the built-in untouched`(): Unit =
        runTest {
            val graph = graph(pointer = null)
            loaded(graph)

            graph.viewModel.setCompactSize(CompactPlayerSize.LARGE)

            val state = settled(graph) { it.geometry.size == CompactPlayerSize.LARGE }
            assertThat(state.failure).isNull()
            val copyId = checkNotNull(state.activeId)
            assertThat(copyId).isNotEqualTo("alpha")
            assertThat(stored(graph, "alpha")).isEqualTo(alphaDocument)
            assertThat(stored(graph, copyId).nowPlaying.compact.geometry.size)
                .isEqualTo(CompactPlayerSize.LARGE)
            assertThat(graph.writes.count).isEqualTo(2)
        }

    @Test
    fun `the compact state follows the selected surface`(): Unit = runTest {
        val graph = graph()
        val initial = loaded(graph)
        assertThat(initial.surface).isEqualTo(StyleEditorPlayerSurface.COMPACT)

        graph.viewModel.selectNowPlayingSurface(StyleEditorPlayerSurface.EXPANDED_PORTRAIT)

        val expanded = withTimeout(5_000) {
            graph.viewModel.compactState.first {
                it.surface == StyleEditorPlayerSurface.EXPANDED_PORTRAIT
            }
        }
        assertThat(expanded.surface).isEqualTo(StyleEditorPlayerSurface.EXPANDED_PORTRAIT)
    }
}
