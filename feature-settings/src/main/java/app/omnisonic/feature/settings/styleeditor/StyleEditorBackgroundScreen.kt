package app.omnisonic.feature.settings.styleeditor

import android.os.Build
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
import app.omnisonic.feature.settings.R
import app.omnisonic.style.OmnisonicTheme

/**
 * The Background card of the Now playing area (TODO 8e2, `style-editor.md`
 * §Now-playing controls). It offers exactly the six [StyleEditorBackgroundPreset]
 * values 8e1's renderer paints, one legibility-shield control whose consumer
 * exists (`BackdropSurface`'s art-only scrim), and a reset that restores the
 * derivation base's background. A preset whose layers the current quality tier
 * or API level cannot fully run is labelled "Limited" — never hidden — and its
 * explanation names why. Every committed selection is one
 * `StyleEditorViewModel` → `StyleEditorCommands.commitEdit` write; the card
 * performs no repository write and never renders a failed write as applied.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StyleEditorBackgroundCard(
    state: StyleEditorBackgroundState,
    onSelectPreset: (StyleEditorBackgroundPreset) -> Unit,
    onSetLegibilityShield: (Boolean) -> Unit,
    onResetBackground: () -> Unit,
    onResetBackgroundTo: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val enabled = state.activeId != null && state.pendingField == null
    val apiLevel = Build.VERSION.SDK_INT
    val limited = stringResource(R.string.style_editor_background_limited)
    val legibilityLabel = stringResource(R.string.style_editor_background_legibility)
    val resetDescription = stringResource(R.string.style_editor_background_reset_a11y)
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
                text = stringResource(R.string.style_editor_background_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.style_editor_background_preset_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(spacing.xxs),
                ) {
                    StyleEditorBackgroundPreset.entries.forEach { preset ->
                        val optionLabel = stringResource(preset.labelRes)
                        val description = stringResource(
                            R.string.style_editor_background_choice_a11y,
                            optionLabel,
                        )
                        val selected = state.selectedPreset == preset
                        val degraded = state.degradedTypes(preset, apiLevel).isNotEmpty()
                        Row(
                            modifier = Modifier
                                .semantics(mergeDescendants = true) {
                                    contentDescription = description
                                }
                                .selectable(
                                    selected = selected,
                                    enabled = enabled,
                                    role = Role.RadioButton,
                                    onClick = { onSelectPreset(preset) },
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
                            if (degraded) {
                                Text(
                                    text = limited,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.padding(start = spacing.xs),
                                )
                            }
                        }
                    }
                }
                // T8E2-001: identify the active background even when it is not a
                // preset (Artwork Player, an imported stack), and report the
                // active stack's dropped layers independently of preset equality.
                if (state.isCustomBackground) {
                    Text(
                        text = stringResource(R.string.style_editor_background_current_custom),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.activeDegradedTypes(apiLevel).isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.style_editor_background_degraded_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = legibilityLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.style_editor_background_legibility_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = state.legibilityShield,
                    onCheckedChange = onSetLegibilityShield,
                    enabled = enabled,
                    modifier = Modifier.semantics {
                        role = Role.Switch
                        contentDescription = legibilityLabel
                    },
                )
            }
            if (state.canResetBackground) {
                TextButton(
                    onClick = onResetBackground,
                    enabled = enabled,
                    modifier = Modifier.semantics {
                        role = Role.Button
                        contentDescription = resetDescription
                    },
                ) {
                    Text(stringResource(R.string.style_editor_background_reset))
                }
            }
            // T8R-E6: a recorded base that no longer reads still offers explicit
            // reselection, with the reason, instead of neither a reset nor a choice.
            if (state.recordedBaseUnreadable) {
                Text(
                    text = stringResource(R.string.style_editor_background_base_unreadable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // T8E2-002: no recorded derivation base means reset must ask which
            // base to restore from; it never silently writes the app default.
            if ((state.baseChoiceRequired || state.recordedBaseUnreadable) &&
                state.resetBaseChoices.isNotEmpty()
            ) {
                Text(
                    text = stringResource(R.string.style_editor_background_base_choice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(spacing.xxs),
                ) {
                    state.resetBaseChoices.forEach { choice ->
                        val baseDescription = stringResource(
                            R.string.style_editor_background_base_choice_a11y,
                            choice.name,
                        )
                        TextButton(
                            onClick = { onResetBackgroundTo(choice.id) },
                            enabled = enabled,
                            modifier = Modifier.semantics {
                                role = Role.Button
                                contentDescription = baseDescription
                            },
                        ) {
                            Text(choice.name)
                        }
                    }
                }
            }
            state.failure?.let { failure ->
                Text(
                    text = stringResource(
                        R.string.style_editor_background_failure,
                        failure.message,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
