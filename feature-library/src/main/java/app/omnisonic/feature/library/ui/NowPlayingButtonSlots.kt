package app.omnisonic.feature.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Forward
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import app.omnisonic.core.model.style.ControlButtonStyle
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.PlayerActionRegistry
import app.omnisonic.feature.library.R
import app.omnisonic.playback.api.queue.RepeatMode
import app.omnisonic.style.ResolvedControlButton

/**
 * Ordered button slots from the resolved now-playing layout (TODO 8c): one
 * visible control per configured action in document order, sized by the slot's
 * resolved token. Every supported action without a visible slot stays reachable
 * through the "More actions" overflow, and both paths dispatch the same
 * command (F-23). A NONE slot renders nothing.
 *
 * STOP is destructive: its slot or overflow item opens the confirmation and the
 * command only dispatches after the user confirms (`D-89`).
 *
 * [isPlaying], [shuffleEnabled] and [repeatMode] are playback state, not style
 * data: they pick the play/pause glyph and an active slot's tint, so the
 * resolved composition keeps its shipped look.
 */
@Composable
fun NowPlayingButtonSlots(
    buttons: List<ResolvedControlButton>,
    onAction: (PlayerAction) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    shuffleEnabled: Boolean = false,
    repeatMode: RepeatMode = RepeatMode.OFF,
    overflowActions: List<PlayerAction> = PlayerActionRegistry.SUPPORTED_ACTIONS
        .filter { it != PlayerAction.NONE },
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Center,
    seekBackSeconds: Int = 10,
    seekForwardSeconds: Int = 10,
) {
    val visible = buttons.filter { it.action != PlayerAction.NONE }
    val overflowed = overflowActions.filter { action ->
        action != PlayerAction.NONE && visible.none { it.action == action }
    }
    var confirmingStop by remember { mutableStateOf(false) }
    val perform: (PlayerAction) -> Unit = { action ->
        if (action == PlayerAction.STOP) confirmingStop = true else onAction(action)
    }
    Row(
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        visible.forEach { slot ->
            SlotButton(
                slot = slot,
                isPlaying = isPlaying,
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode,
                seekBackSeconds = seekBackSeconds,
                seekForwardSeconds = seekForwardSeconds,
                onClick = { perform(slot.action) },
            )
        }
        if (overflowed.isNotEmpty()) {
            var menuOpen by remember { mutableStateOf(false) }
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.now_playing_more_actions),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                overflowed.forEach { action ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                actionLabel(
                                    action,
                                    repeatMode,
                                    seekBackSeconds,
                                    seekForwardSeconds,
                                ),
                            )
                        },
                        onClick = {
                            menuOpen = false
                            perform(action)
                        },
                    )
                }
            }
        }
    }
    if (confirmingStop) {
        AlertDialog(
            onDismissRequest = { confirmingStop = false },
            title = { Text(stringResource(R.string.now_playing_stop_confirmation_title)) },
            text = { Text(stringResource(R.string.now_playing_stop_confirmation_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingStop = false
                    onAction(PlayerAction.STOP)
                }) {
                    Text(stringResource(R.string.now_playing_stop_and_clear_queue))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingStop = false }) {
                    Text(stringResource(R.string.now_playing_cancel))
                }
            },
        )
    }
}

@Composable
private fun SlotButton(
    slot: ResolvedControlButton,
    isPlaying: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    seekBackSeconds: Int,
    seekForwardSeconds: Int,
    onClick: () -> Unit,
) {
    val label = actionLabel(slot.action, repeatMode, seekBackSeconds, seekForwardSeconds)
    val icon = actionIcon(slot.action, isPlaying, repeatMode, seekBackSeconds, seekForwardSeconds)
    val tint = actionTint(slot.action, shuffleEnabled, repeatMode)
    val buttonModifier = Modifier.size(slot.size)
    when (slot.style) {
        ControlButtonStyle.DEFAULT -> IconButton(onClick = onClick, modifier = buttonModifier) {
            SlotIcon(icon, label, tint)
        }
        ControlButtonStyle.FILLED -> FilledIconButton(onClick = onClick, modifier = buttonModifier) {
            SlotIcon(icon, label, tint)
        }
        ControlButtonStyle.OUTLINED -> OutlinedIconButton(onClick = onClick, modifier = buttonModifier) {
            SlotIcon(icon, label, tint)
        }
        ControlButtonStyle.TEXT -> TextButton(onClick = onClick, modifier = buttonModifier) {
            SlotIcon(icon, label, tint)
        }
    }
}

@Composable
private fun SlotIcon(icon: ImageVector, label: String, tint: Color?) {
    if (tint == null) {
        Icon(imageVector = icon, contentDescription = label)
    } else {
        Icon(imageVector = icon, contentDescription = label, tint = tint)
    }
}

@Composable
private fun actionLabel(
    action: PlayerAction,
    repeatMode: RepeatMode,
    seekBackSeconds: Int,
    seekForwardSeconds: Int,
): String = when (action) {
    PlayerAction.NONE -> ""
    PlayerAction.PLAY_PAUSE -> stringResource(R.string.now_playing_play_pause)
    PlayerAction.PREVIOUS -> stringResource(R.string.now_playing_previous)
    PlayerAction.NEXT -> stringResource(R.string.now_playing_next)
    PlayerAction.SHUFFLE -> stringResource(R.string.now_playing_shuffle)
    // T8F1-001/C01.4: the ONE state has its own icon, so it must also have its
    // own spoken/overflow label; the resource already exists for exactly this.
    PlayerAction.REPEAT -> if (repeatMode == RepeatMode.ONE) {
        stringResource(R.string.now_playing_repeat_one)
    } else {
        stringResource(R.string.now_playing_repeat)
    }
    PlayerAction.SEEK_BACK_10 -> stringResource(R.string.now_playing_seek_back_seconds, seekBackSeconds)
    PlayerAction.SEEK_FORWARD_10 -> stringResource(R.string.now_playing_seek_forward_seconds, seekForwardSeconds)
    PlayerAction.OPEN_QUEUE -> stringResource(R.string.now_playing_queue)
    PlayerAction.OPEN_LYRICS -> stringResource(R.string.now_playing_lyrics)
    PlayerAction.STOP -> stringResource(R.string.now_playing_stop_and_clear_queue)
    PlayerAction.FAVORITE -> throw IllegalArgumentException("action 'FAVORITE' is not supported (D-89)")
    PlayerAction.SLEEP_TIMER -> throw IllegalArgumentException("action 'SLEEP_TIMER' is not supported (D-89)")
}

@Composable
private fun actionTint(
    action: PlayerAction,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
): Color? = when (action) {
    PlayerAction.SHUFFLE -> if (shuffleEnabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    PlayerAction.REPEAT -> if (repeatMode == RepeatMode.OFF) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.primary
    }

    else -> null
}

private fun actionIcon(
    action: PlayerAction,
    isPlaying: Boolean,
    repeatMode: RepeatMode,
    seekBackSeconds: Int,
    seekForwardSeconds: Int,
): ImageVector = when (action) {
    PlayerAction.PLAY_PAUSE -> if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow
    PlayerAction.PREVIOUS -> Icons.Filled.SkipPrevious
    PlayerAction.NEXT -> Icons.Filled.SkipNext
    PlayerAction.SHUFFLE -> Icons.Filled.Shuffle
    PlayerAction.REPEAT -> if (repeatMode == RepeatMode.ONE) {
        Icons.Filled.RepeatOne
    } else {
        Icons.Filled.Repeat
    }
    PlayerAction.SEEK_BACK_10 -> if (seekBackSeconds == 10) Icons.Filled.Replay10 else Icons.Filled.Replay
    PlayerAction.SEEK_FORWARD_10 -> if (seekForwardSeconds == 10) Icons.Filled.Forward10 else Icons.Filled.Forward
    PlayerAction.OPEN_QUEUE -> Icons.Filled.QueueMusic
    PlayerAction.OPEN_LYRICS -> Icons.AutoMirrored.Filled.Notes
    PlayerAction.STOP -> Icons.Filled.Stop
    PlayerAction.NONE,
    PlayerAction.FAVORITE,
    PlayerAction.SLEEP_TIMER,
    -> Icons.Filled.PlayArrow
}
