package app.omnisonic.feature.settings.styleeditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.window.Dialog
import app.omnisonic.core.model.style.NavTab
import app.omnisonic.core.model.style.NavigationType
import app.omnisonic.feature.settings.R
import app.omnisonic.style.OmnisonicTheme
import kotlin.math.roundToInt

data class StyleEditorNavigationCallbacks(
    val onMoveTab: (NavTab, Int) -> Unit = { _, _ -> },
    val onSetTabVisible: (NavTab, Boolean) -> Unit = { _, _ -> },
    val onSetType: (StyleEditorNavigationOrientation, NavigationType) -> Unit = { _, _ -> },
    val onSetInverted: (Boolean) -> Unit = {},
    val onSetTransparency: (Float) -> Unit = {},
    val onSetFloatingEnabled: (Boolean) -> Unit = {},
    val onSetFloatingFullWidth: (Boolean) -> Unit = {},
    val onSetFloatingPadding: (Float) -> Unit = {},
    val onSetStatusEnabled: (Boolean) -> Unit = {},
    val onSetStatusTransparency: (Float) -> Unit = {},
    val onSetNavigationEnabled: (Boolean) -> Unit = {},
    val onSetNavigationTransparency: (Float) -> Unit = {},
    val onSetHomeSettingsShortcut: (Boolean) -> Unit = {},
    val onSetLibrarySettingsShortcut: (Boolean) -> Unit = {},
    val onResetField: (StyleEditorNavigationField) -> Unit = {},
    val onResetTabs: () -> Unit = {},
    val onResetNavigation: () -> Unit = {},
    val onDismissHideSettingsWarning: (Boolean) -> Unit = {},
)

@Composable
fun StyleEditorNavigationSection(
    state: StyleEditorNavigationState,
    callbacks: StyleEditorNavigationCallbacks,
    onPreviewHome: () -> Unit,
    onPreviewLibrary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val enabled = state.activeId != null && !state.pending
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        TabsCard(state, enabled, callbacks)
        TypeCard(state, enabled, callbacks)
        ToggleCard(
            title = stringResource(R.string.style_editor_navigation_inverted),
            note = stringResource(R.string.style_editor_navigation_inverted_note),
            checked = state.navigation.inverted,
            enabled = enabled,
            reset = if (state.canReset(StyleEditorNavigationField.INVERTED)) {
                {
                    callbacks.onResetField(StyleEditorNavigationField.INVERTED)
                }
            } else {
                null
            },
            onCheckedChange = callbacks.onSetInverted,
        )
        TransparencyCard(
            title = stringResource(R.string.style_editor_navigation_transparency),
            value = state.navigation.transparency,
            field = StyleEditorNavigationField.TRANSPARENCY,
            state = state,
            enabled = enabled,
            reset = if (state.canReset(StyleEditorNavigationField.TRANSPARENCY)) {
                { callbacks.onResetField(StyleEditorNavigationField.TRANSPARENCY) }
            } else {
                null
            },
            onValueChange = callbacks.onSetTransparency,
        )
        FloatingBarCard(state, enabled, callbacks)
        SystemBarCard(
            title = stringResource(R.string.style_editor_navigation_status_title),
            enabledProtection = state.navigation.statusBar.enabled,
            transparency = state.navigation.statusBar.transparency,
            field = StyleEditorNavigationField.STATUS_BAR,
            state = state,
            enabled = enabled,
            reset = if (state.canReset(StyleEditorNavigationField.STATUS_BAR)) {
                { callbacks.onResetField(StyleEditorNavigationField.STATUS_BAR) }
            } else {
                null
            },
            onSetEnabled = callbacks.onSetStatusEnabled,
            onSetTransparency = callbacks.onSetStatusTransparency,
        )
        SystemBarCard(
            title = stringResource(R.string.style_editor_navigation_bar_title),
            enabledProtection = state.navigation.navigationBar.enabled,
            transparency = state.navigation.navigationBar.transparency,
            field = StyleEditorNavigationField.NAVIGATION_BAR,
            state = state,
            enabled = enabled,
            reset = if (state.canReset(StyleEditorNavigationField.NAVIGATION_BAR)) {
                { callbacks.onResetField(StyleEditorNavigationField.NAVIGATION_BAR) }
            } else {
                null
            },
            onSetEnabled = callbacks.onSetNavigationEnabled,
            onSetTransparency = callbacks.onSetNavigationTransparency,
        )
        state.failure?.let { failure ->
            Text(
                text = stringResource(R.string.style_editor_navigation_failure, failure.message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (state.canResetNavigation) {
            val resetDescription = stringResource(R.string.style_editor_navigation_reset_a11y)
            TextButton(
                onClick = callbacks.onResetNavigation,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        role = Role.Button
                        contentDescription = resetDescription
                    },
            ) {
                Text(stringResource(R.string.style_editor_navigation_reset))
            }
        }
    }
    if (state.hideSettingsWarningVisible) {
        HideSettingsWarningDialog(
            onDismiss = callbacks.onDismissHideSettingsWarning,
            onOpenHome = { doNotShowAgain ->
                callbacks.onDismissHideSettingsWarning(doNotShowAgain)
                onPreviewHome()
            },
            onOpenLibrary = { doNotShowAgain ->
                callbacks.onDismissHideSettingsWarning(doNotShowAgain)
                onPreviewLibrary()
            },
        )
    }
}

@Composable
private fun TabsCard(
    state: StyleEditorNavigationState,
    enabled: Boolean,
    callbacks: StyleEditorNavigationCallbacks,
) {
    NavigationCard(
        title = stringResource(R.string.style_editor_navigation_tabs_title),
        note = stringResource(R.string.style_editor_navigation_tabs_note),
    ) {
        val moveUpLabel = stringResource(R.string.style_editor_rows_move_up)
        val moveDownLabel = stringResource(R.string.style_editor_rows_move_down)
        val hideLabel = stringResource(R.string.style_editor_rows_hide)
        val showLabel = stringResource(R.string.style_editor_rows_show)
        if (state.rows.isEmpty() && state.hiddenRows.isEmpty()) {
            Text(
                text = stringResource(R.string.style_editor_home_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            TabRowList(
                title = stringResource(R.string.style_editor_home_rows_title),
                rows = state.rows,
                hiddenSection = false,
                enabled = enabled,
                moveUpLabel = moveUpLabel,
                moveDownLabel = moveDownLabel,
                hideLabel = hideLabel,
                showLabel = showLabel,
                callbacks = callbacks,
            )
            if (state.hiddenRows.isNotEmpty()) {
                TabRowList(
                    title = stringResource(R.string.style_editor_navigation_tabs_hidden_title),
                    rows = state.hiddenRows,
                    hiddenSection = true,
                    enabled = enabled,
                    moveUpLabel = moveUpLabel,
                    moveDownLabel = moveDownLabel,
                    hideLabel = hideLabel,
                    showLabel = showLabel,
                    callbacks = callbacks,
                )
            }
        }
        if (state.hideSettingsInlineWarning) {
            Text(
                text = stringResource(R.string.style_editor_navigation_warning_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (state.canResetTabs) {
            val description = stringResource(R.string.style_editor_navigation_reset_tabs_a11y)
            TextButton(
                onClick = callbacks.onResetTabs,
                enabled = enabled,
                modifier = Modifier.semantics {
                    role = Role.Button
                    contentDescription = description
                },
            ) {
                Text(stringResource(R.string.style_editor_navigation_reset_tabs))
            }
        }
    }
}

@Composable
private fun TabRowList(
    title: String,
    rows: List<StyleEditorNavigationTabRow>,
    hiddenSection: Boolean,
    enabled: Boolean,
    moveUpLabel: String,
    moveDownLabel: String,
    hideLabel: String,
    showLabel: String,
    callbacks: StyleEditorNavigationCallbacks,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        rows.forEach { row ->
            val label = stringResource(row.tab.labelRes)
            val moveUpDescription = stringResource(R.string.style_editor_rows_move_up_a11y, label)
            val moveDownDescription = stringResource(R.string.style_editor_rows_move_down_a11y, label)
            val hideDescription = stringResource(R.string.style_editor_rows_hide_a11y, label)
            val showDescription = stringResource(R.string.style_editor_rows_show_a11y, label)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (hiddenSection) {
                    TextButton(
                        onClick = { callbacks.onSetTabVisible(row.tab, true) },
                        enabled = enabled,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = showDescription
                        },
                    ) {
                        Text(showLabel)
                    }
                } else {
                    TextButton(
                        onClick = { callbacks.onMoveTab(row.tab, -1) },
                        enabled = enabled && row.canMoveUp,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = moveUpDescription
                        },
                    ) {
                        Text(moveUpLabel)
                    }
                    TextButton(
                        onClick = { callbacks.onMoveTab(row.tab, 1) },
                        enabled = enabled && row.canMoveDown,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = moveDownDescription
                        },
                    ) {
                        Text(moveDownLabel)
                    }
                    TextButton(
                        onClick = { callbacks.onSetTabVisible(row.tab, false) },
                        enabled = enabled && row.canHide,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = hideDescription
                        },
                    ) {
                        Text(hideLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun TypeCard(
    state: StyleEditorNavigationState,
    enabled: Boolean,
    callbacks: StyleEditorNavigationCallbacks,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    NavigationCard(
        title = stringResource(R.string.style_editor_navigation_type_title),
        note = stringResource(R.string.style_editor_navigation_type_note),
    ) {
        StyleEditorNavigationOrientation.entries.forEach { orientation ->
            val selected = when (orientation) {
                StyleEditorNavigationOrientation.PORTRAIT -> state.navigation.type.portrait
                StyleEditorNavigationOrientation.LANDSCAPE -> state.navigation.type.landscape
            }
            val field = when (orientation) {
                StyleEditorNavigationOrientation.PORTRAIT ->
                    StyleEditorNavigationField.TYPE_PORTRAIT

                StyleEditorNavigationOrientation.LANDSCAPE ->
                    StyleEditorNavigationField.TYPE_LANDSCAPE
            }
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(orientation.labelRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.canReset(field)) {
                        val description = stringResource(
                            R.string.style_editor_appearance_reset_a11y,
                            stringResource(orientation.labelRes),
                        )
                        TextButton(
                            onClick = { callbacks.onResetField(field) },
                            enabled = enabled,
                            modifier = Modifier.semantics {
                                role = Role.Button
                                contentDescription = description
                            },
                        ) {
                            Text(stringResource(R.string.style_editor_appearance_reset))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    NavigationType.entries.forEach { type ->
                        val railBlocked = orientation == StyleEditorNavigationOrientation.PORTRAIT &&
                            type == NavigationType.NAVIGATION_RAIL
                        FilterChip(
                            selected = selected == type,
                            onClick = { callbacks.onSetType(orientation, type) },
                            enabled = enabled && !railBlocked,
                            label = { Text(stringResource(type.labelRes)) },
                        )
                    }
                }
                if (orientation == StyleEditorNavigationOrientation.PORTRAIT) {
                    Text(
                        text = stringResource(R.string.style_editor_navigation_rail_landscape_only),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleCard(
    title: String,
    note: String,
    checked: Boolean,
    enabled: Boolean,
    reset: (() -> Unit)?,
    onCheckedChange: (Boolean) -> Unit,
) {
    NavigationCard(title = title, note = note, reset = reset, resetEnabled = enabled) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
                modifier = Modifier.semantics { contentDescription = title },
            )
        }
    }
}

@Composable
private fun TransparencyCard(
    title: String,
    value: Float,
    field: StyleEditorNavigationField,
    state: StyleEditorNavigationState,
    enabled: Boolean,
    reset: (() -> Unit)?,
    onValueChange: (Float) -> Unit,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    val percent = ((value.coerceIn(0f, 1f)) * 100f).roundToInt()
    val valueLabel = stringResource(R.string.style_editor_navigation_value_percent, percent)
    var sliderValue by remember(value) { mutableFloatStateOf(value.coerceIn(0f, 1f)) }
    NavigationCard(
        title = title,
        note = stringResource(R.string.style_editor_navigation_protection_transparency),
        reset = reset,
        resetEnabled = enabled,
    ) {
        Text(
            text = valueLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Slider(
            value = sliderValue,
            onValueChange = { sliderValue = it.coerceIn(0f, 1f) },
            onValueChangeFinished = { onValueChange(sliderValue) },
            valueRange = 0f..1f,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = title
                    stateDescription = valueLabel
                },
        )
    }
}

@Composable
private fun FloatingBarCard(
    state: StyleEditorNavigationState,
    enabled: Boolean,
    callbacks: StyleEditorNavigationCallbacks,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    val floating = state.navigation.floatingBar
    val paddingValue = floating.horizontalPaddingDp.coerceIn(0f, 32f)
    val paddingDescription = stringResource(
        R.string.style_editor_navigation_floating_padding,
    )
    val paddingLabel = stringResource(
        R.string.style_editor_navigation_value_dp,
        paddingValue.roundToInt(),
    )
    var paddingSlider by remember(paddingValue) { mutableFloatStateOf(paddingValue) }
    NavigationCard(
        title = stringResource(R.string.style_editor_navigation_floating_title),
        reset = if (state.canReset(StyleEditorNavigationField.FLOATING_BAR)) {
            { callbacks.onResetField(StyleEditorNavigationField.FLOATING_BAR) }
        } else {
            null
        },
        resetEnabled = enabled,
    ) {
        ToggleRow(
            label = stringResource(R.string.style_editor_navigation_floating_enabled),
            checked = floating.enabled,
            enabled = enabled,
            onCheckedChange = callbacks.onSetFloatingEnabled,
        )
        ToggleRow(
            label = stringResource(R.string.style_editor_navigation_floating_full_width),
            checked = floating.fullWidth,
            enabled = enabled && floating.enabled,
            onCheckedChange = callbacks.onSetFloatingFullWidth,
        )
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
            Text(
                text = stringResource(R.string.style_editor_navigation_floating_padding),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = paddingLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Slider(
                value = paddingSlider,
                onValueChange = { paddingSlider = it.coerceIn(0f, 32f) },
                onValueChangeFinished = { callbacks.onSetFloatingPadding(paddingSlider) },
                valueRange = 0f..32f,
                enabled = enabled && floating.enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = paddingDescription
                        stateDescription = paddingLabel
                    },
            )
        }
    }
}

@Composable
private fun SystemBarCard(
    title: String,
    enabledProtection: Boolean,
    transparency: Float,
    field: StyleEditorNavigationField,
    state: StyleEditorNavigationState,
    enabled: Boolean,
    reset: (() -> Unit)?,
    onSetEnabled: (Boolean) -> Unit,
    onSetTransparency: (Float) -> Unit,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    val value = transparency.coerceIn(0f, 1f)
    val percent = (value * 100f).roundToInt()
    val valueLabel = stringResource(R.string.style_editor_navigation_value_percent, percent)
    val transparencyDescription = stringResource(
        R.string.style_editor_navigation_protection_transparency,
    )
    var sliderValue by remember(value) { mutableFloatStateOf(value) }
    NavigationCard(
        title = title,
        reset = reset,
        resetEnabled = enabled,
    ) {
        ToggleRow(
            label = stringResource(R.string.style_editor_navigation_protection_enabled),
            checked = enabledProtection,
            enabled = enabled,
            onCheckedChange = onSetEnabled,
        )
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
            Text(
                text = stringResource(R.string.style_editor_navigation_protection_transparency),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it.coerceIn(0f, 1f) },
                onValueChangeFinished = { onSetTransparency(sliderValue) },
                valueRange = 0f..1f,
                enabled = enabled && enabledProtection,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = transparencyDescription
                        stateDescription = valueLabel
                    },
            )
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

@Composable
private fun NavigationCard(
    title: String,
    note: String? = null,
    reset: (() -> Unit)? = null,
    resetEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    Surface(
        shape = RoundedCornerShape(tokens.shapes.cornerScale.medium),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (note != null) {
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (reset != null) {
                    val description = stringResource(R.string.style_editor_appearance_reset_a11y, title)
                    TextButton(
                        onClick = reset,
                        enabled = resetEnabled,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = description
                        },
                    ) {
                        Text(stringResource(R.string.style_editor_appearance_reset))
                    }
                }
            }
            content()
        }
    }
}

@Composable
private fun HideSettingsWarningDialog(
    onDismiss: (Boolean) -> Unit,
    onOpenHome: (Boolean) -> Unit,
    onOpenLibrary: (Boolean) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    var doNotShowAgain by rememberSaveable { mutableStateOf(false) }
    Dialog(onDismissRequest = { onDismiss(doNotShowAgain) }) {
        Surface(
            shape = RoundedCornerShape(tokens.shapes.cornerScale.large),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Text(
                    text = stringResource(R.string.style_editor_navigation_warning_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.style_editor_navigation_warning_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = doNotShowAgain,
                            role = Role.Checkbox,
                            onValueChange = { doNotShowAgain = it },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = doNotShowAgain,
                        onCheckedChange = null,
                    )
                    Text(
                        text = stringResource(R.string.style_editor_navigation_warning_do_not_show),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = { onDismiss(doNotShowAgain) },
                    ) {
                        Text(stringResource(R.string.style_editor_navigation_warning_cancel))
                    }
                    TextButton(onClick = { onOpenHome(doNotShowAgain) }) {
                        Text(stringResource(R.string.style_editor_navigation_warning_open_home))
                    }
                    TextButton(onClick = { onOpenLibrary(doNotShowAgain) }) {
                        Text(stringResource(R.string.style_editor_navigation_warning_open_library))
                    }
                }
            }
        }
    }
}

/** Renders a labelled Settings gear shortcut switch with its per-control reset. */
@Composable
fun StyleEditorSettingsShortcutRow(
    label: String,
    enabled: Boolean,
    checked: Boolean,
    reset: (() -> Unit)?,
    resetDescription: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (reset != null) {
            TextButton(
                onClick = reset,
                enabled = enabled,
                modifier = Modifier.semantics {
                    role = Role.Button
                    contentDescription = resetDescription
                },
            ) {
                Text(stringResource(R.string.style_editor_appearance_reset))
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}
