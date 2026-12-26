package app.omnisonic.shell

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import app.omnisonic.core.model.style.NowPlayingBlock
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.model.style.StyleCompactGeometry
import app.omnisonic.core.model.style.StyleCompactPlayer
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleExpandedPlayer
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.core.model.style.StyleTextBlock
import app.omnisonic.core.model.style.StyleTextBlocks
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import app.omnisonic.core.model.style.TextAlignment
import app.omnisonic.feature.library.miniplayer.MiniPlayerUiState
import app.omnisonic.feature.library.miniplayer.MiniPlayerViewModel
import app.omnisonic.feature.library.nowplaying.NowPlayingEntry
import app.omnisonic.feature.library.nowplaying.NowPlayingMetadataSource
import app.omnisonic.feature.library.nowplaying.NowPlayingUiState
import app.omnisonic.feature.library.nowplaying.NowPlayingViewModel
import app.omnisonic.feature.library.ui.MiniPlayerBar
import app.omnisonic.feature.library.ui.NowPlayingScreen
import app.omnisonic.playback.api.controller.PlayerCoreState
import app.omnisonic.playback.api.queue.PlaybackQueueEntry
import app.omnisonic.playback.api.queue.QueueState
import app.omnisonic.style.DefaultStyleTokens
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.StyleTokens
import app.omnisonic.style.rememberSwipeZoneRegistry
import app.omnisonic.style.resolveNowPlayingLayout
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TODO 8a/8b regression suite for the compact bar and the album chain. Every
 * case renders the production composables from resolved production tokens; the
 * bar's order, alignment and album are asserted on the painted nodes, not on
 * stored data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class MiniPlayerCompactRenderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun state() = MiniPlayerUiState(
        entry = NowPlayingEntry(
            queueItemId = 7,
            title = "Night Ride",
            artistName = "The Late Shift",
            cover = null,
        ),
        isPlaying = true,
    )

    private fun compactTokens(
        blocks: List<NowPlayingBlock> = StyleCompactPlayer.DEFAULT_BLOCKS,
        titleTemplate: String = "%title%",
        subtitleTemplate: String = "%artist%",
        titleAlignment: TextAlignment = TextAlignment.START,
        subtitleAlignment: TextAlignment = TextAlignment.START,
    ): StyleTokens = DefaultStyleTokens.copy(
        nowPlaying = resolveNowPlayingLayout(
            StyleNowPlaying(
                compact = StyleCompactPlayer(
                    blocks = blocks,
                    text = StyleTextBlocks(
                        title = StyleTextBlock(
                            template = titleTemplate,
                            alignment = titleAlignment,
                            maxLines = 1,
                        ),
                        subtitle = StyleTextBlock(
                            template = subtitleTemplate,
                            alignment = subtitleAlignment,
                            maxLines = 1,
                        ),
                    ),
                ),
            ),
        ),
    )

    private fun setBar(
        tokens: StyleTokens = compactTokens(),
        state: MiniPlayerUiState = state(),
        albumTitle: String? = null,
    ) {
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
                        albumTitle = albumTitle,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun artworkBounds() =
        composeRule.onNodeWithTag("mini-player-artwork", useUnmergedTree = true).getBoundsInRoot()

    private fun progressBounds() = composeRule.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
        useUnmergedTree = true,
    ).getBoundsInRoot()

    @Test
    fun artworkPaintsAtItsResolvedHorizontalPosition() {
        // T8A-01: the artwork slot's bounds follow its document position, not a
        // fixed leading thumbnail. Read the state-backed tokens from inside the
        // composition so the same bar repaints for the reversed order.
        var tokens by mutableStateOf(
            compactTokens(
                blocks = listOf(
                    NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                    NowPlayingBlock(NowPlayingBlockKind.TITLE),
                    NowPlayingBlock(NowPlayingBlockKind.SUBTITLE),
                    NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                    NowPlayingBlock(NowPlayingBlockKind.PROGRESS),
                ),
            ),
        )
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens) {
                Surface(modifier = Modifier.fillMaxSize()) {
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
        }
        composeRule.waitForIdle()

        val leadingArtwork = artworkBounds()
        val leadingTitle = composeRule.onNodeWithText("Night Ride", useUnmergedTree = true)
            .getBoundsInRoot()
        assertThat(leadingArtwork.right).isAtMost(leadingTitle.left)

        composeRule.runOnIdle {
            tokens = compactTokens(
                blocks = listOf(
                    NowPlayingBlock(NowPlayingBlockKind.TITLE),
                    NowPlayingBlock(NowPlayingBlockKind.SUBTITLE),
                    NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                    NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                    NowPlayingBlock(NowPlayingBlockKind.PROGRESS),
                ),
            )
        }
        composeRule.waitForIdle()

        val trailingArtwork = artworkBounds()
        val trailingTitle = composeRule.onNodeWithText("Night Ride", useUnmergedTree = true)
            .getBoundsInRoot()
        assertThat(trailingTitle.right).isAtMost(trailingArtwork.left)
        assertThat(trailingArtwork.left).isGreaterThan(leadingArtwork.left)
    }

    @Test
    fun aControlsFirstCompositionPaintsControlsBeforeTheTextAndArtwork() {
        setBar(
            tokens = compactTokens(
                blocks = listOf(
                    NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                    NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                    NowPlayingBlock(NowPlayingBlockKind.TITLE),
                    NowPlayingBlock(NowPlayingBlockKind.SUBTITLE),
                    NowPlayingBlock(NowPlayingBlockKind.PROGRESS),
                ),
            ),
        )

        val play = composeRule.onNodeWithContentDescription("Play or pause", useUnmergedTree = true)
            .getBoundsInRoot()
        val artwork = artworkBounds()
        val title = composeRule.onNodeWithText("Night Ride", useUnmergedTree = true)
            .getBoundsInRoot()

        assertThat(play.left).isLessThan(artwork.left)
        assertThat(play.left).isLessThan(title.left)
    }

    @Test
    fun leftHandedMirrorsThePaintedSlotOrderWithoutReorderingStoredButtons() {
        val stored = StyleCompactPlayer()
        val mirrored = stored.copy(geometry = StyleCompactGeometry(leftHanded = true))
        setBar(
            tokens = DefaultStyleTokens.copy(
                nowPlaying = resolveNowPlayingLayout(StyleNowPlaying(compact = mirrored)),
            ),
        )

        val play = composeRule.onNodeWithContentDescription("Play or pause", useUnmergedTree = true)
            .getBoundsInRoot()
        val artwork = artworkBounds()
        val title = composeRule.onNodeWithText("Night Ride", useUnmergedTree = true)
            .getBoundsInRoot()

        assertThat(play.left).isLessThan(title.left)
        assertThat(title.right).isAtMost(artwork.left)
        assertThat(mirrored.buttons).isEqualTo(stored.buttons)
        assertThat(resolveNowPlayingLayout(StyleNowPlaying(compact = mirrored)).compact.buttons)
            .isEqualTo(resolveNowPlayingLayout(StyleNowPlaying(compact = stored)).compact.buttons)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w891dp-h411dp-land")
    fun leftHandedMirrorsThePaintedSlotOrderInLandscapeToo() {
        val stored = StyleCompactPlayer()
        val mirrored = stored.copy(geometry = StyleCompactGeometry(leftHanded = true))
        setBar(
            tokens = DefaultStyleTokens.copy(
                nowPlaying = resolveNowPlayingLayout(StyleNowPlaying(compact = mirrored)),
            ),
        )

        val play = composeRule.onNodeWithContentDescription("Play or pause", useUnmergedTree = true)
            .getBoundsInRoot()
        val artwork = artworkBounds()
        val title = composeRule.onNodeWithText("Night Ride", useUnmergedTree = true)
            .getBoundsInRoot()

        assertThat(play.left).isLessThan(title.left)
        assertThat(title.right).isAtMost(artwork.left)
        assertThat(mirrored.buttons).isEqualTo(stored.buttons)
        assertThat(resolveNowPlayingLayout(StyleNowPlaying(compact = mirrored)).compact.buttons)
            .isEqualTo(resolveNowPlayingLayout(StyleNowPlaying(compact = stored)).compact.buttons)
    }

    @Test
    fun leftHandedThroughTheEditorRepaintsThePreviewWithoutReorderingStoredButtons() {
        val editor = testStyleEditorGraph("compact-left-handed")
        composeRule.setContent {
            val tokens by editor.tokenSource.tokenFlow.collectAsState(
                initial = DefaultStyleTokens,
            )
            OmnisonicTheme(tokens = tokens) {
                Surface(modifier = Modifier.fillMaxSize()) {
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
        }
        composeRule.waitForEditorState {
            editor.viewModel.compactState.value.activeId != null
        }
        composeRule.waitForIdle()
        val before = composeRule.onNodeWithContentDescription("Play or pause", useUnmergedTree = true)
            .getBoundsInRoot()
        val titleBefore = composeRule.onNodeWithText("Night Ride", useUnmergedTree = true)
            .getBoundsInRoot()
        assertThat(before.left).isGreaterThan(titleBefore.left)

        composeRule.runOnIdle {
            editor.viewModel.setCompactLeftHanded(true)
        }
        composeRule.waitForEditorState {
            editor.viewModel.compactState.value.geometry.leftHanded
        }
        composeRule.waitForIdle()

        val play = composeRule.onNodeWithContentDescription("Play or pause", useUnmergedTree = true)
            .getBoundsInRoot()
        val artwork = artworkBounds()
        val title = composeRule.onNodeWithText("Night Ride", useUnmergedTree = true)
            .getBoundsInRoot()
        assertThat(play.left).isLessThan(title.left)
        assertThat(title.right).isAtMost(artwork.left)

        val activeId = checkNotNull(editor.viewModel.compactState.value.activeId)
        val stored = (editor.repository.read(activeId) as StyleReadResult.Loaded).document
        assertThat(stored.nowPlaying.compact.buttons)
            .isEqualTo(StyleDocument(id = activeId, name = stored.name).nowPlaying.compact.buttons)
    }

    @Test
    fun nonAdjacentTitleAndSubtitlePaintThreeSeparateColumnsInOrder() {
        setBar(
            tokens = compactTokens(
                blocks = listOf(
                    NowPlayingBlock(NowPlayingBlockKind.TITLE),
                    NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                    NowPlayingBlock(NowPlayingBlockKind.SUBTITLE),
                    NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                    NowPlayingBlock(NowPlayingBlockKind.PROGRESS),
                ),
            ),
        )

        val title = composeRule.onNodeWithText("Night Ride", useUnmergedTree = true)
            .getBoundsInRoot()
        val artwork = artworkBounds()
        val subtitle = composeRule.onNodeWithText("The Late Shift", useUnmergedTree = true)
            .getBoundsInRoot()

        // Three columns, not one grouped text column: the artwork sits between
        // the two text blocks in document order.
        assertThat(title.right).isAtMost(artwork.left)
        assertThat(artwork.right).isAtMost(subtitle.left)
    }

    @Test
    fun aProgressBlockBetweenTextsStaysBottomDockedAndKeepsTheTextOrder() {
        setBar(
            tokens = compactTokens(
                blocks = listOf(
                    NowPlayingBlock(NowPlayingBlockKind.TITLE),
                    NowPlayingBlock(NowPlayingBlockKind.PROGRESS),
                    NowPlayingBlock(NowPlayingBlockKind.SUBTITLE),
                    NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                ),
            ),
        )

        val title = composeRule.onNodeWithText("Night Ride", useUnmergedTree = true)
            .getBoundsInRoot()
        val subtitle = composeRule.onNodeWithText("The Late Shift", useUnmergedTree = true)
            .getBoundsInRoot()
        val progress = progressBounds()

        // PROGRESS never enters the row, so it neither splits nor reorders the
        // two text columns: TITLE still paints first, and the hairline is below
        // both of them.
        assertThat(title.left).isLessThan(subtitle.left)
        assertThat(progress.top).isAtLeast(title.bottom)
        assertThat(progress.top).isAtLeast(subtitle.bottom)
    }

    @Test
    fun paintsTheResolvedCompactSequenceAndItsSlotBounds() {
        setBar(
            tokens = compactTokens(
                blocks = listOf(
                    NowPlayingBlock(NowPlayingBlockKind.SUBTITLE),
                    NowPlayingBlock(NowPlayingBlockKind.TITLE),
                    NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                    NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                    NowPlayingBlock(NowPlayingBlockKind.PROGRESS),
                ),
            ),
        )

        // The bar itself merges its descendants, so read the painted children
        // from the unmerged tree.
        val subtitle = composeRule.onNodeWithText("The Late Shift", useUnmergedTree = true)
            .getBoundsInRoot()
        val title = composeRule.onNodeWithText("Night Ride", useUnmergedTree = true)
            .getBoundsInRoot()
        val play = composeRule.onNodeWithContentDescription("Play or pause", useUnmergedTree = true)
            .getBoundsInRoot()

        // Vertical order follows SUBTITLE, TITLE, not the old fixed title-first column.
        assertThat(subtitle.bottom).isAtMost(title.top)
        // The text column sits left of the controls, as resolved.
        assertThat(title.right).isAtMost(play.left)
    }

    @Test
    fun reorderingThroughTheEditorChangesTheRenderedCompactOrder() {
        val editor = testStyleEditorGraph("compact-order")
        // One live composition whose tokens follow the real profile source.
        composeRule.setContent {
            val tokens by editor.tokenSource.tokenFlow.collectAsState(
                initial = DefaultStyleTokens,
            )
            OmnisonicTheme(tokens = tokens) {
                Surface(modifier = Modifier.fillMaxSize()) {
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
        }
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.activeId != null
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Night Ride").assertExists()
        assertThat(editor.viewModel.nowPlayingState.value.blocks.map { it.kind }.take(3))
            .containsExactly(
                NowPlayingBlockKind.ARTWORK,
                NowPlayingBlockKind.TITLE,
                NowPlayingBlockKind.SUBTITLE,
            ).inOrder()

        composeRule.runOnIdle {
            editor.viewModel.moveNowPlayingBlock(NowPlayingBlockKind.SUBTITLE, -1)
        }
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.blocks.map { it.kind }.take(3) ==
                listOf(
                    NowPlayingBlockKind.ARTWORK,
                    NowPlayingBlockKind.SUBTITLE,
                    NowPlayingBlockKind.TITLE,
                )
        }

        // The same production token source the shell reads, after the commit.
        composeRule.waitForIdle()

        val subtitle = composeRule.onNodeWithText("The Late Shift", useUnmergedTree = true)
            .getBoundsInRoot()
        val title = composeRule.onNodeWithText("Night Ride", useUnmergedTree = true)
            .getBoundsInRoot()
        assertThat(subtitle.top).isLessThan(title.top)
    }

    /**
     * T8F1-002: the missing half of the real-editor reorder evidence. TITLE is
     * moved *across* ARTWORK (not just against SUBTITLE) and the painted
     * horizontal bounds follow, with the persisted order and one Undo entry.
     */
    @Test
    fun titleMovesAcrossArtworkThroughTheEditorAndTheHorizontalBoundsFollow() {
        val styleId = "compact-across-artwork"
        val graph = testStyleEditorGraph(styleId)
        val document = StyleDocument(
            id = styleId,
            name = "Compact Across Artwork",
            nowPlaying = StyleNowPlaying(
                compact = StyleCompactPlayer(
                    blocks = listOf(
                        NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                        NowPlayingBlock(NowPlayingBlockKind.TITLE),
                        NowPlayingBlock(NowPlayingBlockKind.SUBTITLE),
                        NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                        NowPlayingBlock(NowPlayingBlockKind.PROGRESS),
                    ),
                ),
            ),
        )
        val written = StyleWriter.write(document) as StyleWriteResult.Written
        graph.stylesDir.mkdirs()
        File(graph.stylesDir, "$styleId.json").writeText(written.text, Charsets.UTF_8)
        runBlocking { graph.store.switch(styleId) }

        composeRule.setContent {
            val tokens by graph.tokenSource.tokenFlow.collectAsState(
                initial = DefaultStyleTokens,
            )
            OmnisonicTheme(tokens = tokens) {
                Surface(modifier = Modifier.fillMaxSize()) {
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
        }
        composeRule.waitForEditorState {
            graph.viewModel.nowPlayingState.value.activeId == styleId
        }
        composeRule.waitForIdle()

        val titleBefore = composeRule.onNodeWithText("Night Ride", useUnmergedTree = true)
            .getBoundsInRoot()
        val artworkBefore = artworkBounds()
        assertThat(artworkBefore.right).isAtMost(titleBefore.left)

        composeRule.runOnIdle {
            graph.viewModel.moveNowPlayingBlock(NowPlayingBlockKind.TITLE, -1)
        }
        composeRule.waitForEditorState {
            graph.viewModel.nowPlayingState.value.blocks.map { it.kind }.take(3) ==
                listOf(
                    NowPlayingBlockKind.TITLE,
                    NowPlayingBlockKind.ARTWORK,
                    NowPlayingBlockKind.SUBTITLE,
                )
        }
        composeRule.waitForIdle()

        val titleAfter = composeRule.onNodeWithText("Night Ride", useUnmergedTree = true)
            .getBoundsInRoot()
        val artworkAfter = artworkBounds()
        assertThat(titleAfter.right).isAtMost(artworkAfter.left)
        assertThat(artworkAfter.left).isGreaterThan(artworkBefore.left)

        val activeId = checkNotNull(graph.viewModel.nowPlayingState.value.activeId)
        val stored = (graph.repository.read(activeId) as StyleReadResult.Loaded).document
        assertThat(stored.nowPlaying.compact.blocks.map { it.kind }).containsExactly(
            NowPlayingBlockKind.TITLE,
            NowPlayingBlockKind.ARTWORK,
            NowPlayingBlockKind.SUBTITLE,
            NowPlayingBlockKind.CONTROLS,
            NowPlayingBlockKind.PROGRESS,
        ).inOrder()

        // Exactly one Undo entry: one undo restores the original painted order.
        assertThat(graph.viewModel.hubState.value.undoAvailable).isTrue()
        composeRule.runOnIdle { graph.viewModel.undo() }
        composeRule.waitForEditorState {
            graph.viewModel.nowPlayingState.value.blocks.map { it.kind }.take(2) ==
                listOf(NowPlayingBlockKind.ARTWORK, NowPlayingBlockKind.TITLE)
        }
        composeRule.waitForIdle()
        assertThat(graph.viewModel.hubState.value.undoAvailable).isFalse()
        val restoredArtwork = artworkBounds()
        val restoredTitle = composeRule.onNodeWithText("Night Ride", useUnmergedTree = true)
            .getBoundsInRoot()
        assertThat(restoredArtwork.right).isAtMost(restoredTitle.left)
    }

    @Test
    fun compactTextAlignmentReachesTheTextLayout() {
        setBar(tokens = compactTokens(titleAlignment = TextAlignment.END))

        val node = composeRule.onNodeWithText("Night Ride").fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)

        assertThat(layouts).hasSize(1)
        assertThat(layouts.single().layoutInput.style.textAlign).isEqualTo(TextAlign.End)
        // maxLines stays what the block resolves (ellipsis policy unchanged).
        assertThat(layouts.single().layoutInput.maxLines).isEqualTo(1)
    }

    @Test
    fun compactAlbumComesFromTheSharedSingleSourceViewModel() {
        val metadata = FakeAlbumSource(
            mapOf("ext-7" to "Neon Sky", "ext-8" to "Album ext-8"),
        )
        val controller = NoopPlaybackController(
            player = PlayerCoreState(current = queueEntry(7)),
        )
        val viewModel = MiniPlayerViewModel(controller, metadata)

        composeRule.setContent {
            OmnisonicTheme(
                tokens = compactTokens(subtitleTemplate = "%artist% · %album%"),
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val barState by viewModel.state.collectAsStateWithLifecycle()
                    val album by viewModel.albumTitle.collectAsStateWithLifecycle()
                    MiniPlayerBar(
                        state = barState,
                        swipeZoneRegistry = rememberSwipeZoneRegistry(),
                        onTogglePlayPause = {},
                        onPrevious = {},
                        onNext = {},
                        onExpand = {},
                        albumTitle = album,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.waitForEditorState { viewModel.albumTitle.value == "Neon Sky" }
        composeRule.waitForEditorState {
            composeRule.onAllNodesWithText("Artist 7 · Neon Sky", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        // Identity change: the album follows the new entry.
        composeRule.runOnIdle {
            controller.playerStateFlow.value = PlayerCoreState(current = queueEntry(8))
        }
        composeRule.waitForEditorState {
            composeRule.onAllNodesWithText("Artist 8 · Album ext-8", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        // Link removal: the album renders empty, never another song's value.
        composeRule.runOnIdle {
            metadata.albums.getValue("ext-8").value = null
        }
        composeRule.waitForEditorState {
            composeRule.onAllNodesWithText("Artist 8 · ", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun expandedAlbumChainReachesTheVisibleText() {
        val metadata = FakeAlbumSource(
            mapOf("ext-7" to "Neon Sky", "ext-8" to "Album ext-8"),
        )
        val entry = queueEntry(7)
        val controller = NoopPlaybackController(
            player = PlayerCoreState(current = entry, isPlaying = true),
            queue = QueueState(entries = listOf(entry)),
        )
        val viewModel = NowPlayingViewModel(controller, metadata)

        val tokens = DefaultStyleTokens.copy(
            nowPlaying = resolveNowPlayingLayout(
                StyleNowPlaying(
                    expanded = OrientationPair(
                        portrait = StyleExpandedPlayer(
                            text = StyleTextBlocks(
                                subtitle = StyleTextBlock("%artist% · %album%"),
                            ),
                        ),
                        landscape = StyleExpandedPlayer(
                            text = StyleTextBlocks(
                                subtitle = StyleTextBlock("%artist% · %album%"),
                            ),
                        ),
                    ),
                ),
            ),
        )
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens) {
                val player by controller.playerStateFlow.collectAsState()
                val album by viewModel.albumTitle.collectAsState()
                NowPlayingScreen(
                    state = NowPlayingUiState.from(player, controller.queueStateValue),
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onSeek = {},
                    onToggleShuffle = {},
                    onCycleRepeat = {},
                    onCollapse = {},
                    onOpenQueue = {},
                    onOpenLibrary = {},
                    albumTitle = album,
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Artist 7 · Neon Sky").assertExists()

        // A → B switching replaces the album with B's independent value.
        composeRule.runOnIdle {
            controller.playerStateFlow.value = PlayerCoreState(
                current = queueEntry(8),
                isPlaying = true,
            )
        }
        composeRule.waitForEditorState {
            composeRule.onAllNodesWithText("Artist 8 · Album ext-8", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun queueEntry(id: Long) = PlaybackQueueEntry(
        providerId = 1,
        externalId = "ext-$id",
        queueItemId = id,
        songRowId = id,
        title = if (id == 7L) "Night Ride" else "Track $id",
        artistName = "Artist $id",
    )

    private class FakeAlbumSource(albums: Map<String, String>) : NowPlayingMetadataSource {
        val albums: MutableMap<String, MutableStateFlow<String?>> =
            albums.mapValuesTo(mutableMapOf()) { (_, title) -> MutableStateFlow<String?>(title) }

        override fun albumTitleBySongRow(songRowId: Long): Flow<String?> =
            MutableStateFlow(null)

        override fun albumTitleByIdentity(providerId: Long, externalId: String): Flow<String?> =
            albums.getOrPut(externalId) { MutableStateFlow(null) }
    }
}
