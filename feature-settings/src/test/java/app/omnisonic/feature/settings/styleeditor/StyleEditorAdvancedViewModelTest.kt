package app.omnisonic.feature.settings.styleeditor

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.omnisonic.core.data.backup.BackupDocumentSink
import app.omnisonic.core.data.style.FileStyleDerivationStore
import app.omnisonic.core.data.style.StyleAssetSource
import app.omnisonic.core.data.style.StyleExportResult
import app.omnisonic.core.data.style.StyleImportSource
import app.omnisonic.core.data.style.StyleMutationCoordinator
import app.omnisonic.core.data.style.StyleProfileResolver
import app.omnisonic.core.data.style.StyleProfileState
import app.omnisonic.core.data.style.StyleProfileStore
import app.omnisonic.core.data.style.StyleRepository
import app.omnisonic.core.model.log.LogSink
import app.omnisonic.core.model.log.OmnisonicLogger
import app.omnisonic.core.model.style.CornerRoundness
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import app.omnisonic.style.ProfileStyleTokenSource
import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * TODO 5f/D-104: the Advanced view is exactly
 * `StyleMutationCoordinator.exportNormalized`'s bytes, refreshes after a
 * committed write, and carries the transient last import/error details. No
 * second serialization or reconstruction from tokens exists.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StyleEditorAdvancedViewModelTest {

    @TempDir
    lateinit var tempDir: File

    private val mainDispatcher = UnconfinedTestDispatcher()

    private val logger = OmnisonicLogger(LogSink { _, _, _, _ -> })

    private val alphaDocument = StyleDocument(id = "alpha", name = "Alpha")

    private val betaDocument = StyleDocument(id = "beta", name = "Beta")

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

    private class Graph(
        val viewModel: StyleEditorViewModel,
        val store: StyleProfileStore,
        val repository: StyleRepository,
        val coordinator: StyleMutationCoordinator,
    )

    private fun text(document: StyleDocument): String =
        (StyleWriter.write(document) as StyleWriteResult.Written).text

    private fun graph(): Graph {
        val repository = StyleRepository(
            stylesDir = File(tempDir, StyleRepository.STYLES_DIRECTORY),
            assets = MapStyleAssets(
                mapOf(
                    "alpha.json" to text(alphaDocument),
                    "beta.json" to text(betaDocument),
                ),
            ),
            logger = logger,
        )
        val store = StyleProfileStore(
            dataStore = InMemoryDataStore(),
            repository = repository,
            resolver = StyleProfileResolver(repository, "alpha", logger),
            logger = logger,
        )
        val coordinator = StyleMutationCoordinator(
            repository = repository,
            profileStore = store,
            derivations = FileStyleDerivationStore(File(tempDir, "derivations.json")),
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
            coordinator = coordinator,
        )
    }

    @BeforeEach
    fun setUp() {
        kotlinx.coroutines.Dispatchers.setMain(mainDispatcher)
    }

    @AfterEach
    fun tearDown() {
        kotlinx.coroutines.Dispatchers.resetMain()
    }

    @Test
    fun `the advanced document is exactly the normalized export`() = runTest {
        val graph = graph()

        val document = graph.viewModel.advancedState.first { it.document != null }.document!!

        val export = graph.coordinator.exportNormalized("alpha") as StyleExportResult.Exported
        assertThat(document.styleId).isEqualTo("alpha")
        assertThat(document.schemaVersion).isEqualTo(StyleDocument.CURRENT_SCHEMA_VERSION)
        assertThat(document.text).isEqualTo(export.text)
        assertThat(document.text).isEqualTo(text(alphaDocument))
    }

    @Test
    fun `the advanced document follows a committed write`() = runTest {
        val graph = graph()
        graph.viewModel.advancedState.first { it.document != null }

        graph.viewModel.setCornerScale(CornerRoundness.LARGE)

        val state = graph.viewModel.advancedState.first {
            val id = it.document?.styleId
            id != null && id != "alpha"
        }.document!!
        val export = graph.coordinator.exportNormalized(state.styleId) as StyleExportResult.Exported
        assertThat(state.text).isEqualTo(export.text)
        assertThat(state.text).contains("\"cornerScale\": \"LARGE\"")
    }

    @Test
    fun `saving the advanced document writes exactly the shown bytes`() = runTest {
        val graph = graph()
        val document = graph.viewModel.advancedState.first { it.document != null }.document!!
        val out = ByteArrayOutputStream()

        graph.viewModel.saveStyleExport(BackupDocumentSink { out })
        graph.viewModel.importExportState.first { it.exportMessage != null }

        assertThat(out.toString(Charsets.UTF_8.name())).isEqualTo(document.text)
    }

    @Test
    fun `the advanced state reports the last import and clears it when dismissed`() = runTest {
        val graph = graph()
        val imported = StyleDocument(id = "imported", name = "Imported")

        graph.viewModel.importStyle(
            StyleImportSource { ByteArrayInputStream(text(imported).toByteArray()) },
        )

        val reported = graph.viewModel.advancedState.first { it.lastImport != null }
        assertThat(reported.lastImport).contains("Imported")
        assertThat(reported.lastImport).contains("not active")
        assertThat(reported.lastImport).doesNotContain("warning")

        graph.viewModel.dismissImportReport()

        assertThat(graph.viewModel.advancedState.first { it.lastImport == null }.lastImport)
            .isNull()
    }

    @Test
    fun `a native import labels a decoder drop as an unrecognized key`() = runTest {
        val graph = graph()
        val imported = StyleDocument(id = "native-drops", name = "Native Drops")
        val oneDrop = text(imported)
            .replaceFirst("{", "{\n  \"futureField\": true,")

        graph.viewModel.importStyle(
            StyleImportSource { ByteArrayInputStream(oneDrop.toByteArray()) },
        )

        val summary = graph.viewModel.advancedState.first { it.lastImport != null }.lastImport!!
        assertThat(summary).contains("1 unrecognized key dropped")
        assertThat(summary).doesNotContain("conversion")
    }

    @Test
    fun `a native import pluralises two decoder drops as unrecognized keys`() = runTest {
        val graph = graph()
        val imported = StyleDocument(id = "native-drops", name = "Native Drops")
        val twoDrops = text(imported)
            .replaceFirst("{", "{\n  \"futureField\": true,\n  \"anotherField\": false,")

        graph.viewModel.importStyle(
            StyleImportSource { ByteArrayInputStream(twoDrops.toByteArray()) },
        )

        val summary = graph.viewModel.advancedState.first { it.lastImport != null }.lastImport!!
        assertThat(summary).contains("2 unrecognized keys dropped")
        assertThat(summary).doesNotContain("conversion")
    }

    @Test
    fun `a converted import labels its warnings as conversion warnings`() = runTest {
        val graph = graph()
        val foreign = """
            {
              "name": "Foreign",
              "type": "application",
              "id": "foreign-one",
              "imported": true,
              "version": 1,
              "style": "{\"i\":{\"home.rows\":\"q:recentzzz\"}}"
            }
        """.trimIndent()

        graph.viewModel.importStyle(
            StyleImportSource { ByteArrayInputStream(foreign.toByteArray()) },
        )

        val summary = graph.viewModel.advancedState.first { it.lastImport != null }.lastImport!!
        assertThat(summary).contains("1 conversion warning.")
        assertThat(summary).doesNotContain("unrecognized")
    }

    @Test
    fun `the advanced state reports the last typed error`() = runTest {
        val graph = graph()

        graph.viewModel.importStyle(
            StyleImportSource { ByteArrayInputStream("{ not json".toByteArray()) },
        )

        val state = graph.viewModel.advancedState.first { it.lastError != null }
        assertThat(state.lastError).contains("not valid JSON")
        assertThat(state.document).isNotNull()
    }
}
