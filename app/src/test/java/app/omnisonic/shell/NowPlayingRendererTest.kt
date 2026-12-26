package app.omnisonic.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.omnisonic.core.model.style.NowPlayingBlock
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.StyleDecodeResult
import app.omnisonic.core.model.style.StyleDecoder
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleExpandedPlayer
import app.omnisonic.feature.library.nowplaying.NowPlayingEntry
import app.omnisonic.feature.library.nowplaying.NowPlayingPane
import app.omnisonic.feature.library.nowplaying.NowPlayingUiState
import app.omnisonic.feature.library.ui.NowPlayingScreen
import app.omnisonic.playback.api.queue.RepeatMode
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.StyleTokenResolver
import app.omnisonic.style.StyleTokens
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TODO 8f1 renderer proof: the shipped screens are painted from resolved data
 * taken from the production style sources, so the approved default and each
 * built-in now-playing style render, and a rejected edit cannot replace what is
 * on screen. Goldens (`PlayerScreensGoldenTest`) pin the pixels; these tests pin
 * composition, accessibility and geometry.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class NowPlayingRendererTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun playingState() = NowPlayingUiState(
        entry = NowPlayingEntry(
            queueItemId = 7,
            title = "Night Ride",
            artistName = "The Late Shift",
            cover = null,
        ),
        isPlaying = true,
        positionMs = 61_000,
        durationMs = 200_000,
        repeatMode = RepeatMode.ALL,
    )

    private fun document(id: String): StyleDocument {
        val text = File("../style/src/main/assets/styles/$id.json").readText()
        val decoded = StyleDecoder.decode(text)
        assertThat(decoded).isInstanceOf(StyleDecodeResult.Decoded::class.java)
        return (decoded as StyleDecodeResult.Decoded).document
    }

    private fun setScreen(tokens: StyleTokens) {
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

    @Test
    fun defaultProductionSourceRendersTheApprovedLayout() {
        setScreen(StyleTokenResolver.resolve(document("builtin-default")))

        composeRule.onAllNodesWithText("Night Ride").onFirst().assertExists()
        composeRule.onAllNodesWithText("The Late Shift").onFirst().assertExists()
        composeRule.onAllNodesWithContentDescription("Play or pause").onFirst().assertExists()
        composeRule.onNodeWithContentDescription("Previous").assertExists()
        composeRule.onNodeWithContentDescription("Next").assertExists()
        composeRule.onNodeWithContentDescription("Shuffle").assertExists()
        composeRule.onNodeWithContentDescription("Repeat").assertExists()
        composeRule.onNodeWithContentDescription("Queue").assertExists()
        composeRule.onNodeWithContentDescription("Lyrics").assertExists()
        // T8C-01: every supported action without a visible slot stays reachable
        // through the expanded overflow (seek ±10 s and confirmed STOP here).
        composeRule.onNodeWithContentDescription("More actions").assertExists()

        // Fixed top bar above the content, secondary row below the controls.
        val collapse = composeRule.onNodeWithContentDescription("Collapse player")
            .fetchSemanticsNode().boundsInRoot
        val title = composeRule.onAllNodesWithText("Night Ride").onFirst()
            .fetchSemanticsNode().boundsInRoot
        val repeat = composeRule.onNodeWithContentDescription("Repeat")
            .fetchSemanticsNode().boundsInRoot
        val queue = composeRule.onNodeWithContentDescription("Queue")
            .fetchSemanticsNode().boundsInRoot
        assertThat(collapse.top).isAtMost(title.bottom)
        assertThat(queue.top).isAtLeast(repeat.bottom)
    }

    @Test
    fun artworkPlayerRendersItsComposition() {
        setScreen(StyleTokenResolver.resolve(document("builtin-player-artwork")))

        composeRule.onAllNodesWithContentDescription("Play or pause").onFirst().assertExists()
        composeRule.onNodeWithContentDescription("Queue").assertExists()
        composeRule.onNodeWithContentDescription("Lyrics").assertExists()
    }

    @Test
    fun minimalPlayerRendersWithoutTheHiddenBlocks() {
        setScreen(StyleTokenResolver.resolve(document("builtin-player-minimal")))

        composeRule.onAllNodesWithContentDescription("Play or pause").onFirst().assertExists()
        composeRule.onNodeWithContentDescription("Previous").assertExists()
        composeRule.onNodeWithContentDescription("Next").assertExists()
        // No PROGRESS block and no secondary row in this composition.
        assertThat(
            composeRule.onAllNodes(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
            ).fetchSemanticsNodes(),
        ).isEmpty()
        composeRule.onNodeWithContentDescription("Queue").assertDoesNotExist()
    }

    @Test
    fun queuePlayerRendersTheQueueSlotAndItsSecondaryAction() {
        setScreen(StyleTokenResolver.resolve(document("builtin-player-queue")))

        // The document puts OPEN_QUEUE in the controls and keeps the QUEUE
        // block, so both the slot and the secondary action are present.
        composeRule.onAllNodesWithContentDescription("Queue").assertCountEquals(2)
        composeRule.onAllNodesWithContentDescription("Play or pause").onFirst().assertExists()
    }

    @Test
    fun aRejectedEditCannotReplaceTheVisibleLayout() {
        val hiddenControls = """
            {
              "schemaVersion": 3,
              "id": "test-hide-controls",
              "name": "Test",
              "app": {}, "home": {}, "pages": {}, "navigation": {},
              "nowPlaying": {
                "expanded": {
                  "portrait": {
                    "blocks": [
                      {"kind": "ARTWORK", "visible": true},
                      {"kind": "CONTROLS", "visible": false}
                    ]
                  },
                  "landscape": {
                    "blocks": [
                      {"kind": "ARTWORK", "visible": true},
                      {"kind": "CONTROLS", "visible": false}
                    ]
                  }
                }
              }
            }
        """.trimIndent()
        val rejected = StyleDecoder.decode(hiddenControls)
        assertThat(rejected).isInstanceOf(StyleDecodeResult.Rejected::class.java)

        // The production source still paints the full, valid layout.
        setScreen(StyleTokenResolver.resolve(document("builtin-default")))

        composeRule.onAllNodesWithContentDescription("Play or pause").onFirst().assertExists()
        composeRule.onNodeWithContentDescription("Previous").assertExists()
        composeRule.onNodeWithContentDescription("Next").assertExists()
    }

    @Test
    fun hidingLyricsHidesTheToggleButKeepsPlayPause() {
        val hiddenLyrics = hideBlock(document("builtin-default"), NowPlayingBlockKind.LYRICS)

        setScreen(StyleTokenResolver.resolve(hiddenLyrics))

        composeRule.onNodeWithContentDescription("Lyrics").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Queue").assertExists()
        composeRule.onAllNodesWithContentDescription("Play or pause").onFirst().assertExists()
    }

    @Test
    fun hidingArtworkSuppressesTheArtGestureSurface() {
        val hiddenArtwork = hideBlock(document("builtin-default"), NowPlayingBlockKind.ARTWORK)

        setScreen(StyleTokenResolver.resolve(hiddenArtwork))

        // Two "Play or pause" nodes in the default (art surface + transport
        // slot); with the ARTWORK block hidden only the slot remains.
        composeRule.onAllNodesWithContentDescription("Play or pause").assertCountEquals(1)
        composeRule.onAllNodesWithText("Night Ride").onFirst().assertExists()
        composeRule.onNodeWithContentDescription("Next").assertExists()
    }

    @Test
    fun hidingArtworkRemovesTheLyricsActionThatHasNowhereToGo() {
        // T8A-04: ARTWORK hidden while the LYRICS block stays visible.
        val hiddenArtwork = hideBlock(document("builtin-default"), NowPlayingBlockKind.ARTWORK)

        setScreen(StyleTokenResolver.resolve(hiddenArtwork))

        composeRule.onNodeWithContentDescription("Lyrics").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Queue").assertExists()
    }

    @Test
    fun bothHostBlocksHiddenRemoveTheWholeArtAndLyricsSurface() {
        val hidden = hideBlock(
            hideBlock(document("builtin-default"), NowPlayingBlockKind.ARTWORK),
            NowPlayingBlockKind.LYRICS,
        )

        setScreen(StyleTokenResolver.resolve(hidden))

        composeRule.onNodeWithContentDescription("Lyrics").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Queue").assertExists()
        composeRule.onAllNodesWithContentDescription("Play or pause").assertCountEquals(1)
    }

    @Test
    fun aSavedLyricsPaneShowsTheCoverWhileItsBlockIsHiddenAndNeverTogglesItself() {
        var toggles = 0
        val hiddenLyrics = hideBlock(document("builtin-default"), NowPlayingBlockKind.LYRICS)
        composeRule.setContent {
            OmnisonicTheme(tokens = StyleTokenResolver.resolve(hiddenLyrics)) {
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
                    pane = app.omnisonic.feature.library.nowplaying.NowPlayingPane.LYRICS,
                    onTogglePane = { toggles += 1 },
                )
            }
        }
        composeRule.waitForIdle()

        // The saved pane stays LYRICS, but the renderer shows the cover and the
        // visible toggle is gone: hiding never mutates the saved state.
        composeRule.onAllNodesWithText("No lyrics yet").assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("Play or pause").onFirst().assertExists()
        assertThat(toggles).isEqualTo(0)
    }

    /**
     * T8A-04 live host matrix: one composed screen whose tokens and saved pane
     * both change, so suppression and restoration are observed as painted
     * content rather than as two independently built models.
     */
    private fun setLiveScreen(
        tokens: () -> StyleTokens,
        pane: () -> NowPlayingPane,
        onTogglePane: () -> Unit,
    ) {
        composeRule.setContent {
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
                    pane = pane(),
                    onTogglePane = onTogglePane,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun assertNoLyricsAffordance() {
        composeRule.onAllNodesWithContentDescription("Lyrics").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onAllNodesWithText("Lyrics").assertCountEquals(0)
    }

    @Test
    fun hiddenLyricsKeepsTheSavedPaneAndShowsTheCover() {
        val full = StyleTokenResolver.resolve(document("builtin-default"))
        val hiddenLyrics = StyleTokenResolver.resolve(
            hideBlock(document("builtin-default"), NowPlayingBlockKind.LYRICS),
        )
        var tokens by mutableStateOf(hiddenLyrics)
        var pane by mutableStateOf(NowPlayingPane.LYRICS)

        setLiveScreen(tokens = { tokens }, pane = { pane }, onTogglePane = {})

        // The saved pane stays LYRICS, but the hidden host block forces COVER:
        // the art surface is painted and no lyrics empty state is shown.
        composeRule.onAllNodesWithContentDescription("Play or pause").assertCountEquals(2)
        composeRule.onAllNodesWithText("No lyrics for this track").assertCountEquals(0)
        assertNoLyricsAffordance()
        assertThat(pane).isEqualTo(NowPlayingPane.LYRICS)

        // Restoring the LYRICS block brings the saved pane back as it was.
        composeRule.runOnIdle { tokens = full }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No lyrics for this track").assertExists()
    }

    @Test
    fun hiddenArtworkKeepsTheSavedPaneAndRemovesTheWholeRegion() {
        val hiddenArtwork = StyleTokenResolver.resolve(
            hideBlock(document("builtin-default"), NowPlayingBlockKind.ARTWORK),
        )
        val full = StyleTokenResolver.resolve(document("builtin-default"))
        var tokens by mutableStateOf(hiddenArtwork)
        val pane = NowPlayingPane.LYRICS

        setLiveScreen(tokens = { tokens }, pane = { pane }, onTogglePane = {})

        // No art host at all: only the transport play/pause remains, so there is
        // no art gesture surface for a Lyrics affordance to hide behind.
        composeRule.onAllNodesWithContentDescription("Play or pause").assertCountEquals(1)
        composeRule.onAllNodesWithText("No lyrics for this track").assertCountEquals(0)
        assertNoLyricsAffordance()

        // The saved pane was never mutated: restoring ARTWORK reveals it.
        composeRule.runOnIdle { tokens = full }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No lyrics for this track").assertExists()
    }

    @Test
    fun bothHostBlocksHiddenRemoveTheWholeRegion() {
        val hidden = StyleTokenResolver.resolve(
            hideBlock(
                hideBlock(document("builtin-default"), NowPlayingBlockKind.ARTWORK),
                NowPlayingBlockKind.LYRICS,
            ),
        )

        setLiveScreen(
            tokens = { hidden },
            pane = { NowPlayingPane.LYRICS },
            onTogglePane = {},
        )

        composeRule.onAllNodesWithContentDescription("Play or pause").assertCountEquals(1)
        composeRule.onAllNodesWithText("No lyrics for this track").assertCountEquals(0)
        assertNoLyricsAffordance()
    }

    @Test
    fun theRendererNeverParsesAStyleDocument() {
        for (path in listOf(
            "src/main/java/app/omnisonic/feature/library/ui/NowPlayingScreen.kt",
            "src/main/java/app/omnisonic/feature/library/ui/MiniPlayerBar.kt",
            "src/main/java/app/omnisonic/feature/library/ui/NowPlayingRenderModel.kt",
        )) {
            val source = File("../feature-library/$path").readText()
            assertThat(source).doesNotContain("StyleDecoder")
            assertThat(source).doesNotContain("StyleNormalizer")
            assertThat(source).doesNotContain(".decode(")
        }
    }
}

/**
 * TODO 8a T8A-C01: the same host matrix in landscape, where the screen chooses
 * the landscape composition instead of the portrait one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land")
class NowPlayingRendererLandscapeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun playingState() = NowPlayingUiState(
        entry = NowPlayingEntry(
            queueItemId = 7,
            title = "Night Ride",
            artistName = "The Late Shift",
            cover = null,
        ),
        isPlaying = true,
    )

    private fun document(id: String): StyleDocument {
        val decoded = StyleDecoder.decode(
            File("../style/src/main/assets/styles/$id.json").readText(),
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

    private fun setScreen(tokens: StyleTokens) {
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
    }

    @Test
    fun landscapeRendersTheHostsAndTheirActions() {
        setScreen(StyleTokenResolver.resolve(document("builtin-default")))

        composeRule.onNodeWithContentDescription("Lyrics").assertExists()
        composeRule.onNodeWithContentDescription("Queue").assertExists()
        composeRule.onAllNodesWithText("Night Ride").onFirst().assertExists()
    }

    @Test
    fun landscapeHidingArtworkSuppressesTheLyricsAction() {
        setScreen(
            StyleTokenResolver.resolve(
                hideBlock(document("builtin-default"), NowPlayingBlockKind.ARTWORK),
            ),
        )

        composeRule.onNodeWithContentDescription("Lyrics").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Queue").assertExists()
    }

    /** T8A-04: the saved-pane/restore contract in the landscape composition. */
    @Test
    fun landscapeHidingArtworkKeepsTheSavedLyricsPaneAndOffersNoLyrics() {
        val full = StyleTokenResolver.resolve(document("builtin-default"))
        var tokens by mutableStateOf(
            StyleTokenResolver.resolve(
                hideBlock(document("builtin-default"), NowPlayingBlockKind.ARTWORK),
            ),
        )
        val pane = NowPlayingPane.LYRICS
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
                    pane = pane,
                    onTogglePane = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithContentDescription("Play or pause").assertCountEquals(1)
        composeRule.onAllNodesWithText("No lyrics for this track").assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("Lyrics").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("More actions").performClick()
        composeRule.onAllNodesWithText("Lyrics").assertCountEquals(0)

        // The saved pane was never mutated: restoring ARTWORK reveals it again.
        composeRule.runOnIdle { tokens = full }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No lyrics for this track").assertExists()
    }

    @Test
    fun landscapeBothHostBlocksHiddenRemoveTheWholeRegion() {
        setScreen(
            StyleTokenResolver.resolve(
                hideBlock(
                    hideBlock(document("builtin-default"), NowPlayingBlockKind.ARTWORK),
                    NowPlayingBlockKind.LYRICS,
                ),
            ),
        )

        composeRule.onAllNodesWithContentDescription("Play or pause").assertCountEquals(1)
        composeRule.onAllNodesWithContentDescription("Lyrics").assertCountEquals(0)
    }
}
