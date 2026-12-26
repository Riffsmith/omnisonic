package app.omnisonic.feature.settings.styleeditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import app.omnisonic.core.model.style.HomeSection
import app.omnisonic.feature.settings.R
import app.omnisonic.style.OmnisonicTheme

/**
 * The Home area's rows (TODO 7c): the stored `home.sections` order with labelled
 * Move up / Move down / Hide buttons (buttons are the required twin; no drag is
 * offered or claimed), the hidden rows in their own section with a Show button,
 * and the one typed failure. Every control is a plain button, so the whole area
 * is reachable without a gesture; every click is one ViewModel → `StyleEditorCommands`
 * committed edit, which the route-scoped session records as one Undo entry and
 * which the live Home feed follows through the composition port. The card
 * performs no repository write and renders no Home content (no second renderer).
 */
@Composable
fun StyleEditorHomeCard(
    state: StyleEditorHomeState,
    onMoveSection: (HomeSection, Int) -> Unit,
    onSetSectionVisible: (HomeSection, Boolean) -> Unit,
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
                text = stringResource(R.string.style_editor_home_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (state.rows.isEmpty() && state.hiddenRows.isEmpty()) {
                Text(
                    text = stringResource(R.string.style_editor_home_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                HomeRowList(
                    title = stringResource(R.string.style_editor_home_rows_title),
                    rows = state.rows,
                    enabled = enabled,
                    hiddenSection = false,
                    onMoveSection = onMoveSection,
                    onSetSectionVisible = onSetSectionVisible,
                )
                if (state.hiddenRows.isNotEmpty()) {
                    HomeRowList(
                        title = stringResource(R.string.style_editor_home_hidden_title),
                        rows = state.hiddenRows,
                        enabled = enabled,
                        hiddenSection = true,
                        onMoveSection = onMoveSection,
                        onSetSectionVisible = onSetSectionVisible,
                    )
                }
            }
            if (settingsShortcutAvailable) {
                Text(
                    text = stringResource(R.string.style_editor_navigation_settings_shortcut),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                StyleEditorSettingsShortcutRow(
                    label = stringResource(R.string.style_editor_navigation_home_shortcut),
                    enabled = enabled,
                    checked = settingsShortcutEnabled,
                    reset = if (canResetSettingsShortcut) onResetSettingsShortcut else null,
                    resetDescription = stringResource(
                        R.string.style_editor_navigation_reset_home_shortcut_a11y,
                    ),
                    onCheckedChange = onSetSettingsShortcut,
                )
            }
            state.failure?.let { failure ->
                Text(
                    text = stringResource(R.string.style_editor_home_failure, failure.message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun HomeRowList(
    title: String,
    rows: List<StyleEditorHomeRow>,
    enabled: Boolean,
    hiddenSection: Boolean,
    onMoveSection: (HomeSection, Int) -> Unit,
    onSetSectionVisible: (HomeSection, Boolean) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val moveUpLabel = stringResource(R.string.style_editor_rows_move_up)
    val moveDownLabel = stringResource(R.string.style_editor_rows_move_down)
    val hideLabel = stringResource(R.string.style_editor_rows_hide)
    val showLabel = stringResource(R.string.style_editor_rows_show)
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        rows.forEach { row ->
            val label = stringResource(row.section.labelRes)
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
                        onClick = { onSetSectionVisible(row.section, true) },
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
                        onClick = { onMoveSection(row.section, -1) },
                        enabled = enabled && row.canMoveUp,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = moveUpDescription
                        },
                    ) {
                        Text(moveUpLabel)
                    }
                    TextButton(
                        onClick = { onMoveSection(row.section, 1) },
                        enabled = enabled && row.canMoveDown,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = moveDownDescription
                        },
                    ) {
                        Text(moveDownLabel)
                    }
                    TextButton(
                        onClick = { onSetSectionVisible(row.section, false) },
                        enabled = enabled,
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
