package app.omnisonic.feature.settings.styleeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import app.omnisonic.core.model.style.CompactPlayerSize
import app.omnisonic.core.model.style.StyleColorChoice
import app.omnisonic.core.model.style.StyleColorRole
import app.omnisonic.core.model.style.ThumbnailRotation
import app.omnisonic.core.model.style.ThumbnailShape
import app.omnisonic.feature.settings.R
import app.omnisonic.style.OmnisonicTheme

/**
 * The Compact player card of the Now playing area (`style-editor.md` §Compact
 * player). It is visible only while the compact composition is selected and
 * edits only the identifiers that can render today: geometry, thumbnail,
 * colours and seek amounts. Every control is labelled and non-gestural, every
 * write is one committed ViewModel edit, and a field reset is offered only when
 * that field differs from the derivation base.
 */
@Composable
fun StyleEditorCompactCard(
    state: StyleEditorCompactState,
    callbacks: StyleEditorCompactCallbacks = StyleEditorCompactCallbacks(),
    modifier: Modifier = Modifier,
) {
    if (state.surface != StyleEditorPlayerSurface.COMPACT) return
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val enabled = state.activeId != null && state.pendingField == null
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.style_editor_compact_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (state.pendingField != null) {
                    Text(
                        text = stringResource(R.string.style_editor_styles_working),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            GeometrySection(state, enabled, callbacks)
            FloatingSection()
            ThumbnailSection(state, enabled, callbacks)
            ColourSection(state, enabled, callbacks)
            SeekSection(state, enabled, callbacks)
            state.failure?.let { failure ->
                Text(
                    text = stringResource(R.string.style_editor_compact_failure, failure.message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeometrySection(
    state: StyleEditorCompactState,
    enabled: Boolean,
    callbacks: StyleEditorCompactCallbacks,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        SectionTitle(stringResource(R.string.style_editor_compact_geometry_title))
        val sizeLabels = listOf(
            stringResource(R.string.style_editor_compact_size_small),
            stringResource(R.string.style_editor_compact_size_default),
            stringResource(R.string.style_editor_compact_size_large),
        )
        CompactChoiceRow(
            label = stringResource(R.string.style_editor_compact_size_label),
            options = CompactPlayerSize.entries.map { size ->
                sizeLabels[size.ordinal] to (state.geometry.size == size)
            },
            enabled = enabled,
            onSelect = { index -> callbacks.onSetSize(CompactPlayerSize.entries[index]) },
        )
        CompactStepperRow(
            label = stringResource(R.string.style_editor_compact_margin_top),
            valueText = dpValue(state.geometry.margins.top),
            canDecrease = state.geometry.margins.top > COMPACT_MARGIN_RANGE.start,
            canIncrease = state.geometry.margins.top < COMPACT_MARGIN_RANGE.endInclusive,
            canReset = state.canReset(StyleEditorCompactField.MARGIN_TOP),
            enabled = enabled,
            onDecrease = { callbacks.onStepMargin(StyleEditorCompactField.MARGIN_TOP, -1) },
            onIncrease = { callbacks.onStepMargin(StyleEditorCompactField.MARGIN_TOP, 1) },
            onReset = { callbacks.onResetField(StyleEditorCompactField.MARGIN_TOP) },
        )
        CompactStepperRow(
            label = stringResource(R.string.style_editor_compact_margin_start),
            valueText = dpValue(state.geometry.margins.start),
            canDecrease = state.geometry.margins.start > COMPACT_MARGIN_RANGE.start,
            canIncrease = state.geometry.margins.start < COMPACT_MARGIN_RANGE.endInclusive,
            canReset = state.canReset(StyleEditorCompactField.MARGIN_START),
            enabled = enabled,
            onDecrease = { callbacks.onStepMargin(StyleEditorCompactField.MARGIN_START, -1) },
            onIncrease = { callbacks.onStepMargin(StyleEditorCompactField.MARGIN_START, 1) },
            onReset = { callbacks.onResetField(StyleEditorCompactField.MARGIN_START) },
        )
        CompactStepperRow(
            label = stringResource(R.string.style_editor_compact_margin_end),
            valueText = dpValue(state.geometry.margins.end),
            canDecrease = state.geometry.margins.end > COMPACT_MARGIN_RANGE.start,
            canIncrease = state.geometry.margins.end < COMPACT_MARGIN_RANGE.endInclusive,
            canReset = state.canReset(StyleEditorCompactField.MARGIN_END),
            enabled = enabled,
            onDecrease = { callbacks.onStepMargin(StyleEditorCompactField.MARGIN_END, -1) },
            onIncrease = { callbacks.onStepMargin(StyleEditorCompactField.MARGIN_END, 1) },
            onReset = { callbacks.onResetField(StyleEditorCompactField.MARGIN_END) },
        )
        CompactStepperRow(
            label = stringResource(R.string.style_editor_compact_margin_bottom),
            valueText = dpValue(state.geometry.margins.bottom),
            canDecrease = state.geometry.margins.bottom > COMPACT_MARGIN_RANGE.start,
            canIncrease = state.geometry.margins.bottom < COMPACT_MARGIN_RANGE.endInclusive,
            canReset = state.canReset(StyleEditorCompactField.MARGIN_BOTTOM),
            enabled = enabled,
            onDecrease = { callbacks.onStepMargin(StyleEditorCompactField.MARGIN_BOTTOM, -1) },
            onIncrease = { callbacks.onStepMargin(StyleEditorCompactField.MARGIN_BOTTOM, 1) },
            onReset = { callbacks.onResetField(StyleEditorCompactField.MARGIN_BOTTOM) },
        )
        CompactStepperRow(
            label = stringResource(R.string.style_editor_compact_corner_radius),
            valueText = dpValue(state.geometry.cornerRadiusDp),
            canDecrease = state.geometry.cornerRadiusDp > COMPACT_CORNER_RANGE.start,
            canIncrease = state.geometry.cornerRadiusDp < COMPACT_CORNER_RANGE.endInclusive,
            canReset = state.canReset(StyleEditorCompactField.CORNER_RADIUS),
            enabled = enabled,
            onDecrease = { callbacks.onStepCornerRadius(-1) },
            onIncrease = { callbacks.onStepCornerRadius(1) },
            onReset = { callbacks.onResetField(StyleEditorCompactField.CORNER_RADIUS) },
        )
        CompactSwitchRow(
            label = stringResource(R.string.style_editor_compact_left_handed),
            description = stringResource(R.string.style_editor_compact_left_handed_desc),
            checked = state.geometry.leftHanded,
            enabled = enabled,
            onChange = callbacks.onSetLeftHanded,
        )
        if (state.canReset(StyleEditorCompactField.LEFT_HANDED)) {
            CompactResetButton(
                label = stringResource(R.string.style_editor_compact_left_handed),
                enabled = enabled,
                onReset = { callbacks.onResetField(StyleEditorCompactField.LEFT_HANDED) },
            )
        }
    }
}

@Composable
private fun CompactUnavailableNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun FloatingSection() {
    val spacing = OmnisonicTheme.tokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        SectionTitle(stringResource(R.string.style_editor_compact_floating_title))
        // No floating surface exists in this build, and the schema keeps the
        // floating fields out until one does, so these controls are always
        // disabled and explain why instead of pretending to save a value.
        val unavailable = stringResource(R.string.style_editor_compact_floating_unavailable)
        CompactSwitchRow(
            label = stringResource(R.string.style_editor_compact_floating),
            description = unavailable,
            checked = false,
            enabled = false,
            onChange = {},
        )
        CompactSwitchRow(
            label = stringResource(R.string.style_editor_compact_floating_protection),
            description = null,
            checked = false,
            enabled = false,
            onChange = {},
        )
        CompactSwitchRow(
            label = stringResource(R.string.style_editor_compact_floating_shadow),
            description = null,
            checked = false,
            enabled = false,
            onChange = {},
        )
    }
}

@Composable
private fun ThumbnailSection(
    state: StyleEditorCompactState,
    enabled: Boolean,
    callbacks: StyleEditorCompactCallbacks,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        SectionTitle(stringResource(R.string.style_editor_compact_thumbnail_title))
        val shapeLabels = mapOf(
            ThumbnailShape.SQUARE to stringResource(R.string.style_editor_compact_thumbnail_shape_square),
            ThumbnailShape.ROUNDED to stringResource(R.string.style_editor_compact_thumbnail_shape_rounded),
            ThumbnailShape.CIRCLE to stringResource(R.string.style_editor_compact_thumbnail_shape_circle),
        )
        CompactChoiceRow(
            label = stringResource(R.string.style_editor_compact_thumbnail_shape),
            options = ThumbnailShape.entries.map { shape ->
                shapeLabels.getValue(shape) to (state.thumbnail.shape == shape)
            },
            enabled = enabled,
            onSelect = { index -> callbacks.onSetThumbnailShape(ThumbnailShape.entries[index]) },
        )
        val cornerPercent = state.thumbnail.cornerPercent
        CompactStepperRow(
            label = stringResource(R.string.style_editor_compact_thumbnail_corner),
            valueText = if (cornerPercent == null) {
                stringResource(R.string.style_editor_compact_value_default)
            } else {
                stringResource(R.string.style_editor_compact_value_percent, numberText(cornerPercent))
            },
            canDecrease = cornerPercent == null || cornerPercent > COMPACT_THUMBNAIL_CORNER_RANGE.start,
            canIncrease = cornerPercent == null || cornerPercent < COMPACT_THUMBNAIL_CORNER_RANGE.endInclusive,
            canReset = state.canReset(StyleEditorCompactField.THUMBNAIL_CORNER),
            enabled = enabled,
            onDecrease = { callbacks.onStepThumbnailCorner(-1) },
            onIncrease = { callbacks.onStepThumbnailCorner(1) },
            onReset = { callbacks.onResetField(StyleEditorCompactField.THUMBNAIL_CORNER) },
        )
        CompactSwitchRow(
            label = stringResource(R.string.style_editor_compact_thumbnail_click_toggle),
            description = null,
            checked = state.thumbnail.clickTogglesPlayPause,
            enabled = enabled,
            onChange = callbacks.onSetThumbnailClickToggle,
        )
        if (state.canReset(StyleEditorCompactField.THUMBNAIL_CLICK_TOGGLES)) {
            CompactResetButton(
                label = stringResource(R.string.style_editor_compact_thumbnail_click_toggle),
                enabled = enabled,
                onReset = { callbacks.onResetField(StyleEditorCompactField.THUMBNAIL_CLICK_TOGGLES) },
            )
        }
        CompactSwitchRow(
            label = stringResource(R.string.style_editor_compact_thumbnail_show_pause),
            description = null,
            checked = state.thumbnail.showPauseButton,
            enabled = enabled,
            onChange = callbacks.onSetThumbnailShowPause,
        )
        if (state.canReset(StyleEditorCompactField.THUMBNAIL_PAUSE_BUTTON)) {
            CompactResetButton(
                label = stringResource(R.string.style_editor_compact_thumbnail_show_pause),
                enabled = enabled,
                onReset = { callbacks.onResetField(StyleEditorCompactField.THUMBNAIL_PAUSE_BUTTON) },
            )
        }
        val animatedSupported = state.capabilities.animatedArtwork
        CompactSwitchRow(
            label = stringResource(R.string.style_editor_compact_thumbnail_prefer_animated),
            description = if (!animatedSupported) {
                stringResource(R.string.style_editor_compact_thumbnail_animated_unavailable)
            } else {
                null
            },
            checked = false,
            enabled = false,
            onChange = {},
        )
        val rotationSupported = state.capabilities.thumbnailRotation
        val rotationLabels = mapOf(
            ThumbnailRotation.NONE to stringResource(R.string.style_editor_compact_thumbnail_rotation_none),
            ThumbnailRotation.SLOW to stringResource(R.string.style_editor_compact_thumbnail_rotation_slow),
            ThumbnailRotation.FAST to stringResource(R.string.style_editor_compact_thumbnail_rotation_fast),
        )
        CompactChoiceRow(
            label = stringResource(R.string.style_editor_compact_thumbnail_rotation),
            options = ThumbnailRotation.entries.map { rotation ->
                rotationLabels.getValue(rotation) to (state.thumbnail.rotation == rotation)
            },
            enabled = enabled && rotationSupported,
            onSelect = { index -> callbacks.onSetThumbnailRotation(ThumbnailRotation.entries[index]) },
        )
        if (!rotationSupported) {
            CompactUnavailableNote(
                stringResource(R.string.style_editor_compact_thumbnail_rotation_unavailable),
            )
        }
    }
}

@Composable
private fun ColourSection(
    state: StyleEditorCompactState,
    enabled: Boolean,
    callbacks: StyleEditorCompactCallbacks,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        SectionTitle(stringResource(R.string.style_editor_compact_colors_title))
        val adaptiveSupported = state.capabilities.adaptivePrimaryColor
        CompactSwitchRow(
            label = stringResource(R.string.style_editor_compact_adaptive_color),
            description = if (!adaptiveSupported) {
                stringResource(R.string.style_editor_compact_adaptive_unavailable)
            } else {
                null
            },
            checked = false,
            enabled = false,
            onChange = {},
        )
        CompactColorPicker(
            label = stringResource(R.string.style_editor_compact_button_color),
            choice = state.buttonColor,
            canReset = state.canReset(StyleEditorCompactField.BUTTON_COLOR),
            enabled = enabled,
            onSelectRole = callbacks.onSetButtonColorRole,
            onHexChange = callbacks.onSetButtonColorHex,
            onReset = { callbacks.onResetField(StyleEditorCompactField.BUTTON_COLOR) },
        )
        CompactColorPicker(
            label = stringResource(R.string.style_editor_compact_progress_color),
            choice = state.progressColor,
            canReset = state.canReset(StyleEditorCompactField.PROGRESS_COLOR),
            enabled = enabled,
            onSelectRole = callbacks.onSetProgressColorRole,
            onHexChange = callbacks.onSetProgressColorHex,
            onReset = { callbacks.onResetField(StyleEditorCompactField.PROGRESS_COLOR) },
        )
        CompactSwitchRow(
            label = stringResource(R.string.style_editor_compact_progress_invert),
            description = null,
            checked = state.progressInvertColors,
            enabled = enabled,
            onChange = callbacks.onSetProgressInvert,
        )
        if (state.canReset(StyleEditorCompactField.PROGRESS_INVERT)) {
            CompactResetButton(
                label = stringResource(R.string.style_editor_compact_progress_invert),
                enabled = enabled,
                onReset = { callbacks.onResetField(StyleEditorCompactField.PROGRESS_INVERT) },
            )
        }
        val bufferSupported = state.capabilities.progressBuffer
        CompactSwitchRow(
            label = stringResource(R.string.style_editor_compact_progress_buffer),
            description = if (!bufferSupported) {
                stringResource(R.string.style_editor_compact_progress_buffer_unavailable)
            } else {
                null
            },
            checked = false,
            enabled = false,
            onChange = {},
        )
    }
}

@Composable
private fun SeekSection(
    state: StyleEditorCompactState,
    enabled: Boolean,
    callbacks: StyleEditorCompactCallbacks,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        SectionTitle(stringResource(R.string.style_editor_compact_seek_title))
        val swipeSupported = state.capabilities.swipeToSkip
        CompactSwitchRow(
            label = stringResource(R.string.style_editor_compact_swipe_to_skip),
            description = if (!swipeSupported) {
                stringResource(R.string.style_editor_compact_swipe_unavailable)
            } else {
                null
            },
            checked = false,
            enabled = false,
            onChange = {},
        )
        CompactStepperRow(
            label = stringResource(R.string.style_editor_compact_seek_back),
            valueText = stringResource(R.string.style_editor_compact_value_seconds, state.seek.backSeconds),
            canDecrease = state.seek.backSeconds > COMPACT_SEEK_RANGE.first,
            canIncrease = state.seek.backSeconds < COMPACT_SEEK_RANGE.last,
            canReset = state.canReset(StyleEditorCompactField.SEEK_BACK),
            enabled = enabled,
            onDecrease = { callbacks.onStepSeekBack(-1) },
            onIncrease = { callbacks.onStepSeekBack(1) },
            onReset = { callbacks.onResetField(StyleEditorCompactField.SEEK_BACK) },
        )
        CompactStepperRow(
            label = stringResource(R.string.style_editor_compact_seek_forward),
            valueText = stringResource(R.string.style_editor_compact_value_seconds, state.seek.forwardSeconds),
            canDecrease = state.seek.forwardSeconds > COMPACT_SEEK_RANGE.first,
            canIncrease = state.seek.forwardSeconds < COMPACT_SEEK_RANGE.last,
            canReset = state.canReset(StyleEditorCompactField.SEEK_FORWARD),
            enabled = enabled,
            onDecrease = { callbacks.onStepSeekForward(-1) },
            onIncrease = { callbacks.onStepSeekForward(1) },
            onReset = { callbacks.onResetField(StyleEditorCompactField.SEEK_FORWARD) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactChoiceRow(
    label: String,
    options: List<Pair<String, Boolean>>,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xxs),
        ) {
            options.forEachIndexed { index, (optionLabel, selected) ->
                val description = stringResource(
                    R.string.style_editor_compact_choice_a11y,
                    label,
                    optionLabel,
                )
                Row(
                    modifier = Modifier
                        .semantics(mergeDescendants = true) { contentDescription = description }
                        .selectable(
                            selected = selected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onSelect(index) },
                        )
                        .padding(vertical = spacing.xxs, horizontal = spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selected, onClick = null, enabled = enabled)
                    Text(
                        text = optionLabel,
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
private fun CompactStepperRow(
    label: String,
    valueText: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    canReset: Boolean,
    enabled: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onReset: () -> Unit,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    val decreaseDescription = stringResource(R.string.style_editor_compact_decrease_a11y, label)
    val increaseDescription = stringResource(R.string.style_editor_compact_increase_a11y, label)
    val resetLabel = stringResource(R.string.style_editor_now_playing_reset)
    val resetDescription = stringResource(R.string.style_editor_compact_reset_a11y, label)
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(
                onClick = onDecrease,
                enabled = enabled && canDecrease,
                modifier = Modifier.semantics {
                    role = Role.Button
                    contentDescription = decreaseDescription
                },
            ) {
                Text(stringResource(R.string.style_editor_compact_decrease))
            }
            TextButton(
                onClick = onIncrease,
                enabled = enabled && canIncrease,
                modifier = Modifier.semantics {
                    role = Role.Button
                    contentDescription = increaseDescription
                },
            ) {
                Text(stringResource(R.string.style_editor_compact_increase))
            }
        }
        if (canReset) {
            TextButton(
                onClick = onReset,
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

@Composable
private fun CompactSwitchRow(
    label: String,
    description: String?,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            modifier = Modifier.semantics {
                role = Role.Switch
                contentDescription = label
            },
        )
    }
}

@Composable
private fun CompactResetButton(
    label: String,
    enabled: Boolean,
    onReset: () -> Unit,
) {
    val resetLabel = stringResource(R.string.style_editor_now_playing_reset)
    val resetDescription = stringResource(R.string.style_editor_compact_reset_a11y, label)
    TextButton(
        onClick = onReset,
        enabled = enabled,
        modifier = Modifier.semantics {
            role = Role.Button
            contentDescription = resetDescription
        },
    ) {
        Text(resetLabel)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactColorPicker(
    label: String,
    choice: StyleColorChoice?,
    canReset: Boolean,
    enabled: Boolean,
    onSelectRole: (StyleColorRole?) -> Unit,
    onHexChange: (String) -> Unit,
    onReset: () -> Unit,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    val noOverride = stringResource(R.string.style_editor_compact_color_no_override)
    val roleLabels = StyleColorRole.entries.associateWith { role ->
        when (role) {
            StyleColorRole.ON_SURFACE -> stringResource(R.string.style_editor_compact_color_on_surface)
            StyleColorRole.ON_SURFACE_VARIANT ->
                stringResource(R.string.style_editor_compact_color_on_surface_variant)

            StyleColorRole.PRIMARY -> stringResource(R.string.style_editor_compact_color_primary)
            StyleColorRole.SECONDARY -> stringResource(R.string.style_editor_compact_color_secondary)
            StyleColorRole.TERTIARY -> stringResource(R.string.style_editor_compact_color_tertiary)
            StyleColorRole.ERROR -> stringResource(R.string.style_editor_compact_color_error)
            StyleColorRole.CUSTOM -> stringResource(R.string.style_editor_compact_color_custom)
        }
    }
    val options = buildList {
        add(noOverride to (choice == null))
        StyleColorRole.entries.forEach { role -> add(roleLabels.getValue(role) to (choice?.role == role)) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
        CompactChoiceRow(
            label = label,
            options = options,
            enabled = enabled,
            onSelect = { index ->
                onSelectRole(if (index == 0) null else StyleColorRole.entries[index - 1])
            },
        )
        val hexLabel = stringResource(R.string.style_editor_compact_color_hex)
        val hexDescription = stringResource(R.string.style_editor_compact_color_hex_a11y, label)
        var hexDraft by remember(label, choice?.role, choice?.customHex) {
            mutableStateOf(choice?.customHex.orEmpty())
        }
        Text(
            text = hexLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    MaterialTheme.colorScheme.surface,
                    RoundedCornerShape(OmnisonicTheme.tokens.shapes.medium),
                )
                .padding(spacing.xs),
        ) {
            BasicTextField(
                value = hexDraft,
                onValueChange = { text ->
                    hexDraft = text
                    onHexChange(text)
                },
                enabled = enabled,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = hexDescription },
            )
        }
        if (canReset) {
            CompactResetButton(label = label, enabled = enabled, onReset = onReset)
        }
    }
}

@Composable
private fun dpValue(value: Float): String =
    stringResource(R.string.style_editor_compact_value_dp, numberText(value))

private fun numberText(value: Float): String =
    if (value % 1f == 0f) value.toInt().toString() else value.toString()
