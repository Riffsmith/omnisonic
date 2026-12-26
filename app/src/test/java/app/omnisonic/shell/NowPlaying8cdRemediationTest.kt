package app.omnisonic.shell

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import app.omnisonic.core.model.style.ColorSource
import app.omnisonic.core.model.style.ControlButtonSize
import app.omnisonic.core.model.style.ControlButtonStyle
import app.omnisonic.core.model.style.DarkMode
import app.omnisonic.core.model.style.NowPlayingBlock
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.ProgressAppearance
import app.omnisonic.core.model.style.StyleApp
import app.omnisonic.core.model.style.StyleCompactPlayer
import app.omnisonic.core.model.style.StyleControlButton
import app.omnisonic.core.model.style.StyleDecodeResult
import app.omnisonic.core.model.style.StyleDecoder
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleExpandedPlayer
import app.omnisonic.core.model.style.StyleFontFamilies
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.core.model.style.StyleProgress
import app.omnisonic.feature.library.miniplayer.MiniPlayerUiState
import app.omnisonic.feature.library.nowplaying.NowPlayingEntry
import app.omnisonic.feature.library.nowplaying.NowPlayingPane
import app.omnisonic.feature.library.nowplaying.NowPlayingUiState
import app.omnisonic.feature.library.nowplaying.NowPlayingViewModel
import app.omnisonic.feature.library.ui.MiniPlayerBar
import app.omnisonic.feature.library.ui.NowPlayingButtonSlots
import app.omnisonic.feature.library.ui.NowPlayingRoute
import app.omnisonic.feature.library.ui.NowPlayingScreen
import app.omnisonic.feature.settings.shell.MainTab
import app.omnisonic.feature.settings.shell.ShellSettingsViewModel
import app.omnisonic.playback.api.controller.PlaybackController
import app.omnisonic.playback.api.controller.PlayerCoreState
import app.omnisonic.playback.api.queue.PlaybackQueueEntry
import app.omnisonic.playback.api.queue.QueueState
import app.omnisonic.playback.api.queue.RepeatMode
import app.omnisonic.playback.api.queue.ShuffleState
import app.omnisonic.style.ButtonTwinAudit
import app.omnisonic.style.ColorEnvironment
import app.omnisonic.style.ColorTokens
import app.omnisonic.style.DefaultProgressTokens
import app.omnisonic.style.DefaultStyleTokens
import app.omnisonic.style.GestureTwin
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.ResolvedControlButton
import app.omnisonic.style.StyleTokenResolver
import app.omnisonic.style.StyleTokens
import app.omnisonic.style.SystemDynamicSchemes
import app.omnisonic.style.resolveNowPlayingLayout
import app.omnisonic.style.rememberSwipeZoneRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.roundToInt

private fun playingState(
    positionMs: Long = 61_000L,
    durationMs: Long? = 200_000L,
    queueItemId: Long = 7,
) = NowPlayingUiState(
    entry = NowPlayingEntry(
        queueItemId = queueItemId,
        title = "Night Ride",
        artistName = "The Late Shift",
        cover = null,
    ),
    isPlaying = true,
    positionMs = positionMs,
    durationMs = durationMs,
)

private fun compactPlayingState(
    positionMs: Long = 61_000L,
    durationMs: Long? = 200_000L,
) = MiniPlayerUiState(
    entry = NowPlayingEntry(
        queueItemId = 7,
        title = "Night Ride",
        artistName = "The Late Shift",
        cover = null,
    ),
    isPlaying = true,
    positionMs = positionMs,
    durationMs = durationMs,
)

/**
 * A real `PlaybackController` over live state flows that records every command,
 * so a shell-hosted test can assert both the emitted state and the dispatch.
 */
private class RecordingCompactController(
    player: PlayerCoreState = PlayerCoreState(),
    queue: QueueState = QueueState(),
    private val delegate: NoopPlaybackController = NoopPlaybackController(queue, player),
) : PlaybackController by delegate {
    val playerFlow get() = delegate.playerStateFlow
    val queueFlow get() = delegate.queueStateFlow
    var toggles = 0
    var previous = 0
    var next = 0
    var stops = 0
    val seeks = mutableListOf<Long>()
    val shuffleCalls = mutableListOf<Boolean>()
    val repeatCalls = mutableListOf<RepeatMode>()

    override fun playOrPause() {
        toggles += 1
    }

    override fun skipPrevious() {
        previous += 1
    }

    override fun skipNext() {
        next += 1
    }

    override fun stop() {
        stops += 1
    }

    override fun seekTo(positionMs: Long) {
        seeks += positionMs
    }

    override fun setShuffleEnabled(enabled: Boolean) {
        shuffleCalls += enabled
    }

    override fun setRepeatMode(mode: RepeatMode) {
        repeatCalls += mode
    }
}

private fun buttons(vararg actions: PlayerAction) =
    actions.map { StyleControlButton(it) }

private fun expandedBlocks(visible: Map<NowPlayingBlockKind, Boolean> = emptyMap()) =
    StyleExpandedPlayer.DEFAULT_BLOCKS.map { block ->
        block.copy(visible = visible[block.kind] ?: block.visible)
    }

private fun customTokens(
    compactButtons: List<PlayerAction> = listOf(
        PlayerAction.PREVIOUS,
        PlayerAction.PLAY_PAUSE,
        PlayerAction.NEXT,
    ),
    expandedButtons: List<PlayerAction> = listOf(
        PlayerAction.SHUFFLE,
        PlayerAction.PREVIOUS,
        PlayerAction.PLAY_PAUSE,
        PlayerAction.NEXT,
        PlayerAction.REPEAT,
    ),
    expandedVisibilities: Map<NowPlayingBlockKind, Boolean> = emptyMap(),
    expandedProgress: StyleProgress = StyleProgress(showRemainingTime = true),
    landscapeProgress: StyleProgress = expandedProgress,
    compactProgress: StyleProgress = StyleProgress(
        appearance = ProgressAppearance.HAIRLINE,
        heightDp = 2f,
    ),
    trackColor: Color? = null,
    activeColor: Color? = null,
): StyleTokens {
    val expanded = StyleExpandedPlayer(
        blocks = expandedBlocks(expandedVisibilities),
        buttons = buttons(*expandedButtons.toTypedArray()),
        progress = expandedProgress,
    )
    val nowPlaying = StyleNowPlaying(
        compact = StyleCompactPlayer(
            buttons = buttons(*compactButtons.toTypedArray()),
            progress = compactProgress,
        ),
        expanded = OrientationPair(
            portrait = expanded,
            landscape = expanded.copy(progress = landscapeProgress),
        ),
    )
    // A painted-colour test needs an explicit progress role pair; `colors` stays
    // consistent with it because the renderer paints the resolved progress.
    val progressTokens = DefaultProgressTokens.copy(
        trackColor = trackColor ?: DefaultProgressTokens.trackColor,
        activeColor = activeColor ?: DefaultProgressTokens.activeColor,
    )
    return DefaultStyleTokens.copy(
        colors = DefaultStyleTokens.colors.copy(
            progressTrack = progressTokens.trackColor,
            progressActive = progressTokens.activeColor,
        ),
        nowPlaying = resolveNowPlayingLayout(nowPlaying, progressTokens = progressTokens),
    )
}

/** A scheme from the production resolver plus the matrix's progress choices. */
private fun schemeTokens(
    app: StyleApp,
    environment: ColorEnvironment = ColorEnvironment(),
    portraitProgress: StyleProgress = StyleProgress(showRemainingTime = true),
    landscapeProgress: StyleProgress = portraitProgress,
    compactProgress: StyleProgress = StyleProgress(
        appearance = ProgressAppearance.HAIRLINE,
        heightDp = 2f,
    ),
): StyleTokens {
    val base = StyleTokenResolver.resolve(
        StyleDocument(id = "matrix", name = "Matrix", app = app),
        environment,
    )
    val nowPlaying = StyleNowPlaying(
        compact = StyleCompactPlayer(progress = compactProgress),
        expanded = OrientationPair(
            portrait = StyleExpandedPlayer(progress = portraitProgress),
            landscape = StyleExpandedPlayer(progress = landscapeProgress),
        ),
    )
    return base.copy(
        nowPlaying = resolveNowPlayingLayout(
            nowPlaying,
            progressTokens = DefaultProgressTokens.copy(
                trackColor = base.colors.progressTrack,
                activeColor = base.colors.progressActive,
                labelStyle = base.typography.caption,
            ),
        ),
    )
}

private val suppliedDarkScheme: ColorTokens = DefaultStyleTokens.colors.copy(
    progressTrack = Color(0xFF123456),
    progressActive = Color(0xFF00E5FF),
    isDark = true,
)

private val suppliedLightScheme: ColorTokens = DefaultStyleTokens.colors.copy(
    progressTrack = Color(0xFF654321),
    progressActive = Color(0xFFFF0066),
    isDark = false,
)

/**
 * Paints the test window once. `captureToImage()` hangs in this Robolectric
 * harness (`ComposeTimeoutException` in `WindowCapture.forceRedraw`), so pixels
 * are read from the decor view exactly as the slot tests do.
 */
private fun ComposeTestRule.captureFrame(activity: ComponentActivity): Bitmap {
    val root = onRoot().fetchSemanticsNode()
    val frame = Bitmap.createBitmap(root.size.width, root.size.height, Bitmap.Config.ARGB_8888)
    runOnUiThread { activity.window.decorView.draw(Canvas(frame)) }
    return frame
}

/** Software-canvas colour comparison: at most one 8-bit step per channel. */
private fun paints(pixel: Int, color: Color): Boolean {
    val actual = Color(pixel)
    return abs(actual.red - color.red) <= 0.01f &&
        abs(actual.green - color.green) <= 0.01f &&
        abs(actual.blue - color.blue) <= 0.01f
}

/** The consecutive run of [color] starting at ([x], [y]) along ([dx], [dy]). */
private fun paintedRun(
    frame: Bitmap,
    x: Int,
    y: Int,
    dx: Int,
    dy: Int,
    color: Color,
): Int {
    var run = 0
    var px = x
    var py = y
    while (px in 0 until frame.width && py in 0 until frame.height &&
        paints(frame.getPixel(px, py), color)
    ) {
        run += 1
        px += dx
        py += dy
    }
    return run
}

private fun countPainted(frame: Bitmap, color: Color): Int {
    var count = 0
    for (y in 0 until frame.height) {
        for (x in 0 until frame.width) {
            if (paints(frame.getPixel(x, y), color)) count += 1
        }
    }
    return count
}

/**
 * The nearest hairline role for [pixel]: `true` active, `false` track, `null`
 * neither. A sub-pixel hairline is composited at a fractional offset, so a row
 * is a blend of the role and its backdrop; classification still resolves it,
 * and a role pair far enough apart keeps the backdrop out of both.
 */
private fun hairlineRole(pixel: Int, track: Color, active: Color): Boolean? {
    val actual = Color(pixel)
    fun distance(color: Color): Float {
        val dr = actual.red - color.red
        val dg = actual.green - color.green
        val db = actual.blue - color.blue
        return dr * dr + dg * dg + db * db
    }

    val toActive = distance(active)
    val toTrack = distance(track)
    val separation = distanceOf(track, active)
    val limit = 0.25f * separation
    return when {
        toActive <= toTrack && toActive <= limit -> true
        toTrack < toActive && toTrack <= limit -> false
        else -> null
    }
}

private fun distanceOf(first: Color, second: Color): Float {
    val dr = first.red - second.red
    val dg = first.green - second.green
    val db = first.blue - second.blue
    return dr * dr + dg * dg + db * db
}

/** Bottom-most row that paints the hairline track or active colour. */
private fun hairlineBottomRow(frame: Bitmap, track: Color, active: Color): Int {
    for (y in frame.height - 1 downTo 0) {
        for (x in 0 until frame.width) {
            if (hairlineRole(frame.getPixel(x, y), track, active) != null) return y
        }
    }
    return -1
}

private fun hairlineHeightPx(
    frame: Bitmap,
    x: Int,
    bottom: Int,
    track: Color,
    active: Color,
): Int {
    var run = 0
    var y = bottom
    while (y >= 0 && hairlineRole(frame.getPixel(x, y), track, active) != null) {
        run += 1
        y -= 1
    }
    return run
}

/** First x on [row] that paints the hairline, or -1. */
private fun hairlineStartX(frame: Bitmap, row: Int, track: Color, active: Color): Int {
    for (x in 0 until frame.width) {
        if (hairlineRole(frame.getPixel(x, row), track, active) != null) return x
    }
    return -1
}

private fun hairlineTotalRun(frame: Bitmap, row: Int, track: Color, active: Color): Int {
    val start = hairlineStartX(frame, row, track, active)
    if (start < 0) return 0
    var run = 0
    var x = start
    while (x < frame.width && hairlineRole(frame.getPixel(x, row), track, active) != null) {
        run += 1
        x += 1
    }
    return run
}

private fun hairlineActiveRun(frame: Bitmap, row: Int, track: Color, active: Color): Int {
    val start = hairlineStartX(frame, row, track, active)
    if (start < 0) return 0
    var run = 0
    var x = start
    while (x < frame.width && hairlineRole(frame.getPixel(x, row), track, active) == true) {
        run += 1
        x += 1
    }
    return run
}

/** The expanded screen over live token/state holders, so a change repaints in place. */
private fun setExpandedStateful(
    composeRule: androidx.compose.ui.test.junit4.ComposeContentTestRule,
    tokens: () -> StyleTokens,
    state: () -> NowPlayingUiState = { playingState() },
    onSeek: (Long) -> Unit = {},
) {
    composeRule.setContent {
        OmnisonicTheme(tokens = tokens()) {
            NowPlayingScreen(
                state = state(),
                onTogglePlayPause = {},
                onNext = {},
                onPrevious = {},
                onSeek = onSeek,
                onToggleShuffle = {},
                onCycleRepeat = {},
                onCollapse = {},
                onOpenQueue = {},
                onOpenLibrary = {},
            )
        }
    }
    composeRule.waitForIdle()
}

/** The real compact bar over live token/state holders. */
private fun setCompactBarStateful(
    composeRule: androidx.compose.ui.test.junit4.ComposeContentTestRule,
    tokens: () -> StyleTokens,
    state: () -> MiniPlayerUiState,
) {
    composeRule.setContent {
        OmnisonicTheme(tokens = tokens()) {
            MiniPlayerBar(
                state = state(),
                swipeZoneRegistry = rememberSwipeZoneRegistry(),
                onTogglePlayPause = {},
                onPrevious = {},
                onNext = {},
                onExpand = {},
            )
        }
    }
    composeRule.waitForIdle()
}

private fun setExpanded(
    composeRule: androidx.compose.ui.test.junit4.ComposeContentTestRule,
    tokens: StyleTokens,
    state: NowPlayingUiState = playingState(),
    onAction: (PlayerAction) -> Unit = {},
    onNext: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onSeek: (Long) -> Unit = {},
    onOpenQueue: () -> Unit = {},
    onCollapse: () -> Unit = {},
) {
    composeRule.setContent {
        OmnisonicTheme(tokens = tokens) {
            NowPlayingScreen(
                state = state,
                onTogglePlayPause = {},
                onNext = onNext,
                onPrevious = onPrevious,
                onSeek = onSeek,
                onToggleShuffle = {},
                onCycleRepeat = {},
                onCollapse = onCollapse,
                onOpenQueue = onOpenQueue,
                onOpenLibrary = {},
                onAction = onAction,
            )
        }
    }
    composeRule.waitForIdle()
}

/** T8C-01: the expanded production overflow is reachable and dispatches. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class ExpandedOverflowProductionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun expandedOverflowDispatchesSeekAndConfirmedStop() {
        val dispatched = mutableListOf<PlayerAction>()
        setExpanded(composeRule, DefaultStyleTokens, onAction = { dispatched += it })

        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onNodeWithText("Seek back 10 seconds").performClick()
        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onNodeWithText("Seek forward 10 seconds").performClick()

        assertThat(dispatched).containsExactly(
            PlayerAction.SEEK_BACK_10,
            PlayerAction.SEEK_FORWARD_10,
        ).inOrder()

        // STOP never dispatches before the confirmation, and Cancel dispatches
        // nothing.
        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onNodeWithText("Stop and clear queue").performClick()
        assertThat(dispatched).doesNotContain(PlayerAction.STOP)
        composeRule.onNodeWithText("Cancel").performClick()
        assertThat(dispatched).doesNotContain(PlayerAction.STOP)

        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onNodeWithText("Stop and clear queue").performClick()
        composeRule.onNodeWithText("Stop and clear queue").performClick()
        assertThat(dispatched.count { it == PlayerAction.STOP }).isEqualTo(1)
    }

    @Test
    fun overflowDoesNotRepeatSecondaryRowActions() {
        setExpanded(composeRule, DefaultStyleTokens)

        // The secondary row already carries Queue and Lyrics (as labelled
        // icons); the overflow menu must not offer them a second time.
        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onAllNodesWithText("Queue").assertCountEquals(0)
        composeRule.onAllNodesWithText("Lyrics").assertCountEquals(0)
        composeRule.onAllNodesWithText("Seek back 10 seconds").assertCountEquals(1)
    }
}

/**
 * T8A-04: a Lyrics action needs an art/lyrics host — the same rule the
 * secondary row and an explicit OPEN_LYRICS slot already obey. These cases open
 * the real expanded "More actions" menu, so the defect (an inert Lyrics item
 * whose only result is an invisible pane change) is observed as rendered
 * content, not as model data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class DerivedOverflowLyricsHostTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun document(id: String): StyleDocument {
        val decoded = StyleDecoder.decode(
            java.io.File("../style/src/main/assets/styles/$id.json").readText(),
        )
        return (decoded as StyleDecodeResult.Decoded).document
    }

    private fun hideBlock(document: StyleDocument, kind: NowPlayingBlockKind): StyleDocument {
        fun blocks(blocks: List<NowPlayingBlock>) = blocks.map {
            if (it.kind == kind) it.copy(visible = false) else it
        }
        val expanded = document.nowPlaying.expanded
        return document.copy(
            nowPlaying = document.nowPlaying.copy(
                expanded = OrientationPair(
                    portrait = expanded.portrait.copy(blocks = blocks(expanded.portrait.blocks)),
                    landscape = expanded.landscape.copy(blocks = blocks(expanded.landscape.blocks)),
                ),
            ),
        )
    }

    private fun setHostedScreen(
        tokens: () -> StyleTokens,
        pane: () -> NowPlayingPane,
        onTogglePane: () -> Unit,
        onAction: (PlayerAction) -> Unit,
    ) {
        composeRule.setContent {
            // Read the state inside composition so a pane/token change repaints
            // the live host instead of a captured first value.
            OmnisonicTheme(tokens = tokens()) {
                NowPlayingScreen(
                    state = playingState(),
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onSeek = {},
                    onToggleShuffle = {},
                    onCycleRepeat = {},
                    onCollapse = {},
                    onOpenQueue = {},
                    onOpenLibrary = {},
                    onAction = onAction,
                    pane = pane(),
                    onTogglePane = onTogglePane,
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun hiddenLyricsWithAVisibleArtworkOffersNoLyricsInTheOverflow() {
        val dispatched = mutableListOf<PlayerAction>()
        val tokens = StyleTokenResolver.resolve(
            hideBlock(document("builtin-default"), NowPlayingBlockKind.LYRICS),
        )
        setHostedScreen(
            tokens = { tokens },
            pane = { NowPlayingPane.COVER },
            onTogglePane = {},
            onAction = { dispatched += it },
        )

        // No explicit slot and no secondary-row entry: the derived overflow is
        // the only place a Lyrics action could appear, and it must not.
        composeRule.onAllNodesWithContentDescription("Lyrics").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onAllNodesWithText("Lyrics").assertCountEquals(0)
        assertThat(dispatched).doesNotContain(PlayerAction.OPEN_LYRICS)
    }

    @Test
    fun hiddenArtworkOffersNoLyricsInTheOverflow() {
        val dispatched = mutableListOf<PlayerAction>()
        val tokens = StyleTokenResolver.resolve(
            hideBlock(document("builtin-default"), NowPlayingBlockKind.ARTWORK),
        )
        setHostedScreen(
            tokens = { tokens },
            pane = { NowPlayingPane.COVER },
            onTogglePane = {},
            onAction = { dispatched += it },
        )

        composeRule.onAllNodesWithContentDescription("Lyrics").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onAllNodesWithText("Lyrics").assertCountEquals(0)
        assertThat(dispatched).doesNotContain(PlayerAction.OPEN_LYRICS)
    }

    @Test
    fun aValidLyricsHostStillOffersLyricsAndItRevealsThePane() {
        val dispatched = mutableListOf<PlayerAction>()
        var pane by mutableStateOf(NowPlayingPane.COVER)
        setHostedScreen(
            tokens = { StyleTokenResolver.resolve(document("builtin-default")) },
            pane = { pane },
            onTogglePane = {},
            onAction = {
                dispatched += it
                if (it == PlayerAction.OPEN_LYRICS) {
                    pane = if (pane == NowPlayingPane.LYRICS) {
                        NowPlayingPane.COVER
                    } else {
                        NowPlayingPane.LYRICS
                    }
                }
            },
        )

        // ARTWORK and LYRICS both visible, so the secondary row keeps Lyrics.
        composeRule.onNodeWithContentDescription("Lyrics").performClick()
        composeRule.waitForIdle()

        assertThat(dispatched).containsExactly(PlayerAction.OPEN_LYRICS)
        assertThat(pane).isEqualTo(NowPlayingPane.LYRICS)
        // The result is visible: the lyrics pane's empty state, not a no-op.
        composeRule.onNodeWithText("No lyrics for this track").assertExists()
    }
}

private fun queueEntry(
    queueItemId: Long = 7,
    title: String = "Night Ride",
    durationMs: Long? = 200_000,
) = PlaybackQueueEntry(
    providerId = 1,
    externalId = "ext-$queueItemId",
    queueItemId = queueItemId,
    title = title,
    artistName = "The Late Shift",
    durationMs = durationMs,
)

/** Painted-pixel difference between two captured nodes, for live-state checks. */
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

/**
 * T8C-01: the expanded production route (`NowPlayingRoute` + a real controller)
 * is the only host here, so every visible slot and every overflow item is
 * proven through the wiring the app actually uses.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class ExpandedRouteActionMatrixTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var collapses = 0
    private var queueOpens = 0
    private var libraryOpens = 0

    private fun controller(positionMs: Long = 61_000L): RecordingCompactController {
        val entry = queueEntry()
        return RecordingCompactController(
            player = PlayerCoreState(
                current = entry,
                isPlaying = true,
                positionMs = positionMs,
                durationMs = 200_000L,
            ),
            queue = QueueState(entries = listOf(entry)),
        )
    }

    private fun setRoute(controller: PlaybackController): NowPlayingViewModel {
        val viewModel = NowPlayingViewModel(controller)
        composeRule.setContent {
            OmnisonicTheme(tokens = DefaultStyleTokens) {
                NowPlayingRoute(
                    viewModel = viewModel,
                    onCollapse = { collapses += 1 },
                    onOpenQueue = { queueOpens += 1 },
                    onOpenLibrary = { libraryOpens += 1 },
                )
            }
        }
        composeRule.waitForIdle()
        return viewModel
    }

    @Test
    fun everyVisibleSlotAndOverflowItemDispatchesOnceThroughTheRoute() {
        val controller = controller()
        val viewModel = setRoute(controller)

        composeRule.onNodeWithContentDescription("Shuffle").performClick()
        composeRule.onNodeWithContentDescription("Previous").performClick()
        composeRule.onAllNodesWithContentDescription("Play or pause").onLast().performClick()
        composeRule.onNodeWithContentDescription("Next").performClick()
        composeRule.onNodeWithContentDescription("Repeat").performClick()
        composeRule.onNodeWithContentDescription("Queue").performClick()
        composeRule.onNodeWithContentDescription("Lyrics").performClick()
        composeRule.onNodeWithContentDescription("Collapse player").performClick()
        composeRule.waitForIdle()

        assertThat(controller.shuffleCalls).containsExactly(true)
        assertThat(controller.previous).isEqualTo(1)
        assertThat(controller.toggles).isEqualTo(1)
        assertThat(controller.next).isEqualTo(1)
        assertThat(controller.repeatCalls).containsExactly(RepeatMode.ALL)
        assertThat(queueOpens).isEqualTo(1)
        assertThat(libraryOpens).isEqualTo(0)
        assertThat(viewModel.pane.value).isEqualTo(NowPlayingPane.LYRICS)
        assertThat(collapses).isEqualTo(1)

        // The overflow never repeats an affordance that is already on screen.
        composeRule.onNodeWithContentDescription("More actions").performClick()
        listOf("Shuffle", "Previous", "Play or pause", "Next", "Repeat", "Queue", "Lyrics")
            .forEach { composeRule.onAllNodesWithText(it).assertCountEquals(0) }
        composeRule.onAllNodesWithText("Seek back 10 seconds").assertCountEquals(1)
        composeRule.onAllNodesWithText("Seek forward 10 seconds").assertCountEquals(1)
        composeRule.onAllNodesWithText("Stop and clear queue").assertCountEquals(1)

        composeRule.onNodeWithText("Seek back 10 seconds").performClick()
        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onNodeWithText("Seek forward 10 seconds").performClick()

        // Relative to the displayed position, each seek once.
        assertThat(controller.seeks).containsExactly(51_000L, 71_000L).inOrder()

        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onNodeWithText("Stop and clear queue").performClick()
        assertThat(controller.stops).isEqualTo(0)
        composeRule.onNodeWithText("Cancel").performClick()
        assertThat(controller.stops).isEqualTo(0)

        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onNodeWithText("Stop and clear queue").performClick()
        composeRule.onNodeWithText("Stop and clear queue").performClick()
        assertThat(controller.stops).isEqualTo(1)
    }
}

/** T8C-02: a valid compact slot must perform its real command. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompactActionContractTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var sheet: PlayerSheetState

    /**
     * Paints the test window once and crops the named node's bounds, so a live
     * state change is observed as changed pixels (Robolectric's pausd looper
     * does not serve Compose's `captureToImage` force-redraw wait).
     */
    private fun captureSlot(label: String): Bitmap {
        val root = composeRule.onRoot().fetchSemanticsNode()
        val bounds = composeRule
            .onNodeWithContentDescription(label)
            .fetchSemanticsNode().boundsInRoot
        val frame = Bitmap.createBitmap(root.size.width, root.size.height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread {
            composeRule.activity.window.decorView.draw(Canvas(frame))
        }
        return Bitmap.createBitmap(
            frame,
            bounds.left.toInt(),
            bounds.top.toInt(),
            bounds.width.toInt(),
            bounds.height.toInt(),
        )
    }

    private fun compactState() = MiniPlayerUiState(
        entry = NowPlayingEntry(
            queueItemId = 7,
            title = "Night Ride",
            artistName = "The Late Shift",
            cover = null,
        ),
        isPlaying = true,
        positionMs = 61_000L,
        durationMs = 200_000L,
    )

    private fun setShelledBar(tokens: StyleTokens, controller: PlaybackController) =
        setShelledBar({ tokens }, controller)

    private fun setShelledBar(tokens: () -> StyleTokens, controller: PlaybackController) {
        val settingsViewModel = ShellSettingsViewModel(tempShellStore("8cd-compact"))
        val providerSetupViewModel = testProviderSetupViewModel()
        val stepViewModel = testLibrarySyncStepViewModel()
        val queueViewModel = testQueueViewModel()
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens()) {
                val sheetState = rememberPlayerSheetState()
                sheet = sheetState
                OmnisonicShell(
                    state = ShellUiState(
                        tabs = MainTab.DEFAULT,
                        startRoute = ShellRoutes.LIBRARY,
                        onboardingComplete = true,
                        hasProvider = true,
                    ),
                    settingsViewModel = settingsViewModel,
                    historySettingsViewModel = testHistorySettingsViewModel(),
                    providerSetupViewModel = providerSetupViewModel,
                    browseViewModel = testBrowseViewModel(),
                    syncStepViewModelProvider = { stepViewModel },
                    syncManagerViewModel = testLibrarySyncManagerViewModel(),
                    pendingSyncViewModel = testPendingSyncViewModel(),
                    searchViewModel = testSearchViewModel(),
                    miniPlayerState = compactState(),
                    navController = rememberNavController(),
                    sheetState = sheetState,
                    nowPlayingViewModelProvider = { NowPlayingViewModel(controller) },
                    queueViewModelProvider = { queueViewModel },
                    detailViewModelProvider = { testDetailViewModel() },
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun compactStopConfirmationClearsThroughTheController() {
        val controller = RecordingCompactController()
        setShelledBar(
            customTokens(compactButtons = listOf(PlayerAction.PLAY_PAUSE, PlayerAction.STOP)),
            controller,
        )

        composeRule.onNodeWithContentDescription("Stop and clear queue").performClick()
        assertThat(controller.stops).isEqualTo(0)
        composeRule.onNodeWithText("Stop and clear queue").performClick()

        assertThat(controller.stops).isEqualTo(1)
    }

    @Test
    fun compactSeekIsRelativeToTheDisplayedPosition() {
        val entry = queueEntry()
        val controller = RecordingCompactController(
            player = PlayerCoreState(
                current = entry,
                isPlaying = true,
                positionMs = 61_000L,
                durationMs = 200_000L,
            ),
            queue = QueueState(entries = listOf(entry)),
        )
        setShelledBar(
            customTokens(
                compactButtons = listOf(
                    PlayerAction.PLAY_PAUSE,
                    PlayerAction.SEEK_BACK_10,
                    PlayerAction.SEEK_FORWARD_10,
                ),
            ),
            controller,
        )

        composeRule.onNodeWithContentDescription("Seek forward 10 seconds").performClick()
        composeRule.onNodeWithContentDescription("Seek back 10 seconds").performClick()

        assertThat(controller.seeks).containsExactly(71_000L, 51_000L).inOrder()
    }

    @Test
    fun compactSeekClampsToTheStartAndTheDuration() {
        val entry = queueEntry()
        val controller = RecordingCompactController(
            player = PlayerCoreState(
                current = entry,
                isPlaying = true,
                positionMs = 5_000L,
                durationMs = 200_000L,
            ),
            queue = QueueState(entries = listOf(entry)),
        )
        setShelledBar(
            customTokens(
                compactButtons = listOf(
                    PlayerAction.PLAY_PAUSE,
                    PlayerAction.SEEK_BACK_10,
                    PlayerAction.SEEK_FORWARD_10,
                ),
            ),
            controller,
        )

        composeRule.onNodeWithContentDescription("Seek back 10 seconds").performClick()
        composeRule.runOnIdle {
            controller.playerFlow.value = controller.playerFlow.value.copy(positionMs = 195_000L)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Seek forward 10 seconds").performClick()

        assertThat(controller.seeks).containsExactly(0L, 200_000L).inOrder()
    }

    @Test
    fun defaultTransportHitsTheControllerOncePerAction() {
        val controller = RecordingCompactController()
        setShelledBar(DefaultStyleTokens, controller)

        composeRule.onNodeWithContentDescription("Previous").performClick()
        composeRule.onNodeWithContentDescription("Play or pause").performClick()
        composeRule.onNodeWithContentDescription("Next").performClick()

        assertThat(controller.previous).isEqualTo(1)
        assertThat(controller.toggles).isEqualTo(1)
        assertThat(controller.next).isEqualTo(1)
    }

    @Test
    fun shuffleAndRepeatCycleOnceAndTheBarFollowsTheLiveState() {
        val controller = RecordingCompactController()
        setShelledBar(
            customTokens(
                compactButtons = listOf(
                    PlayerAction.PLAY_PAUSE,
                    PlayerAction.SHUFFLE,
                    PlayerAction.REPEAT,
                ),
            ),
            controller,
        )

        fun slot(label: String): Bitmap = captureSlot(label)

        val shuffleOff = slot("Shuffle")
        composeRule.onNodeWithContentDescription("Shuffle").performClick()
        assertThat(controller.shuffleCalls).containsExactly(true)
        composeRule.runOnIdle {
            controller.queueFlow.value = controller.queueFlow.value.copy(
                shuffle = ShuffleState(order = listOf(0), seed = 1),
            )
        }
        composeRule.waitForIdle()
        assertThat(differingPixels(shuffleOff, slot("Shuffle"))).isGreaterThan(0)

        val repeatOff = slot("Repeat")
        composeRule.onNodeWithContentDescription("Repeat").performClick()
        assertThat(controller.repeatCalls).containsExactly(RepeatMode.ALL)
        composeRule.runOnIdle {
            controller.queueFlow.value = controller.queueFlow.value.copy(repeatMode = RepeatMode.ALL)
        }
        composeRule.waitForIdle()
        val repeatAll = slot("Repeat")
        assertThat(differingPixels(repeatOff, repeatAll)).isGreaterThan(0)

        composeRule.onNodeWithContentDescription("Repeat").performClick()
        assertThat(controller.repeatCalls).containsExactly(RepeatMode.ALL, RepeatMode.ONE)
        composeRule.runOnIdle {
            controller.queueFlow.value = controller.queueFlow.value.copy(repeatMode = RepeatMode.ONE)
        }
        composeRule.waitForIdle()
        // T8F1-001/C01.4: the ONE state exposes its own label as well as its icon.
        composeRule.onNodeWithContentDescription("Repeat one").assertExists()
        assertThat(differingPixels(repeatAll, slot("Repeat one"))).isGreaterThan(0)
    }

    /**
     * T8F1-001 residual: one shell-hosted matrix over every supported compact
     * slot. The bar has no art surface or secondary row, so the compact action
     * set is the supported registry minus OPEN_LYRICS (rejected without a host)
     * and minus the unsupported FAVORITE/SLEEP_TIMER actions.
     */
    @Test
    fun everySupportedCompactSlotDispatchesExactlyOneCommand() {
        val entry = queueEntry()
        val controller = RecordingCompactController(
            player = PlayerCoreState(
                current = entry,
                isPlaying = true,
                positionMs = 61_000L,
                durationMs = 200_000L,
            ),
            queue = QueueState(entries = listOf(entry)),
        )
        var tokens by mutableStateOf(
            customTokens(
                compactButtons = listOf(
                    PlayerAction.PLAY_PAUSE,
                    PlayerAction.PREVIOUS,
                    PlayerAction.NEXT,
                    PlayerAction.SHUFFLE,
                    PlayerAction.REPEAT,
                ),
            ),
        )
        setShelledBar({ tokens }, controller)

        listOf("Play or pause", "Previous", "Next", "Shuffle", "Repeat").forEach { label ->
            composeRule.onNodeWithContentDescription(label).performClick()
        }
        assertThat(controller.toggles).isEqualTo(1)
        assertThat(controller.previous).isEqualTo(1)
        assertThat(controller.next).isEqualTo(1)
        assertThat(controller.shuffleCalls).containsExactly(true)
        assertThat(controller.repeatCalls).containsExactly(RepeatMode.ALL)

        composeRule.runOnIdle {
            tokens = customTokens(
                compactButtons = listOf(
                    PlayerAction.PLAY_PAUSE,
                    PlayerAction.SEEK_BACK_10,
                    PlayerAction.SEEK_FORWARD_10,
                    PlayerAction.STOP,
                ),
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Seek forward 10 seconds").performClick()
        composeRule.onNodeWithContentDescription("Seek back 10 seconds").performClick()
        assertThat(controller.seeks).containsExactly(71_000L, 51_000L).inOrder()

        composeRule.onNodeWithContentDescription("Stop and clear queue").performClick()
        assertThat(controller.stops).isEqualTo(0)
        composeRule.onNodeWithText("Stop and clear queue").performClick()
        assertThat(controller.stops).isEqualTo(1)

        composeRule.runOnIdle {
            tokens = customTokens(
                compactButtons = listOf(PlayerAction.PLAY_PAUSE, PlayerAction.OPEN_QUEUE),
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Queue").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithContentDescription("Go back")
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertThat(sheet.swipeUpTargetRevealed).isTrue()
    }

    @Test
    fun aCustomOpenQueueSlotOpensTheHostedQueue() {
        val controller = RecordingCompactController()
        setShelledBar(
            customTokens(
                compactButtons = listOf(PlayerAction.PLAY_PAUSE, PlayerAction.OPEN_QUEUE),
            ),
            controller,
        )

        composeRule.onNodeWithContentDescription("Queue").performClick()

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithContentDescription("Go back")
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertThat(sheet.isVisible).isTrue()
        assertThat(sheet.swipeUpTargetRevealed).isTrue()
    }
}

/** T8C-03: no gesture may outlive its visible twin (D-90). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class ArtGestureTwinGatingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun artNode() = composeRule.onAllNodes(
        SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions),
    ).onFirst()

    private fun customActionLabels(): List<String> =
        artNode().fetchSemanticsNode()
            .config[SemanticsActions.CustomActions]
            .map { it.label }

    @Test
    fun hiddenPreviousAndNextLeaveNoArtGesture() {
        var previous = 0
        var next = 0
        setExpanded(
            composeRule,
            customTokens(expandedButtons = listOf(PlayerAction.PLAY_PAUSE)),
            onNext = { next += 1 },
            onPrevious = { previous += 1 },
        )

        artNode().performTouchInput { swipeLeft() }
        artNode().performTouchInput { swipeRight() }

        assertThat(next).isEqualTo(0)
        assertThat(previous).isEqualTo(0)
        assertThat(customActionLabels()).doesNotContain("Previous")
        assertThat(customActionLabels()).doesNotContain("Next")
    }

    @Test
    fun hiddenQueueLeavesNoArtQueueAction() {
        var queues = 0
        setExpanded(
            composeRule,
            customTokens(
                expandedVisibilities = mapOf(NowPlayingBlockKind.QUEUE to false),
            ),
            onOpenQueue = { queues += 1 },
        )

        assertThat(customActionLabels()).doesNotContain("Queue")
        // T8F1-005: the label half alone under-proves the gate. Performing every
        // remaining custom action and the pull-up must never reach onOpenQueue.
        val remaining = artNode().fetchSemanticsNode()
            .config[SemanticsActions.CustomActions]
        remaining.forEach { action -> action.action?.invoke() }
        composeRule.waitForIdle()
        assertThat(queues).isEqualTo(0)
        artNode().performTouchInput {
            down(center)
            repeat(30) { moveBy(Offset(0f, -10f)) }
            up()
        }
        composeRule.waitForIdle()
        assertThat(queues).isEqualTo(0)
    }

    @Test
    fun visiblePreviousAndNextEachDispatchOneSwipe() {
        var previous = 0
        var next = 0
        setExpanded(
            composeRule,
            DefaultStyleTokens,
            onNext = { next += 1 },
            onPrevious = { previous += 1 },
        )

        artNode().performTouchInput { swipeLeft() }
        assertThat(next).isEqualTo(1)
        assertThat(previous).isEqualTo(0)

        artNode().performTouchInput { swipeRight() }
        assertThat(previous).isEqualTo(1)
        assertThat(next).isEqualTo(1)

        assertThat(customActionLabels()).containsExactly(
            "Play or pause",
            "Previous",
            "Next",
            "Queue",
            "Collapse player",
        )
    }

    @Test
    fun hiddenQueueIgnoresAPullUpOnTheArtwork() {
        var queues = 0
        setExpanded(
            composeRule,
            customTokens(
                expandedVisibilities = mapOf(NowPlayingBlockKind.QUEUE to false),
            ),
            onOpenQueue = { queues += 1 },
        )

        artNode().performTouchInput {
            down(center)
            repeat(30) { moveBy(Offset(0f, -10f)) }
            up()
        }
        composeRule.waitForIdle()

        assertThat(queues).isEqualTo(0)
    }

    @Test
    fun aVisibleQueueButtonKeepsThePullUpReachableWithTheQueueBlockHidden() {
        var queues = 0
        setExpanded(
            composeRule,
            customTokens(
                expandedButtons = listOf(PlayerAction.PLAY_PAUSE, PlayerAction.OPEN_QUEUE),
                expandedVisibilities = mapOf(NowPlayingBlockKind.QUEUE to false),
            ),
            onOpenQueue = { queues += 1 },
        )

        // The visible button is the gesture's twin even though the QUEUE block is
        // hidden and the secondary row no longer offers Queue.
        composeRule.onNodeWithContentDescription("Queue").assertExists()
        artNode().performTouchInput {
            down(center)
            repeat(30) { moveBy(Offset(0f, -10f)) }
            up()
        }
        composeRule.waitForIdle()

        assertThat(queues).isEqualTo(1)
    }

    @Test
    fun theTwinAuditHoldsForASecondNonDefaultLayout() {
        setExpanded(
            composeRule,
            customTokens(
                expandedButtons = listOf(PlayerAction.PLAY_PAUSE, PlayerAction.OPEN_QUEUE),
                expandedVisibilities = mapOf(NowPlayingBlockKind.QUEUE to false),
            ),
        )

        ButtonTwinAudit.assertTwinsPresent(
            composeRule.onRoot().fetchSemanticsNode(),
            listOf(
                GestureTwin("art-tap", "Play or pause", "Play or pause"),
                GestureTwin("art-queue", "Queue", "Queue"),
                GestureTwin("art-collapse", "Collapse player", "Collapse player"),
            ),
        )
        assertThat(customActionLabels()).doesNotContain("Previous")
        assertThat(customActionLabels()).doesNotContain("Next")
    }
}

/**
 * T8R-C2: a default compact transport slot must produce exactly one playback
 * command and exactly one documented user-action event. The shell owns the
 * dispatch (`PlayerActionCommands`); these callbacks are the event seam.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class CompactTransportLoggingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setShell(
        controller: PlaybackController,
        tokens: StyleTokens = DefaultStyleTokens,
        events: MutableList<String>,
    ) {
        val settingsViewModel = ShellSettingsViewModel(tempShellStore("8bc-log"))
        val providerSetupViewModel = testProviderSetupViewModel()
        val stepViewModel = testLibrarySyncStepViewModel()
        val queueViewModel = testQueueViewModel()
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens) {
                OmnisonicShell(
                    state = ShellUiState(
                        tabs = MainTab.DEFAULT,
                        startRoute = ShellRoutes.LIBRARY,
                        onboardingComplete = true,
                        hasProvider = true,
                    ),
                    settingsViewModel = settingsViewModel,
                    historySettingsViewModel = testHistorySettingsViewModel(),
                    providerSetupViewModel = providerSetupViewModel,
                    browseViewModel = testBrowseViewModel(),
                    syncStepViewModelProvider = { stepViewModel },
                    syncManagerViewModel = testLibrarySyncManagerViewModel(),
                    pendingSyncViewModel = testPendingSyncViewModel(),
                    searchViewModel = testSearchViewModel(),
                    miniPlayerState = compactPlayingState(),
                    onUserAction = { events += it },
                    onMiniPlayerTogglePlayPause = { events += "mini-player:toggle" },
                    onMiniPlayerPrevious = { events += "mini-player:previous" },
                    onMiniPlayerNext = { events += "mini-player:next" },
                    navController = rememberNavController(),
                    nowPlayingViewModelProvider = { NowPlayingViewModel(controller) },
                    queueViewModelProvider = { queueViewModel },
                    detailViewModelProvider = { testDetailViewModel() },
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun defaultTransportLogsOneEventAndDispatchesOneCommand() {
        val events = mutableListOf<String>()
        val controller = RecordingCompactController()
        setShell(controller, events = events)

        composeRule.onNodeWithContentDescription("Previous").performClick()
        composeRule.onNodeWithContentDescription("Play or pause").performClick()
        composeRule.onNodeWithContentDescription("Next").performClick()

        assertThat(controller.previous).isEqualTo(1)
        assertThat(controller.toggles).isEqualTo(1)
        assertThat(controller.next).isEqualTo(1)
        assertThat(events)
            .containsExactly(
                "mini-player:previous",
                "mini-player:toggle",
                "mini-player:next",
            )
            .inOrder()
        // The bar keeps exactly one slot per action.
        composeRule.onAllNodesWithContentDescription("Previous").assertCountEquals(1)
        composeRule.onAllNodesWithContentDescription("Play or pause").assertCountEquals(1)
        composeRule.onAllNodesWithContentDescription("Next").assertCountEquals(1)
    }

    @Test
    fun aCustomLayoutStillDispatchesOnceThroughTheCommandMatrix() {
        val events = mutableListOf<String>()
        val controller = RecordingCompactController()
        setShell(
            controller,
            tokens = customTokens(
                compactButtons = listOf(PlayerAction.PLAY_PAUSE, PlayerAction.STOP),
            ),
            events = events,
        )

        composeRule.onNodeWithContentDescription("Play or pause").performClick()
        assertThat(controller.toggles).isEqualTo(1)
        assertThat(events).containsExactly("mini-player:toggle")

        composeRule.onNodeWithContentDescription("Stop and clear queue").performClick()
        assertThat(controller.stops).isEqualTo(0)
        composeRule.onNodeWithText("Stop and clear queue").performClick()
        assertThat(controller.stops).isEqualTo(1)
        // STOP is not a logged mini-player transport event.
        assertThat(events).containsExactly("mini-player:toggle")
    }
}

/** T8C-04: a visible Lyrics button needs a host that can show lyrics. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class ContextualLyricsValidationTest {

    private fun decode(text: String) = StyleDecoder.decode(text.trimIndent())

    @Test
    fun lyricsButtonWithHiddenLyricsBlockRejectsAtIndexedPath() {
        val json = """
            {
              "schemaVersion": 3,
              "id": "lyrics-without-host",
              "name": "Lyrics without host",
              "app": {}, "home": {}, "pages": {}, "navigation": {},
              "nowPlaying": {
                "expanded": {
                  "portrait": {
                    "blocks": [
                      {"kind": "ARTWORK", "visible": true},
                      {"kind": "LYRICS", "visible": false},
                      {"kind": "PROGRESS", "visible": true},
                      {"kind": "CONTROLS", "visible": true}
                    ],
                    "buttons": [
                      {"action": "PLAY_PAUSE"},
                      {"action": "OPEN_LYRICS"}
                    ]
                  }
                }
              }
            }
        """

        val result = decode(json)

        assertThat(result).isInstanceOf(StyleDecodeResult.Rejected::class.java)
        val paths = (result as StyleDecodeResult.Rejected).errors.map { it.path }
        assertThat(paths)
            .contains("nowPlaying.expanded.portrait.buttons[1].action")
    }

    @Test
    fun lyricsButtonWithHiddenArtworkRejectsAtIndexedPath() {
        val json = """
            {
              "schemaVersion": 3,
              "id": "lyrics-without-art",
              "name": "Lyrics without art",
              "app": {}, "home": {}, "pages": {}, "navigation": {},
              "nowPlaying": {
                "expanded": {
                  "portrait": {
                    "blocks": [
                      {"kind": "ARTWORK", "visible": false},
                      {"kind": "LYRICS", "visible": true},
                      {"kind": "PROGRESS", "visible": true},
                      {"kind": "CONTROLS", "visible": true}
                    ],
                    "buttons": [
                      {"action": "PLAY_PAUSE"},
                      {"action": "OPEN_LYRICS"}
                    ]
                  }
                }
              }
            }
        """

        val result = decode(json)

        assertThat(result).isInstanceOf(StyleDecodeResult.Rejected::class.java)
        assertThat((result as StyleDecodeResult.Rejected).errors.map { it.path })
            .contains("nowPlaying.expanded.portrait.buttons[1].action")
    }

    @Test
    fun lyricsButtonInCompactRejectsAtIndexedPath() {
        val json = """
            {
              "schemaVersion": 3,
              "id": "compact-lyrics",
              "name": "Compact lyrics",
              "app": {}, "home": {}, "pages": {}, "navigation": {},
              "nowPlaying": {
                "compact": {
                  "buttons": [
                    {"action": "PLAY_PAUSE"},
                    {"action": "OPEN_LYRICS"}
                  ]
                }
              }
            }
        """

        val result = decode(json)

        assertThat(result).isInstanceOf(StyleDecodeResult.Rejected::class.java)
        assertThat((result as StyleDecodeResult.Rejected).errors.map { it.path })
            .contains("nowPlaying.compact.buttons[1].action")
    }
}

/** T8D-01: resolved progress colours follow the active colour scheme. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProgressColourResolutionTest {

    private fun documents(): List<StyleApp> = listOf(
        StyleApp(),
        StyleApp(colorSource = ColorSource.SEED, seedColor = "#FF3366"),
        StyleApp(colorSource = ColorSource.SEED, seedColor = "#0066FF"),
        StyleApp(darkMode = DarkMode.LIGHT),
        StyleApp(darkMode = DarkMode.DARK),
        // The AMOLED mapping keeps the progress roles but flattens the base
        // surfaces, so the roles must still come from the one derivation.
        StyleApp(darkMode = DarkMode.BLACK),
    )

    private fun progressOf(tokens: StyleTokens) = listOf(
        tokens.nowPlaying.compact.progress,
        tokens.nowPlaying.expanded.portrait.progress,
        tokens.nowPlaying.expanded.landscape.progress,
    )

    @Test
    fun everyPlayerProgressUsesTheActiveColourRoles() {
        for (app in documents()) {
            val tokens = StyleTokenResolver.resolve(
                StyleDocument(id = "x", name = "X", app = app),
            )
            for (progress in progressOf(tokens)) {
                assertThat(progress.trackColor).isEqualTo(tokens.colors.progressTrack)
                assertThat(progress.activeColor).isEqualTo(tokens.colors.progressActive)
            }
        }
    }

    @Test
    fun aSuppliedDarkDynamicSchemeSuppliesEveryPlayerProgressRole() {
        val tokens = StyleTokenResolver.resolve(
            StyleDocument(id = "x", name = "X", app = StyleApp(colorSource = ColorSource.SYSTEM)),
            ColorEnvironment(
                apiLevel = 34,
                systemDark = true,
                dynamicSchemes = SystemDynamicSchemes(dark = suppliedDarkScheme),
            ),
        )

        // These roles are in no derived palette, so a default-token or palette
        // regression cannot pass this case.
        assertThat(suppliedDarkScheme.progressActive)
            .isNotEqualTo(DefaultStyleTokens.colors.progressActive)
        assertThat(suppliedDarkScheme.progressTrack)
            .isNotEqualTo(DefaultStyleTokens.colors.progressTrack)
        assertThat(tokens.colors.progressTrack).isEqualTo(suppliedDarkScheme.progressTrack)
        assertThat(tokens.colors.progressActive).isEqualTo(suppliedDarkScheme.progressActive)
        for (progress in progressOf(tokens)) {
            assertThat(progress.trackColor).isEqualTo(tokens.colors.progressTrack)
            assertThat(progress.activeColor).isEqualTo(tokens.colors.progressActive)
            assertThat(progress.trackColor).isEqualTo(suppliedDarkScheme.progressTrack)
            assertThat(progress.activeColor).isEqualTo(suppliedDarkScheme.progressActive)
        }
    }

    @Test
    fun aSuppliedLightDynamicSchemeSuppliesEveryPlayerProgressRole() {
        val tokens = StyleTokenResolver.resolve(
            StyleDocument(id = "x", name = "X", app = StyleApp(colorSource = ColorSource.SYSTEM)),
            ColorEnvironment(
                apiLevel = 34,
                systemDark = false,
                dynamicSchemes = SystemDynamicSchemes(light = suppliedLightScheme),
            ),
        )

        assertThat(tokens.colors.progressTrack).isEqualTo(suppliedLightScheme.progressTrack)
        assertThat(tokens.colors.progressActive).isEqualTo(suppliedLightScheme.progressActive)
        for (progress in progressOf(tokens)) {
            assertThat(progress.trackColor).isEqualTo(tokens.colors.progressTrack)
            assertThat(progress.activeColor).isEqualTo(tokens.colors.progressActive)
            assertThat(progress.trackColor).isEqualTo(suppliedLightScheme.progressTrack)
            assertThat(progress.activeColor).isEqualTo(suppliedLightScheme.progressActive)
        }
    }
}

/** T8D-03: expanded hairline geometry, slider target and progress-semantics parity. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExpandedHairlineProgressTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun hairlineTokens(heightDp: Float) = customTokens(
        expandedProgress = StyleProgress(
            appearance = ProgressAppearance.HAIRLINE,
            heightDp = heightDp,
        ),
    )

    @Test
    fun theExpandedHairlinePaintsItsResolvedHeightAndFraction() {
        var tokens by mutableStateOf(hairlineTokens(1f))
        var state by mutableStateOf(playingState(positionMs = 50_000L, durationMs = 200_000L))
        setExpandedStateful(composeRule, tokens = { tokens }, state = { state })
        val density = composeRule.density.density

        for (heightDp in listOf(1f, 2f, 12f)) {
            // Resolution clamps a hairline into 1..8 dp, so 12 dp is asserted
            // through the resolved value, not the document value.
            val resolved = hairlineTokens(heightDp).nowPlaying.expanded.portrait.progress
            for (fraction in listOf(0.25f, 0.5f, 1f)) {
                composeRule.runOnIdle {
                    tokens = hairlineTokens(heightDp)
                    state = playingState(
                        positionMs = (200_000L * fraction).toLong(),
                        durationMs = 200_000L,
                    )
                }
                composeRule.waitForIdle()

                val frame = composeRule.captureFrame(composeRule.activity)
                val bounds = composeRule
                    .onNodeWithTag("now-playing-progress-hairline", useUnmergedTree = true)
                    .fetchSemanticsNode().boundsInRoot
                assertWithMessage("node height for ${heightDp}dp hairline")
                    .that(bounds.height)
                    .isWithin(0.5f).of(resolved.heightDp.value * density)

                // Painted, not just laid out: the active colour fills the whole
                // node height at 10% of its width (inside every tested fraction).
                val paintedHeight = paintedRun(
                    frame,
                    bounds.left.toInt() + 2,
                    bounds.top.toInt(),
                    0,
                    1,
                    resolved.activeColor,
                )
                assertWithMessage("painted height for ${heightDp}dp hairline")
                    .that(paintedHeight)
                    .isEqualTo((resolved.heightDp.value * density).roundToInt())

                val paintedWidth = paintedRun(
                    frame,
                    bounds.left.toInt(),
                    (bounds.top + bounds.height / 2).toInt(),
                    1,
                    0,
                    resolved.activeColor,
                )
                assertWithMessage("painted fraction $fraction at ${heightDp}dp")
                    .that(abs(paintedWidth - bounds.width * fraction)).isAtMost(1f)
            }
        }
    }

    @Test
    fun seekingStillWorksAfterTheHeightChanges() {
        val seeks = mutableListOf<Long>()
        var tokens by mutableStateOf(
            customTokens(expandedProgress = StyleProgress(heightDp = 4f)),
        )
        setExpandedStateful(composeRule, tokens = { tokens }, onSeek = { seeks += it })

        for (heightDp in listOf(64f, 1f)) {
            composeRule.runOnIdle {
                tokens = customTokens(expandedProgress = StyleProgress(heightDp = heightDp))
            }
            composeRule.waitForIdle()

            val slider = composeRule.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            )
            slider.performTouchInput { down(pointerId = 0, position = center) }
            slider.performTouchInput { moveBy(pointerId = 0, delta = Offset(width * 0.3f, 0f)) }
            composeRule.waitForIdle()
            val held = slider.fetchSemanticsNode()
                .config[SemanticsProperties.ProgressBarRangeInfo].current
            slider.performTouchInput { up(pointerId = 0) }
            composeRule.waitForIdle()

            assertWithMessage("seeks released at ${heightDp}dp")
                .that(seeks).hasSize(1)
            assertThat(seeks.single()).isEqualTo(held.toLong())
            seeks.clear()
        }
    }

    @Test
    fun theSliderTouchTargetDoesNotShrinkWithTheTrackHeight() {
        var tokens by mutableStateOf(
            customTokens(expandedProgress = StyleProgress(heightDp = 1f)),
        )
        setExpandedStateful(composeRule, tokens = { tokens })
        val targetHeights = mutableListOf<Float>()

        for (heightDp in listOf(1f, 4f, 64f)) {
            composeRule.runOnIdle {
                tokens = customTokens(expandedProgress = StyleProgress(heightDp = heightDp))
            }
            composeRule.waitForIdle()

            // Measured on the merged Slider node that carries the range info:
            // the interactive target, not the 1/4/64 dp track inside it.
            val bounds = composeRule.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            ).fetchSemanticsNode().boundsInRoot
            assertWithMessage("touch target width at ${heightDp}dp")
                .that(bounds.width).isAtLeast(48f)
            // T8F1-004 decision (2026-11-30): 44 dp is Material3's own Slider
            // box and is accepted as the platform default. The invariant this
            // test guards is "a thin track never shrinks the target", not a
            // 48 dp claim: a real 48 dp layout would move the approved
            // now_playing_portrait golden (style-nowplaying.md §4.8).
            assertWithMessage("touch target height at ${heightDp}dp (accepted 44 dp Slider box)")
                .that(bounds.height).isAtLeast(44f)
            targetHeights += bounds.height
        }

        // A 1 dp and 4 dp track both keep Material3's 44 dp box; a 64 dp track
        // grows the target with it. Only the shrink case would be a defect.
        assertWithMessage("the target must not shrink with the track")
            .that(targetHeights).containsExactly(44f, 44f, 64f).inOrder()
    }

    @Test
    fun theExpandedHairlinePublishesItsRangeInfo() {
        setExpanded(
            composeRule,
            customTokens(
                expandedProgress = StyleProgress(
                    appearance = ProgressAppearance.HAIRLINE,
                    heightDp = 2f,
                ),
            ),
            state = playingState(positionMs = 50_000L, durationMs = 200_000L),
        )

        val rangeInfos = composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .fetchSemanticsNodes()

        assertThat(rangeInfos).hasSize(1)
        val info = rangeInfos.single().config[SemanticsProperties.ProgressBarRangeInfo]
        assertThat(info.range).isEqualTo(0f..1f)
        assertThat(info.current).isWithin(0.001f).of(0.25f)
    }
}

/** T8D-02: compact progress is hairline-only and label-free, and says so at decode. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CompactProgressContractTest {

    @Test
    fun compactSliderRejects() {
        val json = """
            {
              "schemaVersion": 3,
              "id": "compact-slider",
              "name": "Compact slider",
              "app": {}, "home": {}, "pages": {}, "navigation": {},
              "nowPlaying": { "compact": { "progress": { "appearance": "SLIDER", "heightDp": 32 } } }
            }
        """
        val result = StyleDecoder.decode(json.trimIndent())

        assertThat(result).isInstanceOf(StyleDecodeResult.Rejected::class.java)
        assertThat((result as StyleDecodeResult.Rejected).errors.map { it.path })
            .contains("nowPlaying.compact.progress.appearance")
    }

    @Test
    fun compactRemainingTimeRejects() {
        val json = """
            {
              "schemaVersion": 3,
              "id": "compact-remaining",
              "name": "Compact remaining",
              "app": {}, "home": {}, "pages": {}, "navigation": {},
              "nowPlaying": { "compact": { "progress": { "showRemainingTime": true } } }
            }
        """
        val result = StyleDecoder.decode(json.trimIndent())

        assertThat(result).isInstanceOf(StyleDecodeResult.Rejected::class.java)
        assertThat((result as StyleDecodeResult.Rejected).errors.map { it.path })
            .contains("nowPlaying.compact.progress.showRemainingTime")
    }
}

/** T8D-04: labels stay inside the duration, like the visual fraction. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class ExpandedLabelBoundsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun anOverDurationPositionShowsTheDurationAsElapsed() {
        setExpanded(
            composeRule,
            customTokens(),
            state = playingState(positionMs = 250_000L, durationMs = 200_000L),
        )

        composeRule.onNodeWithText("3:20").assertExists()
        composeRule.onAllNodesWithText("4:10").assertCountEquals(0)
    }

    @Test
    fun aNegativePositionClampsBothLabels() {
        setExpanded(
            composeRule,
            customTokens(),
            state = playingState(positionMs = -10_000L, durationMs = 200_000L),
        )

        composeRule.onNodeWithText("0:00").assertExists()
        composeRule.onNodeWithText("3:20").assertExists()
        composeRule.onAllNodesWithText("3:30").assertCountEquals(0)
    }

    @Test
    fun aZeroPositionShowsZeroElapsedAndTheFullDurationRemaining() {
        setExpanded(
            composeRule,
            customTokens(),
            state = playingState(positionMs = 0L, durationMs = 200_000L),
        )

        composeRule.onNodeWithText("0:00").assertExists()
        composeRule.onNodeWithText("3:20").assertExists()
    }

    @Test
    fun anOrdinaryInRangePositionShowsBothLabels() {
        setExpanded(
            composeRule,
            customTokens(),
            state = playingState(positionMs = 61_000L, durationMs = 200_000L),
        )

        composeRule.onNodeWithText("1:01").assertExists()
        composeRule.onNodeWithText("2:19").assertExists()
    }

    @Test
    fun theExactDurationShowsFullElapsedAndZeroRemaining() {
        setExpanded(
            composeRule,
            customTokens(),
            state = playingState(positionMs = 200_000L, durationMs = 200_000L),
        )

        composeRule.onNodeWithText("3:20").assertExists()
        composeRule.onNodeWithText("0:00").assertExists()
        composeRule.onAllNodesWithText("6:40").assertCountEquals(0)
    }

    @Test
    fun remainingTimeOffHidesOnlyTheRemainingLabel() {
        setExpanded(
            composeRule,
            customTokens(
                expandedProgress = StyleProgress(showRemainingTime = false),
            ),
            state = playingState(positionMs = 61_000L, durationMs = 200_000L),
        )

        composeRule.onNodeWithText("1:01").assertExists()
        // The computed remaining string must be absent, not merely one node of it.
        composeRule.onAllNodesWithText("2:19").assertCountEquals(0)
    }

    @Test
    fun anUnknownDurationKeepsElapsedAndNeverShowsNegativeRemaining() {
        setExpanded(
            composeRule,
            customTokens(),
            state = playingState(positionMs = 61_000L, durationMs = null),
        )

        // `durationMs = null` resolves to a zero duration: the elapsed label
        // keeps the live position and remaining floors at 0:00.
        composeRule.onNodeWithText("1:01").assertExists()
        composeRule.onNodeWithText("0:00").assertExists()
        composeRule.onAllNodesWithText("-1:01").assertCountEquals(0)
    }

    @Test
    fun theHairlineLabelsAgreeWithThePaintedFraction() {
        val hairline = customTokens(
            expandedProgress = StyleProgress(
                appearance = ProgressAppearance.HAIRLINE,
                heightDp = 2f,
                showRemainingTime = true,
            ),
        )
        var state by mutableStateOf(playingState(positionMs = 50_000L, durationMs = 200_000L))
        setExpandedStateful(composeRule, tokens = { hairline }, state = { state })

        for (fraction in listOf(0.25f, 0.5f, 1f)) {
            composeRule.runOnIdle {
                state = playingState(
                    positionMs = (200_000L * fraction).toLong(),
                    durationMs = 200_000L,
                )
            }
            composeRule.waitForIdle()
            val elapsed = formatLabel((200_000L * fraction).toLong())
            val remaining = formatLabel((200_000L * (1f - fraction)).toLong())
            // At 50% both labels carry the same string, so count nodes instead
            // of requiring exactly one.
            assertThat(composeRule.onAllNodesWithText(elapsed).fetchSemanticsNodes()).isNotEmpty()
            assertThat(composeRule.onAllNodesWithText(remaining).fetchSemanticsNodes()).isNotEmpty()
        }
    }

    @Test
    fun theLabelStyleIsTheResolvedCaptionAndAChangedFamilyStillRenders() {
        val monospace = StyleTokenResolver.resolve(
            StyleDocument(
                id = "font",
                name = "Font",
                app = StyleApp(fontFamilies = StyleFontFamilies(body = "monospace")),
            ),
        )

        assertThat(monospace.typography.caption.fontFamily).isEqualTo(FontFamily.Monospace)
        assertThat(monospace.nowPlaying.expanded.portrait.progress.labelStyle)
            .isEqualTo(monospace.typography.caption)
        assertThat(monospace.nowPlaying.compact.progress.labelStyle)
            .isEqualTo(monospace.typography.caption)

        setExpanded(
            composeRule,
            monospace,
            state = playingState(positionMs = 61_000L, durationMs = 200_000L),
        )
        composeRule.onNodeWithText("1:01").assertExists()
        composeRule.onNodeWithText("2:19").assertExists()

        // Robolectric has no real font metrics for a non-default family, so this
        // proves the labels still compose on one row; it is not a pixel claim.
        val elapsed = composeRule.onNodeWithText("1:01").fetchSemanticsNode().boundsInRoot
        val remaining = composeRule.onNodeWithText("2:19").fetchSemanticsNode().boundsInRoot
        assertThat(elapsed.top).isWithin(1f).of(remaining.top)
        assertThat(remaining.left).isGreaterThan(elapsed.right)
    }
}

/** The renderer's own `%d:%02d` label form, so a test never re-derives a policy. */
private fun formatLabel(ms: Long): String {
    val seconds = ms / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

/** T8D-03: the resolved slider height reaches the rendered track. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class SliderHeightRenderTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun theResolvedHeightDrivesTheTrackGeometry() {
        var tokens by mutableStateOf(
            customTokens(expandedProgress = StyleProgress(heightDp = 4f)),
        )
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens) {
                NowPlayingScreen(
                    state = playingState(),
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

        fun trackHeightDp(): Float = composeRule
            .onNodeWithTag("now-playing-progress-track", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.height

        assertThat(trackHeightDp()).isWithin(0.5f).of(4f)

        composeRule.runOnIdle {
            tokens = customTokens(expandedProgress = StyleProgress(heightDp = 64f))
        }
        composeRule.waitForIdle()
        assertThat(trackHeightDp()).isWithin(0.5f).of(64f)

        // The 0..64 decoder range still clamps a zero slider height to 1 dp.
        composeRule.runOnIdle {
            tokens = customTokens(expandedProgress = StyleProgress(heightDp = 0f))
        }
        composeRule.waitForIdle()
        assertThat(trackHeightDp()).isWithin(0.5f).of(1f)
    }
}

/** T8D-05: an appearance change cancels the in-flight scrub. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class ScrubAppearanceChangeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun switchingToHairlineMidDragDropsTheScrub() {
        val sliderTokens = customTokens(
            expandedProgress = StyleProgress(appearance = ProgressAppearance.SLIDER, heightDp = 4f),
        )
        val hairlineTokens = customTokens(
            expandedProgress = StyleProgress(
                appearance = ProgressAppearance.HAIRLINE,
                heightDp = 4f,
            ),
        )
        val seeks = mutableListOf<Long>()
        var tokens by mutableStateOf(sliderTokens)
        var state by mutableStateOf(playingState(positionMs = 50_000L, durationMs = 200_000L))
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens) {
                NowPlayingScreen(
                    state = state,
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onSeek = { seeks += it },
                    onToggleShuffle = {},
                    onCycleRepeat = {},
                    onCollapse = {},
                    onOpenQueue = {},
                    onOpenLibrary = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .performTouchInput {
                down(center)
                moveBy(Offset(width * 0.4f, 0f))
            }
        composeRule.runOnIdle { tokens = hairlineTokens }
        composeRule.waitForIdle()
        composeRule.runOnIdle { state = playingState(positionMs = 50_000L, durationMs = 200_000L) }
        composeRule.waitForIdle()

        // The stale drag value must not drive the hairline or the elapsed label.
        composeRule.onNodeWithText("0:50").assertExists()
        assertThat(seeks).isEmpty()
    }

    @Test
    fun aReleaseDispatchesExactlyOneSeekWithTheHeldValue() {
        val seeks = mutableListOf<Long>()
        var tokens by mutableStateOf(
            customTokens(
                expandedProgress = StyleProgress(
                    appearance = ProgressAppearance.SLIDER,
                    heightDp = 4f,
                    showRemainingTime = true,
                ),
            ),
        )
        var state by mutableStateOf(playingState(positionMs = 50_000L, durationMs = 200_000L))
        setExpandedStateful(composeRule, tokens = { tokens }, state = { state }, onSeek = { seeks += it })

        val slider = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
        )
        slider.performTouchInput { down(pointerId = 0, position = center) }
        slider.performTouchInput { moveBy(pointerId = 0, delta = Offset(width * 0.3f, 0f)) }
        composeRule.waitForIdle()
        val held = slider.fetchSemanticsNode()
            .config[SemanticsProperties.ProgressBarRangeInfo].current
        slider.performTouchInput { up(pointerId = 0) }
        composeRule.waitForIdle()

        assertThat(seeks).hasSize(1)
        assertThat(seeks.single()).isEqualTo(held.toLong())

        // After the release the labels and the slider follow the live state, not
        // the released drag value.
        composeRule.runOnIdle {
            state = playingState(positionMs = 120_000L, durationMs = 200_000L)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2:00").assertExists()
        composeRule.onNodeWithText("1:20").assertExists()
        assertThat(
            slider.fetchSemanticsNode()
                .config[SemanticsProperties.ProgressBarRangeInfo].current,
        ).isWithin(0.5f).of(120_000f)
    }

    @Test
    fun losingTheSeekCapabilityMidDragDiscardsTheScrub() {
        val seeks = mutableListOf<Long>()
        var tokens by mutableStateOf(
            customTokens(
                expandedProgress = StyleProgress(appearance = ProgressAppearance.SLIDER, heightDp = 4f),
            ),
        )
        var state by mutableStateOf(playingState(positionMs = 50_000L, durationMs = 200_000L))
        setExpandedStateful(composeRule, tokens = { tokens }, state = { state }, onSeek = { seeks += it })

        val slider = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
        )
        slider.performTouchInput { down(pointerId = 0, position = center) }
        slider.performTouchInput { moveBy(pointerId = 0, delta = Offset(width * 0.3f, 0f)) }
        composeRule.waitForIdle()
        val held = slider.fetchSemanticsNode()
            .config[SemanticsProperties.ProgressBarRangeInfo].current

        // `canSeek` is `duration > 0`, so an unknown duration removes it mid-drag.
        composeRule.runOnIdle {
            state = playingState(positionMs = 50_000L, durationMs = null)
        }
        composeRule.waitForIdle()
        slider.performTouchInput { up(pointerId = 0) }
        composeRule.waitForIdle()

        assertThat(seeks).isEmpty()
        composeRule.onNodeWithText("0:50").assertExists()
        assertThat(
            slider.fetchSemanticsNode()
                .config[SemanticsProperties.ProgressBarRangeInfo].current,
        ).isNotEqualTo(held)
    }

    @Test
    fun aQueueItemChangeMidDragDiscardsTheScrub() {
        val seeks = mutableListOf<Long>()
        var tokens by mutableStateOf(
            customTokens(
                expandedProgress = StyleProgress(appearance = ProgressAppearance.SLIDER, heightDp = 4f),
            ),
        )
        var state by mutableStateOf(playingState(positionMs = 50_000L, durationMs = 200_000L))
        setExpandedStateful(composeRule, tokens = { tokens }, state = { state }, onSeek = { seeks += it })

        val slider = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
        )
        slider.performTouchInput { down(pointerId = 0, position = center) }
        slider.performTouchInput { moveBy(pointerId = 0, delta = Offset(width * 0.3f, 0f)) }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            state = playingState(positionMs = 30_000L, durationMs = 200_000L, queueItemId = 9)
        }
        composeRule.waitForIdle()
        slider.performTouchInput { up(pointerId = 0) }
        composeRule.waitForIdle()

        assertThat(seeks).isEmpty()
        composeRule.onNodeWithText("0:30").assertExists()
        assertThat(
            slider.fetchSemanticsNode()
                .config[SemanticsProperties.ProgressBarRangeInfo].current,
        ).isWithin(0.5f).of(30_000f)
    }
}

/** T8C-05: slot geometry through the production component. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SlotSizeRenderingTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /**
     * Paints the window and crops the named node, so a painted container is
     * measurable even where semantics bounds follow the touch-target minimum.
     */
    private fun captureBounds(bounds: androidx.compose.ui.geometry.Rect): Bitmap {
        val root = composeRule.onRoot().fetchSemanticsNode()
        val frame = Bitmap.createBitmap(root.size.width, root.size.height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread {
            composeRule.activity.window.decorView.draw(Canvas(frame))
        }
        return Bitmap.createBitmap(
            frame,
            bounds.left.toInt(),
            bounds.top.toInt(),
            bounds.width.toInt(),
            bounds.height.toInt(),
        )
    }

    @Test
    fun resolvedSizesPaintExactlyInWidthAndHeight() {
        composeRule.setContent {
            OmnisonicTheme {
                NowPlayingButtonSlots(
                    buttons = listOf(
                        ResolvedControlButton(
                            PlayerAction.PREVIOUS,
                            ControlButtonStyle.FILLED,
                            40.dp,
                        ),
                        ResolvedControlButton(
                            PlayerAction.NEXT,
                            ControlButtonStyle.FILLED,
                            48.dp,
                        ),
                        ResolvedControlButton(
                            PlayerAction.SHUFFLE,
                            ControlButtonStyle.FILLED,
                            64.dp,
                        ),
                    ),
                    onAction = {},
                    overflowActions = emptyList(),
                )
            }
        }
        composeRule.waitForIdle()

        // Measured on the merged slot container: the label belongs to the icon in
        // the unmerged tree, while the merged node is the sized slot itself.
        fun bounds(label: String) = composeRule
            .onNodeWithContentDescription(label)
            .fetchSemanticsNode().boundsInRoot

        val small = bounds("Previous")
        val medium = bounds("Next")
        val large = bounds("Shuffle")

        assertThat(small.width).isWithin(0.5f).of(40f)
        assertThat(small.height).isWithin(0.5f).of(40f)
        assertThat(medium.width).isWithin(0.5f).of(48f)
        assertThat(medium.height).isWithin(0.5f).of(48f)
        assertThat(large.width).isWithin(0.5f).of(64f)
        assertThat(large.height).isWithin(0.5f).of(64f)

        // The painted FILLED container is exactly the resolved size too, not a
        // 48 dp minimum: its leading non-background run is the whole container.
        val root = composeRule.onRoot().fetchSemanticsNode()
        val frame = Bitmap.createBitmap(root.size.width, root.size.height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread {
            composeRule.activity.window.decorView.draw(Canvas(frame))
        }
        val background = frame.getPixel(0, 0)
        fun paintedWidth(bounds: androidx.compose.ui.geometry.Rect): Int {
            val row = (bounds.top + bounds.height / 2).toInt()
            var run = 0
            var x = bounds.left.toInt()
            while (x < bounds.right.toInt() && frame.getPixel(x, row) != background) {
                run += 1
                x += 1
            }
            return run
        }
        assertThat(paintedWidth(small)).isEqualTo(40)
        assertThat(paintedWidth(medium)).isEqualTo(48)
        assertThat(paintedWidth(large)).isEqualTo(64)
    }

    @Test
    fun allFourButtonStylesPaintDistinctContainers() {
        val styles = ControlButtonStyle.entries
        composeRule.setContent {
            OmnisonicTheme {
                NowPlayingButtonSlots(
                    buttons = styles.map { style ->
                        ResolvedControlButton(PlayerAction.PLAY_PAUSE, style, 48.dp)
                    },
                    onAction = {},
                    overflowActions = emptyList(),
                )
            }
        }
        composeRule.waitForIdle()

        // Same action and same size in every slot, so any pixel difference is a
        // different container branch (DEFAULT, FILLED, OUTLINED, TEXT).
        val nodes = composeRule
            .onAllNodesWithContentDescription("Play or pause")
            .fetchSemanticsNodes()
        assertThat(nodes).hasSize(styles.size)
        val painted = nodes.map { captureBounds(it.boundsInRoot) }

        for (first in painted.indices) {
            for (second in first + 1 until painted.size) {
                assertThat(differingPixels(painted[first], painted[second])).isGreaterThan(0)
            }
        }
        val filled = styles.indexOf(ControlButtonStyle.FILLED)
        val default = styles.indexOf(ControlButtonStyle.DEFAULT)
        val outlined = styles.indexOf(ControlButtonStyle.OUTLINED)
        // The filled disc covers far more than an icon-only slot; the outlined
        // ring still differs from both.
        assertThat(differingPixels(painted[filled], painted[default])).isGreaterThan(200)
        assertThat(differingPixels(painted[outlined], painted[default])).isGreaterThan(0)
        assertThat(differingPixels(painted[outlined], painted[filled])).isGreaterThan(0)
    }

    @Test
    fun dismissingTheStopConfirmationDispatchesNothingAndReopens() {
        val dispatched = mutableListOf<PlayerAction>()
        composeRule.setContent {
            OmnisonicTheme {
                NowPlayingButtonSlots(
                    buttons = listOf(
                        ResolvedControlButton(
                            PlayerAction.PLAY_PAUSE,
                            ControlButtonStyle.DEFAULT,
                            48.dp,
                        ),
                    ),
                    onAction = { dispatched += it },
                    overflowActions = listOf(PlayerAction.STOP, PlayerAction.SEEK_BACK_10),
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onNodeWithText("Stop and clear queue").performClick()
        composeRule.onAllNodesWithText("Cancel").assertCountEquals(1)

        // Back/outside reaches the dialog's onDismissRequest, which closes it
        // without dispatching the destructive command.
        val dialog = checkNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog())
        composeRule.runOnUiThread { dialog.dismiss() }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText("Cancel").assertCountEquals(0)
        assertThat(dispatched).isEmpty()

        // The overflow is still usable afterwards.
        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onNodeWithText("Seek back 10 seconds").performClick()
        assertThat(dispatched).containsExactly(PlayerAction.SEEK_BACK_10)
    }

    @Test
    fun overflowStopCancelThenReopenConfirmsOnce() {
        val dispatched = mutableListOf<PlayerAction>()
        composeRule.setContent {
            OmnisonicTheme {
                NowPlayingButtonSlots(
                    buttons = listOf(
                        ResolvedControlButton(
                            PlayerAction.PLAY_PAUSE,
                            ControlButtonStyle.DEFAULT,
                            48.dp,
                        ),
                    ),
                    onAction = { dispatched += it },
                    overflowActions = listOf(PlayerAction.STOP),
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onNodeWithText("Stop and clear queue").performClick()
        assertThat(dispatched).isEmpty()
        composeRule.onNodeWithText("Cancel").performClick()
        assertThat(dispatched).isEmpty()

        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onNodeWithText("Stop and clear queue").performClick()
        composeRule.onNodeWithText("Stop and clear queue").performClick()

        assertThat(dispatched).containsExactly(PlayerAction.STOP)
    }
}

/** T8C-05: compact vs expanded decode scope and repeated NONE. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerActionDecodeScopeTest {

    private fun decode(text: String) = StyleDecoder.decode(text.trimIndent())

    @Test
    fun repeatedNoneIsLegalInEveryComposition() {
        val json = """
            {
              "schemaVersion": 3,
              "id": "repeated-none",
              "name": "Repeated NONE",
              "app": {},
              "home": {},
              "pages": {},
              "navigation": {},
              "nowPlaying": {
                "compact": { "buttons": [
                  {"action": "NONE"}, {"action": "NONE"}, {"action": "PLAY_PAUSE"}
                ]},
                "expanded": {
                  "portrait": { "buttons": [
                    {"action": "NONE"}, {"action": "PLAY_PAUSE"}, {"action": "NONE"}
                  ]},
                  "landscape": { "buttons": [
                    {"action": "NONE"}, {"action": "PLAY_PAUSE"}, {"action": "NONE"}
                  ]}
                }
              }
            }
        """

        assertThat(decode(json)).isInstanceOf(StyleDecodeResult.Decoded::class.java)
    }

    @Test
    fun crossCompositionReuseOfOneActionIsLegal() {
        val json = """
            {
              "schemaVersion": 3,
              "id": "cross-scope",
              "name": "Cross scope",
              "app": {},
              "home": {},
              "pages": {},
              "navigation": {},
              "nowPlaying": {
                "expanded": {
                  "portrait": { "buttons": [{"action": "PLAY_PAUSE"}, {"action": "NEXT"}] },
                  "landscape": { "buttons": [{"action": "PLAY_PAUSE"}, {"action": "NEXT"}] }
                }
              }
            }
        """

        assertThat(decode(json)).isInstanceOf(StyleDecodeResult.Decoded::class.java)
    }

    @Test
    fun duplicateActionRejectsInLandscapeAtItsIndexedPath() {
        val json = """
            {
              "schemaVersion": 3,
              "id": "duplicate-landscape",
              "name": "Duplicate landscape",
              "app": {}, "home": {}, "pages": {}, "navigation": {},
              "nowPlaying": {
                "expanded": {
                  "landscape": { "buttons": [
                    {"action": "PLAY_PAUSE"}, {"action": "NEXT"}, {"action": "NEXT"}
                  ]}
                }
              }
            }
        """

        val result = decode(json)

        assertThat(result).isInstanceOf(StyleDecodeResult.Rejected::class.java)
        assertThat((result as StyleDecodeResult.Rejected).errors.map { it.path })
            .contains("nowPlaying.expanded.landscape.buttons[2].action")
    }

    @Test
    fun unsupportedActionRejectsInPortraitAtItsIndexedPath() {
        val json = """
            {
              "schemaVersion": 3,
              "id": "unsupported-portrait",
              "name": "Unsupported portrait",
              "app": {}, "home": {}, "pages": {}, "navigation": {},
              "nowPlaying": {
                "expanded": {
                  "portrait": { "buttons": [
                    {"action": "PLAY_PAUSE"}, {"action": "FAVORITE"}
                  ]}
                }
              }
            }
        """

        val result = decode(json)

        assertThat(result).isInstanceOf(StyleDecodeResult.Rejected::class.java)
        assertThat((result as StyleDecodeResult.Rejected).errors.map { it.path })
            .contains("nowPlaying.expanded.portrait.buttons[1].action")
    }
}

/** T8D-02: the accepted compact hairline paints its resolved height and fraction. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompactProgressGeometryTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val trackColor = Color(0xFF00FF00)
    private val activeColor = Color(0xFFFF00FF)

    private fun tokens(heightDp: Float) = customTokens(
        compactProgress = StyleProgress(
            appearance = ProgressAppearance.HAIRLINE,
            heightDp = heightDp,
        ),
        trackColor = trackColor,
        activeColor = activeColor,
    )

    @Test
    fun theCompactHairlinePaintsItsResolvedHeightAndFraction() {
        var tokens by mutableStateOf(tokens(1f))
        setCompactBarStateful(
            composeRule,
            tokens = { tokens },
            state = { compactPlayingState(positionMs = 100_000L, durationMs = 200_000L) },
        )
        val density = composeRule.density.density

        for (heightDp in listOf(1f, 2f, 8f)) {
            composeRule.runOnIdle { tokens = tokens(heightDp) }
            composeRule.waitForIdle()

            val frame = composeRule.captureFrame(composeRule.activity)
            val bottom = hairlineBottomRow(frame, trackColor, activeColor)
            assertWithMessage("hairline bottom row at ${heightDp}dp").that(bottom).isAtLeast(0)

            // The bar is narrower than the window, so the painted run locates the
            // hairline horizontally; the height is read inside its inactive end.
            val start = hairlineStartX(frame, bottom, trackColor, activeColor)
            val total = hairlineTotalRun(frame, bottom, trackColor, activeColor)
            val paintedHeight = hairlineHeightPx(
                frame,
                start + (total * 0.9f).toInt(),
                bottom,
                trackColor,
                activeColor,
            )
            assertWithMessage("painted compact hairline height at ${heightDp}dp")
                .that(paintedHeight).isEqualTo((heightDp * density).roundToInt())

            val active = hairlineActiveRun(frame, bottom, trackColor, activeColor)
            assertWithMessage("painted active run at ${heightDp}dp")
                .that(abs(active - total * 0.5f)).isAtMost(1f)
        }
    }
}

/** T8D-01: the composed consumers paint the active scheme, and repaint live. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProgressColourRenderTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val seedTokens = StyleTokenResolver.resolve(
        StyleDocument(
            id = "seed",
            name = "Seed",
            app = StyleApp(colorSource = ColorSource.SEED, seedColor = "#FF3366"),
        ),
    )

    private val otherSeedTokens = StyleTokenResolver.resolve(
        StyleDocument(
            id = "seed2",
            name = "Seed 2",
            app = StyleApp(colorSource = ColorSource.SEED, seedColor = "#00FF66"),
        ),
    )

    @Test
    fun theExpandedSliderPaintsTheActiveSchemeAndRepaintsOnALiveChange() {
        var tokens by mutableStateOf(seedTokens)
        setExpandedStateful(
            composeRule,
            tokens = { tokens },
            state = { playingState(positionMs = 100_000L, durationMs = 200_000L) },
        )

        fun bounds(): Rect = composeRule
            .onNodeWithTag("now-playing-progress-track", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot

        // Sampled inside the 4 dp M3 track: 25% is the active run, 80% the
        // inactive run, and the 50% thumb gap sits between them.
        fun sample(frame: Bitmap): Pair<Int, Int> {
            val track = bounds()
            val y = (track.top + track.height / 2).toInt()
            return frame.getPixel((track.left + track.width * 0.25f).toInt(), y) to
                frame.getPixel((track.left + track.width * 0.8f).toInt(), y)
        }

        val seedProgress = seedTokens.nowPlaying.expanded.portrait.progress
        val seedSample = sample(composeRule.captureFrame(composeRule.activity))
        assertWithMessage("seed active pixel at 25% of the track")
            .that(paints(seedSample.first, seedProgress.activeColor)).isTrue()
        assertWithMessage("seed track pixel at 80% of the track")
            .that(paints(seedSample.second, seedProgress.trackColor)).isTrue()

        composeRule.runOnIdle { tokens = DefaultStyleTokens }
        composeRule.waitForIdle()
        val defaultSample = sample(composeRule.captureFrame(composeRule.activity))
        assertWithMessage("the default scheme does not paint the seed active role")
            .that(paints(defaultSample.first, seedProgress.activeColor)).isFalse()

        composeRule.runOnIdle { tokens = otherSeedTokens }
        composeRule.waitForIdle()
        val otherProgress = otherSeedTokens.nowPlaying.expanded.portrait.progress
        val otherSample = sample(composeRule.captureFrame(composeRule.activity))
        assertWithMessage("live change paints the other seed's active role")
            .that(paints(otherSample.first, otherProgress.activeColor)).isTrue()
        assertWithMessage("live change paints the other seed's track role")
            .that(paints(otherSample.second, otherProgress.trackColor)).isTrue()
        assertWithMessage("live change drops the first seed's active role")
            .that(paints(otherSample.first, seedProgress.activeColor)).isFalse()
    }

    @Test
    fun theCompactHairlinePaintsTheSuppliedDynamicSchemeRoles() {
        val supplied = StyleTokenResolver.resolve(
            StyleDocument(id = "dyn", name = "Dyn", app = StyleApp(colorSource = ColorSource.SYSTEM)),
            ColorEnvironment(
                apiLevel = 34,
                systemDark = true,
                dynamicSchemes = SystemDynamicSchemes(dark = suppliedDarkScheme),
            ),
        )
        var tokens by mutableStateOf(supplied)
        setCompactBarStateful(
            composeRule,
            tokens = { tokens },
            state = { compactPlayingState(positionMs = 100_000L, durationMs = 200_000L) },
        )

        val progress = supplied.nowPlaying.compact.progress
        val frame = composeRule.captureFrame(composeRule.activity)
        assertWithMessage("supplied active hairline pixels")
            .that(countPainted(frame, progress.activeColor)).isGreaterThan(0)
        assertWithMessage("supplied track hairline pixels")
            .that(countPainted(frame, progress.trackColor)).isGreaterThan(0)

        composeRule.runOnIdle { tokens = DefaultStyleTokens }
        composeRule.waitForIdle()
        val after = composeRule.captureFrame(composeRule.activity)
        assertWithMessage("supplied active role after the live change")
            .that(countPainted(after, progress.activeColor)).isEqualTo(0)
        assertWithMessage("supplied track role after the live change")
            .that(countPainted(after, progress.trackColor)).isEqualTo(0)
    }
}

/** One composed progress configuration in the T8D-06 matrix. */
private data class ProgressMatrixCase(
    val label: String,
    val tokens: StyleTokens,
    val state: NowPlayingUiState,
    val elapsed: String,
    val remaining: String?,
    val absent: String? = null,
    val pixels: Boolean = true,
    val fraction: Float = 0.5f,
)

private fun assertProgressMatrixCase(
    case: ProgressMatrixCase,
    landscape: Boolean,
    frame: () -> Bitmap,
    boundsOf: (String) -> Rect,
    density: Float,
) {
    val player = if (landscape) {
        case.tokens.nowPlaying.expanded.landscape
    } else {
        case.tokens.nowPlaying.expanded.portrait
    }
    val progress = player.progress
    val bitmap = frame()
    if (!case.pixels) return

    val tag = if (progress.appearance == ProgressAppearance.SLIDER) {
        "now-playing-progress-track"
    } else {
        "now-playing-progress-hairline"
    }
    val bounds = boundsOf(tag)
    val y = (bounds.top + bounds.height / 2).toInt()
    // Sample inside the painted active run and inside the remaining track.
    val activeAt = bounds.left + bounds.width * case.fraction * 0.5f
    val trackAt = bounds.left + bounds.width * (case.fraction + (1f - case.fraction) * 0.6f)
    val active = bitmap.getPixel(activeAt.toInt(), y)
    val track = bitmap.getPixel(trackAt.toInt(), y)
    assertWithMessage("${case.label}: active pixel")
        .that(paints(active, progress.activeColor)).isTrue()
    assertWithMessage("${case.label}: track pixel")
        .that(paints(track, progress.trackColor)).isTrue()
    assertWithMessage("${case.label}: resolved height")
        .that(bounds.height).isWithin(0.5f).of(progress.heightDp.value * density)

    if (progress.appearance == ProgressAppearance.HAIRLINE) {
        val run = paintedRun(bitmap, bounds.left.toInt(), y, 1, 0, progress.activeColor)
        assertWithMessage("${case.label}: painted fraction")
            .that(abs(run - bounds.width * case.fraction)).isAtMost(1f)
    }
}

private fun ComposeTestRule.assertLabelText(text: String, present: Boolean, label: String) {
    val count = onAllNodesWithText(text).fetchSemanticsNodes().size
    assertWithMessage("$label: '$text'")
        .that(count > 0).isEqualTo(present)
}

/** T8D-06: the non-default progress matrix through the real expanded consumer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProgressRenderingMatrixTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun cases(): List<ProgressMatrixCase> {
        val seed = StyleApp(colorSource = ColorSource.SEED, seedColor = "#FF3366")
        val supplied = StyleApp(colorSource = ColorSource.SYSTEM)
        val suppliedEnvironment = ColorEnvironment(
            apiLevel = 34,
            systemDark = true,
            dynamicSchemes = SystemDynamicSchemes(dark = suppliedDarkScheme),
        )
        fun at(position: Long, duration: Long? = 200_000L) =
            playingState(positionMs = position, durationMs = duration)
        fun hairline(heightDp: Float, remaining: Boolean = true) = StyleProgress(
            appearance = ProgressAppearance.HAIRLINE,
            heightDp = heightDp,
            showRemainingTime = remaining,
        )

        return listOf(
            ProgressMatrixCase("default slider 4dp", DefaultStyleTokens, at(100_000), "1:40", "1:40"),
            ProgressMatrixCase(
                "seed slider 12dp",
                schemeTokens(seed, portraitProgress = StyleProgress(heightDp = 12f)),
                at(100_000), "1:40", "1:40",
            ),
            ProgressMatrixCase(
                "supplied slider 64dp",
                schemeTokens(supplied, suppliedEnvironment, portraitProgress = StyleProgress(heightDp = 64f)),
                at(100_000), "1:40", "1:40",
            ),
            ProgressMatrixCase(
                "default hairline 1dp",
                schemeTokens(StyleApp(), portraitProgress = hairline(1f)),
                at(100_000), "1:40", "1:40",
            ),
            ProgressMatrixCase(
                "seed hairline 2dp",
                schemeTokens(seed, portraitProgress = hairline(2f)),
                at(100_000), "1:40", "1:40",
            ),
            ProgressMatrixCase(
                "supplied hairline 12dp clamps to 8",
                schemeTokens(supplied, suppliedEnvironment, portraitProgress = hairline(12f)),
                at(100_000), "1:40", "1:40",
            ),
            ProgressMatrixCase(
                "monospace body slider 4dp",
                schemeTokens(StyleApp(fontFamilies = StyleFontFamilies(body = "monospace"))),
                at(100_000), "1:40", "1:40",
            ),
            ProgressMatrixCase(
                "black hairline 8dp",
                schemeTokens(StyleApp(darkMode = DarkMode.BLACK), portraitProgress = hairline(8f)),
                at(100_000), "1:40", "1:40",
            ),
            ProgressMatrixCase(
                "seed hairline without remaining",
                schemeTokens(seed, portraitProgress = hairline(2f, remaining = false)),
                at(61_000), "1:01", null, absent = "2:19", fraction = 0.305f,
            ),
            ProgressMatrixCase(
                "zero position", schemeTokens(seed), at(0), "0:00", "3:20", pixels = false,
            ),
            ProgressMatrixCase(
                "exact duration", schemeTokens(seed), at(200_000), "3:20", "0:00", pixels = false,
            ),
            ProgressMatrixCase(
                "unknown duration", schemeTokens(seed), at(61_000, null), "1:01", "0:00", pixels = false,
            ),
            ProgressMatrixCase(
                "over-duration clamp", schemeTokens(seed), at(250_000), "3:20", "0:00", pixels = false,
            ),
        )
    }

    @Test
    fun theNonDefaultProgressMatrixPaintsAndLabelsThroughTheRealConsumer() {
        var tokens by mutableStateOf(DefaultStyleTokens)
        var state by mutableStateOf(playingState())
        setExpandedStateful(composeRule, tokens = { tokens }, state = { state })

        for (case in cases()) {
            composeRule.runOnIdle {
                tokens = case.tokens
                state = case.state
            }
            composeRule.waitForIdle()

            assertProgressMatrixCase(
                case = case,
                landscape = false,
                frame = { composeRule.captureFrame(composeRule.activity) },
                boundsOf = { tag ->
                    composeRule.onNodeWithTag(tag, useUnmergedTree = true)
                        .fetchSemanticsNode().boundsInRoot
                },
                density = composeRule.density.density,
            )
            composeRule.assertLabelText(case.elapsed, true, case.label)
            case.remaining?.let { composeRule.assertLabelText(it, true, case.label) }
            case.absent?.let { composeRule.assertLabelText(it, false, case.label) }
        }
    }
}

/** T8D-06: the landscape branch composes its own resolved progress configuration. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProgressRenderingLandscapeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theLandscapeBranchPaintsItsOwnProgressConfiguration() {
        val seed = StyleApp(colorSource = ColorSource.SEED, seedColor = "#FF3366")
        val supplied = StyleApp(colorSource = ColorSource.SYSTEM)
        val suppliedEnvironment = ColorEnvironment(
            apiLevel = 34,
            systemDark = true,
            dynamicSchemes = SystemDynamicSchemes(dark = suppliedDarkScheme),
        )
        fun at(position: Long, duration: Long? = 200_000L) =
            playingState(positionMs = position, durationMs = duration)
        fun hairline(heightDp: Float, remaining: Boolean = true) = StyleProgress(
            appearance = ProgressAppearance.HAIRLINE,
            heightDp = heightDp,
            showRemainingTime = remaining,
        )

        // The portrait configuration differs in every case, so a consumer that
        // read the portrait tokens in landscape would fail the assertions.
        val cases = listOf(
            ProgressMatrixCase(
                "landscape seed slider 6dp",
                schemeTokens(
                    seed,
                    portraitProgress = hairline(2f, remaining = false),
                    landscapeProgress = StyleProgress(heightDp = 6f, showRemainingTime = true),
                ),
                at(100_000), "1:40", "1:40",
            ),
            ProgressMatrixCase(
                "landscape seed hairline 3dp",
                schemeTokens(
                    seed,
                    portraitProgress = StyleProgress(heightDp = 64f),
                    landscapeProgress = hairline(3f),
                ),
                at(100_000), "1:40", "1:40",
            ),
            ProgressMatrixCase(
                "landscape supplied hairline 8dp",
                schemeTokens(
                    supplied,
                    suppliedEnvironment,
                    portraitProgress = StyleProgress(heightDp = 1f),
                    landscapeProgress = hairline(8f),
                ),
                at(100_000), "1:40", "1:40",
            ),
            ProgressMatrixCase(
                "landscape zero position",
                schemeTokens(seed),
                at(0), "0:00", "3:20", pixels = false,
            ),
            ProgressMatrixCase(
                "landscape unknown duration",
                schemeTokens(seed),
                at(61_000, null), "1:01", "0:00", pixels = false,
            ),
        )

        var tokens by mutableStateOf(DefaultStyleTokens)
        var state by mutableStateOf(playingState())
        setExpandedStateful(composeRule, tokens = { tokens }, state = { state })

        for (case in cases) {
            composeRule.runOnIdle {
                tokens = case.tokens
                state = case.state
            }
            composeRule.waitForIdle()

            assertProgressMatrixCase(
                case = case,
                landscape = true,
                frame = { composeRule.captureFrame(composeRule.activity) },
                boundsOf = { tag ->
                    composeRule.onNodeWithTag(tag, useUnmergedTree = true)
                        .fetchSemanticsNode().boundsInRoot
                },
                density = composeRule.density.density,
            )
            composeRule.assertLabelText(case.elapsed, true, case.label)
            case.remaining?.let { composeRule.assertLabelText(it, true, case.label) }
        }
    }
}
