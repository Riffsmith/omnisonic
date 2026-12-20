package app.omnisonic.feature.library.ui

import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.ControlButtonStyle
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.PlayerActionRegistry
import app.omnisonic.feature.library.nowplaying.NowPlayingPane
import app.omnisonic.style.ResolvedArtHost
import app.omnisonic.style.ResolvedControlButton
import app.omnisonic.style.ResolvedNowPlayingPlayer
import app.omnisonic.style.ResolvedProgress
import app.omnisonic.style.ResolvedSecondaryAction

/**
 * The renderer's only input (TODO 8f1): a decided view over one resolved
 * player (`ResolvedNowPlayingPlayer`). Nothing here reads a style document —
 * the block kinds, actions and slots all arrive already resolved by `:style`
 * (`docs/omnisonic/style/style-nowplaying.md` §Rendering).
 *
 * Block placement: PROGRESS and CONTROLS are bottom-anchored, so they render in
 * the bottom region in document order; every other visible block keeps its
 * document order in the flexible content region above them. The approved
 * default therefore splits exactly as today's screen does.
 */
internal data class NowPlayingRenderModel(
    val contentBlocks: List<NowPlayingBlockKind>,
    val bottomBlocks: List<NowPlayingBlockKind>,
    val secondaryActions: List<ResolvedSecondaryAction>,
    val buttons: List<ResolvedControlButton>,
    val artHost: ResolvedArtHost?,
    val effectivePane: NowPlayingPane,
    val artGesturesEnabled: Boolean,
    val sheetQueueGestureEnabled: Boolean,
    /**
     * The expanded "More actions" list (TODO 8c T8C-01): every supported
     * action that has neither a visible slot nor its own secondary-row entry,
     * so the overflow never repeats an affordance that is already on screen.
     */
    val overflowActions: List<PlayerAction>,
    /** D-90: an artwork gesture exists only while its visible twin does. */
    val artPreviousEnabled: Boolean,
    val artNextEnabled: Boolean,
    val artQueueEnabled: Boolean,
)

/**
 * One painted slot of the compact bar's single row, in the resolved block
 * order (TODO 8a T8A-01). TITLE/SUBTITLE are grouped into one text column only
 * while they are adjacent in the resolved sequence; a non-adjacent pair becomes
 * two columns, so reordering through the editor changes the painted order.
 * PROGRESS never appears here: it stays structurally bottom-docked.
 */
internal sealed interface CompactBarSlot {
    data object Artwork : CompactBarSlot
    data class TextColumn(val blocks: List<NowPlayingBlockKind>) : CompactBarSlot
    data object Controls : CompactBarSlot

    /** Layout filler so the controls stay right-aligned when no text column exists. */
    data object Fill : CompactBarSlot
}

/** The compact bar's render input: the resolved sequence, not presence flags. */
internal data class CompactBarModel(
    val slots: List<CompactBarSlot>,
    val buttons: List<ResolvedControlButton>,
    val progress: ResolvedProgress?,
)

internal fun compactBarModel(player: ResolvedNowPlayingPlayer): CompactBarModel {
    val slots = mutableListOf<CompactBarSlot>()
    val textRun = mutableListOf<NowPlayingBlockKind>()

    fun flushText() {
        if (textRun.isNotEmpty()) {
            slots += CompactBarSlot.TextColumn(textRun.toList())
            textRun.clear()
        }
    }

    player.blocks.forEach { kind ->
        when (kind) {
            NowPlayingBlockKind.ARTWORK -> {
                flushText()
                slots += CompactBarSlot.Artwork
            }

            NowPlayingBlockKind.TITLE,
            NowPlayingBlockKind.SUBTITLE,
            -> textRun += kind

            NowPlayingBlockKind.CONTROLS -> {
                flushText()
                slots += CompactBarSlot.Controls
            }

            NowPlayingBlockKind.PROGRESS -> flushText()

            NowPlayingBlockKind.QUEUE,
            NowPlayingBlockKind.LYRICS,
            -> Unit
        }
    }
    flushText()
    if (slots.none { it is CompactBarSlot.TextColumn }) {
        val afterArtwork = slots.indexOfFirst { it == CompactBarSlot.Artwork }
        slots.add((afterArtwork + 1).coerceAtLeast(0), CompactBarSlot.Fill)
    }
    return CompactBarModel(
        slots = slots,
        buttons = nowPlayingRenderModel(player, NowPlayingPane.COVER).buttons,
        progress = if (NowPlayingBlockKind.PROGRESS in player.blocks) player.progress else null,
    )
}

/**
 * D-90 backstop: a decoded document always carries a visible CONTROLS block and
 * a PLAY_PAUSE slot, so this slot is unreachable through validation. It exists
 * so the renderer itself can never paint a surface without play/pause access —
 * the invariant the plan requires of the renderer, not only of the decoder.
 */
private val BACKSTOP_PLAY_PAUSE = ResolvedControlButton(
    action = PlayerAction.PLAY_PAUSE,
    style = ControlButtonStyle.FILLED,
    size = 64.dp,
)

/**
 * T8A-04: one availability rule for every derived Lyrics affordance. The
 * resolver already suppresses OPEN_LYRICS without visible ARTWORK and an
 * explicit OPEN_LYRICS slot needs both host blocks (D-23); the derived overflow
 * is the third producer and must not re-derive the rule differently.
 */
private fun hasAvailableHost(action: PlayerAction, lyricsAvailable: Boolean): Boolean =
    action != PlayerAction.OPEN_LYRICS || lyricsAvailable

internal fun nowPlayingRenderModel(
    player: ResolvedNowPlayingPlayer,
    savedPane: NowPlayingPane,
): NowPlayingRenderModel {
    val bottom = player.blocks
        .filter { it == NowPlayingBlockKind.PROGRESS || it == NowPlayingBlockKind.CONTROLS }
        .toMutableList()
    if (NowPlayingBlockKind.CONTROLS !in bottom) {
        bottom += NowPlayingBlockKind.CONTROLS
    }
    val artHost = player.artHost
    val lyricsAvailable = artHost?.lyricsAvailable == true
    val buttons = if (player.buttons.any { it.action == PlayerAction.PLAY_PAUSE }) {
        player.buttons
    } else {
        player.buttons + BACKSTOP_PLAY_PAUSE
    }
    val visibleActions = buttons.map { it.action }.toSet() +
        player.secondaryActions.map { it.action }
    val overflowActions = PlayerActionRegistry.SUPPORTED_ACTIONS.filter { action ->
        action != PlayerAction.NONE &&
            action !in visibleActions &&
            // T8A-04: the derived overflow obeys the same host-availability
            // rule as the secondary row and an explicit OPEN_LYRICS slot
            // (D-23). Without an art/lyrics host the action's only result is
            // an invisible pane change, so it is not offered.
            hasAvailableHost(action, lyricsAvailable)
    }
    return NowPlayingRenderModel(
        contentBlocks = player.blocks.filter {
            it != NowPlayingBlockKind.PROGRESS && it != NowPlayingBlockKind.CONTROLS
        },
        bottomBlocks = bottom,
        secondaryActions = player.secondaryActions,
        buttons = buttons,
        artHost = artHost,
        // A hidden LYRICS block forces the shown pane to the cover without
        // touching the saved pane state (8a host matrix).
        effectivePane = if (lyricsAvailable) savedPane else NowPlayingPane.COVER,
        artGesturesEnabled = artHost != null,
        // The sheet's pull-up gesture only exists while its visible twin — the
        // secondary QUEUE action or a visible OPEN_QUEUE slot — exists.
        sheetQueueGestureEnabled = PlayerAction.OPEN_QUEUE in visibleActions,
        overflowActions = overflowActions,
        artPreviousEnabled = artHost != null && PlayerAction.PREVIOUS in visibleActions,
        artNextEnabled = artHost != null && PlayerAction.NEXT in visibleActions,
        artQueueEnabled = artHost != null && PlayerAction.OPEN_QUEUE in visibleActions,
    )
}
