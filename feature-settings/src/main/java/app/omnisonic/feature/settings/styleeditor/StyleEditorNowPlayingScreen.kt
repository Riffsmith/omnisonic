package app.omnisonic.feature.settings.styleeditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.StyleTemplatePlaceholder
import app.omnisonic.feature.settings.R
import app.omnisonic.style.OmnisonicTheme

/**
 * The now-playing layout editor (TODO 8f2, `style-editor.md` §12). It edits one
 * composition at a time — compact, expanded portrait or expanded landscape —
 * from the stored document: blocks in their stored order with labelled
 * Move up / Move down / Hide buttons (buttons are the required twin; no drag is
 * offered or claimed), hidden blocks in their own section with a Show button,
 * one Add button per block kind the composition does not yet carry, one Reset
 * button per block and per button slot (D-110 selected-entry reset), and the
 * four template slots with one Insert button per placeholder (8b). Hide and
 * Reset are offered only when the prospective whole player still validates
 * (T8R-F1/F6); a visible CONTROLS block has no visibility button at all
 * (T8R-F5), so no affordance can produce a document the decoder rejects or a
 * silent no-op. The UI performs no repository write; every operation is one
 * `StyleEditorViewModel` → `StyleEditorCommands` committed edit, which the
 * route-scoped session records as one Undo entry.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StyleEditorNowPlayingCard(
    state: StyleEditorNowPlayingState,
    onSelectSurface: (StyleEditorPlayerSurface) -> Unit,
    onMoveBlock: (NowPlayingBlockKind, Int) -> Unit,
    onSetBlockVisible: (NowPlayingBlockKind, Boolean) -> Unit,
    onInsertBlock: (NowPlayingBlockKind) -> Unit,
    onResetBlock: (NowPlayingBlockKind) -> Unit,
    onResetButton: (Int) -> Unit,
    onInsertPlaceholder: (StyleEditorTextSlot, Int, StyleTemplatePlaceholder) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val enabled = state.activeId != null && !state.pending
    Surface(
        shape = RoundedCornerShape(tokens.shapes.cornerScale.medium),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Text(
                text = stringResource(R.string.style_editor_now_playing_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            NowPlayingSurfaceSelector(
                state = state,
                enabled = enabled,
                onSelectSurface = onSelectSurface,
            )
            NowPlayingBlockList(
                title = stringResource(R.string.style_editor_now_playing_blocks_title),
                rows = state.blocks,
                enabled = enabled,
                hiddenSection = false,
                onMoveBlock = onMoveBlock,
                onSetBlockVisible = onSetBlockVisible,
                onResetBlock = onResetBlock,
            )
            if (state.hiddenBlocks.isNotEmpty()) {
                NowPlayingBlockList(
                    title = stringResource(R.string.style_editor_now_playing_hidden_title),
                    rows = state.hiddenBlocks,
                    enabled = enabled,
                    hiddenSection = true,
                    onMoveBlock = onMoveBlock,
                    onSetBlockVisible = onSetBlockVisible,
                    onResetBlock = onResetBlock,
                )
            }
            NowPlayingInsertSection(
                kinds = state.insertableKinds,
                enabled = enabled,
                onInsertBlock = onInsertBlock,
            )
            if (state.buttons.isNotEmpty()) {
                NowPlayingButtonList(
                    rows = state.buttons,
                    enabled = enabled,
                    onResetButton = onResetButton,
                )
            }
            NowPlayingTemplateSlots(
                surface = state.surface,
                rows = state.textSlots,
                failure = state.failure,
                enabled = enabled,
                onInsertPlaceholder = onInsertPlaceholder,
            )
            state.failure?.let { failure ->
                Text(
                    text = stringResource(
                        R.string.style_editor_now_playing_failure,
                        failure.message,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NowPlayingSurfaceSelector(
    state: StyleEditorNowPlayingState,
    enabled: Boolean,
    onSelectSurface: (StyleEditorPlayerSurface) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
        Text(
            text = stringResource(R.string.style_editor_now_playing_surface_label),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xxs),
        ) {
            state.surfaces.forEach { surface ->
                val label = stringResource(surface.labelRes)
                val description = stringResource(
                    R.string.style_editor_now_playing_surface_a11y,
                    label,
                )
                Row(
                    modifier = Modifier
                        .semantics(mergeDescendants = true) { contentDescription = description }
                        .selectable(
                            selected = state.surface == surface,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onSelectSurface(surface) },
                        )
                        .padding(vertical = spacing.xxs, horizontal = spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = state.surface == surface,
                        onClick = null,
                        enabled = enabled,
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = spacing.xxs),
                    )
                }
            }
        }
    }
}

@Composable
private fun NowPlayingBlockList(
    title: String,
    rows: List<StyleEditorBlockRow>,
    enabled: Boolean,
    hiddenSection: Boolean,
    onMoveBlock: (NowPlayingBlockKind, Int) -> Unit,
    onSetBlockVisible: (NowPlayingBlockKind, Boolean) -> Unit,
    onResetBlock: (NowPlayingBlockKind) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val moveUpLabel = stringResource(R.string.style_editor_now_playing_move_up)
    val moveDownLabel = stringResource(R.string.style_editor_now_playing_move_down)
    val hideLabel = stringResource(R.string.style_editor_now_playing_hide)
    val showLabel = stringResource(R.string.style_editor_now_playing_show)
    val resetLabel = stringResource(R.string.style_editor_now_playing_reset)
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        rows.forEach { row ->
            val label = stringResource(row.kind.labelRes)
            val moveUpDescription = stringResource(
                R.string.style_editor_now_playing_move_up_a11y,
                label,
            )
            val moveDownDescription = stringResource(
                R.string.style_editor_now_playing_move_down_a11y,
                label,
            )
            val hideDescription = stringResource(
                R.string.style_editor_now_playing_hide_a11y,
                label,
            )
            val showDescription = stringResource(
                R.string.style_editor_now_playing_show_a11y,
                label,
            )
            val resetDescription = stringResource(
                R.string.style_editor_now_playing_reset_block_a11y,
                label,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (!hiddenSection) {
                    TextButton(
                        onClick = { onMoveBlock(row.kind, -1) },
                        enabled = enabled && row.canMoveUp,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = moveUpDescription
                        },
                    ) {
                        Text(moveUpLabel)
                    }
                    TextButton(
                        onClick = { onMoveBlock(row.kind, 1) },
                        enabled = enabled && row.canMoveDown,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = moveDownDescription
                        },
                    ) {
                        Text(moveDownLabel)
                    }
                }
                // T8R-F5: Show belongs only to the hidden section; a visible
                // row gets Hide only when hiding it is a legal, offered
                // operation, and a visible essential block gets neither.
                if (hiddenSection) {
                    TextButton(
                        onClick = { onSetBlockVisible(row.kind, true) },
                        enabled = enabled,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = showDescription
                        },
                    ) {
                        Text(showLabel)
                    }
                } else if (row.canHide) {
                    TextButton(
                        onClick = { onSetBlockVisible(row.kind, false) },
                        enabled = enabled,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = hideDescription
                        },
                    ) {
                        Text(hideLabel)
                    }
                }
                if (row.canReset) {
                    TextButton(
                        onClick = { onResetBlock(row.kind) },
                        enabled = enabled,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = resetDescription
                        },
                    ) {
                        Text(resetLabel)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NowPlayingInsertSection(
    kinds: List<NowPlayingBlockKind>,
    enabled: Boolean,
    onInsertBlock: (NowPlayingBlockKind) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
        Text(
            text = stringResource(R.string.style_editor_now_playing_insert_title),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (kinds.isEmpty()) {
            Text(
                text = stringResource(R.string.style_editor_now_playing_insert_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xxs),
            ) {
                kinds.forEach { kind ->
                    val label = stringResource(kind.labelRes)
                    val description = stringResource(
                        R.string.style_editor_now_playing_insert_a11y,
                        label,
                    )
                    TextButton(
                        onClick = { onInsertBlock(kind) },
                        enabled = enabled,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = description
                        },
                    ) {
                        Text(
                            stringResource(R.string.style_editor_now_playing_insert, label),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NowPlayingButtonList(
    rows: List<StyleEditorButtonRow>,
    enabled: Boolean,
    onResetButton: (Int) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val resetLabel = stringResource(R.string.style_editor_now_playing_reset)
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
        Text(
            text = stringResource(R.string.style_editor_now_playing_buttons_title),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        rows.forEach { button ->
            val action = stringResource(button.action.labelRes)
            val resetDescription = stringResource(
                R.string.style_editor_now_playing_reset_button_a11y,
                action,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = action,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (button.canReset) {
                    TextButton(
                        onClick = { onResetButton(button.index) },
                        enabled = enabled,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = resetDescription
                        },
                    ) {
                        Text(resetLabel)
                    }
                }
            }
        }
    }
}

/** A test tag for one template field; the caret lives in the field's selection. */
internal fun templateFieldTag(slot: StyleEditorTextSlot): String =
    "now-playing-template-${slot.name}"

/**
 * One in-flight insert: the caret we optimistically moved to, the stored text a
 * commit must produce, and the caret to restore if the write is rejected.
 */
private data class PendingTemplateInsert(
    val slot: StyleEditorTextSlot,
    val expected: String,
    val previousCaret: Int,
)

/**
 * The four (three on compact, see T8A-02) template slots with a caret-bearing,
 * read-only text field each (TODO 8b T8B-01). Insert uses the field's caret;
 * the caret is restored to after the inserted token when the committed write
 * lands, and to its old position when the write is rejected. A non-empty
 * selection collapses to its end (its `max` offset) and the selected text is
 * kept — the command inserts at a caret, it does not replace a range. The
 * transient caret state is keyed by surface, so switching surfaces never
 * carries one slot's caret into another.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NowPlayingTemplateSlots(
    surface: StyleEditorPlayerSurface,
    rows: List<StyleEditorTextSlotRow>,
    failure: StyleEditorCommandFailure?,
    enabled: Boolean,
    onInsertPlaceholder: (StyleEditorTextSlot, Int, StyleTemplatePlaceholder) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    var carets by remember(surface) {
        mutableStateOf(emptyMap<StyleEditorTextSlot, Int>())
    }
    var pending by remember(surface) { mutableStateOf<PendingTemplateInsert?>(null) }
    LaunchedEffect(rows, failure) {
        val attempt = pending ?: return@LaunchedEffect
        val current = rows.firstOrNull { it.slot == attempt.slot }?.template
        when {
            current == attempt.expected -> pending = null
            failure != null -> {
                carets = carets + (attempt.slot to attempt.previousCaret)
                pending = null
            }
        }
    }
    if (rows.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
        Text(
            text = stringResource(R.string.style_editor_now_playing_text_title),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        rows.forEach { row ->
            val slotLabel = stringResource(row.slot.labelRes)
            val caret = (carets[row.slot] ?: row.template.length)
                .coerceIn(0, row.template.length)
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                Text(
                    text = slotLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                BasicTextField(
                    value = TextFieldValue(row.template, TextRange(caret)),
                    onValueChange = { value ->
                        carets = carets + (row.slot to value.selection.max)
                    },
                    readOnly = true,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(templateFieldTag(row.slot))
                        .semantics { contentDescription = slotLabel },
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(spacing.xxs),
                ) {
                    StyleTemplatePlaceholder.entries.forEach { placeholder ->
                        val token = placeholder.token
                        val description = stringResource(
                            R.string.style_editor_now_playing_insert_placeholder_a11y,
                            token,
                            slotLabel,
                        )
                        TextButton(
                            onClick = {
                                val insertAt = (carets[row.slot] ?: row.template.length)
                                    .coerceIn(0, row.template.length)
                                val expected = row.template.substring(0, insertAt) +
                                    token + row.template.substring(insertAt)
                                carets = carets + (row.slot to insertAt + token.length)
                                pending = PendingTemplateInsert(
                                    slot = row.slot,
                                    expected = expected,
                                    previousCaret = insertAt,
                                )
                                onInsertPlaceholder(row.slot, insertAt, placeholder)
                            },
                            enabled = enabled,
                            modifier = Modifier.semantics {
                                role = Role.Button
                                contentDescription = description
                            },
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.style_editor_now_playing_insert,
                                    token,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}
