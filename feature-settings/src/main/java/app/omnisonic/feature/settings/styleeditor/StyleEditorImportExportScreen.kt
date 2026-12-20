package app.omnisonic.feature.settings.styleeditor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import app.omnisonic.feature.settings.R
import app.omnisonic.style.OmnisonicTheme

/**
 * The Import/export area (TODO 5e, D-83/D-84/D-122).
 *
 * Import reads one user-picked document through the bounded import service and
 * always lands inactive: the report names the saved style and offers an
 * explicit **Use** action that goes through the ordinary pick path. Export
 * offers both recorded targets — a SAF `CreateDocument` the user names, and a
 * share sheet — and writes nothing until the user makes that choice.
 *
 * The conversion/decoder report is transient: one plain line, an expandable
 * path-qualified list, one shared copy action, and no settings count.
 */
@Composable
fun StyleEditorImportExportCard(
    state: StyleEditorImportExportState,
    callbacks: StyleEditorImportExportCallbacks,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) callbacks.onImportDocument(uri)
    }
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) callbacks.onSaveDocument(uri)
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.xxs),
    ) {
        Text(
            text = stringResource(R.string.style_editor_import_export_import_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.style_editor_import_export_import_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(
            onClick = { openLauncher.launch(arrayOf("*/*")) },
            enabled = !state.importing,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(
                    if (state.importing) {
                        R.string.style_editor_import_export_import_running
                    } else {
                        R.string.style_editor_import_export_import
                    },
                ),
            )
        }
        state.report?.let { report ->
            ImportReport(
                report = report,
                activeStyleId = state.activeStyleId,
                useFailure = state.useFailure,
                onUse = callbacks.onUseImported,
                onDismiss = callbacks.onDismissReport,
            )
        }
        state.failure?.let { failure ->
            ImportFailure(failure = failure, onDismiss = callbacks.onDismissFailure)
        }
        Text(
            text = stringResource(R.string.style_editor_import_export_export_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = spacing.sm),
        )
        Text(
            text = stringResource(R.string.style_editor_import_export_export_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val exportEnabled = !state.exporting && state.activeStyleId != null
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            TextButton(
                onClick = { state.exportFileName?.let { name -> saveLauncher.launch(name) } },
                enabled = exportEnabled,
            ) {
                Text(stringResource(R.string.style_editor_import_export_save))
            }
            TextButton(onClick = callbacks.onShare, enabled = exportEnabled) {
                Text(stringResource(R.string.style_editor_import_export_share))
            }
        }
        if (state.exporting) {
            Text(
                text = stringResource(R.string.style_editor_import_export_export_running),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.exportMessage?.let { message ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(0.75f),
                )
                TextButton(onClick = callbacks.onDismissExport) {
                    Text(stringResource(R.string.style_editor_import_export_dismiss))
                }
            }
        }
        state.exportFailure?.let { message ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.style_editor_import_export_export_failure, message),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth(0.75f),
                )
                TextButton(onClick = callbacks.onDismissExport) {
                    Text(stringResource(R.string.style_editor_import_export_dismiss))
                }
            }
        }
    }
}

@Composable
private fun ImportReport(
    report: StyleEditorImportReport,
    activeStyleId: String?,
    useFailure: String?,
    onUse: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.xxs),
    ) {
        Text(
            text = when {
                report.unchanged -> stringResource(
                    R.string.style_editor_import_export_report_unchanged,
                    report.styleName,
                )

                report.savedAsCopy -> stringResource(
                    R.string.style_editor_import_export_report_copy,
                    report.styleName,
                )

                else -> stringResource(
                    R.string.style_editor_import_export_report_saved,
                    report.styleName,
                )
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        if (!report.derivationRecorded) {
            Text(
                text = stringResource(R.string.style_editor_import_export_derivation_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (report.warnings.isNotEmpty()) {
            Text(
                text = if (report.converted) {
                    pluralStringResource(
                        R.plurals.style_editor_import_export_conversion_warnings,
                        report.warnings.size,
                        report.warnings.size,
                    )
                } else {
                    pluralStringResource(
                        R.plurals.style_editor_import_export_unrecognized_warnings,
                        report.warnings.size,
                        report.warnings.size,
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ExpandableMessages(
                messages = report.warnings,
                collapseLabel = R.string.style_editor_import_export_details_hide,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            if (activeStyleId != report.styleId) {
                val useDescription = stringResource(
                    R.string.style_editor_import_export_use_a11y,
                    report.styleName,
                )
                TextButton(
                    onClick = onUse,
                    modifier = Modifier.semantics {
                        role = Role.Button
                        contentDescription = useDescription
                    },
                ) {
                    Text(stringResource(R.string.style_editor_import_export_use))
                }
            }
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.style_editor_import_export_dismiss))
            }
        }
        useFailure?.let { message ->
            Text(
                text = stringResource(R.string.style_editor_import_export_use_failure, message),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun ImportFailure(
    failure: StyleEditorImportFailure,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.xxs),
    ) {
        Text(
            text = stringResource(R.string.style_editor_import_export_failure, failure.summary),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        if (failure.messages.isNotEmpty()) {
            ExpandableMessages(
                messages = failure.messages,
                collapseLabel = R.string.style_editor_import_export_details_hide,
            )
        }
        TextButton(onClick = onDismiss) {
            Text(stringResource(R.string.style_editor_import_export_dismiss))
        }
    }
}

/**
 * Q19/D-84: the same expandable, copyable detail list for the conversion report
 * and the failure line, so there is one detail surface and one copy action.
 */
@Composable
private fun ExpandableMessages(
    messages: List<String>,
    collapseLabel: Int,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(messages) { mutableStateOf(false) }
    val context = LocalContext.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(OmnisonicTheme.tokens.spacing.sm)) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(
                    stringResource(
                        if (expanded) {
                            collapseLabel
                        } else {
                            R.string.style_editor_import_export_details_show
                        },
                    ),
                )
            }
            TextButton(onClick = { copyDetails(context, messages) }) {
                Text(stringResource(R.string.style_editor_import_export_copy))
            }
        }
        if (expanded) {
            messages.forEach { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun copyDetails(context: Context, messages: List<String>) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Omnisonic style import", messages.joinToString("\n")))
}
