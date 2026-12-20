package app.omnisonic.feature.settings.styleeditor

import app.omnisonic.core.data.style.FileStyleDerivationStore
import app.omnisonic.core.data.style.StyleAssetSource
import app.omnisonic.core.data.style.StyleDerivationStore
import app.omnisonic.core.data.style.StyleMutationCoordinator
import app.omnisonic.core.data.style.StyleMutationResult
import app.omnisonic.core.data.style.StyleProfileResolver
import app.omnisonic.core.data.style.StyleProfileStore
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.data.style.StyleRepository
import app.omnisonic.core.data.style.StyleResetScope
import app.omnisonic.core.data.style.StyleSection
import app.omnisonic.core.data.style.StyleSwitchResult
import app.omnisonic.core.data.style.StyleWriteOutcome
import app.omnisonic.core.data.style.styleRevisionOf
import app.omnisonic.core.model.log.LogSink
import app.omnisonic.core.model.log.OmnisonicLogger
import app.omnisonic.core.model.style.ControlButtonSize
import app.omnisonic.core.model.style.CornerRoundness
import app.omnisonic.core.model.style.NowPlayingBlock
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.StyleApp
import app.omnisonic.core.model.style.StyleControlButton
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * TODO 5d (D-103/D-110/D-118 Q15–Q17): the session Undo stack and the reset
 * levels through [StyleEditorCommands]. One Undo entry per committed write,
 * popped only on `Saved`; resets go through the same coordinator seam and
 * record exactly one entry; the D-110 selected-entry reset restores one block
 * by unique kind or one button by validated index and refuses anything
 * ambiguous without writing.
 */
class StyleEditorResetUndoTest {

    @TempDir
    lateinit var tempDir: File

    private val logger = OmnisonicLogger(LogSink { _, _, _, _ -> })

    private val defaultDocument = StyleDocument(
        id = "default",
        name = "Default",
        app = StyleApp(cornerScale = CornerRoundness.MEDIUM),
    )

    private val altDocument = StyleDocument(
        id = "alt",
        name = "Alt",
        app = StyleApp(cornerScale = CornerRoundness.LARGE),
    )

    private class MapStyleAssets(private val contents: Map<String, String>) : StyleAssetSource {
        override fun names(): List<String> = contents.keys.toList()
        override fun read(name: String): String? = contents[name]
    }

    private class WriteControl {
        var fail = false
    }

    private class Graph(
        val repository: StyleRepository,
        val derivations: StyleDerivationStore,
        val store: StyleProfileStore,
        val coordinator: StyleMutationCoordinator,
        val session: StyleEditorSession,
        val commands: StyleEditorCommands,
        val writes: WriteControl,
    ) {
        fun target(id: String): StyleEditTarget {
            val document = (repository.read(id) as StyleReadResult.Loaded).document
            return StyleEditTarget(id, styleRevisionOf(document)!!)
        }

        fun document(id: String): StyleDocument =
            (repository.read(id) as StyleReadResult.Loaded).document

        suspend fun createUserStyle(id: String, name: String, baseId: String): StyleMutationResult.Saved {
            val result = coordinator.create(StyleDocument(id = id, name = name), baseId)
            assertThat(result).isInstanceOf(StyleMutationResult.Saved::class.java)
            return result as StyleMutationResult.Saved
        }
    }

    private fun graph(
        derivations: StyleDerivationStore? = null,
        dataStore: DataStore<Preferences>? = null,
    ): Graph {
        val writes = WriteControl()
        val repository = StyleRepository(
            stylesDir = File(tempDir, StyleRepository.STYLES_DIRECTORY),
            assets = MapStyleAssets(
                mapOf(
                    "default.json" to text(defaultDocument),
                    "alt.json" to text(altDocument),
                ),
            ),
            logger = logger,
            replace = { temp, target -> !writes.fail && temp.renameTo(target) },
        )
        val derivationStore = derivations
            ?: FileStyleDerivationStore(File(tempDir, "style-derivations.json"))
        val resolver = StyleProfileResolver(repository, "default", logger)
        val store = dataStore?.let { StyleProfileStore(it, repository, resolver, logger) }
            ?: StyleProfileStore.inMemory(repository, resolver, logger)
        val coordinator = StyleMutationCoordinator(
            repository = repository,
            profileStore = store,
            derivations = derivationStore,
            logger = logger,
            defaultStyleId = "default",
            clock = { 1_700_000_000_000L },
        )
        val session = StyleEditorSession()
        return Graph(
            repository,
            derivationStore,
            store,
            coordinator,
            session,
            StyleEditorCommands(repository, coordinator, session),
            writes,
        )
    }

    /**
     * Blocks one metadata write by id, so a second coordinator operation can be
     * started while the first holds the coordinator's `operationMutex`.
     */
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

    private class FailingReadDataStore(initial: Preferences = emptyPreferences()) :
        DataStore<Preferences> {

        private val state = MutableStateFlow(initial)

        override val data: Flow<Preferences> = flow { throw IOException("pointer read failed") }

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            val next = transform(state.value)
            state.value = next
            return next
        }
    }

    private fun text(document: StyleDocument): String =
        (StyleWriter.write(document) as StyleWriteResult.Written).text

    private val recolour: (StyleDocument) -> StyleDocument = { document ->
        document.copy(app = document.app.copy(cornerScale = CornerRoundness.EXTRA_LARGE))
    }

    private fun repage(document: StyleDocument): StyleDocument =
        document.copy(
            pages = document.pages.copy(
                albums = document.pages.albums.copy(
                    columns = document.pages.albums.columns.copy(portrait = 4),
                ),
            ),
        )

    private fun hideTitleAndSubtitle(document: StyleDocument): StyleDocument =
        document.copy(
            nowPlaying = document.nowPlaying.copy(
                compact = document.nowPlaying.compact.copy(
                    blocks = document.nowPlaying.compact.blocks.map { block ->
                        when (block.kind) {
                            NowPlayingBlockKind.TITLE -> block.copy(visible = false)
                            NowPlayingBlockKind.SUBTITLE -> block.copy(visible = false)
                            else -> block
                        }
                    },
                ),
            ),
        )

    @Test
    fun `undo replays committed writes newest-first and pops each entry on save`(): Unit = runBlocking {
        val graph = graph()
        graph.createUserStyle("mine", "Mine", "default")

        graph.commands.commitEdit(graph.target("mine"), recolour)
        graph.commands.commitEdit(graph.target("mine")) { document ->
            document.copy(app = document.app.copy(cornerScale = CornerRoundness.LARGE))
        }
        assertThat(graph.session.undoCount.value).isEqualTo(2)
        assertThat(graph.document("mine").app.cornerScale).isEqualTo(CornerRoundness.LARGE)

        val firstUndo = graph.commands.undo()
        assertThat(firstUndo).isInstanceOf(StyleMutationResult.Saved::class.java)
        assertThat(graph.document("mine").app.cornerScale).isEqualTo(CornerRoundness.EXTRA_LARGE)
        assertThat(graph.session.undoCount.value).isEqualTo(1)

        val secondUndo = graph.commands.undo()
        assertThat(secondUndo).isInstanceOf(StyleMutationResult.Saved::class.java)
        // The created user document carries the model default, not the base's value.
        assertThat(graph.document("mine").app.cornerScale).isEqualTo(CornerRoundness.DEFAULT)
        assertThat(graph.session.undoCount.value).isEqualTo(0)

        assertThat(graph.commands.undo()).isNull()
        assertThat(graph.session.undoCount.value).isEqualTo(0)
    }

    @Test
    fun `undo on an empty stack returns null and writes nothing`(): Unit = runBlocking {
        val graph = graph()
        graph.createUserStyle("mine", "Mine", "default")
        val before = graph.document("mine")

        assertThat(graph.commands.undo()).isNull()

        assertThat(graph.document("mine")).isEqualTo(before)
        assertThat(graph.session.undoCount.value).isEqualTo(0)
    }

    @Test
    fun `an external write makes undo stale without overwriting the external document`(): Unit = runBlocking {
        val graph = graph()
        graph.createUserStyle("mine", "Mine", "default")
        graph.commands.commitEdit(graph.target("mine"), recolour)
        assertThat(graph.session.undoCount.value).isEqualTo(1)

        val external = graph.coordinator.update("mine", graph.target("mine").revision, ::repage)
        assertThat(external).isInstanceOf(StyleMutationResult.Saved::class.java)
        val externallyChanged = graph.document("mine")

        val result = graph.commands.undo()

        assertThat(result).isInstanceOf(StyleMutationResult.StaleStyle::class.java)
        assertThat(graph.document("mine")).isEqualTo(externallyChanged)
        assertThat(graph.document("mine").pages.albums.columns.portrait).isEqualTo(4)
        assertThat(graph.session.undoCount.value).isEqualTo(1)
    }

    @Test
    fun `a failed undo leaves the stack untouched and stays retryable`(): Unit = runBlocking {
        val graph = graph()
        graph.createUserStyle("mine", "Mine", "default")
        graph.commands.commitEdit(graph.target("mine"), recolour)
        assertThat(graph.session.undoCount.value).isEqualTo(1)

        graph.writes.fail = true
        val failed = graph.commands.undo()
        assertThat(failed).isInstanceOf(StyleMutationResult.Failed::class.java)
        assertThat(graph.session.undoCount.value).isEqualTo(1)
        assertThat(graph.document("mine").app.cornerScale).isEqualTo(CornerRoundness.EXTRA_LARGE)

        graph.writes.fail = false
        val retried = graph.commands.undo()
        assertThat(retried).isInstanceOf(StyleMutationResult.Saved::class.java)
        assertThat(graph.document("mine").app.cornerScale).isEqualTo(CornerRoundness.DEFAULT)
        assertThat(graph.session.undoCount.value).isEqualTo(0)
    }

    @Test
    fun `an undo entry for a deleted style reports NotFound and keeps the stack`(): Unit = runBlocking {
        val graph = graph()
        graph.createUserStyle("mine", "Mine", "default")
        graph.commands.commitEdit(graph.target("mine"), recolour)
        assertThat(graph.session.undoCount.value).isEqualTo(1)

        // Delete through the coordinator directly, so the session stack is not
        // cleared by the VM-level delete-active path.
        assertThat(graph.coordinator.delete("mine")).isEqualTo(StyleMutationResult.Deleted("mine"))

        val result = graph.commands.undo()
        assertThat(result).isEqualTo(StyleMutationResult.NotFound("mine"))
        assertThat(graph.session.undoCount.value).isEqualTo(1)
    }

    @Test
    fun `a field reset restores only that field and records one undo entry`(): Unit = runBlocking {
        val graph = graph()
        graph.createUserStyle("mine", "Mine", "default")
        graph.commands.commitEdit(graph.target("mine")) { document ->
            repage(recolour(document))
        }
        assertThat(graph.session.undoCount.value).isEqualTo(1)

        val result = graph.commands.reset(
            graph.target("mine"),
            StyleResetScope.Field("app.cornerScale"),
        )

        assertThat(result).isInstanceOf(StyleMutationResult.Saved::class.java)
        val document = graph.document("mine")
        assertThat(document.app.cornerScale).isEqualTo(CornerRoundness.MEDIUM)
        assertThat(document.pages.albums.columns.portrait).isEqualTo(4)
        assertThat(graph.session.undoCount.value).isEqualTo(2)
    }

    @Test
    fun `a section reset restores the whole app section and keeps the other sections`(): Unit =
        runBlocking {
            val graph = graph()
            graph.createUserStyle("mine", "Mine", "default")
            graph.commands.commitEdit(graph.target("mine")) { document ->
                repage(recolour(document))
            }

            // Screen equals section in v1 (D-103): the Appearance screen reset.
            val result = graph.commands.reset(
                graph.target("mine"),
                StyleResetScope.Section(StyleSection.APP),
            )

            assertThat(result).isInstanceOf(StyleMutationResult.Saved::class.java)
            val document = graph.document("mine")
            assertThat(document.app).isEqualTo(defaultDocument.app)
            assertThat(document.pages.albums.columns.portrait).isEqualTo(4)
            assertThat(graph.session.undoCount.value).isEqualTo(2)
        }

    @Test
    fun `reset all with the recorded base restores the whole content and is undoable`(): Unit =
        runBlocking {
            val graph = graph()
            graph.createUserStyle("mine", "Mine", "default")
            graph.commands.commitEdit(graph.target("mine")) { document ->
                hideTitleAndSubtitle(recolour(document))
            }
            // Reset all is offered for the active style; the command enforces it.
            assertThat(graph.coordinator.switch("mine"))
                .isEqualTo(StyleMutationResult.Switched("mine"))

            val result = graph.commands.resetAll(graph.target("mine"), "default")

            assertThat(result).isInstanceOf(StyleMutationResult.Saved::class.java)
            val document = graph.document("mine")
            assertThat(document.app).isEqualTo(defaultDocument.app)
            assertThat(document.nowPlaying).isEqualTo(defaultDocument.nowPlaying)
            assertThat(document.name).isEqualTo("Mine")
            assertThat(graph.session.undoCount.value).isEqualTo(2)

            graph.commands.undo()
            assertThat(graph.document("mine").app.cornerScale).isEqualTo(CornerRoundness.EXTRA_LARGE)
            assertThat(
                graph.document("mine").nowPlaying.compact.blocks
                    .first { it.kind == NowPlayingBlockKind.TITLE }.visible,
            ).isFalse()
        }

    @Test
    fun `reset all with an explicit other base uses that base, never the recorded one`(): Unit =
        runBlocking {
            val graph = graph()
            graph.createUserStyle("mine", "Mine", "default")
            graph.commands.commitEdit(graph.target("mine"), recolour)
            assertThat(graph.derivations.baseOf("mine")).isEqualTo("default")
            assertThat(graph.coordinator.switch("mine"))
                .isEqualTo(StyleMutationResult.Switched("mine"))

            val result = graph.commands.resetAll(graph.target("mine"), "alt")

            assertThat(result).isInstanceOf(StyleMutationResult.Saved::class.java)
            assertThat(graph.document("mine").app.cornerScale).isEqualTo(CornerRoundness.LARGE)
            // D-82: the recorded derivation base is set on copy, not rewritten by a reset.
            assertThat(graph.derivations.baseOf("mine")).isEqualTo("default")
        }

    @Test
    fun `the plain all-scope reset falls back to the default when the metadata entry is missing`(): Unit =
        runBlocking {
            val graph = graph()
            // A user file with no derivation entry, written directly: the 3-arg
            // reset keeps its D-82 fallback (one warning + default base).
            val orphan = StyleDocument(id = "orphan", name = "Orphan").let { document ->
                document.copy(app = document.app.copy(cornerScale = CornerRoundness.EXTRA_LARGE))
            }
            assertThat(graph.repository.write(orphan))
                .isInstanceOf(StyleWriteOutcome.Written::class.java)
            assertThat(graph.derivations.baseOf("orphan")).isNull()

            val result = graph.commands.reset(graph.target("orphan"), StyleResetScope.All)

            assertThat(result).isInstanceOf(StyleMutationResult.Saved::class.java)
            assertThat(graph.document("orphan").app.cornerScale).isEqualTo(CornerRoundness.MEDIUM)
            assertThat(graph.session.undoCount.value).isEqualTo(1)
        }

    @Test
    fun `a selected block reset by unique kind restores only that block`(): Unit = runBlocking {
        val graph = graph()
        graph.createUserStyle("mine", "Mine", "default")
        graph.commands.commitEdit(graph.target("mine"), ::hideTitleAndSubtitle)

        val result = graph.commands.resetSelectedEntry(
            graph.target("mine"),
            StyleEditorPlayerSurface.COMPACT,
            StyleEditorSelectedEntry.Block(NowPlayingBlockKind.TITLE),
        )

        assertThat(result).isInstanceOf(StyleMutationResult.Saved::class.java)
        val blocks = graph.document("mine").nowPlaying.compact.blocks
        assertThat(blocks.first { it.kind == NowPlayingBlockKind.TITLE }.visible).isTrue()
        // The sibling block keeps the user's edit: only the selected entry resets.
        assertThat(blocks.first { it.kind == NowPlayingBlockKind.SUBTITLE }.visible).isFalse()
        assertThat(graph.session.undoCount.value).isEqualTo(2)
    }

    @Test
    fun `a duplicate block kind edit is rejected at commit and writes nothing (F-19)`(): Unit =
        runBlocking {
            val graph = graph()
            graph.createUserStyle("mine", "Mine", "default")
            val before = graph.document("mine")

            // Block kinds are the stable unique keys of the resolved layout (D-110),
            // so a duplicate kind can never commit: the decoder rejects the edit.
            val result = graph.commands.commitEdit(graph.target("mine")) { document ->
                document.copy(
                    nowPlaying = document.nowPlaying.copy(
                        compact = document.nowPlaying.compact.copy(
                            blocks = document.nowPlaying.compact.blocks +
                                NowPlayingBlock(NowPlayingBlockKind.TITLE, visible = false),
                        ),
                    ),
                )
            }

            assertThat(result).isInstanceOf(StyleMutationResult.Rejected::class.java)
            assertThat((result as StyleMutationResult.Rejected).firstMessage)
                .contains("nowPlaying.compact.blocks[5]: duplicate block kind 'TITLE'")
            assertThat(graph.document("mine")).isEqualTo(before)
            assertThat(graph.session.undoCount.value).isEqualTo(0)
        }

    @Test
    fun `a selected button reset by validated index restores only that button and rejects a bad index`(): Unit =
        runBlocking {
            val graph = graph()
            graph.createUserStyle("mine", "Mine", "default")
            graph.commands.commitEdit(graph.target("mine")) { document ->
                document.copy(
                    nowPlaying = document.nowPlaying.copy(
                        compact = document.nowPlaying.compact.copy(
                            buttons = document.nowPlaying.compact.buttons.mapIndexed { index, button ->
                                if (index == 1) button.copy(size = ControlButtonSize.SMALL) else button
                            },
                        ),
                    ),
                )
            }

            val rejected = graph.commands.resetSelectedEntry(
                graph.target("mine"),
                StyleEditorPlayerSurface.COMPACT,
                StyleEditorSelectedEntry.Button(17),
            )
            assertThat(rejected).isInstanceOf(StyleMutationResult.Rejected::class.java)
            assertThat(graph.session.undoCount.value).isEqualTo(1)

            val result = graph.commands.resetSelectedEntry(
                graph.target("mine"),
                StyleEditorPlayerSurface.COMPACT,
                StyleEditorSelectedEntry.Button(1),
            )

            assertThat(result).isInstanceOf(StyleMutationResult.Saved::class.java)
            val buttons = graph.document("mine").nowPlaying.compact.buttons
            assertThat(buttons[1].size).isEqualTo(ControlButtonSize.MEDIUM)
            assertThat(buttons[0]).isEqualTo(StyleControlButton(PlayerAction.PREVIOUS))
            assertThat(graph.session.undoCount.value).isEqualTo(2)
        }

    @Test
    fun `rename records one entry and undo restores the previous name`(): Unit = runBlocking {
        val graph = graph()
        graph.createUserStyle("mine", "Mine", "default")

        val renamed = graph.commands.rename(graph.target("mine"), "Renamed")
        assertThat(renamed).isInstanceOf(StyleMutationResult.Saved::class.java)
        assertThat(graph.document("mine").name).isEqualTo("Renamed")
        assertThat(graph.session.undoCount.value).isEqualTo(1)

        val undone = graph.commands.undo()
        assertThat(undone).isInstanceOf(StyleMutationResult.Saved::class.java)
        assertThat(graph.document("mine").name).isEqualTo("Mine")
        assertThat(graph.session.undoCount.value).isEqualTo(0)
    }

    @Test
    fun `an undo that is already past revision validation does not write after the active style switches`():
        Unit = runBlocking {
            val gated = GatedDerivationStore(
                FileStyleDerivationStore(File(tempDir, "style-derivations.json")),
                gatedId = "blocker",
            )
            val graph = graph(derivations = gated)
            graph.createUserStyle("mine", "Mine", "default")
            graph.commands.commitEdit(graph.target("mine"), recolour)
            assertThat(graph.session.undoCount.value).isEqualTo(1)
            val edited = graph.document("mine")
            assertThat(graph.store.switch("mine"))
                .isEqualTo(StyleSwitchResult.Switched("mine"))

            val blocker = async(Dispatchers.IO) {
                graph.coordinator.create(StyleDocument(id = "blocker", name = "Blocker"), "default")
            }
            withTimeout(5_000) { gated.gatedSetStarted.await() }

            // UNDISPATCHED proves the command has passed peek/read/revision and is
            // suspended on the coordinator's mutex, not still queued in the caller.
            val undo = async(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                graph.commands.undo()
            }
            assertThat(undo.isCompleted).isFalse()

            // The real device window: the pointer moves while the Undo is queued,
            // bypassing the asynchronous ViewModel watcher.
            assertThat(graph.store.switch("default"))
                .isEqualTo(StyleSwitchResult.Switched("default"))
            gated.release.complete(Unit)

            assertThat(blocker.await()).isInstanceOf(StyleMutationResult.Saved::class.java)
            val result = withTimeout(5_000) { undo.await() }

            assertThat(result).isInstanceOf(StyleMutationResult.Failed::class.java)
            assertThat((result as StyleMutationResult.Failed).detail)
                .contains("no longer the active style")
            assertThat(graph.document("mine")).isEqualTo(edited)
            assertThat(graph.session.undoCount.value).isEqualTo(1)
            assertThat(graph.store.activeId.first()).isEqualTo("default")
        }

    @Test
    fun `an undo started after the active style switched is refused without writing or popping`():
        Unit = runBlocking {
            val graph = graph()
            graph.createUserStyle("mine", "Mine", "default")
            graph.commands.commitEdit(graph.target("mine"), recolour)
            val edited = graph.document("mine")
            assertThat(graph.store.switch("default"))
                .isEqualTo(StyleSwitchResult.Switched("default"))

            val result = graph.commands.undo()

            assertThat(result).isInstanceOf(StyleMutationResult.Failed::class.java)
            assertThat((result as StyleMutationResult.Failed).detail)
                .contains("no longer the active style")
            assertThat(graph.document("mine")).isEqualTo(edited)
            assertThat(graph.session.undoCount.value).isEqualTo(1)
            assertThat(graph.store.activeId.first()).isEqualTo("default")
        }

    @Test
    fun `an undo with the pointer still on the entry's style restores and pops`(): Unit =
        runBlocking {
            val graph = graph()
            graph.createUserStyle("mine", "Mine", "default")
            graph.commands.commitEdit(graph.target("mine"), recolour)
            assertThat(graph.store.switch("mine"))
                .isEqualTo(StyleSwitchResult.Switched("mine"))

            val result = graph.commands.undo()

            assertThat(result).isInstanceOf(StyleMutationResult.Saved::class.java)
            assertThat(graph.document("mine").app.cornerScale).isEqualTo(CornerRoundness.DEFAULT)
            assertThat(graph.session.undoCount.value).isEqualTo(0)
            assertThat(graph.store.activeId.first()).isEqualTo("mine")
        }

    @Test
    fun `a genuine external revision conflict stays stale while the entry's style is active`(): Unit =
        runBlocking {
            val graph = graph()
            graph.createUserStyle("mine", "Mine", "default")
            graph.commands.commitEdit(graph.target("mine"), recolour)
            assertThat(graph.store.switch("mine"))
                .isEqualTo(StyleSwitchResult.Switched("mine"))

            val external = graph.coordinator.update("mine", graph.target("mine").revision, ::repage)
            assertThat(external).isInstanceOf(StyleMutationResult.Saved::class.java)
            val externallyChanged = graph.document("mine")

            val result = graph.commands.undo()

            assertThat(result).isInstanceOf(StyleMutationResult.StaleStyle::class.java)
            assertThat(graph.document("mine")).isEqualTo(externallyChanged)
            assertThat(graph.session.undoCount.value).isEqualTo(1)
        }

    @Test
    fun `a rename entry on an inactive style still undoes with another style active`(): Unit =
        runBlocking {
            val graph = graph()
            graph.createUserStyle("mine", "Mine", "default")
            assertThat(graph.store.switch("alt"))
                .isEqualTo(StyleSwitchResult.Switched("alt"))

            val renamed = graph.commands.rename(graph.target("mine"), "Renamed")
            assertThat(renamed).isInstanceOf(StyleMutationResult.Saved::class.java)
            assertThat(graph.document("mine").name).isEqualTo("Renamed")
            assertThat(graph.session.undoCount.value).isEqualTo(1)

            val undone = graph.commands.undo()

            assertThat(undone).isInstanceOf(StyleMutationResult.Saved::class.java)
            assertThat(graph.document("mine").name).isEqualTo("Mine")
            assertThat(graph.session.undoCount.value).isEqualTo(0)
        }

    @Test
    fun `an undo cannot proceed when the active pointer cannot be read`(): Unit = runBlocking {
        val graph = graph(dataStore = FailingReadDataStore())
        graph.createUserStyle("mine", "Mine", "default")
        graph.commands.commitEdit(graph.target("mine"), recolour)
        val edited = graph.document("mine")

        val result = graph.commands.undo()

        assertThat(result).isInstanceOf(StyleMutationResult.Failed::class.java)
        assertThat((result as StyleMutationResult.Failed).detail).contains("could not be read")
        assertThat(graph.document("mine")).isEqualTo(edited)
        assertThat(graph.session.undoCount.value).isEqualTo(1)
    }

    @Test
    fun `a refused selected-entry reset on a built-in writes nothing and copies nothing`(): Unit =
        runBlocking {
            val graph = graph()
            val before = graph.document("default")

            val result = graph.commands.resetSelectedEntry(
                graph.target("default"),
                StyleEditorPlayerSurface.EXPANDED_PORTRAIT,
                StyleEditorSelectedEntry.Button(99),
            )

            assertThat(result).isInstanceOf(StyleMutationResult.Rejected::class.java)
            assertThat(graph.document("default")).isEqualTo(before)
            assertThat(graph.session.undoCount.value).isEqualTo(0)
            assertThat(graph.repository.listing().map { it.id }).containsExactly("default", "alt")
        }
}
