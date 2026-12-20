package app.omnisonic.feature.settings.styleeditor

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.omnisonic.core.data.backup.BackupDocumentSink
import app.omnisonic.core.data.style.FileStyleDerivationStore
import app.omnisonic.core.data.style.StyleAssetSource
import app.omnisonic.core.data.style.StyleImportSource
import app.omnisonic.core.data.style.StyleMutationCoordinator
import app.omnisonic.core.data.style.StyleProfileResolver
import app.omnisonic.core.data.style.StyleProfileState
import app.omnisonic.core.data.style.StyleProfileStore
import app.omnisonic.core.data.style.StyleRepository
import app.omnisonic.core.model.log.LogSink
import app.omnisonic.core.model.log.OmnisonicLogger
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
 * The Import/export area (TODO 5e, D-122 Q18/Q19/Q20): an import always lands
 * inactive and reports the saved style, Use goes through the ordinary pick
 * path, a failure keeps one plain line plus its path details, and export/share
 * hand out the normalized active document without writing a file first.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StyleEditorImportExportViewModelTest {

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
    fun `a native import is reported and does not become active`() = runTest {
        val graph = graph()
        val imported = StyleDocument(id = "imported", name = "Imported")

        graph.viewModel.importStyle(
            StyleImportSource { ByteArrayInputStream(text(imported).toByteArray()) },
        )

        val state = graph.viewModel.importExportState.value
        assertThat(state.report?.styleName).isEqualTo("Imported")
        assertThat(state.report?.converted).isFalse()
        assertThat(state.report?.warnings).isEmpty()
        assertThat(state.failure).isNull()
        assertThat(graph.store.activeId.first()).isNull()
        assertThat(graph.repository.list().map { it.id })
            .containsExactly("alpha", "beta", "imported")
    }

    @Test
    fun `a rejected import keeps one plain line and its path messages`() = runTest {
        val graph = graph()

        graph.viewModel.importStyle(
            StyleImportSource { ByteArrayInputStream("{ not json".toByteArray()) },
        )

        val state = graph.viewModel.importExportState.value
        assertThat(state.report).isNull()
        assertThat(state.failure?.summary).contains("not valid JSON")
        assertThat(state.failure?.messages?.firstOrNull()).startsWith("\$: malformed JSON")
        assertThat(graph.store.activeId.first()).isNull()
    }

    @Test
    fun `use applies the imported style through the ordinary pick path`() = runTest {
        val graph = graph()
        val imported = StyleDocument(id = "imported", name = "Imported")
        graph.viewModel.importStyle(
            StyleImportSource { ByteArrayInputStream(text(imported).toByteArray()) },
        )

        graph.viewModel.useImportedStyle()

        assertThat(graph.store.activeId.first()).isEqualTo("imported")
        assertThat(graph.viewModel.importExportState.value.report).isNull()
        assertThat(graph.viewModel.importExportState.value.useFailure).isNull()
    }

    @Test
    fun `share hands out the normalized active document`() = runTest {
        val graph = graph()
        var shared: StyleEditorExport? = null

        graph.viewModel.shareStyleExport { export -> shared = export }

        assertThat(shared?.styleId).isEqualTo("alpha")
        assertThat(shared?.fileName).isEqualTo("alpha.json")
        assertThat(shared?.text).isEqualTo(text(alphaDocument))
    }

    @Test
    fun `saving writes the normalized document through the picked sink`() = runTest {
        val graph = graph()
        val out = ByteArrayOutputStream()

        graph.viewModel.saveStyleExport(BackupDocumentSink { out })

        assertThat(out.toString(Charsets.UTF_8.name())).isEqualTo(text(alphaDocument))
        assertThat(graph.viewModel.importExportState.value.exportMessage).isEqualTo("alpha.json")
        assertThat(graph.viewModel.importExportState.value.exportFailure).isNull()
    }
}
