package app.omnisonic.core.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.omnisonic.core.data.style.FileStyleDerivationStore
import app.omnisonic.core.data.style.StyleAssetSource
import app.omnisonic.core.data.style.StyleMutationCoordinator
import app.omnisonic.core.data.style.StyleProfileResolver
import app.omnisonic.core.data.style.StyleProfileStore
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.data.style.StyleRepository
import app.omnisonic.core.model.log.LogSink
import app.omnisonic.core.model.log.OmnisonicLogger
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * The style half of backup restore (TODO 5e, D-85/D-86): the preflight never
 * writes, an unrecorded base needs an explicit choice, and the outcome says
 * whether the style is active or merely saved (D-122 Q19 truthfulness).
 */
class StyleBackupRestoreTest {

    @TempDir
    lateinit var tempDir: File

    private val logger = OmnisonicLogger(LogSink { _, _, _, _ -> })

    private val defaultDocument = StyleDocument(id = "builtin-default", name = "Default")
    private val altDocument = StyleDocument(id = "builtin-alt", name = "Alt")
    private val restoredDocument = StyleDocument(id = "restored", name = "Restored")

    private class MapStyleAssets(private val contents: Map<String, String>) : StyleAssetSource {

        override fun names(): List<String> = contents.keys.toList()

        override fun read(name: String): String? = contents[name]
    }

    private class InMemoryDataStore(
        initial: Preferences = emptyPreferences(),
    ) : DataStore<Preferences> {

        private val state = MutableStateFlow(initial)

        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            val next = transform(state.value)
            state.value = next
            return next
        }
    }

    /** Reads work; every pointer write fails, so activation must stay truthful. */
    private class FailingWritesDataStore : DataStore<Preferences> {

        private val state = MutableStateFlow<Preferences>(emptyPreferences())

        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            throw IOException("pointer write failed")
    }

    private class Graph(
        val repository: StyleRepository,
        val store: StyleProfileStore,
        val restorer: StyleBackupRestore,
    )

    private fun text(document: StyleDocument): String =
        (StyleWriter.write(document) as StyleWriteResult.Written).text

    private fun graph(dataStore: DataStore<Preferences> = InMemoryDataStore()): Graph {
        val repository = StyleRepository(
            stylesDir = File(tempDir, StyleRepository.STYLES_DIRECTORY),
            assets = MapStyleAssets(
                mapOf(
                    "builtin-default.json" to text(defaultDocument),
                    "builtin-alt.json" to text(altDocument),
                ),
            ),
            logger = logger,
        )
        val store = StyleProfileStore(
            dataStore = dataStore,
            repository = repository,
            resolver = StyleProfileResolver(repository, "builtin-default", logger),
            logger = logger,
        )
        val coordinator = StyleMutationCoordinator(
            repository = repository,
            profileStore = store,
            derivations = FileStyleDerivationStore(File(tempDir, "derivations.json")),
            logger = logger,
            defaultStyleId = "builtin-default",
        )
        return Graph(
            repository = repository,
            store = store,
            restorer = StyleBackupRestore(repository, coordinator, "builtin-default"),
        )
    }

    private fun parsed(baseId: String?): ParsedBackup = ParsedBackup(
        manifest = BackupManifest(
            formatVersion = BackupFormat.FORMAT_VERSION,
            appVersion = "1.0",
            createdAtMs = 1,
            styleBaseId = baseId,
            styleEntry = BackupFormat.STYLE_ENTRY,
        ),
        sections = emptyList(),
        settings = BackupSettingsSnapshot("AVERAGE", false, emptyList()),
        styleProfileJson = text(restoredDocument),
        styleDocument = restoredDocument,
        styleBaseId = baseId,
    )

    @Test
    fun `an older backup without a base requires an explicit choice`() = runTest {
        val graph = graph()

        val plan = graph.restorer.plan(parsed(baseId = null))

        assertThat(plan).isInstanceOf(BackupStylePlan.BaseChoiceRequired::class.java)
        val choice = plan as BackupStylePlan.BaseChoiceRequired
        assertThat(choice.document.id).isEqualTo("restored")
        assertThat(choice.options.first().id).isEqualTo("builtin-default")
        assertThat(choice.options.map { it.id }).containsExactly("builtin-default", "builtin-alt")
        // The preflight wrote nothing, assigned no base and did not activate.
        assertThat(graph.store.activeId.first()).isNull()
        assertThat(graph.repository.read("restored")).isInstanceOf(StyleReadResult.NotFound::class.java)
    }

    @Test
    fun `a recorded base that is not a shipped built-in rejects the plan`() = runTest {
        val graph = graph()

        val plan = graph.restorer.plan(parsed(baseId = "ghost-base"))

        assertThat(plan).isInstanceOf(BackupStylePlan.Rejected::class.java)
        assertThat((plan as BackupStylePlan.Rejected).summary).contains("ghost-base")
        assertThat(graph.repository.read("restored")).isInstanceOf(StyleReadResult.NotFound::class.java)
        assertThat(graph.store.activeId.first()).isNull()
    }

    @Test
    fun `restoring a recorded base writes the style and activates it`() = runTest {
        val graph = graph()
        val plan = graph.restorer.plan(parsed(baseId = "builtin-alt"))
            as BackupStylePlan.Ready

        val outcome = graph.restorer.apply(plan)

        assertThat(outcome).isInstanceOf(BackupStyleRestoreOutcome.RestoredActive::class.java)
        assertThat(graph.store.activeId.first())
            .isEqualTo((outcome as BackupStyleRestoreOutcome.RestoredActive).styleId)
        val active = graph.store.activeProfile.first()
        assertThat(active).isInstanceOf(app.omnisonic.core.data.style.StyleProfileState.Resolved::class.java)
    }

    @Test
    fun `a pointer failure reports the style as saved and inactive`() = runTest {
        val graph = graph(FailingWritesDataStore())
        val plan = graph.restorer.plan(parsed(baseId = "builtin-alt"))
            as BackupStylePlan.Ready

        val outcome = graph.restorer.apply(plan)

        assertThat(outcome).isInstanceOf(BackupStyleRestoreOutcome.SavedInactive::class.java)
        assertThat((outcome as BackupStyleRestoreOutcome.SavedInactive).reason)
            .contains("active style did not change")
        // The file committed, so the report is "saved inactive", not "failed".
        assertThat(graph.repository.read("restored")).isInstanceOf(StyleReadResult.Loaded::class.java)
        assertThat(graph.store.activeId.first()).isNull()
    }

    @Test
    fun `choosing a base restores an older backup's style`() = runTest {
        val graph = graph()
        val plan = graph.restorer.plan(parsed(baseId = null))
            as BackupStylePlan.BaseChoiceRequired

        val outcome = graph.restorer.apply(plan, chosenBaseId = "builtin-alt")

        assertThat(outcome).isInstanceOf(BackupStyleRestoreOutcome.RestoredActive::class.java)
        assertThat(graph.store.activeId.first()).isEqualTo("restored")
    }
}
