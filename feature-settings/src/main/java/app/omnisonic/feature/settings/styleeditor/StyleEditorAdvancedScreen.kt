package app.omnisonic.feature.settings.styleeditor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import app.omnisonic.feature.settings.R
import app.omnisonic.style.OmnisonicTheme

/**
 * The Advanced sub-screen (TODO 5f, D-104/D-65): the effective resolved
 * canonical JSON of the active style, read-only, with its style id, schema
 * version and the last import/error details. The text is shown as selectable
 * text rather than a field, so it never accepts input and is never announced
 * as an editable field. **Copy JSON** copies exactly the shown bytes; no
 * re-serialization or reconstruction from tokens exists anywhere here.
 */
@Composable
fun StyleEditorAdvancedScreen(
    state: StyleEditorAdvancedState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val context = LocalContext.current
    val document = state.document
    val readOnly = stringResource(R.string.style_editor_advanced_read_only)
    val documentDescription = stringResource(R.string.style_editor_advanced_document_a11y)
    var copied by remember(document?.styleId, document?.text) { mutableStateOf(false) }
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
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.provider_setup_back),
                    )
                }
                Text(
                    text = stringResource(R.string.style_editor_area_advanced),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
            }
            Text(
                text = stringResource(R.string.style_editor_advanced_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when {
                document == null -> Text(
                    text = state.failure?.let {
                        stringResource(R.string.style_editor_advanced_failure, it)
                    } ?: stringResource(R.string.style_editor_advanced_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.failure == null) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )

                else -> {
                    LabeledValue(
                        label = stringResource(R.string.style_editor_advanced_style_id),
                        value = document.styleId,
                    )
                    LabeledValue(
                        label = stringResource(R.string.style_editor_advanced_schema_version),
                        value = document.schemaVersion.toString(),
                    )
                    state.lastImport?.let { summary ->
                        Text(
                            text = stringResource(R.string.style_editor_advanced_last_import, summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    state.lastError?.let { summary ->
                        Text(
                            text = stringResource(R.string.style_editor_advanced_last_error, summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    SelectionContainer {
                        Text(
                            text = document.text,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = spacing.xs)
                                .semantics {
                                    contentDescription = documentDescription
                                    stateDescription = readOnly
                                },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val copyDescription =
                            stringResource(R.string.style_editor_advanced_copy_a11y)
                        TextButton(
                            onClick = {
                                copyText(context, document.text)
                                copied = true
                            },
                            modifier = Modifier.semantics {
                                role = Role.Button
                                contentDescription = copyDescription
                            },
                        ) {
                            Text(stringResource(R.string.style_editor_advanced_copy))
                        }
                        if (copied) {
                            Text(
                                text = stringResource(R.string.style_editor_advanced_copied),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledValue(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun copyText(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Omnisonic style", text))
}
