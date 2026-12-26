package app.omnisonic.feature.library.nowplaying

import app.omnisonic.core.model.style.PlayerAction

/**
 * The production command for every supported slot action (D-89, TODO 8c):
 * a configured button slot and its "More actions" overflow twin both dispatch
 * through this one matrix, so no rendered action can lack a command and the
 * two paths can be proven to dispatch identically (F-23).
 *
 * STOP is destructive and must only be dispatched after the visible
 * confirmation in the slot UI; the other actions are immediate.
 */
class PlayerActionCommands(
    private val viewModel: NowPlayingViewModel,
    private val openQueue: () -> Unit,
    private val openLyrics: () -> Unit,
    private val seekBackMs: Long = DEFAULT_SEEK_STEP_MS,
    private val seekForwardMs: Long = DEFAULT_SEEK_STEP_MS,
) {

    fun dispatch(action: PlayerAction) {
        when (action) {
            PlayerAction.NONE -> Unit
            PlayerAction.PLAY_PAUSE -> viewModel.togglePlayPause()
            PlayerAction.PREVIOUS -> viewModel.previous()
            PlayerAction.NEXT -> viewModel.next()
            PlayerAction.SHUFFLE -> viewModel.toggleShuffle()
            PlayerAction.REPEAT -> viewModel.cycleRepeat()
            PlayerAction.SEEK_BACK_10 -> viewModel.seekBy(-seekBackMs)
            PlayerAction.SEEK_FORWARD_10 -> viewModel.seekBy(seekForwardMs)
            PlayerAction.OPEN_QUEUE -> openQueue()
            PlayerAction.OPEN_LYRICS -> openLyrics()
            PlayerAction.STOP -> viewModel.stop()
            PlayerAction.FAVORITE,
            PlayerAction.SLEEP_TIMER,
            -> throw IllegalArgumentException("action '${action.name}' is not supported (D-89)")
        }
    }
}

const val DEFAULT_SEEK_STEP_MS: Long = 10_000L