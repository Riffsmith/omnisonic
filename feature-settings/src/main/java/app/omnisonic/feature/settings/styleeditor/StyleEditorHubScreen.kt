package app.omnisonic.feature.settings.styleeditor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.omnisonic.feature.settings.R
import app.omnisonic.style.OmnisonicTheme

/**
 * The editor's first entry (D-114 Q1): the active style with a small live
 * preview, the session Undo affordance and Reset all (TODO 5d, D-118), then
 * one row per area in [StyleEditorArea]'s stable order. Back pops to Settings;
 * the route-scoped [StyleEditorViewModel] keeps the session across the nested
 * area sub-screens, so Undo survives moving inside the editor and is dropped
 * only when the route is left or the process dies.
 */
@Composable
fun StyleEditorHubRoute(
    viewModel: StyleEditorViewModel = hiltViewModel(),
    onOpenArea: (StyleEditorArea) -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.hubState.collectAsStateWithLifecycle()
    StyleEditorHubScreen(
        state = state,
        onOpenArea = onOpenArea,
        onUndo = viewModel::undo,
        onBeginResetAll = viewModel::beginResetAll,
        onDismissNotice = viewModel::dismissHubNotice,
        onSelectResetAllBase = viewModel::selectResetAllBase,
        onConfirmResetAll = viewModel::confirmResetAll,
        onDismissResetAll = viewModel::dismissResetAll,
        onBack = onBack,
    )
}

@Composable
fun StyleEditorHubScreen(
    state: StyleEditorHubState,
    onOpenArea: (StyleEditorArea) -> Unit,
    onUndo: () -> Unit,
    onBeginResetAll: () -> Unit = {},
    onDismissNotice: () -> Unit = {},
    onSelectResetAllBase: (String) -> Unit = {},
    onConfirmResetAll: () -> Unit = {},
    onDismissResetAll: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.xxs),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.provider_setup_back),
                    )
                }
                Text(
                    text = stringResource(R.string.settings_style_editor),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val preview = state.previewTokens
                val name = state.activeStyleName.orEmpty()
                val previewDescription = stringResource(R.string.style_editor_preview_a11y, name)
                Surface(
                    shape = RoundedCornerShape(preview.shapes.cornerScale.medium),
                    color = preview.colors.primary,
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = previewDescription },
                ) {}
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.style_editor_active_style),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(text = name, style = MaterialTheme.typography.bodyLarge)
                    if (state.undoAvailable) {
                        TextButton(onClick = onUndo) {
                            Text(stringResource(R.string.style_editor_applied_undo))
                        }
                    }
                }
            }
            Text(
                text = stringResource(R.string.style_editor_session_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.notice?.let { notice ->
                HubNotice(notice = notice, onDismiss = onDismissNotice)
            }
            if (state.resetAllAvailable) {
                val resetAllDescription = stringResource(
                    R.string.style_editor_reset_all_a11y,
                    state.activeStyleName.orEmpty(),
                )
                TextButton(
                    onClick = onBeginResetAll,
                    enabled = !state.resetAllPending,
                    modifier = Modifier.semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = resetAllDescription
                    },
                ) {
                    Text(stringResource(R.string.style_editor_reset_all))
                }
            }
            state.areas.forEach { area ->
                val label = area.label()
                val rowDescription = stringResource(R.string.style_editor_area_row_a11y, label)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                            contentDescription = rowDescription
                        }
                        .clickable { onOpenArea(area) }
                        .padding(vertical = spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                    )
                }
            }
        }
    }
    state.resetAllDialog?.let { dialog ->
        ResetAllDialog(
            dialog = dialog,
            working = state.resetAllPending,
            failure = state.resetAllFailure,
            onSelectBase = onSelectResetAllBase,
            onConfirm = onConfirmResetAll,
            onDismiss = onDismissResetAll,
        )
    }
}

/** The hub-level undo/reset outcome that did not land (review §10 copy). */
@Composable
private fun HubNotice(
    notice: StyleEditorHubNotice,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(OmnisonicTheme.tokens.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = notice.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onDismiss) {
            Text(stringResource(R.string.style_editor_styles_export_dismiss))
        }
    }
}

/**
 * D-118 Q16: the Reset all confirmation. With a recorded derived built-in the
 * dialog names it; when the metadata is missing the user must explicitly pick
 * one of the listed built-ins — the application default first. Nothing is
 * applied until confirm.
 */
@Composable
private fun ResetAllDialog(
    dialog: StyleEditorResetAllDialog,
    working: Boolean,
    failure: StyleEditorCommandFailure?,
    onSelectBase: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedName = dialog.baseOptions.firstOrNull { it.id == dialog.selectedBaseId }?.name
        ?: dialog.selectedBaseId
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = {
            Text(
                text = stringResource(R.string.style_editor_reset_all_title, selectedName),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(OmnisonicTheme.tokens.spacing.sm)) {
                Text(
                    text = stringResource(
                        if (dialog.recordedBaseId == null) {
                            R.string.style_editor_reset_all_body_missing
                        } else {
                            R.string.style_editor_reset_all_body
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (dialog.recordedBaseId == null) {
                    Text(
                        text = stringResource(R.string.style_editor_reset_all_base_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    dialog.baseOptions.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = option.id == dialog.selectedBaseId,
                                    onClick = { onSelectBase(option.id) },
                                    role = Role.RadioButton,
                                )
                                .padding(vertical = OmnisonicTheme.tokens.spacing.xxs),
                        ) {
                            RadioButton(
                                selected = option.id == dialog.selectedBaseId,
                                onClick = null,
                            )
                            Text(
                                text = option.name,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(start = OmnisonicTheme.tokens.spacing.sm),
                            )
                        }
                    }
                }
                failure?.let {
                    Text(
                        text = stringResource(R.string.style_editor_reset_all_failure, dialog.styleName, it.message),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !working) {
                Text(
                    stringResource(
                        if (working) {
                            R.string.style_editor_reset_all_working
                        } else {
                            R.string.style_editor_reset_all_confirm
                        },
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !working) {
                Text(stringResource(R.string.style_editor_reset_all_cancel))
            }
        },
    )
}
