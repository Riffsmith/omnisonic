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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import app.omnisonic.core.model.style.HeaderThumbnailStyle
import app.omnisonic.core.model.style.RowInfoField
import app.omnisonic.feature.settings.R
import app.omnisonic.style.LibraryList
import app.omnisonic.style.OmnisonicTheme

/**
 * The Library area's list cards (UI spec 03): the Library card holds the four
 * grid lists' column steppers, the nine row surfaces' spacing steppers and the
 * four detail header thumbnail selectors. List chrome, Row info and Collapsed
 * defaults are separate cards. Every control is labelled and reachable without
 * a gesture; every click is one committed edit through the existing command
 * seam, and a per-control Reset appears only when the value differs from the
 * derivation base. Reset Library restores the whole `pages` section.
 */
@Composable
fun StyleEditorLibraryCard(
    state: StyleEditorLibraryState,
    onStepColumns: (LibraryList, StyleEditorLibraryOrientation, Int) -> Unit,
    onStepSpacing: (LibraryList, StyleEditorLibraryOrientation, Int) -> Unit = { _, _, _ -> },
    onSetHeaderThumbnail: (StyleEditorLibraryHeader, HeaderThumbnailStyle) -> Unit = { _, _ -> },
    onResetField: (StyleEditorLibraryResetField) -> Unit = {},
    onResetLibrary: () -> Unit = {},
    modifier: Modifier = Modifier,
    settingsShortcutAvailable: Boolean = false,
    settingsShortcutEnabled: Boolean = false,
    canResetSettingsShortcut: Boolean = false,
    onSetSettingsShortcut: (Boolean) -> Unit = {},
    onResetSettingsShortcut: () -> Unit = {},
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val enabled = state.activeId != null && !state.pending
    LibraryCard(
        title = stringResource(R.string.style_editor_library_title),
        note = stringResource(R.string.style_editor_library_note),
        modifier = modifier,
    ) {
        if (state.rows.isEmpty()) {
            Text(
                text = stringResource(R.string.style_editor_library_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.rows.forEach { row ->
            LibraryColumnRow(
                row = row,
                state = state,
                enabled = enabled,
                onStepColumns = onStepColumns,
                onResetField = onResetField,
            )
        }
        Text(
            text = stringResource(R.string.style_editor_library_spacing_title),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.style_editor_library_spacing_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        state.spacingRows.forEach { row ->
            LibrarySpacingRow(
                row = row,
                state = state,
                enabled = enabled,
                onStepSpacing = onStepSpacing,
                onResetField = onResetField,
            )
        }
        Text(
            text = stringResource(R.string.style_editor_library_header_title),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        StyleEditorLibraryHeaders.forEach { header ->
            LibraryHeaderChoiceGroup(
                header = header,
                state = state,
                enabled = enabled,
                onSetHeaderThumbnail = onSetHeaderThumbnail,
                onResetField = onResetField,
            )
        }
        if (state.canResetLibrary) {
            val resetDescription = stringResource(R.string.style_editor_library_reset_screen_a11y)
            TextButton(
                onClick = onResetLibrary,
                enabled = enabled,
                modifier = Modifier.semantics {
                    role = Role.Button
                    contentDescription = resetDescription
                },
            ) {
                Text(stringResource(R.string.style_editor_library_reset_screen))
            }
        }
        if (settingsShortcutAvailable) {
            Text(
                text = stringResource(R.string.style_editor_navigation_settings_shortcut),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            StyleEditorSettingsShortcutRow(
                label = stringResource(R.string.style_editor_navigation_library_shortcut),
                enabled = enabled,
                checked = settingsShortcutEnabled,
                reset = if (canResetSettingsShortcut) onResetSettingsShortcut else null,
                resetDescription = stringResource(
                    R.string.style_editor_navigation_reset_library_shortcut_a11y,
                ),
                onCheckedChange = onSetSettingsShortcut,
            )
        }
        LibraryFailure(state, spacing)
    }
}

@Composable
fun StyleEditorLibraryChromeCard(
    state: StyleEditorLibraryState,
    onSetShowItemCount: (Boolean) -> Unit,
    onResetField: (StyleEditorLibraryResetField) -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = state.activeId != null && !state.pending
    LibraryCard(
        title = stringResource(R.string.style_editor_library_chrome_title),
        note = stringResource(R.string.style_editor_library_chrome_note),
        modifier = modifier,
    ) {
        LibrarySwitchRow(
            label = stringResource(R.string.style_editor_library_chrome_item_count),
            checked = state.showItemCount,
            enabled = enabled,
            reset = if (state.canReset(StyleEditorLibraryResetField.ShowItemCount)) {
                { onResetField(StyleEditorLibraryResetField.ShowItemCount) }
            } else {
                null
            },
            resetDescription = stringResource(R.string.style_editor_library_reset_chrome_a11y),
            onCheckedChange = onSetShowItemCount,
        )
        LibraryFailure(state, OmnisonicTheme.tokens.spacing)
    }
}

@Composable
fun StyleEditorLibraryRowInfoCard(
    state: StyleEditorLibraryState,
    onSetSongInfo: (List<RowInfoField>) -> Unit,
    onResetField: (StyleEditorLibraryResetField) -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = state.activeId != null && !state.pending
    val spacing = OmnisonicTheme.tokens.spacing
    LibraryCard(
        title = stringResource(R.string.style_editor_library_row_info_title),
        note = stringResource(R.string.style_editor_library_row_info_note),
        modifier = modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.style_editor_library_song_info),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (state.canReset(StyleEditorLibraryResetField.SongInfo)) {
                val description = stringResource(R.string.style_editor_library_reset_song_info_a11y)
                TextButton(
                    onClick = { onResetField(StyleEditorLibraryResetField.SongInfo) },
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
        listOf(
            R.string.style_editor_library_song_info_field_1,
            R.string.style_editor_library_song_info_field_2,
        ).forEachIndexed { index, labelRes ->
            val label = stringResource(labelRes)
            val selected = state.songInfoSlot(index)
            LibraryChoiceGroup(
                label = label,
                options = state.songInfoOptions(index),
                selected = selected,
                enabled = enabled,
                optionLabel = { field ->
                    if (field == null) {
                        stringResource(R.string.style_editor_library_song_info_none)
                    } else {
                        stringResource(field.labelRes)
                    }
                },
                onSelect = { field ->
                    onSetSongInfo(state.songInfoWithSlot(index, field))
                },
            )
        }
        LibraryFailure(state, spacing)
    }
}

@Composable
fun StyleEditorLibraryCollapsedCard(
    state: StyleEditorLibraryState,
    onSetCollapsed: (StyleEditorLibraryCollapsedSection, Boolean) -> Unit,
    onResetField: (StyleEditorLibraryResetField) -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = state.activeId != null && !state.pending
    LibraryCard(
        title = stringResource(R.string.style_editor_library_collapsed_title),
        note = stringResource(R.string.style_editor_library_collapsed_note),
        modifier = modifier,
    ) {
        StyleEditorLibraryCollapsedSections.forEach { section ->
            val resetField = StyleEditorLibraryResetField.Collapsed(section)
            val label = stringResource(section.labelRes)
            LibrarySwitchRow(
                label = label,
                checked = state.collapsed.isCollapsed(section),
                enabled = enabled,
                reset = if (state.canReset(resetField)) {
                    { onResetField(resetField) }
                } else {
                    null
                },
                resetDescription = stringResource(
                    R.string.style_editor_library_reset_collapsed_a11y,
                    label,
                ),
                onCheckedChange = { checked -> onSetCollapsed(section, checked) },
            )
        }
        LibraryFailure(state, OmnisonicTheme.tokens.spacing)
    }
}

@Composable
private fun LibraryCard(
    title: String,
    note: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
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
            content()
        }
    }
}

@Composable
private fun LibraryFailure(state: StyleEditorLibraryState, spacing: app.omnisonic.style.SpacingTokens) {
    state.failure?.let { failure ->
        Text(
            text = stringResource(R.string.style_editor_library_failure, failure.message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = spacing.xs),
        )
    }
}

@Composable
private fun LibraryColumnRow(
    row: StyleEditorLibraryRow,
    state: StyleEditorLibraryState,
    enabled: Boolean,
    onStepColumns: (LibraryList, StyleEditorLibraryOrientation, Int) -> Unit,
    onResetField: (StyleEditorLibraryResetField) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
        Text(
            text = stringResource(row.list.labelRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StyleEditorLibraryOrientation.entries.forEach { orientation ->
                ColumnStepper(
                    row = row,
                    orientation = orientation,
                    enabled = enabled,
                    resetField = StyleEditorLibraryResetField.Column(row.list, orientation)
                        .takeIf { state.canReset(it) },
                    onStepColumns = onStepColumns,
                    onResetField = onResetField,
                )
            }
        }
    }
}

@Composable
private fun ColumnStepper(
    row: StyleEditorLibraryRow,
    orientation: StyleEditorLibraryOrientation,
    enabled: Boolean,
    resetField: StyleEditorLibraryResetField.Column?,
    onStepColumns: (LibraryList, StyleEditorLibraryOrientation, Int) -> Unit,
    onResetField: (StyleEditorLibraryResetField) -> Unit,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    val listLabel = stringResource(row.list.labelRes)
    val orientationLabel = stringResource(orientation.labelRes)
    val count = row.columnsFor(orientation)
    val countDescription = stringResource(
        R.string.style_editor_library_count_a11y,
        listLabel,
        orientationLabel,
        count,
    )
    val decreaseDescription = stringResource(
        R.string.style_editor_library_decrease_a11y,
        listLabel,
        orientationLabel,
    )
    val increaseDescription = stringResource(
        R.string.style_editor_library_increase_a11y,
        listLabel,
        orientationLabel,
    )
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
        Text(
            text = orientationLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { onStepColumns(row.list, orientation, -1) },
                enabled = enabled && row.canStep(orientation, -1),
                modifier = Modifier.semantics {
                    role = Role.Button
                    contentDescription = decreaseDescription
                },
            ) {
                Text(stringResource(R.string.style_editor_library_decrease))
            }
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .padding(horizontal = spacing.xxs)
                    .semantics { stateDescription = countDescription },
            )
            TextButton(
                onClick = { onStepColumns(row.list, orientation, 1) },
                enabled = enabled && row.canStep(orientation, 1),
                modifier = Modifier.semantics {
                    role = Role.Button
                    contentDescription = increaseDescription
                },
            ) {
                Text(stringResource(R.string.style_editor_library_increase))
            }
        }
        if (resetField != null) {
            val resetDescription = stringResource(
                R.string.style_editor_library_reset_column_a11y,
                listLabel,
                orientationLabel,
            )
            TextButton(
                onClick = { onResetField(resetField) },
                enabled = enabled,
                modifier = Modifier.semantics {
                    role = Role.Button
                    contentDescription = resetDescription
                },
            ) {
                Text(stringResource(R.string.style_editor_appearance_reset))
            }
        }
    }
}

@Composable
private fun LibrarySpacingRow(
    row: StyleEditorLibrarySpacingRow,
    state: StyleEditorLibraryState,
    enabled: Boolean,
    onStepSpacing: (LibraryList, StyleEditorLibraryOrientation, Int) -> Unit,
    onResetField: (StyleEditorLibraryResetField) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val surfaceLabel = stringResource(row.list.labelRes)
    val listLabel = surfaceLabel
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
        Text(
            text = stringResource(R.string.style_editor_library_spacing_row_label, surfaceLabel),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StyleEditorLibraryOrientation.entries.forEach { orientation ->
                val orientationLabel = stringResource(orientation.labelRes)
                val value = row.spacingFor(orientation)
                val valueLabel = formatLibrarySpacing(value)
                val valueDescription = stringResource(
                    R.string.style_editor_library_spacing_value_a11y,
                    listLabel,
                    orientationLabel,
                    valueLabel,
                )
                val decreaseDescription = stringResource(
                    R.string.style_editor_library_decrease_spacing_a11y,
                    listLabel,
                    orientationLabel,
                )
                val increaseDescription = stringResource(
                    R.string.style_editor_library_increase_spacing_a11y,
                    listLabel,
                    orientationLabel,
                )
                val resetField = StyleEditorLibraryResetField.Spacing(row.list, orientation)
                    .takeIf { state.canReset(it) }
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                    Text(
                        text = orientationLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = { onStepSpacing(row.list, orientation, -1) },
                            enabled = enabled && row.canStep(orientation, -1),
                            modifier = Modifier.semantics {
                                role = Role.Button
                                contentDescription = decreaseDescription
                            },
                        ) {
                            Text(stringResource(R.string.style_editor_library_decrease))
                        }
                        Text(
                            text = valueLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .padding(horizontal = spacing.xxs)
                                .semantics { stateDescription = valueDescription },
                        )
                        TextButton(
                            onClick = { onStepSpacing(row.list, orientation, 1) },
                            enabled = enabled && row.canStep(orientation, 1),
                            modifier = Modifier.semantics {
                                role = Role.Button
                                contentDescription = increaseDescription
                            },
                        ) {
                            Text(stringResource(R.string.style_editor_library_increase))
                        }
                    }
                    if (resetField != null) {
                        val resetDescription = stringResource(
                            R.string.style_editor_library_reset_spacing_a11y,
                            listLabel,
                            orientationLabel,
                        )
                        TextButton(
                            onClick = { onResetField(resetField) },
                            enabled = enabled,
                            modifier = Modifier.semantics {
                                role = Role.Button
                                contentDescription = resetDescription
                            },
                        ) {
                            Text(stringResource(R.string.style_editor_appearance_reset))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryHeaderChoiceGroup(
    header: StyleEditorLibraryHeader,
    state: StyleEditorLibraryState,
    enabled: Boolean,
    onSetHeaderThumbnail: (StyleEditorLibraryHeader, HeaderThumbnailStyle) -> Unit,
    onResetField: (StyleEditorLibraryResetField) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val label = stringResource(header.labelRes)
    val selected = state.headerThumbnails.styleFor(header)
    val resetField = StyleEditorLibraryResetField.HeaderThumbnail(header)
        .takeIf { state.canReset(it) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (resetField != null) {
                val description = stringResource(
                    R.string.style_editor_library_reset_header_a11y,
                    label,
                )
                TextButton(
                    onClick = { onResetField(resetField) },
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
        LibraryChoiceGroup(
            label = label,
            options = HeaderThumbnailStyle.entries,
            selected = selected,
            enabled = enabled,
            optionLabel = { style -> stringResource(style.labelRes) },
            onSelect = { style -> style?.let { onSetHeaderThumbnail(header, it) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> LibraryChoiceGroup(
    label: String,
    options: List<T>,
    selected: T?,
    enabled: Boolean,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalArrangement = Arrangement.spacedBy(spacing.xxs),
    ) {
        options.forEach { option ->
            val optionText = optionLabel(option)
            val description = stringResource(R.string.style_editor_library_choice_a11y, label, optionText)
            val isSelected = option == selected
            Row(
                modifier = Modifier
                    .semantics(mergeDescendants = true) {
                        contentDescription = description
                    }
                    .selectable(
                        selected = isSelected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { onSelect(option) },
                    )
                    .padding(vertical = spacing.xxs, horizontal = spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = isSelected, onClick = null, enabled = enabled)
                Text(
                    text = optionText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = spacing.xxs),
                )
            }
        }
    }
}

@Composable
private fun LibrarySwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    reset: (() -> Unit)?,
    resetDescription: String,
    onCheckedChange: (Boolean) -> Unit,
) {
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
