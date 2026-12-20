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
import androidx.compose.ui.semantics.stateDescription
import app.omnisonic.feature.settings.R
import app.omnisonic.style.LibraryList
import app.omnisonic.style.OmnisonicTheme

/**
 * The Library area's per-list column steppers (TODO 7c): one row per rendered
 * list, portrait and landscape side by side because the document stores them
 * independently. Fewer/More are plain buttons (no slider gesture), each labelled
 * with its list and orientation; a step is offered only where it changes the
 * stored value, so the bounds are visible instead of silently clamping. Songs has
 * no row (D-102/F-20): the Songs screen is a row list that ignores column count.
 *
 * Every click is one ViewModel → `StyleEditorCommands` committed edit, so the
 * Library screens, their loading placeholders and the hub (which follows the
 * Albums group, D-121) repaint live through `tokens.library`.
 */
@Composable
fun StyleEditorLibraryCard(
    state: StyleEditorLibraryState,
    onStepColumns: (LibraryList, StyleEditorLibraryOrientation, Int) -> Unit,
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
                text = stringResource(R.string.style_editor_library_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.style_editor_library_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
                    enabled = enabled,
                    onStepColumns = onStepColumns,
                )
            }
            state.failure?.let { failure ->
                Text(
                    text = stringResource(R.string.style_editor_library_failure, failure.message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun LibraryColumnRow(
    row: StyleEditorLibraryRow,
    enabled: Boolean,
    onStepColumns: (LibraryList, StyleEditorLibraryOrientation, Int) -> Unit,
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
                    onStepColumns = onStepColumns,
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
    onStepColumns: (LibraryList, StyleEditorLibraryOrientation, Int) -> Unit,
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
    }
}
