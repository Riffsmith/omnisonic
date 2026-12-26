package app.omnisonic.core.data.style

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.omnisonic.core.model.log.LogSink
import app.omnisonic.core.model.log.OmnisonicLogger
import app.omnisonic.core.model.style.CornerRoundness
import app.omnisonic.core.model.style.StyleApp
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * The import pipeline (TODO 5e, F-17/D-83/D-122): bounded read, strict UTF-8,
 * native-versus-converter selection after parsing, migration before decode, the
 * D-83 collision policy through the 5a0 coordinator, and never an activation.
 */
class StyleImportServiceTest {

    @TempDir
    lateinit var tempDir: File

    private val logger = OmnisonicLogger(LogSink { _, _, _, _ -> })

    private val defaultDocument = StyleDocument(id = "default", name = "Default")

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
        val repository: StyleRepository,
        val store: StyleProfileStore,
        val coordinator: StyleMutationCoordinator,
        val service: StyleImportService,
    )

    private fun text(document: StyleDocument): String =
        (StyleWriter.write(document) as StyleWriteResult.Written).text

    private fun graph(ioDispatcher: CoroutineDispatcher = Dispatchers.IO): Graph {
        val repository = StyleRepository(
            stylesDir = File(tempDir, StyleRepository.STYLES_DIRECTORY),
            assets = MapStyleAssets(mapOf("default.json" to text(defaultDocument))),
            logger = logger,
        )
        val store = StyleProfileStore(
            dataStore = InMemoryDataStore(),
            repository = repository,
            resolver = StyleProfileResolver(repository, "default", logger),
            logger = logger,
        )
        val coordinator = StyleMutationCoordinator(
            repository = repository,
            profileStore = store,
            derivations = FileStyleDerivationStore(File(tempDir, "derivations.json")),
            logger = logger,
            defaultStyleId = "default",
        )
        return Graph(
            repository = repository,
            store = store,
            coordinator = coordinator,
            service = StyleImportService(coordinator, "default", ioDispatcher),
        )
    }

    @Test
    fun `a native document is saved with its decoder warnings and never activates`() = runTest {
        val graph = graph()
        val canonical = text(StyleDocument(id = "native-one", name = "Native One"))
        val withUnknownKey = canonical.replaceFirst("{", "{\n  \"futureField\": true,")

        val result = graph.service.importText(withUnknownKey)

        assertThat(result).isInstanceOf(StyleImportResult.Imported::class.java)
        val imported = result as StyleImportResult.Imported
        assertThat(imported.origin).isEqualTo(StyleImportOrigin.NATIVE)
        assertThat(imported.styleId).isEqualTo("native-one")
        assertThat(imported.styleName).isEqualTo("Native One")
        assertThat(imported.warnings.map { it.path }).containsExactly("futureField")
        assertThat(imported.savedAsCopy).isFalse()
        assertThat(imported.unchanged).isFalse()
        assertThat(imported.derivationRecorded).isTrue()
        // Q18: the pointer is untouched; the import lands inactive.
        assertThat(graph.store.activeId.first()).isNull()
        assertThat(graph.repository.read("native-one")).isInstanceOf(StyleReadResult.Loaded::class.java)
    }

    @Test
    fun `a foreign converter sample is imported as converted and never activates`() = runTest {
        val graph = graph()
        val sample = javaClass.getResourceAsStream("/style-samples/now-playing.json")!!
            .use { it.readBytes() }

        val result = graph.service.importBytes(sample)

        assertThat(result).isInstanceOf(StyleImportResult.Imported::class.java)
        val imported = result as StyleImportResult.Imported
        assertThat(imported.origin).isEqualTo(StyleImportOrigin.CONVERTED)
        assertThat(imported.warnings).isNotEmpty()
        val stored = graph.repository.read(imported.styleId) as StyleReadResult.Loaded
        assertThat(stored.document.schemaVersion).isEqualTo(4)
        assertThat(graph.store.activeId.first()).isNull()
    }

    @Test
    fun `malformed JSON is rejected with the parse path and writes nothing`() = runTest {
        val graph = graph()

        val result = graph.service.importText("{ not json")

        assertThat(result).isInstanceOf(StyleImportResult.Rejected::class.java)
        val rejected = result as StyleImportResult.Rejected
        assertThat(rejected.summary).contains("not valid JSON")
        assertThat(rejected.issues.map { it.path }).containsExactly("\$")
        assertThat(graph.repository.list().map { it.id }).containsExactly("default")
        assertThat(graph.store.activeId.first()).isNull()
    }

    @Test
    fun `a future schema version is rejected with the version and writes nothing`() = runTest {
        val graph = graph()
        val canonical = text(StyleDocument(id = "future", name = "Future"))
        val future = canonical.replace("\"schemaVersion\": 4", "\"schemaVersion\": 7")
        assertThat(future).isNotEqualTo(canonical)

        val result = graph.service.importText(future)

        assertThat(result).isInstanceOf(StyleImportResult.Rejected::class.java)
        val rejected = result as StyleImportResult.Rejected
        assertThat(rejected.summary).contains("unsupported schema version 7")
        assertThat(rejected.issues.map { it.path }).contains("schemaVersion")
        assertThat(graph.repository.read("future")).isInstanceOf(StyleReadResult.NotFound::class.java)
    }

    @Test
    fun `a wrong-type field is rejected at its path and writes nothing`() = runTest {
        val graph = graph()
        val canonical = text(StyleDocument(id = "wrong-type", name = "Wrong Type"))
        val wrongType = canonical.replace("\"cornerScale\": \"DEFAULT\"", "\"cornerScale\": 5")
        assertThat(wrongType).isNotEqualTo(canonical)

        val result = graph.service.importText(wrongType)

        assertThat(result).isInstanceOf(StyleImportResult.Rejected::class.java)
        val rejected = result as StyleImportResult.Rejected
        assertThat(rejected.issues.map { it.path }).contains("app.cornerScale")
        assertThat(graph.repository.read("wrong-type")).isInstanceOf(StyleReadResult.NotFound::class.java)
    }

    @Test
    fun `a file over the size bound is rejected before decoding`() = runTest {
        val graph = graph()
        val oversized = ByteArray(StyleImportService.MAX_IMPORT_BYTES + 1) { 'x'.code.toByte() }

        val result = graph.service.import(StyleImportSource { ByteArrayInputStream(oversized) })

        assertThat(result).isInstanceOf(StyleImportResult.Rejected::class.java)
        assertThat((result as StyleImportResult.Rejected).summary).contains("2 MiB")
        assertThat(graph.repository.list().map { it.id }).containsExactly("default")
    }

    @Test
    fun `malformed UTF-8 is rejected instead of being replaced`() = runTest {
        val graph = graph()
        val bytes = byteArrayOf(
            '{'.code.toByte(),
            0xC3.toByte(),
            0x28,
            '}'.code.toByte(),
        )

        val result = graph.service.import(StyleImportSource { ByteArrayInputStream(bytes) })

        assertThat(result).isInstanceOf(StyleImportResult.Rejected::class.java)
        assertThat((result as StyleImportResult.Rejected).summary).contains("not valid UTF-8")
        assertThat(graph.repository.list().map { it.id }).containsExactly("default")
    }

    @Test
    fun `a built-in id is never shadowed and the document is saved as a copy`() = runTest {
        val graph = graph()

        val result = graph.service.importText(text(StyleDocument(id = "default", name = "Imported Default")))

        val imported = result as StyleImportResult.Imported
        assertThat(imported.savedAsCopy).isTrue()
        assertThat(imported.styleId).isNotEqualTo("default")
        val builtIn = graph.repository.readBuiltIn("default") as StyleReadResult.Loaded
        assertThat(builtIn.document.name).isEqualTo("Default")
        assertThat(builtIn.document.id).isEqualTo("default")
    }

    @Test
    fun `importing the identical document twice is a no-op`() = runTest {
        val graph = graph()
        val text = text(StyleDocument(id = "mine", name = "Mine"))

        val first = graph.service.importText(text) as StyleImportResult.Imported
        val second = graph.service.importText(text) as StyleImportResult.Imported

        assertThat(first.styleId).isEqualTo("mine")
        assertThat(second.styleId).isEqualTo("mine")
        assertThat(second.unchanged).isTrue()
        assertThat(second.savedAsCopy).isFalse()
    }

    @Test
    fun `a different document on the active id is saved as a copy and the active style stays`() = runTest {
        val graph = graph()
        graph.coordinator.create(StyleDocument(id = "custom", name = "Custom"), activate = true)

        val result = graph.service.importText(
            text(StyleDocument(id = "custom", name = "Custom Imported")),
        )

        val imported = result as StyleImportResult.Imported
        assertThat(imported.savedAsCopy).isTrue()
        assertThat(imported.styleId).isNotEqualTo("custom")
        assertThat(graph.store.activeId.first()).isEqualTo("custom")
    }

    @Test
    fun `a different document on an existing id reuses its name as a copy name`() = runTest {
        val graph = graph()
        graph.coordinator.create(StyleDocument(id = "custom", name = "Custom"))
        val original = (graph.coordinator.exportNormalized("custom") as StyleExportResult.Exported).text
        val changed = text(
            StyleDocument(
                id = "custom",
                name = "Custom",
                app = StyleApp(cornerScale = CornerRoundness.LARGE),
            ),
        )

        val result = graph.service.importText(changed)

        val imported = result as StyleImportResult.Imported
        assertThat(imported.savedAsCopy).isTrue()
        assertThat(imported.unchanged).isFalse()
        assertThat(imported.styleId).isNotEqualTo("custom")
        assertThat(imported.styleName).isEqualTo("Custom copy")
        assertThat(graph.repository.read(imported.styleId))
            .isInstanceOf(StyleReadResult.Loaded::class.java)
        val unchangedOriginal =
            (graph.coordinator.exportNormalized("custom") as StyleExportResult.Exported).text
        assertThat(unchangedOriginal).isEqualTo(original)
        assertThat((graph.repository.read("custom") as StyleReadResult.Loaded).document.name)
            .isEqualTo("Custom")
        assertThat(graph.store.activeId.first()).isNull()
    }

    @Test
    fun `a different document on a built-in id with the built-in name is saved under a copy name`() = runTest {
        val graph = graph()
        val builtIn = (graph.repository.readBuiltIn("default") as StyleReadResult.Loaded).document
        val original = (graph.coordinator.exportNormalized("default") as StyleExportResult.Exported).text

        val result = graph.service.importText(
            text(builtIn.copy(app = builtIn.app.copy(cornerScale = CornerRoundness.LARGE))),
        )

        val imported = result as StyleImportResult.Imported
        assertThat(imported.savedAsCopy).isTrue()
        assertThat(imported.styleId).isNotEqualTo("default")
        assertThat(imported.styleName).isEqualTo("Default copy")
        val unchangedBuiltIn =
            (graph.coordinator.exportNormalized("default") as StyleExportResult.Exported).text
        assertThat(unchangedBuiltIn).isEqualTo(original)
        assertThat(graph.store.activeId.first()).isNull()
    }

    @Test
    fun `export then import then export is byte-equal after normalization`() = runTest {
        val graph = graph()
        val first = (graph.coordinator.exportNormalized("default") as StyleExportResult.Exported).text

        val imported = graph.service.importText(first) as StyleImportResult.Imported
        val second = (
            graph.coordinator.exportNormalized(imported.styleId) as StyleExportResult.Exported
            ).text

        assertThat(imported.unchanged).isTrue()
        assertThat(second).isEqualTo(first)
    }

    @Test
    fun `the bounded read runs off the calling thread`() = runTest {
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "style-import-io")
        }
        val dispatcher = executor.asCoroutineDispatcher()
        try {
            val graph = graph(dispatcher)
            var readThread = ""
            val result = graph.service.import(
                StyleImportSource {
                    readThread = Thread.currentThread().name
                    ByteArrayInputStream(
                        text(StyleDocument(id = "threaded", name = "Threaded")).toByteArray(),
                    )
                },
            )

            assertThat(result).isInstanceOf(StyleImportResult.Imported::class.java)
            assertThat(readThread).isEqualTo("style-import-io")
        } finally {
            dispatcher.close()
        }
    }
}
