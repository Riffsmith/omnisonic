package app.omnisonic.feature.settings.styleeditor

import app.omnisonic.core.data.style.FileStyleDerivationStore
import app.omnisonic.core.data.style.StyleAssetSource
import app.omnisonic.core.data.style.StyleDerivationStore
import app.omnisonic.core.data.style.StyleMutationCoordinator
import app.omnisonic.core.data.style.StyleMutationResult
import app.omnisonic.core.data.style.StyleProfileResolver
import app.omnisonic.core.data.style.StyleProfileState
import app.omnisonic.core.data.style.StyleProfileStore
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.data.style.StyleRepository
import app.omnisonic.core.data.style.StyleWriteOutcome
import app.omnisonic.core.data.style.styleRevisionOf
import app.omnisonic.core.model.log.LogSink
import app.omnisonic.core.model.log.OmnisonicLogger
import app.omnisonic.core.model.style.CornerRoundness
import app.omnisonic.core.model.style.StyleApp
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleTemplatePlaceholder
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import app.omnisonic.style.ProfileStyleTokenSource
import app.omnisonic.style.StyleTokenResolver
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * The hub's state contract (D-65/D-114 Q1): the seven areas in their stable
 * order, the active style's name and live preview tokens read from the same
 * profile-backed source the theme follows, and the Undo affordance hidden while
 * the session has no entry (TODO 5d owns the stack).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StyleEditorViewModelTest {

    @TempDir
    lateinit var tempDir: File

    private val mainDispatcher = UnconfinedTestDispatcher()

    private val logger = OmnisonicLogger(LogSink { _, _, _, _ -> })

    private val baseDocument = StyleDocument(id = "default", name = "Default")

    private val altDocument = StyleDocument(
        id = "alt",
        name = "Alt",
        app = StyleApp(cornerScale = CornerRoundness.LARGE),
    )

    private lateinit var repository: StyleRepository
    private lateinit var store: StyleProfileStore

    private class MapStyleAssets(private val contents: Map<String, String>) : StyleAssetSource {
        override fun names(): List<String> = contents.keys.toList()
        override fun read(name: String): String? = contents[name]
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        val baseText = (StyleWriter.write(baseDocument) as StyleWriteResult.Written).text
        val altText = (StyleWriter.write(altDocument) as StyleWriteResult.Written).text
        repository = StyleRepository(
            stylesDir = File(tempDir, StyleRepository.STYLES_DIRECTORY),
            assets = MapStyleAssets(mapOf("default.json" to baseText, "alt.json" to altText)),
            logger = logger,
        )
        store = StyleProfileStore.inMemory(
            repository,
            StyleProfileResolver(repository, "default", logger),
            logger,
        )
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(coordinator: StyleMutationCoordinator? = null): StyleEditorViewModel {
        val tokenSource = ProfileStyleTokenSource(
            store.activeProfile.map { state -> (state as? StyleProfileState.Resolved)?.document },
        )
        val actual = coordinator ?: StyleMutationCoordinator(
            repository = repository,
            profileStore = store,
            derivations = FileStyleDerivationStore(File(tempDir, "style-derivations.json")),
            logger = logger,
            defaultStyleId = "default",
        )
        return StyleEditorViewModel(store, tokenSource, repository, actual, mainDispatcher)
    }

    @Test
    fun `areas are listed in their stable order and resolve from route ids`() {
        assertThat(StyleEditorArea.entries.map { it.id }).containsExactly(
            "styles",
            "appearance",
            "home",
            "library",
            "navigation",
            "nowPlaying",
            "importExport",
            "advanced",
        ).inOrder()
        StyleEditorArea.entries.forEach { area ->
            assertThat(StyleEditorArea.fromId(area.id)).isEqualTo(area)
        }
        assertThat(StyleEditorArea.fromId("nope")).isNull()
    }

    @Test
    fun `hub state reflects the active style name and preview tokens from the store`() = runTest {
        val viewModel = viewModel()
        val mine = StyleDocument(id = "mine", name = "Mine")
        assertThat(repository.write(mine)).isInstanceOf(StyleWriteOutcome.Written::class.java)

        val initial = withTimeout(5_000) { viewModel.hubState.first { it.activeStyleName != null } }
        assertThat(initial.activeStyleName).isEqualTo("Default")
        assertThat(initial.previewTokens).isEqualTo(StyleTokenResolver.resolve(baseDocument))
        assertThat(initial.areas).isEqualTo(StyleEditorArea.entries.toList())

        store.switch("mine")

        val switched = withTimeout(5_000) { viewModel.hubState.first { it.activeStyleName == "Mine" } }
        assertThat(switched.previewTokens).isEqualTo(StyleTokenResolver.resolve(mine))
    }

    @Test
    fun `undo affordance stays hidden while the session has no undo entry`() = runTest {
        val viewModel = viewModel()
        withTimeout(5_000) { viewModel.hubState.first { it.activeStyleName != null } }

        assertThat(viewModel.hubState.value.undoAvailable).isFalse()
        viewModel.undo()
        assertThat(viewModel.hubState.value.undoAvailable).isFalse()
    }

    private suspend fun awaitHub(viewModel: StyleEditorViewModel, predicate: (StyleEditorHubState) -> Boolean) =
        withTimeout(5_000) { viewModel.hubState.first(predicate) }

    private suspend fun awaitAppearance(
        viewModel: StyleEditorViewModel,
        predicate: (StyleEditorAppearanceState) -> Boolean,
    ) = withTimeout(5_000) { viewModel.appearanceState.first(predicate) }

    /** Blocks one metadata write by id, holding the coordinator's mutex. */
    private class GatedDerivationStore(
        private val delegate: StyleDerivationStore,
        private val gatedId: String,
    ) : StyleDerivationStore by delegate {

        val gatedSetStarted = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()

        override fun set(customId: String, baseId: String): Boolean {
            if (customId == gatedId) {
                gatedSetStarted.complete(Unit)
                runBlocking { release.await() }
            }
            return delegate.set(customId, baseId)
        }
    }

    private suspend fun StyleEditorViewModel.editActiveCornerScale(value: CornerRoundness) {
        awaitAppearance(this) { it.revision != null }
        setCornerScale(value)
        awaitHub(this) { it.undoAvailable }
    }

    @Test
    fun `a committed edit makes undo available and undo restores the previous value`() = runTest {
        val viewModel = viewModel()
        assertThat(repository.write(StyleDocument(id = "mine", name = "Mine")))
            .isInstanceOf(StyleWriteOutcome.Written::class.java)
        viewModel.pick("mine")
        awaitHub(viewModel) { it.activeStyleName == "Mine" }

        viewModel.editActiveCornerScale(CornerRoundness.EXTRA_LARGE)

        viewModel.undo()
        awaitHub(viewModel) { !it.undoAvailable }
        val document = (repository.read("mine") as StyleReadResult.Loaded).document
        assertThat(document.app.cornerScale).isEqualTo(CornerRoundness.DEFAULT)
    }

    @Test
    fun `a pick clears the session undo stack`() = runTest {
        val viewModel = viewModel()
        assertThat(repository.write(StyleDocument(id = "mine", name = "Mine")))
            .isInstanceOf(StyleWriteOutcome.Written::class.java)
        viewModel.pick("mine")
        awaitHub(viewModel) { it.activeStyleName == "Mine" }
        viewModel.editActiveCornerScale(CornerRoundness.EXTRA_LARGE)

        viewModel.pick("default")

        awaitHub(viewModel) { !it.undoAvailable }
        assertThat(viewModel.hubState.value.activeStyleName).isEqualTo("Default")
    }

    @Test
    fun `deleting the active style clears the session undo stack`() = runTest {
        val viewModel = viewModel()
        assertThat(repository.write(StyleDocument(id = "mine", name = "Mine")))
            .isInstanceOf(StyleWriteOutcome.Written::class.java)
        viewModel.pick("mine")
        awaitHub(viewModel) { it.activeStyleName == "Mine" }
        viewModel.editActiveCornerScale(CornerRoundness.EXTRA_LARGE)
        withTimeout(5_000) {
            viewModel.stylesState.first { state -> state.entries.any { it.id == "mine" } }
        }

        viewModel.beginDelete("mine")
        viewModel.confirm()

        awaitHub(viewModel) { !it.undoAvailable }
    }

    @Test
    fun `an external active change clears the session undo stack`() = runTest {
        val viewModel = viewModel()
        assertThat(repository.write(StyleDocument(id = "mine", name = "Mine")))
            .isInstanceOf(StyleWriteOutcome.Written::class.java)
        viewModel.pick("mine")
        awaitHub(viewModel) { it.activeStyleName == "Mine" }
        viewModel.editActiveCornerScale(CornerRoundness.EXTRA_LARGE)

        store.switch("default")

        awaitHub(viewModel) { !it.undoAvailable }
    }

    @Test
    fun `reset all is not offered while the active style is a built-in`() = runTest {
        val viewModel = viewModel()
        awaitHub(viewModel) { it.activeStyleName != null }

        assertThat(viewModel.hubState.value.resetAllAvailable).isFalse()
        viewModel.beginResetAll()
        assertThat(viewModel.hubState.value.resetAllDialog).isNull()
    }

    @Test
    fun `reset all dialog names the recorded base and confirm resets and records one undo entry`() =
        runTest {
            val viewModel = viewModel()
            assertThat(repository.write(StyleDocument(id = "mine", name = "Mine")))
                .isInstanceOf(StyleWriteOutcome.Written::class.java)
            // Record the D-82 derivation entry the way a real copy does.
            FileStyleDerivationStore(File(tempDir, "style-derivations.json")).set("mine", "default")
            viewModel.pick("mine")
            awaitHub(viewModel) { it.activeStyleName == "Mine" }
            viewModel.editActiveCornerScale(CornerRoundness.EXTRA_LARGE)

            viewModel.beginResetAll()
            val dialog = awaitHub(viewModel) { it.resetAllDialog != null }.resetAllDialog!!
            assertThat(dialog.recordedBaseId).isEqualTo("default")
            assertThat(dialog.selectedBaseId).isEqualTo("default")
            assertThat(dialog.baseOptions.first().id).isEqualTo("default")

            viewModel.confirmResetAll()

            awaitHub(viewModel) { it.resetAllDialog == null }
            val document = (repository.read("mine") as StyleReadResult.Loaded).document
            assertThat(document.app.cornerScale).isEqualTo(CornerRoundness.DEFAULT)
            // The reset is one committed write: exactly one undo entry on top.
            assertThat(viewModel.hubState.value.undoAvailable).isTrue()
        }

    @Test
    fun `reset all without recorded metadata offers base choices with the default first and applies only the chosen one`() =
        runTest {
            val viewModel = viewModel()
            // A user file with no derivation entry.
            assertThat(
                repository.write(
                    StyleDocument(id = "orphan", name = "Orphan").let { document ->
                        document.copy(app = document.app.copy(cornerScale = CornerRoundness.MEDIUM))
                    },
                ),
            ).isInstanceOf(StyleWriteOutcome.Written::class.java)
            viewModel.pick("orphan")
            awaitHub(viewModel) { it.activeStyleName == "Orphan" }
            viewModel.editActiveCornerScale(CornerRoundness.EXTRA_LARGE)

            viewModel.beginResetAll()
            val dialog = awaitHub(viewModel) { it.resetAllDialog != null }.resetAllDialog!!
            assertThat(dialog.recordedBaseId).isNull()
            assertThat(dialog.baseOptions.map { it.id }).containsExactly("default", "alt").inOrder()
            assertThat(dialog.selectedBaseId).isEqualTo("default")

            viewModel.selectResetAllBase("alt")
            viewModel.confirmResetAll()

            awaitHub(viewModel) { it.resetAllDialog == null }
            val document = (repository.read("orphan") as StyleReadResult.Loaded).document
            // The explicitly chosen base, not a silent default fallback.
            assertThat(document.app.cornerScale).isEqualTo(CornerRoundness.LARGE)
        }

    @Test
    fun `an external write after opening reset all makes confirmation stale without overwriting it`() =
        runTest {
            val viewModel = viewModel()
            assertThat(repository.write(StyleDocument(id = "mine", name = "Mine")))
                .isInstanceOf(StyleWriteOutcome.Written::class.java)
            FileStyleDerivationStore(File(tempDir, "style-derivations.json")).set("mine", "default")
            viewModel.pick("mine")
            awaitHub(viewModel) { it.activeStyleName == "Mine" }
            viewModel.editActiveCornerScale(CornerRoundness.EXTRA_LARGE)
            viewModel.beginResetAll()
            awaitHub(viewModel) { it.resetAllDialog != null }

            val external = StyleDocument(
                id = "mine",
                name = "Mine",
                app = StyleApp(cornerScale = CornerRoundness.LARGE),
            )
            assertThat(repository.write(external)).isInstanceOf(StyleWriteOutcome.Written::class.java)
            viewModel.confirmResetAll()

            val failure = awaitHub(viewModel) { it.resetAllFailure != null }.resetAllFailure!!
            assertThat(failure.message).contains("changed")
            assertThat((repository.read("mine") as StyleReadResult.Loaded).document)
                .isEqualTo(external)
            assertThat(viewModel.hubState.value.resetAllDialog).isNotNull()
        }

    @Test
    fun `switching styles after opening reset all dismisses it without resetting the old style`() =
        runTest {
            val viewModel = viewModel()
            assertThat(repository.write(StyleDocument(id = "mine", name = "Mine")))
                .isInstanceOf(StyleWriteOutcome.Written::class.java)
            FileStyleDerivationStore(File(tempDir, "style-derivations.json")).set("mine", "default")
            viewModel.pick("mine")
            awaitHub(viewModel) { it.activeStyleName == "Mine" }
            viewModel.editActiveCornerScale(CornerRoundness.EXTRA_LARGE)
            viewModel.beginResetAll()
            awaitHub(viewModel) { it.resetAllDialog != null }
            val before = (repository.read("mine") as StyleReadResult.Loaded).document

            store.switch("default")
            awaitHub(viewModel) { it.activeStyleName == "Default" && it.resetAllDialog == null }
            viewModel.confirmResetAll()

            assertThat((repository.read("mine") as StyleReadResult.Loaded).document).isEqualTo(before)
            assertThat(viewModel.hubState.value.resetAllDialog).isNull()
        }

    /**
     * The session is private production state. Every public pointer move away
     * from an edited style legitimately clears it, so the one state the watcher
     * must still reject — an external transition to a style whose inverse is the
     * newest entry — is assembled here through the real session object. The
     * ViewModel, its watcher and the store remain the production ones.
     */
    private fun sessionOf(viewModel: StyleEditorViewModel): StyleEditorSession =
        StyleEditorViewModel::class.java
            .getDeclaredField("session")
            .apply { isAccessible = true }
            .get(viewModel) as StyleEditorSession

    @Test
    fun `an undo racing an external active switch is refused and reports the ownership failure`() =
        runTest {
            val standard = StandardTestDispatcher(testScheduler)
            Dispatchers.setMain(standard)
            val derivations = GatedDerivationStore(
                FileStyleDerivationStore(File(tempDir, "style-derivations.json")),
                gatedId = "blocker",
            )
            val coordinator = StyleMutationCoordinator(
                repository = repository,
                profileStore = store,
                derivations = derivations,
                logger = logger,
                defaultStyleId = "default",
            )
            val viewModel = viewModel(coordinator)
            assertThat(repository.write(StyleDocument(id = "mine", name = "Mine")))
                .isInstanceOf(StyleWriteOutcome.Written::class.java)
            FileStyleDerivationStore(File(tempDir, "style-derivations.json"))
                .set("mine", "default")
            viewModel.pick("mine")
            standard.scheduler.advanceUntilIdle()
            viewModel.setCornerScale(CornerRoundness.EXTRA_LARGE)
            standard.scheduler.advanceUntilIdle()
            val edited = (repository.read("mine") as StyleReadResult.Loaded).document
            assertThat(viewModel.hubState.value.undoAvailable).isTrue()

            val blocker = async(Dispatchers.IO) {
                coordinator.create(StyleDocument(id = "blocker", name = "Blocker"), "default")
            }
            withContext(Dispatchers.IO) {
                withTimeout(5_000) { derivations.gatedSetStarted.await() }
            }

            viewModel.undo()
            standard.scheduler.advanceUntilIdle()

            // The Undo has passed peek/revision and is queued on the coordinator;
            // the switch lands and the real watcher observes it before the write.
            store.switch("default")
            derivations.release.complete(Unit)
            assertThat(blocker.await()).isInstanceOf(StyleMutationResult.Saved::class.java)
            standard.scheduler.advanceUntilIdle()

            val notice = viewModel.hubState.value.notice
            assertThat(notice).isNotNull()
            assertThat(notice!!.message).contains("no longer the active style")
            assertThat(notice.message).doesNotContain("changed while you were editing")
            assertThat((repository.read("mine") as StyleReadResult.Loaded).document)
                .isEqualTo(edited)
        }

    @Test
    fun `an external active change clears undo even when the newest entry belongs to the new style`() =
        runTest {
            val viewModel = viewModel()
            awaitHub(viewModel) { it.activeStyleName == "Default" }
            val alt = (repository.read("alt") as StyleReadResult.Loaded).document
            sessionOf(viewModel).record(
                StyleEditorSession.UndoEntry("alt", alt, styleRevisionOf(alt)!!),
            )
            awaitHub(viewModel) { it.undoAvailable }

            // A -> B, external. The removed newest-Undo-id comparison would have
            // seen B == the newest entry's style and kept the stack.
            store.switch("alt")

            awaitHub(viewModel) { it.activeStyleName == "Alt" && !it.undoAvailable }
            assertThat(viewModel.hubState.value.undoAvailable).isFalse()
        }

    @Test
    fun `an owned auto-copy edit keeps its undo entry and reports the copy active`() = runTest {
        val viewModel = viewModel()
        awaitHub(viewModel) { it.activeStyleName == "Default" }

        viewModel.editActiveCornerScale(CornerRoundness.EXTRA_LARGE)

        val activeId = viewModel.appearanceState.value.activeId
        assertThat(activeId).isNotNull()
        assertThat(activeId).isNotEqualTo("default")
        assertThat(viewModel.hubState.value.activeStyleName).isEqualTo("Default copy")
        // The owned switch must not be read as external: the edit's entry is alive.
        assertThat(viewModel.hubState.value.undoAvailable).isTrue()

        viewModel.undo()
        awaitHub(viewModel) { !it.undoAvailable }
        val document = (repository.read(activeId!!) as StyleReadResult.Loaded).document
        assertThat(document.app.cornerScale).isEqualTo(CornerRoundness.DEFAULT)
        assertThat(store.activeId.first()).isEqualTo(activeId)
    }

    @Test
    fun `a reset all confirmation cannot reset a style the pointer moved away from`() = runTest {
        val standard = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(standard)
        val viewModel = viewModel()
        assertThat(repository.write(StyleDocument(id = "mine", name = "Mine")))
            .isInstanceOf(StyleWriteOutcome.Written::class.java)
        FileStyleDerivationStore(File(tempDir, "style-derivations.json")).set("mine", "default")
        viewModel.pick("mine")
        standard.scheduler.advanceUntilIdle()
        viewModel.setCornerScale(CornerRoundness.EXTRA_LARGE)
        standard.scheduler.advanceUntilIdle()
        viewModel.beginResetAll()
        standard.scheduler.advanceUntilIdle()
        val dialog = viewModel.hubState.value.resetAllDialog
        assertThat(dialog).isNotNull()
        assertThat(dialog!!.styleId).isEqualTo("mine")
        val before = (repository.read("mine") as StyleReadResult.Loaded).document

        // The pointer switches, but its watcher emission has not been processed:
        // the stale dialog is still confirmable when the user taps Reset all.
        store.switch("default")
        viewModel.confirmResetAll()
        standard.scheduler.advanceUntilIdle()

        val state = viewModel.hubState.value
        val failure = state.resetAllFailure
        assertThat(failure).isNotNull()
        assertThat(failure!!.kind).isEqualTo(StyleEditorCommandKind.RESET_ALL)
        assertThat(failure.message).contains("no longer the active style")
        assertThat((repository.read("mine") as StyleReadResult.Loaded).document).isEqualTo(before)
        assertThat(state.activeStyleName).isEqualTo("Default")
        assertThat(state.resetAllDialog).isNull()
        // No misleading success or Undo entry for the refused reset.
        assertThat(state.undoAvailable).isFalse()
    }

    @Test
    fun `the appearance screen reset is offered only when the app section differs and restores it`() =
        runTest {
            val viewModel = viewModel()
            assertThat(repository.write(StyleDocument(id = "mine", name = "Mine")))
                .isInstanceOf(StyleWriteOutcome.Written::class.java)
            viewModel.pick("mine")
            awaitAppearance(viewModel) { it.activeId == "mine" && it.revision != null }
            assertThat(viewModel.appearanceState.value.canResetScreen).isFalse()

            viewModel.editActiveCornerScale(CornerRoundness.EXTRA_LARGE)
            awaitAppearance(viewModel) { it.canResetScreen }

            viewModel.resetAppearanceScreen()

            awaitAppearance(viewModel) { it.cornerScale == CornerRoundness.DEFAULT && !it.canResetScreen }
            val document = (repository.read("mine") as StyleReadResult.Loaded).document
            assertThat(document.app).isEqualTo(baseDocument.app)
            assertThat(viewModel.appearanceState.value.screenFailure).isNull()
        }

    @Test
    fun `inserting a template placeholder writes through the command seam with the observed revision`() =
        runTest {
            val viewModel = viewModel()
            assertThat(repository.write(StyleDocument(id = "mine", name = "Mine")))
                .isInstanceOf(StyleWriteOutcome.Written::class.java)
            viewModel.pick("mine")
            awaitAppearance(viewModel) { it.activeId == "mine" && it.revision != null }

            viewModel.insertTemplatePlaceholder(
                StyleEditorPlayerSurface.COMPACT,
                StyleEditorTextSlot.TEXT_TITLE,
                caret = 7, // end of "%title%"
                placeholder = StyleTemplatePlaceholder.ARTIST,
            )

            awaitHub(viewModel) { it.undoAvailable }
            assertThat(viewModel.templateInsertInFlight.value).isFalse()
            assertThat(viewModel.templateInsertFailureFlow.value).isNull()
            val document = (repository.read("mine") as StyleReadResult.Loaded).document
            assertThat(document.nowPlaying.compact.text.title.template).isEqualTo("%title%%artist%")
        }
}
