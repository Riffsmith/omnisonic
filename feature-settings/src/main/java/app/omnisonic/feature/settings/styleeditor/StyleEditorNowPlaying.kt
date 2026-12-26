package app.omnisonic.feature.settings.styleeditor

import androidx.annotation.StringRes
import app.omnisonic.core.data.style.StyleRevision
import app.omnisonic.core.model.style.NowPlayingBlock
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.StyleControlButton
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleTextBlocks
import app.omnisonic.feature.settings.R

/**
 * One composition of a style read as the editor needs it (TODO 8f2): the
 * ordered blocks (visible and hidden, exactly as stored), the ordered button
 * slots, and the two text surfaces (the TITLE/SUBTITLE blocks and the fixed top
 * bar). It is a read-only projection of a decoded document; no editor state
 * lives here, so the editor never holds a second document.
 */
internal data class StyleEditorPlayerSnapshot(
    val blocks: List<NowPlayingBlock>,
    val buttons: List<StyleControlButton>,
    val text: StyleTextBlocks,
    val topBarText: StyleTextBlocks,
)

/**
 * Rewrites the one surface's block/button lists through [replace] and leaves
 * every other composition untouched. Shared by the commands (the committed
 * transform) and the ViewModel's prospective-availability checks, so both mean
 * exactly the same document by "the layout after this operation".
 */
internal fun StyleDocument.withPlayerLists(
    surface: StyleEditorPlayerSurface,
    replace: (
        blocks: List<NowPlayingBlock>,
        buttons: List<StyleControlButton>,
    ) -> Pair<List<NowPlayingBlock>, List<StyleControlButton>>,
): StyleDocument {
    val (blocks, buttons) = when (surface) {
        StyleEditorPlayerSurface.COMPACT ->
            nowPlaying.compact.blocks to nowPlaying.compact.buttons

        StyleEditorPlayerSurface.EXPANDED_PORTRAIT ->
            nowPlaying.expanded.portrait.blocks to nowPlaying.expanded.portrait.buttons

        StyleEditorPlayerSurface.EXPANDED_LANDSCAPE ->
            nowPlaying.expanded.landscape.blocks to nowPlaying.expanded.landscape.buttons
    }
    val (nextBlocks, nextButtons) = replace(blocks, buttons)
    return when (surface) {
        StyleEditorPlayerSurface.COMPACT -> copy(
            nowPlaying = nowPlaying.copy(
                compact = nowPlaying.compact.copy(blocks = nextBlocks, buttons = nextButtons),
            ),
        )

        StyleEditorPlayerSurface.EXPANDED_PORTRAIT -> copy(
            nowPlaying = nowPlaying.copy(
                expanded = nowPlaying.expanded.copy(
                    portrait = nowPlaying.expanded.portrait.copy(
                        blocks = nextBlocks,
                        buttons = nextButtons,
                    ),
                ),
            ),
        )

        StyleEditorPlayerSurface.EXPANDED_LANDSCAPE -> copy(
            nowPlaying = nowPlaying.copy(
                expanded = nowPlaying.expanded.copy(
                    landscape = nowPlaying.expanded.landscape.copy(
                        blocks = nextBlocks,
                        buttons = nextButtons,
                    ),
                ),
            ),
        )
    }
}

internal fun StyleDocument.playerSnapshot(
    surface: StyleEditorPlayerSurface,
): StyleEditorPlayerSnapshot = when (surface) {
    StyleEditorPlayerSurface.COMPACT -> StyleEditorPlayerSnapshot(
        blocks = nowPlaying.compact.blocks,
        buttons = nowPlaying.compact.buttons,
        text = nowPlaying.compact.text,
        topBarText = nowPlaying.compact.topBar.text,
    )

    StyleEditorPlayerSurface.EXPANDED_PORTRAIT -> StyleEditorPlayerSnapshot(
        blocks = nowPlaying.expanded.portrait.blocks,
        buttons = nowPlaying.expanded.portrait.buttons,
        text = nowPlaying.expanded.portrait.text,
        topBarText = nowPlaying.expanded.portrait.topBar.text,
    )

    StyleEditorPlayerSurface.EXPANDED_LANDSCAPE -> StyleEditorPlayerSnapshot(
        blocks = nowPlaying.expanded.landscape.blocks,
        buttons = nowPlaying.expanded.landscape.buttons,
        text = nowPlaying.expanded.landscape.text,
        topBarText = nowPlaying.expanded.landscape.topBar.text,
    )
}

/**
 * One block row of the now-playing editor. [canMoveUp]/[canMoveDown] address the
 * stored order (hidden blocks keep their place), [canHide] is false only for
 * CONTROLS — hiding it would break the D-90 essential-control invariant, so the
 * editor never offers that operation — and [canReset] is true only when the
 * derivation base carries the same kind with a different entry (D-110 selected
 * block reset), so reset can never be a silent no-op.
 */
data class StyleEditorBlockRow(
    val kind: NowPlayingBlockKind,
    val visible: Boolean,
    val canMoveUp: Boolean,
    val canMoveDown: Boolean,
    val canHide: Boolean,
    val canReset: Boolean,
)

/**
 * One button slot row: the stored positional index (D-110 addresses one button
 * by validated index) and whether the derivation base's slot differs.
 */
data class StyleEditorButtonRow(
    val index: Int,
    val action: PlayerAction,
    val canReset: Boolean,
)

/** One template text slot of the selected composition (TODO 8b editor face). */
data class StyleEditorTextSlotRow(
    val slot: StyleEditorTextSlot,
    val template: String,
)

/**
 * The Now playing area's layout editor state (TODO 8f2): the selected
 * composition, its visible blocks in stored order, its hidden blocks in a
 * separate section, the ordered button slots, the block kinds still insertable,
 * the four template slots and the in-flight/failed command. It follows the same
 * `activeProfile` / `repository.changes` sources as the background card, so an
 * external switch repaints it and every committed write re-reads the stored
 * document. No control in this state is a gesture: every operation has a
 * labelled button.
 */
data class StyleEditorNowPlayingState(
    val activeId: String? = null,
    val revision: StyleRevision? = null,
    val surface: StyleEditorPlayerSurface = StyleEditorPlayerSurface.COMPACT,
    val surfaces: List<StyleEditorPlayerSurface> = StyleEditorPlayerSurface.entries,
    val blocks: List<StyleEditorBlockRow> = emptyList(),
    val hiddenBlocks: List<StyleEditorBlockRow> = emptyList(),
    val buttons: List<StyleEditorButtonRow> = emptyList(),
    val insertableKinds: List<NowPlayingBlockKind> = emptyList(),
    val textSlots: List<StyleEditorTextSlotRow> = emptyList(),
    val pending: Boolean = false,
    val failure: StyleEditorCommandFailure? = null,
    /** D-118 Q15: the Now playing screen reset is offered only when the stored section differs from the base. */
    val canResetScreen: Boolean = false,
    /** Expanded surfaces expose the remaining-time label; compact has no such control. */
    val showRemainingTime: Boolean = false,
    val canResetShowRemainingTime: Boolean = false,
    val seekBackSeconds: Int = 10,
    val seekForwardSeconds: Int = 10,
)

@get:StringRes
internal val StyleEditorPlayerSurface.labelRes: Int
    get() = when (this) {
        StyleEditorPlayerSurface.COMPACT -> R.string.style_editor_now_playing_surface_compact
        StyleEditorPlayerSurface.EXPANDED_PORTRAIT -> R.string.style_editor_now_playing_surface_portrait
        StyleEditorPlayerSurface.EXPANDED_LANDSCAPE -> R.string.style_editor_now_playing_surface_landscape
    }

@get:StringRes
internal val NowPlayingBlockKind.labelRes: Int
    get() = when (this) {
        NowPlayingBlockKind.ARTWORK -> R.string.style_editor_block_artwork
        NowPlayingBlockKind.TITLE -> R.string.style_editor_block_title
        NowPlayingBlockKind.SUBTITLE -> R.string.style_editor_block_subtitle
        NowPlayingBlockKind.PROGRESS -> R.string.style_editor_block_progress
        NowPlayingBlockKind.CONTROLS -> R.string.style_editor_block_controls
        NowPlayingBlockKind.QUEUE -> R.string.style_editor_block_queue
        NowPlayingBlockKind.LYRICS -> R.string.style_editor_block_lyrics
    }

@get:StringRes
internal val PlayerAction.labelRes: Int
    get() = when (this) {
        PlayerAction.NONE -> R.string.style_editor_action_none
        PlayerAction.PLAY_PAUSE -> R.string.style_editor_action_play_pause
        PlayerAction.PREVIOUS -> R.string.style_editor_action_previous
        PlayerAction.NEXT -> R.string.style_editor_action_next
        PlayerAction.SHUFFLE -> R.string.style_editor_action_shuffle
        PlayerAction.REPEAT -> R.string.style_editor_action_repeat
        PlayerAction.STOP -> R.string.style_editor_action_stop
        PlayerAction.SEEK_BACK_10 -> R.string.style_editor_action_seek_back
        PlayerAction.SEEK_FORWARD_10 -> R.string.style_editor_action_seek_forward
        PlayerAction.OPEN_QUEUE -> R.string.style_editor_action_open_queue
        PlayerAction.OPEN_LYRICS -> R.string.style_editor_action_open_lyrics
        PlayerAction.FAVORITE -> R.string.style_editor_action_favorite
        PlayerAction.SLEEP_TIMER -> R.string.style_editor_action_sleep_timer
    }

@get:StringRes
internal val StyleEditorTextSlot.labelRes: Int
    get() = when (this) {
        StyleEditorTextSlot.TEXT_TITLE -> R.string.style_editor_now_playing_slot_title
        StyleEditorTextSlot.TEXT_SUBTITLE -> R.string.style_editor_now_playing_slot_subtitle
        StyleEditorTextSlot.TOP_BAR_TITLE -> R.string.style_editor_now_playing_slot_top_bar_title
        StyleEditorTextSlot.TOP_BAR_SUBTITLE -> R.string.style_editor_now_playing_slot_top_bar_subtitle
    }

/** The four editable template slots of one composition, in a stable order. */
internal val StyleEditorTextSlots: List<StyleEditorTextSlot> = StyleEditorTextSlot.entries.toList()
