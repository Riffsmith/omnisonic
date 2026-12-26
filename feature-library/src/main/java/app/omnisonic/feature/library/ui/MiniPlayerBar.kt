package app.omnisonic.feature.library.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimationRepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.StyleTemplateValues
import app.omnisonic.core.model.style.ThumbnailShape
import app.omnisonic.feature.library.R
import app.omnisonic.feature.library.nowplaying.DEFAULT_SEEK_STEP_MS
import app.omnisonic.feature.library.miniplayer.MiniPlayerExpandRules
import app.omnisonic.feature.library.miniplayer.MiniPlayerSettle
import app.omnisonic.feature.library.miniplayer.MiniPlayerUiState
import app.omnisonic.feature.library.player.PlayerSheetStops
import app.omnisonic.feature.library.player.PlayerSheetVelocity
import app.omnisonic.playback.api.queue.RepeatMode
import app.omnisonic.provider.api.CoverImageKey
import app.omnisonic.style.GestureTwin
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.ResolvedPlayerText
import app.omnisonic.style.ResolvedThumbnail
import app.omnisonic.style.ResolvedTextBlock
import app.omnisonic.style.SwipeAxis
import app.omnisonic.style.SwipeZone
import app.omnisonic.style.SwipeZoneRegistry
import app.omnisonic.style.SwipeZoneRole
import app.omnisonic.style.SwipeZoneRules
import app.omnisonic.style.gestureTwins
import app.omnisonic.style.resolveText
import app.omnisonic.style.swipeZone
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Compact bar above the navigation slot (UI_SPEC.md §3.10) rendered from the
 * resolved `nowPlaying.compact` composition (TODO 8f1). Purely a function of
 * [MiniPlayerUiState]; hidden by the caller when nothing is playing.
 *
 * The bar has one row, painted from the resolved block sequence: ARTWORK is the
 * thumbnail, adjacent TITLE/SUBTITLE blocks form the text column, CONTROLS the
 * ordered button slots (default previous / play-pause / next) and PROGRESS the
 * bottom-docked hairline. Reordering the compact blocks therefore reorders the
 * painted slots; a hidden block is simply absent and the bar never invents one
 * (`docs/omnisonic/style/style-nowplaying.md` §Compact). The compact surface has
 * no independent fixed top bar and no secondary QUEUE/LYRICS row: the decoder
 * rejects those surfaces (T8A-02/T8A-03), so nothing resolved is left unpainted.
 *
 * The bar is a vertical drag handle (drag up = expand, tap = expand — the
 * button twin, UI_SPEC.md §1.3). The whole bar carries the "Expand player"
 * label, so the controls themselves are the slots. The drag is claimed through
 * the SwipeZone contract; expand navigates at the settle decision and collapse
 * springs back with `MotionTokens.nowPlayingExpand`
 * (ui/player-ux-fixes.md §3.3-3.5).
 *
 * When the host supplies [sheetDrag] the drag instead moves the player sheet
 * pixel-for-pixel (ui/player-sheet.md §2): the bar forwards raw deltas and the
 * release velocity, and the sheet's own settle drives the motion. The bar is
 * then the sheet's peek detent — [sheetPosition] makes it a pure function of
 * the sheet (it slides out as the sheet expands), so no second animation
 * system runs next to the sheet.
 */
@Composable
fun MiniPlayerBar(
    state: MiniPlayerUiState,
    swipeZoneRegistry: SwipeZoneRegistry,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    sheetDrag: PlayerSheetDrag? = null,
    sheetPosition: (() -> Float)? = null,
    albumTitle: String? = null,
    shuffleEnabled: Boolean = false,
    repeatMode: RepeatMode = RepeatMode.OFF,
    onAction: (PlayerAction) -> Unit = { action ->
        previewCompactAction(
            action = action,
            onTogglePlayPause = onTogglePlayPause,
            onPrevious = onPrevious,
            onNext = onNext,
        )
    },
) {
    val entry = state.entry ?: return
    val tokens = OmnisonicTheme.tokens
    val surface = tokens.surfaces.miniPlayer
    val player = tokens.nowPlaying.compact
    val model = compactBarModel(player)
    val compactChrome = player.compactChrome
    val geometry = compactChrome?.geometry
    val thumbnail = compactChrome?.thumbnail
    val barHeight = geometry?.barHeight ?: tokens.layout.nowPlayingBarHeight
    val leftHanded = geometry?.leftHanded == true
    val seek = compactChrome?.seek
    val seekBackSeconds = ((seek?.backMs ?: DEFAULT_SEEK_STEP_MS) / 1000L).toInt()
    val seekForwardSeconds = ((seek?.forwardMs ?: DEFAULT_SEEK_STEP_MS) / 1000L).toInt()
    val text = player.resolveText(
        StyleTemplateValues(
            title = entry.title,
            artist = entry.artistName,
            album = albumTitle,
        ),
    )
    val expandLabel = stringResource(R.string.mini_player_expand)
    val twins = remember(expandLabel) {
        listOf(GestureTwin(GESTURE_MINI_EXPAND, expandLabel, expandLabel))
    }
    val density = LocalDensity.current
    val travelPx = with(density) { barHeight.toPx() }
    val liftPx = with(density) { tokens.spacing.xl.toPx() }
    val barExitPx = with(density) {
        (barHeight + tokens.spacing.md).toPx()
    }
    val motion = tokens.motion.nowPlayingExpand
    val expandSpec = remember(motion) {
        spring<Float>(dampingRatio = motion.dampingRatio, stiffness = motion.stiffness)
    }
    val context = LocalContext.current
    val flingVelocityPx = remember(context) {
        android.view.ViewConfiguration.get(context).scaledMinimumFlingVelocity.toFloat()
    }
    val scope = rememberCoroutineScope()
    val sheetDragState = rememberUpdatedState(sheetDrag)
    var expandFraction by remember { mutableFloatStateOf(MiniPlayerExpandRules.COLLAPSED) }
    // The hairline freezes while the expand gesture owns the bar (drag through
    // settle) so 500 ms ticker updates do not fight the lift animation; it
    // resumes from live state once the gesture is over.
    var progressHold by remember { mutableStateOf(false) }
    var heldProgress by remember { mutableFloatStateOf(0f) }
    val hairlineProgress by animateFloatAsState(
        targetValue = if (progressHold) heldProgress else state.progress,
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = geometry?.margins?.start ?: 0.dp,
                end = geometry?.margins?.end ?: 0.dp,
                top = geometry?.margins?.top ?: 0.dp,
                bottom = geometry?.margins?.bottom ?: 0.dp,
            ),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = surface.alpha),
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = if ((geometry?.cornerRadius ?: 0.dp) > 0.dp) {
                RoundedCornerShape(geometry!!.cornerRadius)
            } else {
                RectangleShape
            },
            border = if (surface.borderAlpha > 0f) {
                BorderStroke(
                    Dp.Hairline,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = surface.borderAlpha),
                )
            } else {
                null
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .then(
                    if (sheetPosition == null) {
                        Modifier
                    } else {
                        Modifier.graphicsLayer {
                            val exit = barExitProgress(sheetPosition())
                            translationY = exit * barExitPx
                            alpha = 1f - exit
                        }
                    },
                )
                .swipeZone(swipeZoneRegistry, SwipeAxis.VERTICAL, SwipeZoneRole.DRAG_HANDLE)
                .gestureTwins(twins) { onExpand() }
                .pointerInput(expandSpec, travelPx, flingVelocityPx) {
                val dragZone = SwipeZone(
                    key = DRAG_ZONE_KEY,
                    axis = SwipeAxis.VERTICAL,
                    role = SwipeZoneRole.DRAG_HANDLE,
                )
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val tracker = PlayerSheetVelocity()
                    tracker.add(down)
                    var claimed = false
                    var startFraction = expandFraction
                    var lastY = down.position.y
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val dx = change.position.x - down.position.x
                        val dy = change.position.y - down.position.y
                        val deltaY = change.position.y - lastY
                        lastY = change.position.y
                        tracker.add(change)
                        if (!claimed &&
                            SwipeZoneRules.claims(dragZone, dx, dy, viewConfiguration.touchSlop)
                        ) {
                            claimed = true
                            startFraction = expandFraction
                            if (sheetDragState.value == null) {
                                progressHold = true
                                heldProgress = hairlineProgress
                            }
                        }
                        if (claimed) {
                            event.changes.forEach { it.consume() }
                            val sheet = sheetDragState.value
                            if (sheet != null) {
                                sheet.onDrag(deltaY)
                            } else {
                                expandFraction =
                                    MiniPlayerExpandRules.dragProgress(startFraction, dy, travelPx)
                            }
                        }
                        if (!change.pressed) {
                            if (claimed) {
                                val velocityY = tracker.velocityY()
                                val sheet = sheetDragState.value
                                if (sheet != null) {
                                    // The sheet owns the settle; the bar stays put
                                    // underneath it.
                                    sheet.onRelease(velocityY)
                                    expandFraction = MiniPlayerExpandRules.COLLAPSED
                                    break
                                }
                                val target = MiniPlayerExpandRules.settleTarget(
                                    velocityYPx = velocityY,
                                    fraction = expandFraction,
                                    velocityThresholdPx = flingVelocityPx,
                                )
                                val expanding = target == MiniPlayerSettle.EXPANDED
                                // Navigate at the settle decision, not after the
                                // spring: the now-playing route transition owns
                                // the motion from here (ui/player-ux-fixes.md §3.5).
                                if (expanding) onExpand()
                                val start = expandFraction
                                // `animate` works in fraction units: hand it the
                                // travel-normalised velocity, not raw px/s.
                                val fractionVelocity = velocityY / travelPx
                                scope.launch {
                                    animate(
                                        initialValue = start,
                                        targetValue = if (expanding) {
                                            MiniPlayerExpandRules.EXPANDED
                                        } else {
                                            MiniPlayerExpandRules.COLLAPSED
                                        },
                                        initialVelocity = fractionVelocity,
                                        animationSpec = expandSpec,
                                    ) { value, _ ->
                                        expandFraction = value
                                    }
                                    progressHold = false
                                }
                            }
                            break
                        }
                    }
                }
            }
            .semantics { contentDescription = expandLabel }
            .clickable(role = Role.Button, onClick = onExpand),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .graphicsLayer {
                        if (sheetPosition == null) {
                            translationY = -expandFraction * liftPx
                            val liftScale = 1f + expandFraction * (MAX_LIFT_SCALE - 1f)
                            scaleX = liftScale
                            scaleY = liftScale
                        }
                    }
                    .padding(horizontal = tokens.spacing.sm),
            ) {
                val slots = if (leftHanded) model.slots.reversed() else model.slots
                slots.forEach { slot ->
                    when (slot) {
                        CompactBarSlot.Artwork -> CompactThumbnail(
                            cover = entry.cover,
                            isPlaying = state.isPlaying,
                            thumbnail = thumbnail,
                            onAction = onAction,
                        )

                        is CompactBarSlot.TextColumn -> CompactTextColumn(
                            kinds = slot.blocks,
                            text = text,
                            modifier = Modifier.weight(1f),
                        )

                        CompactBarSlot.Controls -> {
                            val buttonsContent: @Composable () -> Unit = {
                                NowPlayingButtonSlots(
                                    buttons = model.buttons,
                                    onAction = onAction,
                                    isPlaying = state.isPlaying,
                                    shuffleEnabled = shuffleEnabled,
                                    repeatMode = repeatMode,
                                    overflowActions = emptyList(),
                                    horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
                                    seekBackSeconds = seekBackSeconds,
                                    seekForwardSeconds = seekForwardSeconds,
                                )
                            }
                            val buttonColor = compactChrome?.buttonColor
                            if (buttonColor != null) {
                                CompositionLocalProvider(LocalContentColor provides buttonColor) {
                                    buttonsContent()
                                }
                            } else {
                                buttonsContent()
                            }
                        }

                        CompactBarSlot.Fill -> Spacer(Modifier.weight(1f))
                    }
                }
            }
            model.progress?.let { compactProgress ->
                ProgressHairline(
                    progress = hairlineProgress,
                    rangeProgress = state.progress,
                    height = compactProgress.heightDp,
                    trackColor = compactProgress.trackColor,
                    activeColor = compactProgress.activeColor,
                )
            }
        }
        }
    }
}

@Composable
private fun CompactThumbnail(
    cover: CoverImageKey?,
    isPlaying: Boolean,
    thumbnail: ResolvedThumbnail?,
    onAction: (PlayerAction) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val thumbSize = tokens.imagery.listThumbSize
    val shape = thumbnail?.shape ?: ThumbnailShape.ROUNDED
    val corner = if (shape == ThumbnailShape.CIRCLE) {
        thumbSize * 0.5f
    } else {
        thumbnail?.cornerRadius ?: tokens.shapes.cover
    }
    val rotation = thumbnail?.degreesPerSecond ?: 0f
    val rotationDegrees = if (rotation > 0f && isPlaying) {
        val transition = rememberInfiniteTransition(label = "thumbnail-rotation")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = (360f / rotation * 1000f).roundToInt(),
                    easing = LinearEasing,
                ),
                repeatMode = AnimationRepeatMode.Restart,
            ),
            label = "thumbnail-rotation-angle",
        )
        angle
    } else {
        0f
    }
    val clickToggles = thumbnail?.clickTogglesPlayPause == true
    val toggleLabel = stringResource(R.string.mini_player_thumbnail_toggle)
    Box(
        modifier = Modifier
            .size(thumbSize)
            .then(
                if (clickToggles) {
                    Modifier
                        .clickable(role = Role.Button) { onAction(PlayerAction.PLAY_PAUSE) }
                        .semantics { contentDescription = toggleLabel }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        CoverImage(
            cover = cover,
            contentDescription = null,
            cornerRadius = corner,
            modifier = Modifier
                .size(thumbSize)
                // T8A-01: the slot tag lets a renderer test read the
                // resolved artwork position, not just its presence.
                .testTag(MINI_PLAYER_ARTWORK_TAG)
                .graphicsLayer { rotationZ = rotationDegrees },
        )
        if (thumbnail?.showPauseButton == true) {
            val pauseDescription = stringResource(
                if (isPlaying) R.string.mini_player_thumbnail_pause else R.string.mini_player_thumbnail_play,
            )
            IconButton(
                onClick = { onAction(PlayerAction.PLAY_PAUSE) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(22.dp),
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = pauseDescription,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/**
 * The compact text column: TITLE/SUBTITLE in their resolved order, each block
 * carrying its own resolved alignment and max-lines (T8B-05). The column takes
 * the row's flexible width so a non-START alignment is actually observable.
 */
@Composable
private fun CompactTextColumn(
    kinds: List<NowPlayingBlockKind>,
    text: ResolvedPlayerText,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        kinds.forEach { kind ->
            when (kind) {
                NowPlayingBlockKind.TITLE -> CompactText(
                    block = text.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                NowPlayingBlockKind.SUBTITLE -> if (text.subtitle.text.isNotEmpty()) {
                    CompactText(
                        block = text.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun CompactText(
    block: ResolvedTextBlock,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
) {
    Text(
        text = block.text,
        style = style,
        color = color,
        textAlign = when (block.alignment) {
            app.omnisonic.core.model.style.TextAlignment.START -> TextAlign.Start
            app.omnisonic.core.model.style.TextAlignment.CENTER -> TextAlign.Center
            app.omnisonic.core.model.style.TextAlignment.END -> TextAlign.End
        },
        maxLines = block.maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Preview/test fallback for the compact slots; production wires
 * [NowPlayingButtonSlots] to `PlayerActionCommands` through the host. The
 * "More actions" overflow stays a component capability (8c) and is 9d's scope,
 * so the approved bar keeps exactly its three controls.
 */
private fun previewCompactAction(
    action: PlayerAction,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    when (action) {
        PlayerAction.NONE -> Unit
        PlayerAction.PLAY_PAUSE -> onTogglePlayPause()
        PlayerAction.PREVIOUS -> onPrevious()
        PlayerAction.NEXT -> onNext()
        // Production supplies PlayerActionCommands from the shell; a rendered
        // supported action must never silently do nothing (TODO 8c T8C-02).
        else -> error(
            "compact action '${action.name}' needs the shell's PlayerActionCommands",
        )
    }
}

/**
 * The determinate progress hairline docked to the bar's bottom edge
 * (ui/player-ux-fixes.md §3.2): full-width track, fill sized by the smoothed
 * playback fraction. Non-interactive — seek lives on the now-playing screen.
 */
@Composable
private fun ProgressHairline(
    progress: Float,
    rangeProgress: Float,
    height: Dp,
    trackColor: Color,
    activeColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(rangeProgress, 0f..1f)
            }
            .background(trackColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(activeColor),
        )
    }
}

private const val GESTURE_MINI_EXPAND = "mini-expand"
private const val DRAG_ZONE_KEY = "mini-player-bar"

/** Test/consumer seam for the compact artwork slot's painted geometry (T8A-01). */
internal const val MINI_PLAYER_ARTWORK_TAG = "mini-player-artwork"

/** Drag-lift scale ceiling (`ui/player-ux-fixes.md` §3.4). */
private const val MAX_LIFT_SCALE = 1.03f

/**
 * How far the bar has left its peek slot: 0 at [PlayerSheetStops.PEEK], 1 once
 * the sheet reaches now-playing (or further up). The bar slides down and fades
 * out by that fraction, animated by the sheet's own spring.
 */
internal fun barExitProgress(position: Float): Float =
    ((PlayerSheetStops.PEEK - position) /
        (PlayerSheetStops.PEEK - PlayerSheetStops.NOW_PLAYING)).coerceIn(0f, 1f)
