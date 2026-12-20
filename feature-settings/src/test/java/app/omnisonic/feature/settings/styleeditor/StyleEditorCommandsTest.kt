package app.omnisonic.feature.settings.styleeditor

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.omnisonic.core.data.style.FileStyleDerivationStore
import app.omnisonic.core.data.style.StyleAssetSource
import app.omnisonic.core.data.style.StyleDerivationStore
import app.omnisonic.core.data.style.StyleIdGenerator
import app.omnisonic.core.data.style.StyleMutationCoordinator
import app.omnisonic.core.data.style.StyleMutationResult
import app.omnisonic.core.data.style.StyleProfileResolver
import app.omnisonic.core.data.style.StyleProfileStore
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.data.style.StyleRepository
import app.omnisonic.core.data.style.StyleRevision
import app.omnisonic.core.data.style.styleRevisionOf
import app.omnisonic.core.model.log.LogSink
import app.omnisonic.core.model.log.OmnisonicLogger
import app.omnisonic.core.model.style.CornerRoundness
import app.omnisonic.core.model.style.DarkMode
import app.omnisonic.core.model.style.StyleApp
import app.omnisonic.core.model.style.StyleCompactPlayer
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.core.model.style.StyleTemplatePlaceholder
import app.omnisonic.core.model.style.StyleTextBlock
import app.omnisonic.core.model.style.StyleTextBlocks
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * The committed-edit seam (D-116 Q6/Q8, TODO 5b WP01): the first edit of a
 * built-in copies it to a fresh id with its derivation base, switches once,
 * clears session history and lands the mutation on the copy only. A user style
 * takes exactly one update and no copy. Failures keep the coordinator's typed
 * shapes and never record an undo entry.
 */
class StyleEditorCommandsTest {

    @TempDir
    lateinit var tempDir: File

    private val logger = OmnisonicLogger(LogSink { _, _, _, _ -> })

    private val builtInDocument = StyleDocument(
        id = "default",
        name = "Default",
        app = StyleApp(
            darkMode = DarkMode.DARK,
            cornerScale = CornerRoundness.MEDIUM,
        ),
    )

    private val builtInText: String =
        (StyleWriter.write(builtInDocument) as StyleWriteResult.Written).text

    private fun stylesDir(): File = File(tempDir, StyleRepository.STYLES_DIRECTORY)

    private fun derivationFile(): File = File(tempDir, "style-derivations.json")

    private class WriteCounter {
        var count = 0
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

        var attempts = 0
            private set

        private val state = MutableStateFlow<Preferences>(emptyPreferences())

        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            attempts += 1
            throw IOException("pointer write failed")
        }
    }

    private class Graph(
        val repository: StyleRepository,
        val derivations: StyleDerivationStore,
        val store: StyleProfileStore,
        val coordinator: StyleMutationCoordinator,
        val dataStore: DataStore<Preferences>,
        val session: StyleEditorSession,
        val commands: StyleEditorCommands,
        val writes: WriteCounter,
    )

    private fun graph(
        dataStore: DataStore<Preferences> = CountingDataStore(),
        replace: (temp: File, target: File) -> Boolean = { temp, target -> temp.renameTo(target) },
        session: StyleEditorSession = StyleEditorSession(),
    ): Graph {
        val writes = WriteCounter()
        val repository = StyleRepository(
            stylesDir = stylesDir(),
            assets = MapStyleAssets(mapOf("default.json" to builtInText)),
            logger = logger,
            replace = { temp, target ->
                writes.count += 1
                replace(temp, target)
            },
        )
        val derivations = FileStyleDerivationStore(derivationFile())
        val store = StyleProfileStore(
            dataStore = dataStore,
            repository = repository,
            resolver = StyleProfileResolver(repository, "default", logger),
            logger = logger,
        )
        val coordinator = StyleMutationCoordinator(
            repository = repository,
            profileStore = store,
            derivations = derivations,
            logger = logger,
            defaultStyleId = "default",
            clock = { 1_700_000_000_000L },
        )
        return Graph(
            repository = repository,
            derivations = derivations,
            store = store,
            coordinator = coordinator,
            dataStore = dataStore,
            session = session,
            commands = StyleEditorCommands(repository, coordinator, session, clock = { 1_700_000_000_000L }),
            writes = writes,
        )
    }

    private fun StyleEditorCommandsTest.Graph.builtInTarget(): StyleEditTarget {
        val document = (repository.read("default") as StyleReadResult.Loaded).document
        return StyleEditTarget("default", styleRevisionOf(document)!!)
    }

    private fun StyleEditorCommandsTest.Graph.storedNames(): List<String> =
        stylesDir().listFiles()?.map { it.name }?.sorted().orEmpty()

    private fun StyleEditorCommandsTest.Graph.copyFile(id: String): File =
        File(stylesDir(), "$id${StyleRepository.FILE_SUFFIX}")

    private fun StyleEditorCommandsTest.Graph.entry(id: String = "default"): StyleEditorSession.UndoEntry {
        val current = (repository.read(id) as StyleReadResult.Loaded).document
        return StyleEditorSession.UndoEntry(id, builtInDocument, styleRevisionOf(current)!!)
    }

    private val recolour: (StyleDocument) -> StyleDocument = { document ->
        document.copy(app = document.app.copy(cornerScale = CornerRoundness.EXTRA_LARGE))
    }

    @Test
    fun `the first edit of a built-in copies it, records the base and switches once`(): Unit =
        runBlocking {
            val graph = graph()

            val result = graph.commands.commitEdit(graph.builtInTarget(), recolour)

            val saved = result as StyleMutationResult.Saved
            assertThat(saved.id).isNotEqualTo("default")
            assertThat(saved.document.id).isEqualTo(saved.id)
            assertThat(saved.document.name).isEqualTo("Default copy")
            assertThat(saved.document.app.cornerScale).isEqualTo(CornerRoundness.EXTRA_LARGE)
            assertThat(saved.derivationBaseId).isEqualTo("default")
            assertThat(graph.derivations.baseOf(saved.id)).isEqualTo("default")
            assertThat(graph.store.activeId.first()).isEqualTo(saved.id)
            assertThat((graph.dataStore as CountingDataStore).writes).isEqualTo(1)
            assertThat(graph.session.undoCount.value).isEqualTo(1)
            assertThat(graph.copyFile(saved.id).isFile).isTrue()
            assertThat(graph.storedNames()).containsExactly("${saved.id}.json")
        }

    @Test
    fun `the mutation lands only on the copy and the built-in stays unchanged`(): Unit =
        runBlocking {
            val graph = graph()

            val saved = graph.commands.commitEdit(graph.builtInTarget(), recolour) as
                StyleMutationResult.Saved

            val builtIn = (graph.repository.read("default") as StyleReadResult.Loaded)
            assertThat(builtIn.origin).isEqualTo(
                app.omnisonic.core.data.style.StyleOrigin.BUILT_IN,
            )
            assertThat(builtIn.document).isEqualTo(builtInDocument)
            assertThat(graph.copyFile("default").exists()).isFalse()
            assertThat(builtInText).isEqualTo(
                (StyleWriter.write(builtInDocument) as StyleWriteResult.Written).text,
            )
            val storedCopy = (graph.repository.read(saved.id) as StyleReadResult.Loaded).document
            assertThat(storedCopy.app.cornerScale).isEqualTo(CornerRoundness.EXTRA_LARGE)
            assertThat(storedCopy.app.darkMode).isEqualTo(DarkMode.DARK)
        }

    @Test
    fun `history is cleared before the mutation and holds exactly one entry`(): Unit =
        runBlocking {
            val graph = graph()
            graph.session.record(graph.entry())
            graph.session.record(graph.entry())
            var historyDuringMutation = -1

            val saved = graph.commands.commitEdit(graph.builtInTarget()) { document ->
                historyDuringMutation = graph.session.undoCount.value
                recolour(document)
            }

            assertThat(saved).isInstanceOf(StyleMutationResult.Saved::class.java)
            assertThat(historyDuringMutation).isEqualTo(0)
            assertThat(graph.session.undoCount.value).isEqualTo(1)
        }

    @Test
    fun `a copy write failure is typed, records no undo entry and writes no built-in`(): Unit =
        runBlocking {
            val graph = graph(replace = { _, _ -> false })

            val result = graph.commands.commitEdit(graph.builtInTarget(), recolour)

            assertThat(result).isInstanceOf(StyleMutationResult.Failed::class.java)
            assertThat(graph.session.undoCount.value).isEqualTo(0)
            assertThat(graph.storedNames()).isEmpty()
            assertThat((graph.dataStore as CountingDataStore).writes).isEqualTo(0)
            assertThat(graph.derivations.entries()).isEmpty()
            assertThat((graph.repository.read("default") as StyleReadResult.Loaded).document)
                .isEqualTo(builtInDocument)
        }

    @Test
    fun `a switch failure is saved inactive, typed, and the mutation never lands`(): Unit =
        runBlocking {
            val dataStore = FailingWriteDataStore()
            val graph = graph(dataStore = dataStore)

            val result = graph.commands.commitEdit(graph.builtInTarget(), recolour)

            val partial = result as StyleMutationResult.Partial
            assertThat(partial.committed?.id).isEqualTo(partial.id)
            assertThat(partial.revision).isNotNull()
            assertThat(partial.detail).contains("pointer")
            assertThat(dataStore.attempts).isEqualTo(1)
            assertThat(graph.session.undoCount.value).isEqualTo(0)
            assertThat(graph.storedNames()).containsExactly("${partial.id}.json")
            val copy = (graph.repository.read(partial.id) as StyleReadResult.Loaded).document
            assertThat(copy.app.cornerScale).isEqualTo(CornerRoundness.MEDIUM)
            assertThat(copy.name).isEqualTo("Default copy")
            assertThat(graph.derivations.baseOf(partial.id)).isEqualTo("default")
            assertThat(graph.copyFile("default").exists()).isFalse()
        }

    @Test
    fun `two concurrent first edits of one built-in produce exactly one copy holding both fields`(): Unit =
        runBlocking {
            val graph = graph()
            val target = graph.builtInTarget()
            val lighten: (StyleDocument) -> StyleDocument = { document ->
                document.copy(app = document.app.copy(darkMode = DarkMode.LIGHT))
            }

            val results = coroutineScope {
                listOf(
                    async { graph.commands.commitEdit(target, recolour) },
                    async { graph.commands.commitEdit(target, lighten) },
                ).awaitAll()
            }

            assertThat(results.map { it::class.simpleName })
                .containsExactly("Saved", "Saved")
            assertThat(graph.storedNames()).hasSize(1)
            val copyId = graph.storedNames().single().removeSuffix(StyleRepository.FILE_SUFFIX)
            val document = (graph.repository.read(copyId) as StyleReadResult.Loaded).document
            assertThat(document.app.cornerScale).isEqualTo(CornerRoundness.EXTRA_LARGE)
            assertThat(document.app.darkMode).isEqualTo(DarkMode.LIGHT)
            assertThat(graph.store.activeId.first()).isEqualTo(copyId)
            assertThat(graph.derivations.baseOf(copyId)).isEqualTo("default")
            assertThat(graph.session.undoCount.value).isEqualTo(2)
            assertThat(graph.session.autoCopyOf("default")).isEqualTo(copyId)
            assertThat((graph.repository.read("default") as StyleReadResult.Loaded).document)
                .isEqualTo(builtInDocument)
        }

    /**
     * A1: an edit that arrives after the auto-copy mapping is recorded but while
     * the copy is still at its pristine revision must wait for the first edit's
     * commit and then resolve the copy's committed revision — otherwise it
     * carries the pristine revision into the coordinator and refuses itself as
     * stale. The gate blocks the first update's file replace, which happens
     * after the copy is created, activated and mapped; the late entrant is
     * started undispatched, so it has provably entered the command path and is
     * suspended before the first edit is released.
     */
    @Test
    fun `a late entrant after the auto-copy mapping waits for the first edit and saves both fields`():
        Unit = runTest {
            val session = StyleEditorSession()
            val firstUpdateReached = CountDownLatch(1)
            val releaseFirstUpdate = CountDownLatch(1)
            val gateUsed = AtomicBoolean(false)
            val graph = graph(
                session = session,
                replace = { temp, target ->
                    if (session.autoCopyOf("default") != null && gateUsed.compareAndSet(false, true)) {
                        firstUpdateReached.countDown()
                        if (!releaseFirstUpdate.await(10, TimeUnit.SECONDS)) {
                            error("the first auto-copy edit was never released")
                        }
                    }
                    temp.renameTo(target)
                },
            )
            val target = graph.builtInTarget()
            val lighten: (StyleDocument) -> StyleDocument = { document ->
                document.copy(app = document.app.copy(darkMode = DarkMode.LIGHT))
            }

            val first = async(Dispatchers.IO) { graph.commands.commitEdit(target, recolour) }
            assertThat(firstUpdateReached.await(10, TimeUnit.SECONDS)).isTrue()
            val copyId = session.autoCopyOf("default")
            assertThat(copyId).isNotNull()

            val late = async(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                graph.commands.commitEdit(target, lighten)
            }
            assertThat(late.isCompleted).isFalse()

            releaseFirstUpdate.countDown()

            // The gate runs on real dispatchers, so the deadline must be real
            // time rather than runTest's virtual clock.
            val results = withContext(Dispatchers.IO) {
                withTimeout(10_000) { listOf(first.await(), late.await()) }
            }

            assertThat(results.map { it::class.simpleName })
                .containsExactly("Saved", "Saved")
            assertThat(results.filterIsInstance<StyleMutationResult.StaleStyle>()).isEmpty()
            assertThat(graph.storedNames()).containsExactly("$copyId.json")
            val stored = (graph.repository.read(copyId!!) as StyleReadResult.Loaded).document
            assertThat(stored.app.cornerScale).isEqualTo(CornerRoundness.EXTRA_LARGE)
            assertThat(stored.app.darkMode).isEqualTo(DarkMode.LIGHT)
            assertThat(graph.store.activeId.first()).isEqualTo(copyId)
            assertThat(graph.derivations.baseOf(copyId)).isEqualTo("default")
            assertThat(graph.session.undoCount.value).isEqualTo(2)
            assertThat(graph.session.autoCopyOf("default")).isEqualTo(copyId)
            assertThat(graph.copyFile("default").exists()).isFalse()
            assertThat((graph.repository.read("default") as StyleReadResult.Loaded).document)
                .isEqualTo(builtInDocument)
        }

    @Test
    fun `a stale built-in target is refused before any copy is created`(): Unit = runBlocking {
        val graph = graph()
        val stale = StyleEditTarget("default", StyleRevision("0".repeat(64)))

        val result = graph.commands.commitEdit(stale, recolour)

        assertThat(result).isInstanceOf(StyleMutationResult.StaleStyle::class.java)
        assertThat((result as StyleMutationResult.StaleStyle).id).isEqualTo("default")
        assertThat(graph.writes.count).isEqualTo(0)
        assertThat(graph.storedNames()).isEmpty()
        assertThat(graph.store.activeId.first()).isNull()
        assertThat(graph.derivations.entries()).isEmpty()
        assertThat(graph.session.undoCount.value).isEqualTo(0)
        assertThat(graph.session.autoCopyOf("default")).isNull()
        assertThat(graph.copyFile("default").exists()).isFalse()
        assertThat((graph.repository.read("default") as StyleReadResult.Loaded).document)
            .isEqualTo(builtInDocument)
    }

    @Test
    fun `two sessions racing to auto-copy the same built-in get distinct unique names`(): Unit =
        runBlocking {
            val graph = graph()
            val sessionB = StyleEditorSession()
            val commandsB = StyleEditorCommands(
                graph.repository,
                graph.coordinator,
                sessionB,
                clock = { 1_700_000_000_000L },
            )
            val target = graph.builtInTarget()

            val results = coroutineScope {
                listOf(
                    async { graph.commands.commitEdit(target, recolour) },
                    async { commandsB.commitEdit(target, recolour) },
                ).awaitAll()
            }

            assertThat(results.map { it::class.simpleName }).containsExactly("Saved", "Saved")
            val savedIds = results.map { (it as StyleMutationResult.Saved).id }
            assertThat(savedIds.toSet()).hasSize(2)
            val names = graph.repository.list().map { it.name }
            assertThat(names).containsNoDuplicates()
            assertThat(names.filter { it.startsWith("Default copy") }).hasSize(2)
            assertThat(graph.storedNames()).hasSize(2)
        }

    @Test
    fun `editing an existing user style performs one update and no copy`(): Unit = runBlocking {
        val graph = graph()
        val created = graph.coordinator.create(
            StyleDocument(id = "mine", name = "Mine"),
            "default",
        ) as StyleMutationResult.Saved
        graph.writes.count = 0

        val result = graph.commands.commitEdit(
            StyleEditTarget("mine", created.revision),
            recolour,
        )

        val saved = result as StyleMutationResult.Saved
        assertThat(saved.id).isEqualTo("mine")
        assertThat(saved.derivationBaseId).isEqualTo("default")
        assertThat(graph.writes.count).isEqualTo(1)
        assertThat(graph.storedNames()).containsExactly("mine.json")
        assertThat(graph.session.undoCount.value).isEqualTo(1)
        assertThat(graph.copyFile("default").exists()).isFalse()
        assertThat((graph.repository.read("mine") as StyleReadResult.Loaded).document.app.cornerScale)
            .isEqualTo(CornerRoundness.EXTRA_LARGE)
    }

    @Test
    fun `the generated copy name is distinguishable and unique against the list`(): Unit =
        runBlocking {
            val naming = StyleCopyNaming()
            assertThat(naming.nameFor("Default", emptyList())).isEqualTo("Default copy")
            assertThat(naming.nameFor("Default", listOf("Default copy"))).isEqualTo("Default copy 2")
            assertThat(
                naming.nameFor("Default", listOf("default copy", "Default copy 2")),
            ).isEqualTo("Default copy 3")
            assertThat(naming.nameFor("   ", emptyList())).isEqualTo("Style copy")

            val graph = graph()
            val taken = graph.coordinator.create(
                StyleDocument(id = "taken", name = "Default copy"),
                "default",
            ) as StyleMutationResult.Saved
            assertThat(taken.id).isEqualTo("taken")

            val saved = graph.commands.commitEdit(graph.builtInTarget(), recolour) as
                StyleMutationResult.Saved

            assertThat(saved.document.name).isEqualTo("Default copy 2")
            val names = graph.repository.list().map { it.name }
            assertThat(names).containsNoDuplicates()
        }

    @Test
    fun `the derivation base and document survive a simulated restart`(): Unit = runBlocking {
        val first = graph()
        val saved = first.commands.commitEdit(first.builtInTarget(), recolour) as
            StyleMutationResult.Saved

        val restarted = graph()

        assertThat(restarted.derivations.baseOf(saved.id)).isEqualTo("default")
        val committed = (restarted.repository.read(saved.id) as StyleReadResult.Loaded).document
        assertThat(committed).isEqualTo(saved.document)
        assertThat(styleRevisionOf(committed)).isEqualTo(saved.revision)
    }

    @Test
    fun `the auto-copy path leaves no temp files behind`(): Unit = runBlocking {
        val graph = graph()

        graph.commands.commitEdit(graph.builtInTarget(), recolour)

        val stylesLeftovers = graph.storedNames().filter { it.endsWith(".tmp") }
        val metadataLeftovers = tempDir.listFiles()
            ?.map { it.name }
            ?.filter { it.endsWith(".tmp") }
            .orEmpty()
        assertThat(stylesLeftovers).isEmpty()
        assertThat(metadataLeftovers).isEmpty()
    }

    @Test
    fun `duplicating a built-in writes one fresh copy with its resolved document and base`(): Unit =
        runBlocking {
            val graph = graph()

            val result = graph.commands.duplicate("default")

            val saved = result as StyleMutationResult.Saved
            assertThat(saved.id).isNotEqualTo("default")
            assertThat(saved.document.name).isEqualTo("Default copy")
            assertThat(saved.derivationBaseId).isEqualTo("default")
            assertThat(saved.activated).isFalse()
            assertThat(graph.derivations.baseOf(saved.id)).isEqualTo("default")
            assertThat(graph.writes.count).isEqualTo(1)
            assertThat(graph.store.activeId.first()).isNull()
            assertThat((graph.dataStore as CountingDataStore).writes).isEqualTo(0)
            val stored = (graph.repository.read(saved.id) as StyleReadResult.Loaded).document
            assertThat(stored).isEqualTo(builtInDocument.copy(id = saved.id, name = "Default copy"))
            assertThat(graph.copyFile("default").exists()).isFalse()
        }

    @Test
    fun `duplicating a user style keeps its recorded base and a unique distinguishable name`():
        Unit = runBlocking {
            val graph = graph()
            val mine = StyleDocument(
                id = "mine",
                name = "Mine",
                app = StyleApp(cornerScale = CornerRoundness.LARGE, darkMode = DarkMode.LIGHT),
            )
            assertThat(graph.repository.write(mine)).isInstanceOf(
                app.omnisonic.core.data.style.StyleWriteOutcome.Written::class.java,
            )
            assertThat(graph.derivations.set("mine", "default")).isTrue()
            val taken = graph.coordinator.create(
                StyleDocument(id = "taken", name = "Mine copy"),
                "default",
            ) as StyleMutationResult.Saved
            assertThat(taken.id).isEqualTo("taken")

            val result = graph.commands.duplicate("mine")

            val saved = result as StyleMutationResult.Saved
            assertThat(saved.document.name).isEqualTo("Mine copy 2")
            assertThat(saved.derivationBaseId).isEqualTo("default")
            assertThat(graph.derivations.baseOf(saved.id)).isEqualTo("default")
            assertThat(saved.document.app.cornerScale).isEqualTo(CornerRoundness.LARGE)
            assertThat(saved.document.app.darkMode).isEqualTo(DarkMode.LIGHT)
            assertThat(graph.repository.list().map { it.name }).containsNoDuplicates()
            val stored = (graph.repository.read(saved.id) as StyleReadResult.Loaded).document
            assertThat(stored).isEqualTo(mine.copy(id = saved.id, name = "Mine copy 2"))
        }

    @Test
    fun `a duplicate write failure is typed and adds no style`(): Unit = runBlocking {
        val graph = graph(replace = { _, _ -> false })

        val result = graph.commands.duplicate("default")

        assertThat(result).isInstanceOf(StyleMutationResult.Failed::class.java)
        assertThat(graph.storedNames()).isEmpty()
        assertThat(graph.derivations.entries()).isEmpty()
        assertThat(graph.store.activeId.first()).isNull()
        assertThat((graph.repository.read("default") as StyleReadResult.Loaded).document)
            .isEqualTo(builtInDocument)
    }

    @Test
    fun `renaming a user style commits one write with the new unique name`(): Unit = runBlocking {
        val graph = graph()
        val created = graph.coordinator.create(
            StyleDocument(id = "mine", name = "Mine"),
            "default",
        ) as StyleMutationResult.Saved
        graph.writes.count = 0

        val result = graph.commands.rename(StyleEditTarget("mine", created.revision), "Mine renamed")

        val saved = result as StyleMutationResult.Saved
        assertThat(saved.id).isEqualTo("mine")
        assertThat(saved.document.name).isEqualTo("Mine renamed")
        assertThat(graph.writes.count).isEqualTo(1)
        assertThat((graph.repository.read("mine") as StyleReadResult.Loaded).document.name)
            .isEqualTo("Mine renamed")
        assertThat(graph.derivations.baseOf("mine")).isEqualTo("default")
        assertThat(graph.copyFile("default").exists()).isFalse()
    }

    @Test
    fun `a taken or blank rename is refused with a typed failure and no write`(): Unit = runBlocking {
        val graph = graph()
        graph.coordinator.create(StyleDocument(id = "mine", name = "Mine"), "default")
        val other = graph.coordinator.create(
            StyleDocument(id = "other", name = "Other"),
            "default",
        ) as StyleMutationResult.Saved
        val target = StyleEditTarget("mine", other.revision)
        graph.writes.count = 0

        val taken = graph.commands.rename(target, "oThEr")

        assertThat(taken).isInstanceOf(StyleMutationResult.Rejected::class.java)
        val rejected = taken as StyleMutationResult.Rejected
        assertThat(rejected.errors.single().path).isEqualTo("name")
        assertThat(rejected.firstMessage).contains("oThEr")

        val blank = graph.commands.rename(target, "   ")

        assertThat(blank).isInstanceOf(StyleMutationResult.Rejected::class.java)
        assertThat(graph.writes.count).isEqualTo(0)
        assertThat((graph.repository.read("mine") as StyleReadResult.Loaded).document.name)
            .isEqualTo("Mine")
        assertThat((graph.repository.read("other") as StyleReadResult.Loaded).document.name)
            .isEqualTo("Other")
    }

    @Test
    fun `renaming a built-in is refused at the command layer and the asset is unchanged`(): Unit =
        runBlocking {
            val graph = graph()
            val target = graph.builtInTarget()

            val result = graph.commands.rename(target, "Renamed")

            assertThat(result).isInstanceOf(StyleMutationResult.Rejected::class.java)
            val rejected = result as StyleMutationResult.Rejected
            assertThat(rejected.id).isEqualTo("default")
            assertThat(rejected.firstMessage).contains("built-in")
            assertThat(graph.writes.count).isEqualTo(0)
            assertThat(graph.storedNames()).isEmpty()
            val loaded = graph.repository.read("default") as StyleReadResult.Loaded
            assertThat(loaded.origin).isEqualTo(
                app.omnisonic.core.data.style.StyleOrigin.BUILT_IN,
            )
            assertThat(loaded.document).isEqualTo(builtInDocument)
            assertThat(builtInText).isEqualTo(
                (StyleWriter.write(builtInDocument) as StyleWriteResult.Written).text,
            )
        }

    @Test
    fun `delete removes the style and its metadata without pushing an undo entry`(): Unit =
        runBlocking {
            val graph = graph()
            graph.coordinator.create(StyleDocument(id = "mine", name = "Mine"), "default")
            graph.session.record(graph.entry("mine"))
            val before = graph.session.undoCount.value

            val result = graph.commands.delete("mine")

            assertThat(result).isEqualTo(StyleMutationResult.Deleted("mine"))
            assertThat(graph.session.undoCount.value).isEqualTo(before)
            assertThat(graph.storedNames()).isEmpty()
            assertThat(graph.derivations.baseOf("mine")).isNull()
        }

    @Test
    fun `inserting a placeholder at the caret of a user style is one write and one undo entry`():
        Unit = runBlocking {
            val graph = graph()
            val created = graph.coordinator.create(
                StyleDocument(id = "mine", name = "Mine"),
                "default",
            ) as StyleMutationResult.Saved
            graph.writes.count = 0

            val result = graph.commands.insertTemplatePlaceholderAtCaret(
                StyleEditTarget("mine", created.revision),
                StyleEditorPlayerSurface.COMPACT,
                StyleEditorTextSlot.TEXT_SUBTITLE,
                caret = 8, // end of "%artist%"
                placeholder = StyleTemplatePlaceholder.ALBUM,
            )

            val saved = result as StyleMutationResult.Saved
            assertThat(saved.id).isEqualTo("mine")
            assertThat(graph.writes.count).isEqualTo(1)
            assertThat(graph.session.undoCount.value).isEqualTo(1)
            val stored = (graph.repository.read("mine") as StyleReadResult.Loaded).document
            assertThat(stored.nowPlaying.compact.text.subtitle.template).isEqualTo("%artist%%album%")
            assertThat(stored.nowPlaying.compact.text.title.template).isEqualTo("%title%")
            assertThat(StyleWriter.write(stored)).isInstanceOf(StyleWriteResult.Written::class.java)
        }

    @Test
    fun `the caret inserts in the middle and clamps past the end`(): Unit = runBlocking {
        val graph = graph()
        val created = graph.coordinator.create(
            StyleDocument(
                id = "mine",
                name = "Mine",
                nowPlaying = StyleNowPlaying(
                    compact = StyleCompactPlayer(
                        text = StyleTextBlocks(
                            title = StyleTextBlock(template = "Hello world"),
                        ),
                    ),
                ),
            ),
            "default",
        ) as StyleMutationResult.Saved

        graph.commands.insertTemplatePlaceholderAtCaret(
            StyleEditTarget("mine", created.revision),
            StyleEditorPlayerSurface.COMPACT,
            StyleEditorTextSlot.TEXT_TITLE,
            caret = 5,
            placeholder = StyleTemplatePlaceholder.ARTIST,
        )
        val afterMiddle = (graph.repository.read("mine") as StyleReadResult.Loaded).document
        assertThat(afterMiddle.nowPlaying.compact.text.title.template)
            .isEqualTo("Hello%artist% world")

        val revision2 = styleRevisionOf(afterMiddle)!!
        graph.commands.insertTemplatePlaceholderAtCaret(
            StyleEditTarget("mine", revision2),
            StyleEditorPlayerSurface.COMPACT,
            StyleEditorTextSlot.TEXT_TITLE,
            caret = 999,
            placeholder = StyleTemplatePlaceholder.ALBUM,
        )
        val afterClamp = (graph.repository.read("mine") as StyleReadResult.Loaded).document
        assertThat(afterClamp.nowPlaying.compact.text.title.template)
            .isEqualTo("Hello%artist% world%album%")
        assertThat(graph.session.undoCount.value).isEqualTo(2)
    }

    @Test
    fun `a top bar slot insert lands on the chosen orientation only`(): Unit = runBlocking {
        val graph = graph()
        val created = graph.coordinator.create(
            StyleDocument(id = "mine", name = "Mine"),
            "default",
        ) as StyleMutationResult.Saved

        val result = graph.commands.insertTemplatePlaceholderAtCaret(
            StyleEditTarget("mine", created.revision),
            StyleEditorPlayerSurface.EXPANDED_PORTRAIT,
            StyleEditorTextSlot.TOP_BAR_TITLE,
            caret = 0,
            placeholder = StyleTemplatePlaceholder.ARTIST,
        )

        assertThat(result).isInstanceOf(StyleMutationResult.Saved::class.java)
        val stored = (graph.repository.read("mine") as StyleReadResult.Loaded).document
        assertThat(stored.nowPlaying.expanded.portrait.topBar.text.title.template)
            .isEqualTo("%artist%%title%")
        assertThat(stored.nowPlaying.expanded.portrait.text.title.template).isEqualTo("%title%")
        assertThat(stored.nowPlaying.expanded.landscape.topBar.text.title.template)
            .isEqualTo("%title%")
        assertThat(stored.nowPlaying.compact.topBar.text.title.template).isEqualTo("%title%")
    }

    @Test
    fun `the first insert on a built-in auto-copies and lands only on the copy`(): Unit =
        runBlocking {
            val graph = graph()

            val result = graph.commands.insertTemplatePlaceholderAtCaret(
                graph.builtInTarget(),
                StyleEditorPlayerSurface.COMPACT,
                StyleEditorTextSlot.TEXT_TITLE,
                caret = 7, // end of "%title%"
                placeholder = StyleTemplatePlaceholder.ARTIST,
            )

            val saved = result as StyleMutationResult.Saved
            assertThat(saved.id).isNotEqualTo("default")
            assertThat(graph.session.undoCount.value).isEqualTo(1)
            assertThat(graph.store.activeId.first()).isEqualTo(saved.id)
            val copy = (graph.repository.read(saved.id) as StyleReadResult.Loaded).document
            assertThat(copy.nowPlaying.compact.text.title.template).isEqualTo("%title%%artist%")
            val builtIn = graph.repository.read("default") as StyleReadResult.Loaded
            assertThat(builtIn.document).isEqualTo(builtInDocument)
            assertThat(graph.copyFile("default").exists()).isFalse()
        }

    @Test
    fun `undo after an insert restores the previous template`(): Unit = runBlocking {
        val graph = graph()
        val created = graph.coordinator.create(
            StyleDocument(id = "mine", name = "Mine"),
            "default",
        ) as StyleMutationResult.Saved

        graph.commands.insertTemplatePlaceholderAtCaret(
            StyleEditTarget("mine", created.revision),
            StyleEditorPlayerSurface.EXPANDED_LANDSCAPE,
            StyleEditorTextSlot.TEXT_SUBTITLE,
            caret = 8,
            placeholder = StyleTemplatePlaceholder.ALBUM,
        )
        assertThat(graph.session.undoCount.value).isEqualTo(1)

        val undone = graph.commands.undo()

        assertThat(undone).isInstanceOf(StyleMutationResult.Saved::class.java)
        assertThat(graph.session.undoCount.value).isEqualTo(0)
        val stored = (graph.repository.read("mine") as StyleReadResult.Loaded).document
        assertThat(stored.nowPlaying.expanded.landscape.text.subtitle.template).isEqualTo("%artist%")
    }

    @Test
    fun `an insert that would split a placeholder token is rejected by re-decode and writes nothing`():
        Unit = runBlocking {
            val graph = graph()
            val created = graph.coordinator.create(
                StyleDocument(id = "mine", name = "Mine"),
                "default",
            ) as StyleMutationResult.Saved
            graph.writes.count = 0

            val result = graph.commands.insertTemplatePlaceholderAtCaret(
                StyleEditTarget("mine", created.revision),
                StyleEditorPlayerSurface.COMPACT,
                StyleEditorTextSlot.TEXT_TITLE,
                caret = 3, // splits "%title%" into the unknown "%ti%"
                placeholder = StyleTemplatePlaceholder.ARTIST,
            )

            assertThat(result).isInstanceOf(StyleMutationResult.Rejected::class.java)
            assertThat(graph.writes.count).isEqualTo(0)
            assertThat(graph.session.undoCount.value).isEqualTo(0)
            val stored = (graph.repository.read("mine") as StyleReadResult.Loaded).document
            assertThat(stored.nowPlaying.compact.text.title.template).isEqualTo("%title%")
        }

    private class MapStyleAssets(private val contents: Map<String, String>) : StyleAssetSource {

        override fun names(): List<String> = contents.keys.toList()

        override fun read(name: String): String? = contents[name]
    }
}
