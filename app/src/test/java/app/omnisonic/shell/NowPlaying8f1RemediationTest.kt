package app.omnisonic.shell

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.model.style.ControlButtonStyle
import app.omnisonic.core.model.style.NowPlayingBlock
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.StyleCompactPlayer
import app.omnisonic.core.model.style.StyleControlButton
import app.omnisonic.core.model.style.StyleDecodeResult
import app.omnisonic.core.model.style.StyleDecoder
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleExpandedPlayer
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.core.model.style.StyleTextBlock
import app.omnisonic.core.model.style.StyleTextBlocks
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import app.omnisonic.feature.library.miniplayer.MiniPlayerUiState
import app.omnisonic.feature.library.nowplaying.NowPlayingEntry
import app.omnisonic.feature.library.nowplaying.NowPlayingUiState
import app.omnisonic.feature.library.nowplaying.NowPlayingViewModel
import app.omnisonic.feature.library.ui.MiniPlayerBar
import app.omnisonic.feature.library.ui.NowPlayingRoute
import app.omnisonic.feature.library.ui.NowPlayingScreen
import app.omnisonic.feature.settings.styleeditor.StyleEditorCommandKind
import app.omnisonic.feature.settings.styleeditor.StyleEditorPlayerSurface
import app.omnisonic.playback.api.controller.PlaybackController
import app.omnisonic.playback.api.controller.PlayerCoreState
import app.omnisonic.playback.api.queue.PlaybackQueueEntry
import app.omnisonic.playback.api.queue.QueueState
import app.omnisonic.playback.api.queue.RepeatMode
import app.omnisonic.style.DefaultStyleTokens
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.StyleTokenResolver
import app.omnisonic.style.StyleTokens
import app.omnisonic.style.rememberSwipeZoneRegistry
import app.omnisonic.style.resolveNowPlayingLayout
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val builtinNowPlayingIds = listOf(
    "builtin-compact-list",
    "builtin-default",
    "builtin-large-cover",
    "builtin-player-artwork",
    "builtin-player-minimal",
    "builtin-player-queue",
    "builtin-tablet-wide",
)

private fun queueEntry(
    queueItemId: Long = 7,
    title: String = "Night Ride",
) = PlaybackQueueEntry(
    providerId = 1,
    externalId = "ext-$queueItemId",
    queueItemId = queueItemId,
    title = title,
    artistName = "The Late Shift",
    durationMs = 200_000,
)

private fun expandedState(
    isPlaying: Boolean = true,
    positionMs: Long = 61_000L,
    durationMs: Long? = 200_000L,
    shuffleEnabled: Boolean = false,
    repeatMode: RepeatMode = RepeatMode.OFF,
) = NowPlayingUiState(
    entry = NowPlayingEntry(
        queueItemId = 7,
        title = "Night Ride",
        artistName = "The Late Shift",
        cover = null,
    ),
    isPlaying = isPlaying,
    positionMs = positionMs,
    durationMs = durationMs,
    shuffleEnabled = shuffleEnabled,
    repeatMode = repeatMode,
)

private fun compactState(
    isPlaying: Boolean = true,
    positionMs: Long = 61_000L,
    durationMs: Long? = 200_000L,
) = MiniPlayerUiState(
    entry = NowPlayingEntry(
        queueItemId = 7,
        title = "Night Ride",
        artistName = "The Late Shift",
        cover = null,
    ),
    isPlaying = isPlaying,
    positionMs = positionMs,
    durationMs = durationMs,
)

/** Compact tokens with the state-bearing slots this matrix needs. */
private fun compactStateTokens(buttons: List<PlayerAction>): StyleTokens =
    DefaultStyleTokens.copy(
        nowPlaying = resolveNowPlayingLayout(
            StyleNowPlaying(
                compact = StyleCompactPlayer(
                    buttons = buttons.map { StyleControlButton(it) },
                ),
            ),
        ),
    )

private fun document(id: String): StyleDocument {
    val decoded = StyleDecoder.decode(
        File("../style/src/main/assets/styles/$id.json").readText(),
    )
    assertThat(decoded).isInstanceOf(StyleDecodeResult.Decoded::class.java)
    return (decoded as StyleDecodeResult.Decoded).document
}

/** Paints the window once; `captureToImage()` hangs in this Robolectric harness. */
private fun ComposeContentTestRule.captureWindow(activity: ComponentActivity): Bitmap {
    val root = onRoot().fetchSemanticsNode()
    val frame = Bitmap.createBitmap(root.size.width, root.size.height, Bitmap.Config.ARGB_8888)
    runOnUiThread { activity.window.decorView.draw(Canvas(frame)) }
    return frame
}

private fun ComposeContentTestRule.captureNodeBounds(
    activity: ComponentActivity,
    label: String,
    last: Boolean = false,
): Bitmap {
    val root = onRoot().fetchSemanticsNode()
    val nodes = onAllNodes(
        SemanticsMatcher("content description '$label'") { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == label } == true
        },
    ).fetchSemanticsNodes()
    val bounds = if (last) nodes.last().boundsInRoot else nodes.first().boundsInRoot
    val frame = Bitmap.createBitmap(root.size.width, root.size.height, Bitmap.Config.ARGB_8888)
    runOnUiThread { activity.window.decorView.draw(Canvas(frame)) }
    return Bitmap.createBitmap(
        frame,
        bounds.left.toInt(),
        bounds.top.toInt(),
        bounds.width.toInt(),
        bounds.height.toInt(),
    )
}

private fun differingPixels(first: Bitmap, second: Bitmap): Int {
    if (first.width != second.width || first.height != second.height) return Int.MAX_VALUE
    var differing = 0
    for (y in 0 until first.height) {
        for (x in 0 until first.width) {
            if (first.getPixel(x, y) != second.getPixel(x, y)) differing += 1
        }
    }
    return differing
}

/** Text and content descriptions in composition order, for before/after equality. */
private fun ComposeContentTestRule.semanticsSummary(): List<String> {
    val out = mutableListOf<String>()
    fun walk(node: androidx.compose.ui.semantics.SemanticsNode) {
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += "text:${it.text}" }
        node.config.getOrNull(SemanticsProperties.ContentDescription)
            ?.forEach { out += "desc:$it" }
        node.children.forEach(::walk)
    }
    walk(onRoot().fetchSemanticsNode())
    return out
}

private fun ComposeContentTestRule.progressNodeCount(): Int =
    onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        .fetchSemanticsNodes().size

private fun ComposeContentTestRule.queueNodeCount(): Int =
    onAllNodesWithContentDescription("Queue").fetchSemanticsNodes().size

/**
 * C01.1: a rejected editor write against the token source the player displays.
 *
 * The vehicle is the T8R-F6 shape: an `OPEN_LYRICS` slot is valid only while
 * its ARTWORK/LYRICS hosts are visible, so hiding ARTWORK from the editor
 * produces a document the decoder rejects. The editor still offers the Hide
 * (T8R-F6 / TODO 8f2, not fixed here); this test only observes the pipeline's
 * answer: typed failure, no write, no Undo entry, unchanged pixels/playback.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RejectedEditKeepsTheDisplayedLayoutTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val styleId = "rejected-edit-live"

    private fun document(): StyleDocument = StyleDocument(
        id = styleId,
        name = "Rejected Edit Live",
        nowPlaying = StyleNowPlaying(
            expanded = OrientationPair(
                portrait = StyleExpandedPlayer(
                    blocks = StyleExpandedPlayer.DEFAULT_BLOCKS,
                    buttons = listOf(
                        StyleControlButton(PlayerAction.PLAY_PAUSE),
                        StyleControlButton(PlayerAction.OPEN_LYRICS),
                    ),
                    text = StyleTextBlocks(title = StyleTextBlock(template = "%title% · live")),
                ),
                landscape = StyleExpandedPlayer(),
            ),
        ),
    )

    private fun graph(): StyleEditorTestGraph {
        val graph = testStyleEditorGraph("8f1-rejected-edit")
        val written = StyleWriter.write(document()) as StyleWriteResult.Written
        graph.stylesDir.mkdirs()
        File(graph.stylesDir, "$styleId.json").writeText(written.text, Charsets.UTF_8)
        runBlocking { graph.store.switch(styleId) }
        return graph
    }

    private class CountingController(
        player: PlayerCoreState,
        queue: QueueState,
    ) : PlaybackController by NoopPlaybackController(queue = queue, player = player) {
        var commands = 0

        override fun playOrPause() {
            commands += 1
        }

        override fun skipNext() {
            commands += 1
        }

        override fun skipPrevious() {
            commands += 1
        }

        override fun stop() {
            commands += 1
        }

        override fun seekTo(positionMs: Long) {
            commands += 1
        }

        override fun setShuffleEnabled(enabled: Boolean) {
            commands += 1
        }

        override fun setRepeatMode(mode: RepeatMode) {
            commands += 1
        }
    }

    @Test
    fun aRejectedHideKeepsTheDisplayedTokensPixelsAndPlayback() {
        val graph = graph()
        val storedFile = File(graph.stylesDir, "$styleId.json")
        val entry = queueEntry()
        val controller = CountingController(
            player = PlayerCoreState(
                current = entry,
                isPlaying = true,
                positionMs = 61_000L,
                durationMs = 200_000L,
            ),
            queue = QueueState(entries = listOf(entry)),
        )
        val player = NowPlayingViewModel(controller)

        composeRule.setContent {
            OmnisonicTheme(source = graph.tokenSource) {
                NowPlayingRoute(
                    viewModel = player,
                    onCollapse = {},
                    onOpenQueue = {},
                    onOpenLibrary = {},
                )
            }
        }
        composeRule.waitForEditorState {
            graph.viewModel.nowPlayingState.value.activeId == styleId
        }
        // The player displays the edited document's own template, not the
        // shipped fallback: this is the token source the editor commits into.
        composeRule.waitForEditorState {
            composeRule.onAllNodesWithText("Night Ride · live").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.runOnIdle {
            graph.viewModel.selectNowPlayingSurface(StyleEditorPlayerSurface.EXPANDED_PORTRAIT)
        }
        composeRule.waitForEditorState {
            graph.viewModel.nowPlayingState.value.surface ==
                StyleEditorPlayerSurface.EXPANDED_PORTRAIT
        }
        composeRule.waitForIdle()

        val beforePixels = composeRule.captureWindow(composeRule.activity)
        val beforeSemantics = composeRule.semanticsSummary()
        val beforePlayback = player.state.value
        val beforeBytes = storedFile.readText()

        composeRule.runOnIdle {
            graph.viewModel.setNowPlayingBlockVisible(NowPlayingBlockKind.ARTWORK, false)
        }
        composeRule.waitForEditorState {
            graph.viewModel.nowPlayingState.value.failure != null
        }
        composeRule.waitForIdle()

        val failure = graph.viewModel.nowPlayingState.value.failure
        assertThat(failure?.kind).isEqualTo(StyleEditorCommandKind.SET_BLOCK_VISIBLE)
        assertThat(failure?.message).isNotEmpty()
        assertThat(graph.viewModel.hubState.value.undoAvailable).isFalse()
        assertThat(storedFile.readText()).isEqualTo(beforeBytes)
        assertThat(composeRule.semanticsSummary()).isEqualTo(beforeSemantics)
        assertThat(differingPixels(beforePixels, composeRule.captureWindow(composeRule.activity)))
            .isEqualTo(0)
        assertThat(player.state.value).isEqualTo(beforePlayback)
        assertThat(controller.commands).isEqualTo(0)
        // The artwork host is still painted: the rejected hide never landed.
        composeRule.onAllNodesWithContentDescription("Play or pause").assertCountEquals(2)
    }
}

/**
 * C01.2, structural: one composition whose portrait and landscape resolutions
 * differ in blocks, actions, text and progress, switched through a
 * configuration-driven [LocalConfiguration] override.
 *
 * The real switch was attempted first with `RuntimeEnvironment.setQualifiers`
 * and the harness lost the compose hierarchy (the activity was torn down), so
 * this is labelled structural. A physical rotation with the hosted player
 * visible remains [UNKNOWN device] (T8F1-D01).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class StructuralOrientationSwitchTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun blocks(progressVisible: Boolean) = StyleExpandedPlayer.DEFAULT_BLOCKS.map {
        if (it.kind == NowPlayingBlockKind.PROGRESS) it.copy(visible = progressVisible) else it
    }

    private fun document(): StyleDocument = StyleDocument(
        id = "orientation-switch",
        name = "Orientation Switch",
        nowPlaying = StyleNowPlaying(
            expanded = OrientationPair(
                portrait = StyleExpandedPlayer(
                    blocks = blocks(progressVisible = true),
                    buttons = listOf(
                        StyleControlButton(PlayerAction.SHUFFLE),
                        StyleControlButton(PlayerAction.PREVIOUS),
                        StyleControlButton(PlayerAction.PLAY_PAUSE),
                        StyleControlButton(PlayerAction.NEXT),
                    ),
                    text = StyleTextBlocks(title = StyleTextBlock(template = "Portrait %title%")),
                ),
                landscape = StyleExpandedPlayer(
                    blocks = blocks(progressVisible = false),
                    buttons = listOf(
                        StyleControlButton(PlayerAction.PLAY_PAUSE),
                        StyleControlButton(
                            action = PlayerAction.OPEN_QUEUE,
                            style = ControlButtonStyle.FILLED,
                        ),
                    ),
                    text = StyleTextBlocks(title = StyleTextBlock(template = "Landscape %title%")),
                ),
            ),
        ),
    )

    @Test
    fun structuralConfigurationSwitchRepaintsTheOtherCompositionAndKeepsPlayback() {
        val tokens = StyleTokenResolver.resolve(document())
        var configuration by mutableStateOf(
            Configuration().apply { orientation = Configuration.ORIENTATION_PORTRAIT },
        )
        val entry = queueEntry()
        val controller = NoopPlaybackController(
            queue = QueueState(entries = listOf(entry)),
            player = PlayerCoreState(
                current = entry,
                isPlaying = true,
                positionMs = 61_000L,
                durationMs = 200_000L,
            ),
        )
        val player = NowPlayingViewModel(controller)
        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                OmnisonicTheme(tokens = tokens) {
                    NowPlayingRoute(
                        viewModel = player,
                        onCollapse = {},
                        onOpenQueue = {},
                        onOpenLibrary = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Portrait: SHUFFLE, the QUEUE secondary action and a progress slider.
        composeRule.onNodeWithText("Portrait Night Ride").assertExists()
        composeRule.onAllNodesWithText("Landscape Night Ride").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Shuffle").assertExists()
        assertThat(composeRule.queueNodeCount()).isEqualTo(1)
        assertThat(composeRule.progressNodeCount()).isEqualTo(1)

        // A saved non-default pane is session state, not composition state.
        composeRule.onNodeWithContentDescription("Lyrics").performClick()
        composeRule.onNodeWithText("No lyrics for this track").assertExists()
        val before = player.state.value

        composeRule.runOnIdle {
            configuration = Configuration(configuration).apply {
                orientation = Configuration.ORIENTATION_LANDSCAPE
            }
        }
        composeRule.waitForIdle()
        composeRule.waitForEditorState {
            composeRule.onAllNodesWithText("Landscape Night Ride").fetchSemanticsNodes().isNotEmpty()
        }

        // Landscape: no SHUFFLE, a second Queue affordance (slot + secondary
        // row), no progress block, and the saved Lyrics pane is retained.
        composeRule.onAllNodesWithContentDescription("Shuffle").assertCountEquals(0)
        composeRule.onAllNodesWithText("Portrait Night Ride").assertCountEquals(0)
        assertThat(composeRule.queueNodeCount()).isEqualTo(2)
        assertThat(composeRule.progressNodeCount()).isEqualTo(0)
        composeRule.onNodeWithText("No lyrics for this track").assertExists()
        assertThat(player.state.value).isEqualTo(before)
        assertThat(player.state.value.isPlaying).isTrue()
    }
}

/** C01.3: every built-in compact composition paints its resolved slots. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class BuiltinCompactCompositionMatrixTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun tokens(id: String): StyleTokens = StyleTokenResolver.resolve(document(id))

    @Test
    fun everyBuiltinCompactCompositionPaintsItsResolvedSlots() {
        var current by mutableStateOf(tokens(builtinNowPlayingIds.first()))
        composeRule.setContent {
            OmnisonicTheme(tokens = current) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MiniPlayerBar(
                        state = compactState(),
                        swipeZoneRegistry = rememberSwipeZoneRegistry(),
                        onTogglePlayPause = {},
                        onPrevious = {},
                        onNext = {},
                        onExpand = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        builtinNowPlayingIds.forEach { id ->
            composeRule.runOnIdle { current = tokens(id) }
            composeRule.waitForIdle()

            val doc = document(id)
            val stored = doc.nowPlaying.compact
            val player = current.nowPlaying.compact
            val expectedKinds = stored.blocks.filter { it.visible }.map { it.kind }
            assertWithMessage("$id resolved compact blocks")
                .that(player.blocks)
                .containsExactlyElementsIn(expectedKinds)
                .inOrder()
            assertWithMessage("$id resolved compact buttons")
                .that(player.buttons.map { it.action })
                .containsExactlyElementsIn(stored.buttons.map { it.action })
                .inOrder()
            assertThat(expectedKinds).doesNotContain(NowPlayingBlockKind.QUEUE)
            assertThat(expectedKinds).doesNotContain(NowPlayingBlockKind.LYRICS)

            composeRule.onNodeWithTag("mini-player-artwork", useUnmergedTree = true)
                .assertExists()
            composeRule.onAllNodesWithContentDescription("Play or pause", useUnmergedTree = true)
                .assertCountEquals(1)
            val subtitles = composeRule
                .onAllNodesWithText("The Late Shift", useUnmergedTree = true)
                .fetchSemanticsNodes()
            if (NowPlayingBlockKind.SUBTITLE in expectedKinds) {
                assertThat(subtitles).isNotEmpty()
            } else {
                assertThat(subtitles).isEmpty()
            }
            assertThat(
                composeRule.onAllNodes(
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
                    useUnmergedTree = true,
                ).fetchSemanticsNodes(),
            ).hasSize(if (NowPlayingBlockKind.PROGRESS in expectedKinds) 1 else 0)
            assertThat(composeRule.queueNodeCount()).isEqualTo(0)

            if (id == "builtin-player-minimal") {
                assertThat(NowPlayingBlockKind.PROGRESS in expectedKinds).isFalse()
            }
        }
    }
}

private fun assertBuiltinExpanded(
    rule: ComposeContentTestRule,
    tokens: StyleTokens,
    id: String,
    landscape: Boolean,
) {
    val doc = document(id)
    val stored = if (landscape) {
        doc.nowPlaying.expanded.landscape
    } else {
        doc.nowPlaying.expanded.portrait
    }
    val player = if (landscape) {
        tokens.nowPlaying.expanded.landscape
    } else {
        tokens.nowPlaying.expanded.portrait
    }
    val visibleKinds = stored.blocks.filter { it.visible }.map { it.kind }
    assertWithMessage("$id ${if (landscape) "landscape" else "portrait"} blocks")
        .that(player.blocks)
        .containsExactlyElementsIn(
            visibleKinds.filter {
                it != NowPlayingBlockKind.QUEUE && it != NowPlayingBlockKind.LYRICS
            },
        )
        .inOrder()
    assertWithMessage("$id ${if (landscape) "landscape" else "portrait"} buttons")
        .that(player.buttons.map { it.action })
        .containsExactlyElementsIn(stored.buttons.map { it.action }.filter { it != PlayerAction.NONE })
        .inOrder()

    val playCount = rule.onAllNodesWithContentDescription("Play or pause")
        .fetchSemanticsNodes().size
    assertThat(playCount).isEqualTo(
        if (NowPlayingBlockKind.ARTWORK in visibleKinds) 2 else 1,
    )
    assertThat(rule.progressNodeCount())
        .isEqualTo(if (NowPlayingBlockKind.PROGRESS in visibleKinds) 1 else 0)
    val expectedQueue = stored.buttons.count { it.action == PlayerAction.OPEN_QUEUE } +
        if (NowPlayingBlockKind.QUEUE in visibleKinds) 1 else 0
    assertThat(rule.queueNodeCount()).isEqualTo(expectedQueue)
    val expectedLyrics = stored.buttons.count { it.action == PlayerAction.OPEN_LYRICS } +
        if (NowPlayingBlockKind.LYRICS in visibleKinds) 1 else 0
    assertThat(rule.onAllNodesWithContentDescription("Lyrics").fetchSemanticsNodes())
        .hasSize(expectedLyrics)

    if (id == "builtin-player-minimal") {
        assertThat(rule.progressNodeCount()).isEqualTo(0)
        assertThat(rule.queueNodeCount()).isEqualTo(0)
    }
    if (id == "builtin-player-queue") {
        assertThat(rule.queueNodeCount()).isEqualTo(2)
    }
    if (id == "builtin-player-artwork") {
        val labels = rule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
            .onFirst()
            .fetchSemanticsNode()
            .config[SemanticsActions.CustomActions]
            .map { it.label }
        assertThat(labels).contains("Queue")
        assertThat(labels).contains("Play or pause")
    }
}

private fun ComposeContentTestRule.builtinExpandedMatrix() {
    var current by mutableStateOf(
        StyleTokenResolver.resolve(document(builtinNowPlayingIds.first())),
    )
    setContent {
        OmnisonicTheme(tokens = current) {
            NowPlayingScreen(
                state = expandedState(),
                onTogglePlayPause = {},
                onNext = {},
                onPrevious = {},
                onSeek = {},
                onToggleShuffle = {},
                onCycleRepeat = {},
                onCollapse = {},
                onOpenQueue = {},
                onOpenLibrary = {},
            )
        }
    }
    waitForIdle()

    builtinNowPlayingIds.forEach { id ->
        runOnIdle { current = StyleTokenResolver.resolve(document(id)) }
        waitForIdle()
        assertBuiltinExpanded(this, current, id, landscape = false)
    }
}

/** C01.3 portrait: every built-in expanded portrait composition. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class BuiltinPortraitCompositionMatrixTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun everyBuiltinPortraitCompositionRendersItsResolvedBlocksAndActions() {
        composeRule.builtinExpandedMatrix()
    }
}

private fun ComposeContentTestRule.builtinLandscapeMatrix() {
    var current by mutableStateOf(
        StyleTokenResolver.resolve(document(builtinNowPlayingIds.first())),
    )
    setContent {
        OmnisonicTheme(tokens = current) {
            NowPlayingScreen(
                state = expandedState(),
                onTogglePlayPause = {},
                onNext = {},
                onPrevious = {},
                onSeek = {},
                onToggleShuffle = {},
                onCycleRepeat = {},
                onCollapse = {},
                onOpenQueue = {},
                onOpenLibrary = {},
            )
        }
    }
    waitForIdle()

    builtinNowPlayingIds.forEach { id ->
        runOnIdle { current = StyleTokenResolver.resolve(document(id)) }
        waitForIdle()
        assertBuiltinExpanded(this, current, id, landscape = true)
    }
}

/** C01.3 landscape: the same built-in matrix through the landscape branch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land")
class BuiltinLandscapeCompositionMatrixTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun everyBuiltinLandscapeCompositionRendersItsResolvedBlocksAndActions() {
        composeRule.builtinLandscapeMatrix()
    }
}

/**
 * C01.4: paused/playing, shuffle off/on and repeat OFF/ALL/ONE are asserted as
 * painted slot pixels plus the state-bearing label. Nothing here is a golden;
 * the diff is measured inside the slot bounds on the real composable.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaybackStateMatrixTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun capture(label: String, last: Boolean = false): Bitmap =
        composeRule.captureNodeBounds(composeRule.activity, label, last)

    @Test
    fun expandedPlayPauseShuffleAndRepeatStatesPaintDistinctly() {
        var state by mutableStateOf(expandedState(isPlaying = true))
        composeRule.setContent {
            OmnisonicTheme(tokens = DefaultStyleTokens) {
                NowPlayingScreen(
                    state = state,
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onSeek = {},
                    onToggleShuffle = {},
                    onCycleRepeat = {},
                    onCollapse = {},
                    onOpenQueue = {},
                    onOpenLibrary = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Paused vs playing: the same "Play or pause" label, a different glyph.
        val playing = capture("Play or pause", last = true)
        composeRule.runOnIdle { state = state.copy(isPlaying = false) }
        composeRule.waitForIdle()
        assertThat(differingPixels(playing, capture("Play or pause", last = true)))
            .isGreaterThan(0)

        // Shuffle off/on: same glyph, resolved active tint.
        val shuffleOff = capture("Shuffle")
        composeRule.runOnIdle { state = state.copy(shuffleEnabled = true) }
        composeRule.waitForIdle()
        assertThat(differingPixels(shuffleOff, capture("Shuffle"))).isGreaterThan(0)

        // Repeat OFF/ALL: tint. Repeat ALL/ONE: glyph and label.
        val repeatOff = capture("Repeat")
        composeRule.runOnIdle { state = state.copy(repeatMode = RepeatMode.ALL) }
        composeRule.waitForIdle()
        val repeatAll = capture("Repeat")
        assertThat(differingPixels(repeatOff, repeatAll)).isGreaterThan(0)

        composeRule.runOnIdle { state = state.copy(repeatMode = RepeatMode.ONE) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Repeat one").assertExists()
        composeRule.onAllNodesWithContentDescription("Repeat").assertCountEquals(0)
        assertThat(
            differingPixels(repeatAll, capture("Repeat one")),
        ).isGreaterThan(0)
    }

    @Test
    fun compactPlayPauseShuffleAndRepeatStatesPaintDistinctly() {
        val tokens = compactStateTokens(
            listOf(PlayerAction.PLAY_PAUSE, PlayerAction.SHUFFLE, PlayerAction.REPEAT),
        )
        var state by mutableStateOf(compactState(isPlaying = true))
        var shuffleEnabled by mutableStateOf(false)
        var repeatMode by mutableStateOf(RepeatMode.OFF)
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MiniPlayerBar(
                        state = state,
                        swipeZoneRegistry = rememberSwipeZoneRegistry(),
                        onTogglePlayPause = {},
                        onPrevious = {},
                        onNext = {},
                        onExpand = {},
                        shuffleEnabled = shuffleEnabled,
                        repeatMode = repeatMode,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val playing = capture("Play or pause")
        composeRule.runOnIdle { state = state.copy(isPlaying = false) }
        composeRule.waitForIdle()
        assertThat(differingPixels(playing, capture("Play or pause"))).isGreaterThan(0)

        val shuffleOff = capture("Shuffle")
        composeRule.runOnIdle { shuffleEnabled = true }
        composeRule.waitForIdle()
        assertThat(differingPixels(shuffleOff, capture("Shuffle"))).isGreaterThan(0)

        val repeatOff = capture("Repeat")
        composeRule.runOnIdle { repeatMode = RepeatMode.ALL }
        composeRule.waitForIdle()
        val repeatAll = capture("Repeat")
        assertThat(differingPixels(repeatOff, repeatAll)).isGreaterThan(0)

        composeRule.runOnIdle { repeatMode = RepeatMode.ONE }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Repeat one", useUnmergedTree = true)
            .assertExists()
        composeRule.onAllNodesWithContentDescription("Repeat", useUnmergedTree = true)
            .assertCountEquals(0)
        assertThat(differingPixels(repeatAll, capture("Repeat one"))).isGreaterThan(0)
    }
}
