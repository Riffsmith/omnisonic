package app.omnisonic.feature.library.ui

import app.omnisonic.core.model.style.ControlButtonStyle
import app.omnisonic.core.model.style.NowPlayingBlock
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.StyleControlButton
import app.omnisonic.core.model.style.StyleDecodeResult
import app.omnisonic.core.model.style.StyleCompactPlayer
import app.omnisonic.core.model.style.StyleDecoder
import app.omnisonic.core.model.style.StyleExpandedPlayer
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.feature.library.nowplaying.NowPlayingPane
import app.omnisonic.style.ResolvedNowPlayingPlayer
import app.omnisonic.style.ResolvedSecondaryAction
import app.omnisonic.style.resolveNowPlayingLayout
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * TODO 8f1 renderer contract, pure side: every render decision comes from the
 * resolved `ResolvedNowPlayingPlayer` only — block placement, the art/lyrics
 * host matrix, the secondary row, the D-90 play/pause backstop and gesture
 * suppression. No style document is parsed here; the rejected-edit case goes
 * through the decoder to prove the renderer is never reached by a bad edit.
 */
class NowPlayingRenderModelTest {

    private fun block(kind: NowPlayingBlockKind, visible: Boolean = true) =
        NowPlayingBlock(kind = kind, visible = visible)

    private fun player(
        blocks: List<NowPlayingBlock> = StyleExpandedPlayer.DEFAULT_BLOCKS,
        buttons: List<StyleControlButton> = StyleExpandedPlayer.DEFAULT_BUTTONS,
    ): ResolvedNowPlayingPlayer = resolveNowPlayingLayout(
        StyleNowPlaying(
            compact = StyleNowPlaying().compact,
            expanded = OrientationPair(
                portrait = StyleExpandedPlayer(blocks = blocks, buttons = buttons),
                landscape = StyleExpandedPlayer(blocks = blocks, buttons = buttons),
            ),
        ),
    ).expanded.portrait

    private fun blocksWith(
        kind: NowPlayingBlockKind,
        visible: Boolean,
    ): List<NowPlayingBlock> = StyleExpandedPlayer.DEFAULT_BLOCKS.map {
        if (it.kind == kind) it.copy(visible = visible) else it
    }

    @Test
    fun `the default player resolves today's split and secondary row`() {
        val model = nowPlayingRenderModel(player(), NowPlayingPane.COVER)

        assertThat(model.contentBlocks).containsExactly(
            NowPlayingBlockKind.ARTWORK,
            NowPlayingBlockKind.TITLE,
            NowPlayingBlockKind.SUBTITLE,
        ).inOrder()
        assertThat(model.bottomBlocks).containsExactly(
            NowPlayingBlockKind.PROGRESS,
            NowPlayingBlockKind.CONTROLS,
        ).inOrder()
        assertThat(model.secondaryActions).containsExactly(
            ResolvedSecondaryAction(NowPlayingBlockKind.QUEUE, PlayerAction.OPEN_QUEUE),
            ResolvedSecondaryAction(NowPlayingBlockKind.LYRICS, PlayerAction.OPEN_LYRICS),
        ).inOrder()
        assertThat(model.artHost?.lyricsAvailable).isTrue()
        assertThat(model.effectivePane).isEqualTo(NowPlayingPane.COVER)
        assertThat(model.artGesturesEnabled).isTrue()
        assertThat(model.sheetQueueGestureEnabled).isTrue()
        assertThat(model.buttons.map { it.action }).containsExactly(
            PlayerAction.SHUFFLE,
            PlayerAction.PREVIOUS,
            PlayerAction.PLAY_PAUSE,
            PlayerAction.NEXT,
            PlayerAction.REPEAT,
        ).inOrder()
    }

    @Test
    fun `an available lyrics block keeps the saved pane`() {
        val model = nowPlayingRenderModel(player(), NowPlayingPane.LYRICS)

        assertThat(model.effectivePane).isEqualTo(NowPlayingPane.LYRICS)
    }

    @Test
    fun `hiding lyrics forces the cover pane without touching the saved pane`() {
        val model = nowPlayingRenderModel(
            player(blocksWith(NowPlayingBlockKind.LYRICS, visible = false)),
            NowPlayingPane.LYRICS,
        )

        assertThat(model.effectivePane).isEqualTo(NowPlayingPane.COVER)
        assertThat(model.artHost?.lyricsAvailable).isFalse()
        assertThat(model.secondaryActions.map { it.action })
            .containsExactly(PlayerAction.OPEN_QUEUE)
    }

    @Test
    fun `hiding artwork removes the host and its gestures`() {
        val model = nowPlayingRenderModel(
            player(blocksWith(NowPlayingBlockKind.ARTWORK, visible = false)),
            NowPlayingPane.COVER,
        )

        assertThat(model.artHost).isNull()
        assertThat(model.artGesturesEnabled).isFalse()
        assertThat(model.contentBlocks).doesNotContain(NowPlayingBlockKind.ARTWORK)
        // The rest of the composition is untouched: text and controls stay.
        assertThat(model.contentBlocks).containsExactly(
            NowPlayingBlockKind.TITLE,
            NowPlayingBlockKind.SUBTITLE,
        ).inOrder()
        assertThat(model.buttons.map { it.action }).contains(PlayerAction.PLAY_PAUSE)
    }

    @Test
    fun `hiding title and subtitle keeps the controls and play pause`() {
        val blocks = blocksWith(NowPlayingBlockKind.TITLE, visible = false)
            .map { if (it.kind == NowPlayingBlockKind.SUBTITLE) it.copy(visible = false) else it }
        val model = nowPlayingRenderModel(player(blocks = blocks), NowPlayingPane.COVER)

        // Only the artwork remains above the bottom region.
        assertThat(model.contentBlocks).containsExactly(NowPlayingBlockKind.ARTWORK)
        assertThat(model.bottomBlocks).containsExactly(
            NowPlayingBlockKind.PROGRESS,
            NowPlayingBlockKind.CONTROLS,
        ).inOrder()
        assertThat(model.buttons.map { it.action }).contains(PlayerAction.PLAY_PAUSE)
    }

    @Test
    fun `a missing controls block cannot remove play pause access`() {
        val blocks = StyleExpandedPlayer.DEFAULT_BLOCKS
            .filter { it.kind != NowPlayingBlockKind.CONTROLS }
        val model = nowPlayingRenderModel(player(blocks = blocks), NowPlayingPane.COVER)

        assertThat(model.bottomBlocks).contains(NowPlayingBlockKind.CONTROLS)
        assertThat(model.buttons.map { it.action }).contains(PlayerAction.PLAY_PAUSE)
    }

    @Test
    fun `a missing play pause slot gets the renderer backstop`() {
        val model = nowPlayingRenderModel(
            player(buttons = listOf(StyleControlButton(PlayerAction.PREVIOUS))),
            NowPlayingPane.COVER,
        )

        val playPause = model.buttons.single { it.action == PlayerAction.PLAY_PAUSE }
        assertThat(playPause.style).isEqualTo(ControlButtonStyle.FILLED)
        assertThat(playPause.size.value).isEqualTo(64f)
    }

    @Test
    fun `hiding the queue removes its action and the sheet pull`() {
        val blocks = blocksWith(NowPlayingBlockKind.QUEUE, visible = false)
        val model = nowPlayingRenderModel(player(blocks = blocks), NowPlayingPane.COVER)

        assertThat(model.secondaryActions.map { it.action })
            .containsExactly(PlayerAction.OPEN_LYRICS)
        assertThat(model.sheetQueueGestureEnabled).isFalse()
    }

    @Test
    fun `hiding artwork suppresses the lyrics action because its host is gone`() {
        val model = nowPlayingRenderModel(
            player(blocksWith(NowPlayingBlockKind.ARTWORK, visible = false)),
            NowPlayingPane.LYRICS,
        )

        // T8A-04: the stored LYRICS block is still visible, but with no art host
        // the action has nowhere to go, so the resolved action set drops it.
        assertThat(model.secondaryActions.map { it.action })
            .containsExactly(PlayerAction.OPEN_QUEUE)
        assertThat(model.artHost).isNull()
        assertThat(model.effectivePane).isEqualTo(NowPlayingPane.COVER)
    }

    @Test
    fun `restoring artwork restores the lyrics action and the saved pane`() {
        val hidden = resolveNowPlayingLayout(
            StyleNowPlaying(
                compact = StyleNowPlaying().compact,
                expanded = OrientationPair(
                    portrait = StyleExpandedPlayer(
                        blocks = blocksWith(NowPlayingBlockKind.ARTWORK, visible = false),
                    ),
                    landscape = StyleExpandedPlayer(),
                ),
            ),
        ).expanded.portrait
        assertThat(hidden.secondaryActions.map { it.action })
            .containsExactly(PlayerAction.OPEN_QUEUE)

        val restored = nowPlayingRenderModel(player(), NowPlayingPane.LYRICS)
        assertThat(restored.secondaryActions.map { it.action })
            .containsExactly(PlayerAction.OPEN_QUEUE, PlayerAction.OPEN_LYRICS).inOrder()
        assertThat(restored.effectivePane).isEqualTo(NowPlayingPane.LYRICS)
    }

    @Test
    fun `the compact model paints the resolved sequence and groups only adjacent text`() {
        fun compact(blocks: List<NowPlayingBlock>) = compactBarModel(
            resolveNowPlayingLayout(
                StyleNowPlaying(compact = StyleCompactPlayer(blocks = blocks)),
            ).compact,
        )

        val reordered = compact(
            listOf(
                NowPlayingBlock(NowPlayingBlockKind.SUBTITLE),
                NowPlayingBlock(NowPlayingBlockKind.TITLE),
                NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                NowPlayingBlock(NowPlayingBlockKind.PROGRESS),
            ),
        )
        assertThat(reordered.slots).containsExactly(
            CompactBarSlot.TextColumn(
                listOf(NowPlayingBlockKind.SUBTITLE, NowPlayingBlockKind.TITLE),
            ),
            CompactBarSlot.Artwork,
            CompactBarSlot.Controls,
        ).inOrder()
        assertThat(reordered.progress).isNotNull()

        // A non-adjacent pair becomes two columns, never one merged group.
        val split = compact(
            listOf(
                NowPlayingBlock(NowPlayingBlockKind.TITLE),
                NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                NowPlayingBlock(NowPlayingBlockKind.SUBTITLE),
                NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
            ),
        )
        assertThat(split.slots).containsExactly(
            CompactBarSlot.TextColumn(listOf(NowPlayingBlockKind.TITLE)),
            CompactBarSlot.Artwork,
            CompactBarSlot.TextColumn(listOf(NowPlayingBlockKind.SUBTITLE)),
            CompactBarSlot.Controls,
        ).inOrder()
    }

    @Test
    fun `the compact default keeps today's bar composition`() {
        val compact = resolveNowPlayingLayout(StyleNowPlaying()).compact
        val model = nowPlayingRenderModel(compact, NowPlayingPane.COVER)

        assertThat(model.contentBlocks).containsExactly(
            NowPlayingBlockKind.ARTWORK,
            NowPlayingBlockKind.TITLE,
            NowPlayingBlockKind.SUBTITLE,
        ).inOrder()
        assertThat(model.bottomBlocks).containsExactly(
            NowPlayingBlockKind.CONTROLS,
            NowPlayingBlockKind.PROGRESS,
        ).inOrder()
        assertThat(model.secondaryActions).isEmpty()
        assertThat(model.buttons.map { it.action }).containsExactly(
            PlayerAction.PREVIOUS,
            PlayerAction.PLAY_PAUSE,
            PlayerAction.NEXT,
        ).inOrder()
    }

    @Test
    fun `a rejected edit never reaches the renderer`() {
        // The shipped document with every CONTROLS block hidden: the decoder
        // rejects it, so the edit can never be persisted or rendered.
        val hiddenControls = java.io.File(
            "../style/src/main/assets/styles/builtin-default.json",
        ).readText().replace(
            Regex("\"kind\":\\s*\"CONTROLS\",\\s*\"visible\":\\s*true"),
            "\"kind\": \"CONTROLS\", \"visible\": false",
        )

        val rejected = StyleDecoder.decode(hiddenControls)
        assertThat(rejected).isInstanceOf(StyleDecodeResult.Rejected::class.java)
        assertThat((rejected as StyleDecodeResult.Rejected).firstMessage)
            .contains("requires a visible CONTROLS block")

        // The production layout still resolves and the renderer still has a
        // play/pause control: a rejected edit changed nothing visible.
        val model = nowPlayingRenderModel(player(), NowPlayingPane.COVER)
        assertThat(model.bottomBlocks).contains(NowPlayingBlockKind.CONTROLS)
        assertThat(model.buttons.map { it.action }).contains(PlayerAction.PLAY_PAUSE)
    }
}
