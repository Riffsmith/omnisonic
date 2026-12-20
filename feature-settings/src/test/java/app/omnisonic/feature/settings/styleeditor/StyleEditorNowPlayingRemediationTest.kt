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
import app.omnisonic.core.model.style.ControlButtonStyle
import app.omnisonic.core.model.style.NowPlayingBlock
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.StyleCompactPlayer
import app.omnisonic.core.model.style.StyleControlButton
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleExpandedPlayer
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.core.model.style.StyleTemplatePlaceholder
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import app.omnisonic.style.ProfileStyleTokenSource
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * T8R-F1/F2/F3/F4/F6 regressions over the real repository/coordinator/store/
 * token-source graph. The concurrency cases use a real background executor so a
 * command genuinely suspends while pending, and the revision case writes the
 * style file directly (no `repository.changes` emission) after observation.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StyleEditorNowPlayingRemediationTest {

    @TempDir
    lateinit var tempDir: File

    private val mainDispatcher = UnconfinedTestDispatcher()

    private val logger = OmnisonicLogger(LogSink { _, _, _, _ -> })

    private val defaultBlocks = listOf(
        NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
        NowPlayingBlock(NowPlayingBlockKind.TITLE),
        NowPlayingBlock(NowPlayingBlockKind.SUBTITLE),
        NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
        NowPlayingBlock(NowPlayingBlockKind.PROGRESS),
    )

    private fun expanded(
        artworkVisible: Boolean = true,
        lyricsVisible: Boolean = true,
        buttons: List<StyleControlButton> = listOf(StyleControlButton(PlayerAction.PLAY_PAUSE)),
    ): StyleExpandedPlayer = StyleExpandedPlayer(
        blocks = listOf(
            NowPlayingBlock(NowPlayingBlockKind.ARTWORK, visible = artworkVisible),
            NowPlayingBlock(NowPlayingBlockKind.LYRICS, visible = lyricsVisible),
            NowPlayingBlock(NowPlayingBlockKind.TITLE),
            NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
        ),
        buttons = buttons,
    )

    private val alphaDocument = StyleDocument(
        id = "alpha",
        name = "Alpha",
        nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(blocks = defaultBlocks),
            expanded = OrientationPair(portrait = expanded(), landscape = StyleExpandedPlayer()),
        ),
    )

    /** F6: a valid base with the artwork hidden and no Lyrics action. */
    private val lyricsBase = StyleDocument(
        id = "lyrics-base",
        name = "Lyrics Base",
        nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(blocks = defaultBlocks),
            expanded = OrientationPair(
                portrait = expanded(artworkVisible = false),
                landscape = StyleExpandedPlayer(),
            ),
        ),
    )

    /** F6: valid only while the artwork stays visible (it carries OPEN_LYRICS). */
    private val lyricsCurrent = StyleDocument(
        id = "lyrics-current",
        name = "Lyrics Current",
        nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(blocks = defaultBlocks),
            expanded = OrientationPair(
                portrait = expanded(
                    buttons = listOf(
                        StyleControlButton(PlayerAction.PLAY_PAUSE),
                        StyleControlButton(PlayerAction.OPEN_LYRICS),
                    ),
                ),
                landscape = StyleExpandedPlayer(),
            ),
        ),
    )

    private val plainBase = StyleDocument(
        id = "plain-base",
        name = "Plain Base",
        nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(blocks = defaultBlocks),
            expanded = OrientationPair(
                portrait = expanded(artworkVisible = false),
                landscape = StyleExpandedPlayer(),
            ),
        ),
    )

    private val plainCurrent = StyleDocument(
        id = "plain-current",
        name = "Plain Current",
        nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(blocks = defaultBlocks),
            expanded = OrientationPair(
                portrait = expanded(),
                landscape = StyleExpandedPlayer(),
            ),
        ),
    )

    /** F1: misaligned PLAY_PAUSE slots, both resets necessarily invalid. */
    private val resetBase = StyleDocument(
        id = "reset-base",
        name = "Reset Base",
        nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(
                blocks = defaultBlocks,
                buttons = listOf(
                    StyleControlButton(PlayerAction.PLAY_PAUSE),
                    StyleControlButton(PlayerAction.NEXT),
                ),
            ),
        ),
    )

    private val resetCurrent = StyleDocument(
        id = "reset-current",
        name = "Reset Current",
        nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(
                blocks = defaultBlocks,
                buttons = listOf(
                    StyleControlButton(PlayerAction.PREVIOUS),
                    StyleControlButton(PlayerAction.PLAY_PAUSE),
                ),
            ),
        ),
    )

    /** F1 valid half: slot 2 resets to REPEAT without touching slots 0/1. */
    private val validResetBase = StyleDocument(
        id = "valid-reset-base",
        name = "Valid Reset Base",
        nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(
                blocks = defaultBlocks,
                buttons = listOf(
                    StyleControlButton(PlayerAction.PLAY_PAUSE),
                    StyleControlButton(PlayerAction.NEXT),
                    StyleControlButton(PlayerAction.REPEAT, style = ControlButtonStyle.TEXT),
                ),
            ),
        ),
    )

    private val validResetCurrent = StyleDocument(
        id = "valid-reset-current",
        name = "Valid Reset Current",
        nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(
                blocks = defaultBlocks,
                buttons = listOf(
                    StyleControlButton(PlayerAction.PREVIOUS),
                    StyleControlButton(PlayerAction.PLAY_PAUSE),
                    StyleControlButton(PlayerAction.NEXT),
                ),
            ),
        ),
    )

    /** F2: a user style whose file is changed behind the editor's back. */
    private val f2Document = StyleDocument(
        id = "f2",
        name = "F2",
        nowPlaying = StyleNowPlaying(compact = StyleCompactPlayer(blocks = defaultBlocks)),
    )

    private val f3Document = StyleDocument(
        id = "f3",
        name = "F3",
        nowPlaying = StyleNowPlaying(compact = StyleCompactPlayer(blocks = defaultBlocks)),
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

    private class Graph(
        val viewModel: StyleEditorViewModel,
        val store: StyleProfileStore,
        val repository: StyleRepository,
        val writes: WriteCounter,
        val readThreads: MutableList<String>,
        val readFiles: MutableList<String>,
        val replaceThreads: MutableList<String>,
        val writeLatch: CountDownLatch?,
    )

    private class WriteCounter {
        var count = 0
        var succeeded = 0
    }

    private fun text(document: StyleDocument): String =
        (StyleWriter.write(document) as StyleWriteResult.Written).text

    private fun stylesDir(): File = File(tempDir, StyleRepository.STYLES_DIRECTORY)

    private fun graph(
        pointer: String?,
        assets: Map<String, StyleDocument> = mapOf("alpha" to alphaDocument),
        userStyles: List<StyleDocument> = emptyList(),
        bases: Map<String, String> = emptyMap(),
        failWrites: () -> Boolean = { false },
        ioDispatcher: CoroutineDispatcher = mainDispatcher,
        writeLatch: CountDownLatch? = null,
    ): Graph {
        val writes = WriteCounter()
        val readThreads = mutableListOf<String>()
        val readFiles = mutableListOf<String>()
        val replaceThreads = mutableListOf<String>()
        val repository = StyleRepository(
            stylesDir = stylesDir(),
            assets = MapStyleAssets(assets.mapValues { (_, document) -> text(document) }),
            logger = logger,
            replace = { temp, target ->
                replaceThreads += Thread.currentThread().name
                writes.count += 1
                writeLatch?.countDown()
                if (failWrites()) false else temp.renameTo(target)
            },
            readText = { file ->
                readThreads += Thread.currentThread().name
                readFiles += file.name
                file.readText(Charsets.UTF_8)
            },
        )
        userStyles.forEach { repository.write(it) }
        writes.count = 0
        writes.succeeded = 0
        val derivations = FileStyleDerivationStore(File(tempDir, "style-derivations.json"))
        bases.forEach { (styleId, baseId) -> derivations.set(styleId, baseId) }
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
            readThreads = readThreads,
            readFiles = readFiles,
            replaceThreads = replaceThreads,
            writeLatch = writeLatch,
        )
    }

    private suspend fun loaded(graph: Graph): StyleEditorNowPlayingState =
        withTimeout(5_000) { graph.viewModel.nowPlayingState.first { it.activeId != null } }

    private suspend fun settled(
        graph: Graph,
        predicate: (StyleEditorNowPlayingState) -> Boolean,
    ): StyleEditorNowPlayingState = withTimeout(5_000) {
        graph.viewModel.nowPlayingState.first { !it.pending && predicate(it) }
    }

    private fun stored(graph: Graph, id: String): StyleDocument =
        (graph.repository.read(id) as? StyleReadResult.Loaded)
            ?.document
            ?: error("style '$id' did not read")

    private fun buttons(document: StyleDocument, surface: StyleEditorPlayerSurface): List<PlayerAction> =
        document.playerSnapshot(surface).buttons.map { it.action }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `externalRevisionChangeBetweenObservationAndClickIsStale`(): Unit = runTest {
        val graph = graph(pointer = "f2", userStyles = listOf(f2Document))
        val observed = loaded(graph)
        val external = f2Document.copy(
            nowPlaying = f2Document.nowPlaying.copy(
                compact = f2Document.nowPlaying.compact.copy(
                    blocks = defaultBlocks.toMutableList().also {
                        val at = it.indexOfFirst { block -> block.kind == NowPlayingBlockKind.TITLE }
                        val to = it.indexOfFirst { block -> block.kind == NowPlayingBlockKind.ARTWORK }
                        it[at] = defaultBlocks[to]
                        it[to] = defaultBlocks[at]
                    },
                ),
            ),
        )
        val externalText = text(external)
        File(stylesDir(), "f2.json").writeText(externalText, Charsets.UTF_8)
        val writesBefore = graph.writes.count
        val undoBefore = graph.viewModel.sessionUndoCount.value

        // No repository.changes emission happened: the screen still shows the
        // observed revision. The command must refuse instead of transforming the
        // document it never displayed.
        graph.viewModel.moveNowPlayingBlock(NowPlayingBlockKind.SUBTITLE, -1)

        val state = withTimeout(5_000) {
            graph.viewModel.nowPlayingState.first { !it.pending }
        }
        assertThat(state.failure?.kind).isEqualTo(StyleEditorCommandKind.MOVE_BLOCK)
        assertThat(state.failure?.message).contains("style changed")
        assertThat(File(stylesDir(), "f2.json").readText(Charsets.UTF_8)).isEqualTo(externalText)
        assertThat(graph.writes.count).isEqualTo(writesBefore)
        assertThat(graph.viewModel.sessionUndoCount.value).isEqualTo(undoBefore)
        assertThat(state.blocks.map { it.kind }).isEqualTo(observed.blocks.map { it.kind })
    }

    @Test
    fun `hidingLyricsHostWithLyricsSlotIsNotOffered`(): Unit = runTest {
        val graph = graph(
            pointer = "lyrics-current",
            userStyles = listOf(lyricsBase, lyricsCurrent),
            bases = mapOf("lyrics-current" to "lyrics-base"),
        )
        loaded(graph)
        graph.viewModel.selectNowPlayingSurface(StyleEditorPlayerSurface.EXPANDED_PORTRAIT)
        val state = settled(graph) { it.surface == StyleEditorPlayerSurface.EXPANDED_PORTRAIT }
        val artwork = state.blocks.first { it.kind == NowPlayingBlockKind.ARTWORK }
        val lyrics = state.blocks.first { it.kind == NowPlayingBlockKind.LYRICS }

        assertThat(artwork.canHide).isFalse()
        assertThat(lyrics.canHide).isFalse()
    }

    @Test
    fun `resettingLyricsHostWithLyricsSlotIsNotOfferedWhenInvalid`(): Unit = runTest {
        val graph = graph(
            pointer = "lyrics-current",
            userStyles = listOf(lyricsBase, lyricsCurrent),
            bases = mapOf("lyrics-current" to "lyrics-base"),
        )
        loaded(graph)
        graph.viewModel.selectNowPlayingSurface(StyleEditorPlayerSurface.EXPANDED_PORTRAIT)
        val state = settled(graph) { it.surface == StyleEditorPlayerSurface.EXPANDED_PORTRAIT }
        val artwork = state.blocks.first { it.kind == NowPlayingBlockKind.ARTWORK }

        assertThat(artwork.canReset).isFalse()
    }

    @Test
    fun `withoutALyricsSlotHidingAndResettingTheArtworkStayOffered`(): Unit = runTest {
        val graph = graph(
            pointer = "plain-current",
            userStyles = listOf(plainBase, plainCurrent),
            bases = mapOf("plain-current" to "plain-base"),
        )
        loaded(graph)
        graph.viewModel.selectNowPlayingSurface(StyleEditorPlayerSurface.EXPANDED_PORTRAIT)
        val state = settled(graph) { it.surface == StyleEditorPlayerSurface.EXPANDED_PORTRAIT }
        val artwork = state.blocks.first { it.kind == NowPlayingBlockKind.ARTWORK }
        assertThat(artwork.canHide).isTrue()
        assertThat(artwork.canReset).isTrue()

        graph.viewModel.setNowPlayingBlockVisible(NowPlayingBlockKind.ARTWORK, false)
        val hidden = settled(graph) {
            it.hiddenBlocks.any { block -> block.kind == NowPlayingBlockKind.ARTWORK }
        }
        assertThat(hidden.failure).isNull()
        assertThat(
            stored(graph, "plain-current")
                .playerSnapshot(StyleEditorPlayerSurface.EXPANDED_PORTRAIT)
                .blocks.first { it.kind == NowPlayingBlockKind.ARTWORK }.visible,
        ).isFalse()
        assertThat(graph.writes.count).isEqualTo(1)
    }

    @Test
    fun `misalignedPlayPauseResetIsNotOfferedWhenItWouldDuplicate`(): Unit = runTest {
        val graph = graph(
            pointer = "reset-current",
            userStyles = listOf(resetBase, resetCurrent),
            bases = mapOf("reset-current" to "reset-base"),
        )
        val state = loaded(graph)
        val before = stored(graph, "reset-current")
        val beforeText = text(before)

        assertThat(state.buttons[0].canReset).isFalse()
        assertThat(state.buttons[1].canReset).isFalse()
        graph.viewModel.resetNowPlayingButton(0)
        withTimeout(5_000) { graph.viewModel.nowPlayingState.first { !it.pending } }
        assertThat(graph.writes.count).isEqualTo(0)
        assertThat(text(stored(graph, "reset-current"))).isEqualTo(beforeText)
    }

    @Test
    fun `misalignedPlayPauseResetIsNotOfferedWhenItWouldRemoveEssentialControl`(): Unit = runTest {
        val graph = graph(
            pointer = "reset-current",
            userStyles = listOf(resetBase, resetCurrent),
            bases = mapOf("reset-current" to "reset-base"),
        )
        val state = loaded(graph)
        val beforeText = text(stored(graph, "reset-current"))

        assertThat(state.buttons.map { it.canReset }).containsExactly(false, false)
        graph.viewModel.resetNowPlayingButton(1)
        withTimeout(5_000) { graph.viewModel.nowPlayingState.first { !it.pending } }
        assertThat(graph.writes.count).isEqualTo(0)
        assertThat(text(stored(graph, "reset-current"))).isEqualTo(beforeText)
    }

    @Test
    fun `aValidMisalignedNonPlayPauseResetStillWritesOnceAndKeepsSiblings`(): Unit = runTest {
        val graph = graph(
            pointer = "valid-reset-current",
            userStyles = listOf(validResetBase, validResetCurrent),
            bases = mapOf("valid-reset-current" to "valid-reset-base"),
        )
        val state = loaded(graph)
        assertThat(state.buttons.map { it.canReset }).containsExactly(false, false, true)

        graph.viewModel.resetNowPlayingButton(2)

        val reset = settled(graph) { it.buttons[2].action == PlayerAction.REPEAT }
        assertThat(reset.failure).isNull()
        assertThat(buttons(stored(graph, "valid-reset-current"), StyleEditorPlayerSurface.COMPACT))
            .containsExactly(PlayerAction.PREVIOUS, PlayerAction.PLAY_PAUSE, PlayerAction.REPEAT)
            .inOrder()
        assertThat(graph.writes.count).isEqualTo(1)
        assertThat(graph.viewModel.sessionUndoCount.value).isEqualTo(1)
    }

    @Test
    fun `layoutAndTemplateOperationsShareOnePendingGate`(): Unit = runBlocking {
        val executor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "editor-io") }
        try {
            val latch = CountDownLatch(1)
            val graph = graph(
                pointer = "f3",
                userStyles = listOf(f3Document),
                ioDispatcher = executor.asCoroutineDispatcher(),
                writeLatch = latch,
            )
            val state = loaded(graph)
            val title = state.textSlots.first { it.slot == StyleEditorTextSlot.TEXT_TITLE }

            graph.viewModel.moveNowPlayingBlock(NowPlayingBlockKind.TITLE, 1)
            graph.viewModel.insertTemplatePlaceholder(
                StyleEditorPlayerSurface.COMPACT,
                StyleEditorTextSlot.TEXT_TITLE,
                title.template.length,
                StyleTemplatePlaceholder.ALBUM,
            )

            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue()
            withTimeout(5_000) { graph.viewModel.nowPlayingState.first { !it.pending } }
            assertThat(graph.writes.count).isEqualTo(1)
            assertThat(graph.viewModel.sessionUndoCount.value).isEqualTo(1)
            val stored = stored(graph, "f3")
            assertThat(stored.playerSnapshot(StyleEditorPlayerSurface.COMPACT).blocks.map { it.kind })
                .containsExactly(
                    NowPlayingBlockKind.ARTWORK,
                    NowPlayingBlockKind.SUBTITLE,
                    NowPlayingBlockKind.TITLE,
                    NowPlayingBlockKind.CONTROLS,
                    NowPlayingBlockKind.PROGRESS,
                ).inOrder()
            assertThat(
                stored.playerSnapshot(StyleEditorPlayerSurface.COMPACT).text.title.template,
            ).isEqualTo("%title%")
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `templateThenLayoutAlsoSharesOnePendingGate`(): Unit = runBlocking {
        val executor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "editor-io") }
        try {
            val latch = CountDownLatch(1)
            val graph = graph(
                pointer = "f3",
                userStyles = listOf(f3Document),
                ioDispatcher = executor.asCoroutineDispatcher(),
                writeLatch = latch,
            )
            val state = loaded(graph)
            val title = state.textSlots.first { it.slot == StyleEditorTextSlot.TEXT_TITLE }

            graph.viewModel.insertTemplatePlaceholder(
                StyleEditorPlayerSurface.COMPACT,
                StyleEditorTextSlot.TEXT_TITLE,
                title.template.length,
                StyleTemplatePlaceholder.ALBUM,
            )
            graph.viewModel.moveNowPlayingBlock(NowPlayingBlockKind.TITLE, 1)

            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue()
            withTimeout(5_000) { graph.viewModel.nowPlayingState.first { !it.pending } }
            assertThat(graph.writes.count).isEqualTo(1)
            val stored = stored(graph, "f3")
            assertThat(
                stored.playerSnapshot(StyleEditorPlayerSurface.COMPACT).text.title.template,
            ).isEqualTo("%title%%album%")
            assertThat(stored.playerSnapshot(StyleEditorPlayerSurface.COMPACT).blocks.map { it.kind })
                .containsExactly(
                    NowPlayingBlockKind.ARTWORK,
                    NowPlayingBlockKind.TITLE,
                    NowPlayingBlockKind.SUBTITLE,
                    NowPlayingBlockKind.CONTROLS,
                    NowPlayingBlockKind.PROGRESS,
                ).inOrder()
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `layoutAndTemplateOperationsShareOneGateOnABuiltIn`(): Unit = runBlocking {
        val executor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "editor-io") }
        try {
            val latch = CountDownLatch(2)
            val graph = graph(
                pointer = null,
                ioDispatcher = executor.asCoroutineDispatcher(),
                writeLatch = latch,
            )
            val state = loaded(graph)
            val title = state.textSlots.first { it.slot == StyleEditorTextSlot.TEXT_TITLE }

            graph.viewModel.moveNowPlayingBlock(NowPlayingBlockKind.TITLE, 1)
            graph.viewModel.insertTemplatePlaceholder(
                StyleEditorPlayerSurface.COMPACT,
                StyleEditorTextSlot.TEXT_TITLE,
                title.template.length,
                StyleTemplatePlaceholder.ALBUM,
            )

            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue()
            val settled = withTimeout(5_000) {
                graph.viewModel.nowPlayingState.first { !it.pending && it.activeId != "alpha" }
            }
            val copyId = checkNotNull(settled.activeId)
            assertThat(graph.writes.count).isEqualTo(2)
            assertThat(graph.viewModel.sessionUndoCount.value).isEqualTo(1)
            assertThat(stored(graph, "alpha")).isEqualTo(alphaDocument)
            val copy = stored(graph, copyId).playerSnapshot(StyleEditorPlayerSurface.COMPACT)
            assertThat(copy.text.title.template).isEqualTo("%title%")
            assertThat(copy.blocks.map { it.kind }).containsExactly(
                NowPlayingBlockKind.ARTWORK,
                NowPlayingBlockKind.SUBTITLE,
                NowPlayingBlockKind.TITLE,
                NowPlayingBlockKind.CONTROLS,
                NowPlayingBlockKind.PROGRESS,
            ).inOrder()
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `nowPlayingProjectionAndCommandsNeverTouchTheCallingThread`(): Unit = runBlocking {
        val executor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "editor-io") }
        try {
            val graph = graph(
                pointer = "f3",
                userStyles = listOf(plainBase, f3Document),
                bases = mapOf("f3" to "f3-base"),
                ioDispatcher = executor.asCoroutineDispatcher(),
            )
            loaded(graph)
            val mainName = Thread.currentThread().name
            graph.readThreads.clear()
            graph.readFiles.clear()
            graph.replaceThreads.clear()

            // A refused command changes only the failure input, so these reads
            // are exactly what a re-projection would repeat.
            graph.viewModel.moveNowPlayingBlock(NowPlayingBlockKind.ARTWORK, -1)
            withTimeout(5_000) {
                graph.viewModel.nowPlayingState.first { !it.pending && it.failure != null }
            }

            assertThat(graph.readThreads).isNotEmpty()
            assertThat(graph.readThreads).doesNotContain(mainName)
            assertThat(graph.readThreads.all { it.startsWith("editor-io") }).isTrue()

            graph.replaceThreads.clear()
            graph.viewModel.moveNowPlayingBlock(NowPlayingBlockKind.TITLE, -1)
            withTimeout(5_000) {
                graph.viewModel.nowPlayingState.first { !it.pending && it.failure == null }
            }
            assertThat(graph.replaceThreads).isNotEmpty()
            assertThat(graph.replaceThreads).doesNotContain(mainName)
            assertThat(graph.replaceThreads.all { it.startsWith("editor-io") }).isTrue()
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `aPendingOrFailureChangeDoesNotRepeatTheBaseRead`(): Unit = runBlocking {
        val executor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "editor-io") }
        try {
            val graph = graph(
                pointer = "f3",
                userStyles = listOf(plainBase, f3Document),
                bases = mapOf("f3" to "f3-base"),
                ioDispatcher = executor.asCoroutineDispatcher(),
            )
            loaded(graph)
            withTimeout(5_000) {
                graph.viewModel.nowPlayingState.first { it.blocks.isNotEmpty() }
            }
            graph.readFiles.clear()

            // Refused before any write: the only new state input is the typed
            // failure, which must not force a fresh base read.
            graph.viewModel.moveNowPlayingBlock(NowPlayingBlockKind.ARTWORK, -1)
            withTimeout(5_000) {
                graph.viewModel.nowPlayingState.first { !it.pending && it.failure != null }
            }

            assertThat(graph.readFiles.count { it == "f3-base.json" }).isEqualTo(0)
        } finally {
            executor.shutdownNow()
        }
    }
}
