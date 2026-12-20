package app.omnisonic.feature.settings.styleeditor

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import app.omnisonic.core.model.style.ColorContrast
import app.omnisonic.core.model.style.ColorPalette
import app.omnisonic.core.model.style.ColorSource
import app.omnisonic.core.model.style.CornerRoundness
import app.omnisonic.core.model.style.QualityTier
import app.omnisonic.feature.settings.R
import app.omnisonic.style.BackdropSurface
import app.omnisonic.style.ColorSeed
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.StyleFontFamily
import app.omnisonic.style.renderPlan

/**
 * The Appearance area (TODO 5c, D-117): three cards, in the recorded order —
 * Shape (corner scale), Text (the D-87 platform families per role) and Effects
 * (`app.effects.quality`, the one effect field with a production consumer,
 * F-11). Colour (D-88 → 6a), backdrop layers (8e2), art colour/legibility
 * (8e1/6c) and lyrics (D-15) are deliberately absent. Every committed selection
 * is one `StyleEditorViewModel` → `StyleEditorCommands.commitEdit` write; the UI
 * performs no repository write, offers only valid values and never renders a
 * failed write as applied (`docs/omnisonic/style/style-editor.md` §9).
 */
@Composable
fun StyleEditorAppearanceRoute(
    viewModel: StyleEditorViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.appearanceState.collectAsStateWithLifecycle()
    StyleEditorAppearanceScreen(
        state = state,
        onBack = onBack,
        onSetColorSource = viewModel::setColorSource,
        onSetSeedColor = viewModel::setSeedColor,
        onSetColorPalette = viewModel::setColorPalette,
        onSetColorContrast = viewModel::setColorContrast,
        onSetCornerScale = viewModel::setCornerScale,
        onSetFontFamily = viewModel::setFontFamily,
        onSetEffectsQuality = viewModel::setEffectsQuality,
        onResetField = viewModel::resetAppearanceField,
        onResetScreen = viewModel::resetAppearanceScreen,
        modifier = modifier,
    )
}

@Composable
fun StyleEditorAppearanceScreen(
    state: StyleEditorAppearanceState,
    onBack: () -> Unit,
    onSetColorSource: (ColorSource) -> Unit,
    onSetSeedColor: (String) -> Unit,
    onSetColorPalette: (ColorPalette) -> Unit,
    onSetColorContrast: (ColorContrast) -> Unit,
    onSetCornerScale: (CornerRoundness) -> Unit,
    onSetFontFamily: (StyleEditorFontRole, String?) -> Unit,
    onSetEffectsQuality: (QualityTier) -> Unit,
    onResetField: (StyleEditorAppearanceField) -> Unit,
    onResetScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val enabled = state.activeId != null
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
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.provider_setup_back),
                    )
                }
                Text(
                    text = stringResource(R.string.style_editor_area_appearance),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
            }
            AppearancePreview()
            ColourCard(
                state = state,
                enabled = enabled,
                onSetColorSource = onSetColorSource,
                onSetSeedColor = onSetSeedColor,
                onSetColorPalette = onSetColorPalette,
                onSetColorContrast = onSetColorContrast,
                onResetField = onResetField,
            )
            AppearanceCard(title = stringResource(R.string.style_editor_appearance_shape)) {
                CornerScaleControl(
                    selected = state.cornerScale,
                    enabled = enabled,
                    pending = state.pendingField == StyleEditorAppearanceField.CORNER_SCALE,
                    onSelect = onSetCornerScale,
                    reset = resetAction(state, StyleEditorAppearanceField.CORNER_SCALE, onResetField),
                )
            }
            AppearanceCard(title = stringResource(R.string.style_editor_appearance_text)) {
                StyleEditorFontRole.entries.forEach { role ->
                    val field = state.fieldForFontRole(role)
                    AppearanceChoiceGroup(
                        label = stringResource(fontLabel(role)),
                        options = FontOptions,
                        selectedKey = StyleFontFamily.fromRef(state.currentFontFamily(role)).ref.orEmpty(),
                        enabled = enabled,
                        pending = state.pendingField == field,
                        onSelect = { key -> onSetFontFamily(role, key.ifEmpty { null }) },
                        reset = resetAction(state, field, onResetField),
                    )
                }
            }
            AppearanceCard(title = stringResource(R.string.style_editor_appearance_effects)) {
                AppearanceChoiceGroup(
                    label = stringResource(R.string.style_editor_appearance_quality),
                    options = QualityOptions,
                    selectedKey = state.effectsQuality.name,
                    enabled = enabled,
                    pending = state.pendingField == StyleEditorAppearanceField.EFFECTS_QUALITY,
                    onSelect = { key -> onSetEffectsQuality(QualityTier.valueOf(key)) },
                    reset = resetAction(state, StyleEditorAppearanceField.EFFECTS_QUALITY, onResetField),
                )
            }
            if (state.canResetScreen) {
                val resetScreenDescription = stringResource(R.string.style_editor_appearance_reset_screen_a11y)
                TextButton(
                    onClick = onResetScreen,
                    enabled = enabled && !state.screenPending,
                    modifier = Modifier.semantics {
                        role = Role.Button
                        contentDescription = resetScreenDescription
                    },
                ) {
                    Text(stringResource(R.string.style_editor_appearance_reset_screen))
                }
            }
            state.failure?.let { failure ->
                AppearanceFailure(failure = failure)
            }
            state.screenFailure?.let { failure ->
                Text(
                    text = stringResource(R.string.style_editor_appearance_screen_failure, failure.message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun AppearancePreview(modifier: Modifier = Modifier) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val artColor = tokens.colors.primary
    val plan = remember(tokens, artColor) {
        tokens.effects.backdropStack.renderPlan(
            colors = tokens.colors,
            effects = tokens.effects,
            apiLevel = Build.VERSION.SDK_INT,
            artColor = artColor,
        )
    }
    AppearanceCard(
        title = stringResource(R.string.style_editor_appearance_live_preview),
        modifier = modifier,
    ) {
        BackdropSurface(
            stack = tokens.effects.backdropStack,
            artColor = artColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
                .clip(RoundedCornerShape(tokens.shapes.medium)),
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Text(
                    text = stringResource(R.string.style_editor_appearance_preview_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.colors.onBackground,
                )
                Text(
                    text = stringResource(R.string.style_editor_appearance_preview_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.colors.onBackground,
                )
                Text(
                    text = stringResource(R.string.style_editor_appearance_preview_navigation),
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.colors.onBackground,
                )
            }
        }
        Text(
            text = if (plan.unsupported.isEmpty()) {
                stringResource(R.string.style_editor_appearance_preview_effects_all, plan.paints.size)
            } else {
                stringResource(
                    R.string.style_editor_appearance_preview_effects_limited,
                    plan.paints.size,
                    plan.paints.size + plan.unsupported.size,
                    plan.unsupported.size,
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (tokens.effects.effectsQuality == app.omnisonic.style.EffectsQuality.AUTO) {
            Text(
                text = stringResource(R.string.style_editor_appearance_quality_auto_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CornerScaleControl(
    selected: CornerRoundness,
    enabled: Boolean,
    pending: Boolean,
    onSelect: (CornerRoundness) -> Unit,
    reset: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    val label = stringResource(R.string.style_editor_appearance_corner_scale)
    val initialIndex = CornerOptions.indexOfFirst { it.key == selected.name }.coerceAtLeast(0)
    var position by remember(selected) { mutableFloatStateOf(initialIndex.toFloat()) }
    val selectedOption = CornerOptions[position.roundToInt().coerceIn(0, CornerOptions.lastIndex)]
    val selectedLabel = stringResource(selectedOption.labelRes)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (pending) {
                Text(
                    text = stringResource(R.string.style_editor_styles_working),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (reset != null) {
                val description = stringResource(R.string.style_editor_appearance_reset_a11y, label)
                TextButton(
                    onClick = reset,
                    modifier = Modifier.semantics {
                        role = Role.Button
                        contentDescription = description
                    },
                ) {
                    Text(stringResource(R.string.style_editor_appearance_reset))
                }
            }
        }
        Text(
            text = selectedLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        fun commitSelection() {
            val option = CornerOptions[position.roundToInt().coerceIn(0, CornerOptions.lastIndex)]
            onSelect(CornerRoundness.valueOf(option.key))
        }
        Slider(
            value = position,
            onValueChange = { value ->
                position = value.roundToInt().toFloat().coerceIn(0f, CornerOptions.lastIndex.toFloat())
            },
            onValueChangeFinished = ::commitSelection,
            valueRange = 0f..CornerOptions.lastIndex.toFloat(),
            steps = CornerOptions.size - 2,
            enabled = enabled && !pending,
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = label
                    stateDescription = selectedLabel
                },
        )
    }
}

/**
 * TODO 6a Colour card: the document's four colour fields over one committed
 * edit seam. Source and palette/contrast are closed option sets; the seed is a
 * swatch row plus the one validated hex field (Q12), whose invalid value is
 * refused by the ViewModel at `app.seedColor` without a write. No screen-local
 * colour override exists: every choice writes the document and the resolver
 * derives the rendered roles.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColourCard(
    state: StyleEditorAppearanceState,
    enabled: Boolean,
    onSetColorSource: (ColorSource) -> Unit,
    onSetSeedColor: (String) -> Unit,
    onSetColorPalette: (ColorPalette) -> Unit,
    onSetColorContrast: (ColorContrast) -> Unit,
    onResetField: (StyleEditorAppearanceField) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    var seedDraft by remember(state.seedColor) { mutableStateOf(state.seedColor) }
    AppearanceCard(
        title = stringResource(R.string.style_editor_appearance_colour),
        modifier = modifier,
    ) {
        AppearanceChoiceGroup(
            label = stringResource(R.string.style_editor_appearance_color_source),
            options = ColorSourceOptions,
            selectedKey = state.colorSource.name,
            enabled = enabled,
            pending = state.pendingField == StyleEditorAppearanceField.COLOR_SOURCE,
            onSelect = { key -> onSetColorSource(ColorSource.valueOf(key)) },
            reset = resetAction(state, StyleEditorAppearanceField.COLOR_SOURCE, onResetField),
        )
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.pendingField == StyleEditorAppearanceField.SEED_COLOR) {
                    Text(
                        text = stringResource(R.string.style_editor_styles_working),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val seedReset = resetAction(
                    state,
                    StyleEditorAppearanceField.SEED_COLOR,
                    onResetField,
                )
                if (seedReset != null) {
                    val description = stringResource(
                        R.string.style_editor_appearance_reset_a11y,
                        stringResource(R.string.style_editor_appearance_seed),
                    )
                    TextButton(
                        onClick = seedReset,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = description
                        },
                    ) {
                        Text(stringResource(R.string.style_editor_appearance_reset))
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xxs),
            ) {
                SeedSwatches.forEach { swatch ->
                    val description = stringResource(
                        R.string.style_editor_appearance_seed_a11y,
                        swatch,
                    )
                    val selected = state.seedColor.equals(swatch, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .semantics(mergeDescendants = true) {
                                contentDescription = description
                            }
                            .selectable(
                                selected = selected,
                                enabled = enabled,
                                role = Role.RadioButton,
                                onClick = { onSetSeedColor(swatch) },
                            )
                            .padding(vertical = spacing.xxs, horizontal = spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = null, enabled = enabled)
                        val argb = ColorSeed.parse(swatch)
                        if (argb != null) {
                            Box(
                                modifier = Modifier
                                    .padding(start = spacing.xxs)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb)),
                            )
                        }
                    }
                }
            }
            val seedEnabled = enabled && state.pendingField == null
            OutlinedTextField(
                value = seedDraft,
                onValueChange = { seedDraft = it },
                enabled = seedEnabled,
                singleLine = true,
                label = { Text(stringResource(R.string.style_editor_appearance_seed)) },
                placeholder = { Text(stringResource(R.string.style_editor_appearance_seed_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                onClick = { onSetSeedColor(seedDraft) },
                enabled = seedEnabled,
                modifier = Modifier.semantics { role = Role.Button },
            ) {
                Text(stringResource(R.string.style_editor_appearance_seed_apply))
            }
        }
        AppearanceChoiceGroup(
            label = stringResource(R.string.style_editor_appearance_palette),
            options = PaletteOptions,
            selectedKey = state.colorPalette.name,
            enabled = enabled,
            pending = state.pendingField == StyleEditorAppearanceField.COLOR_PALETTE,
            onSelect = { key -> onSetColorPalette(ColorPalette.valueOf(key)) },
            reset = resetAction(state, StyleEditorAppearanceField.COLOR_PALETTE, onResetField),
        )
        AppearanceChoiceGroup(
            label = stringResource(R.string.style_editor_appearance_contrast),
            options = ContrastOptions,
            selectedKey = state.colorContrast.name,
            enabled = enabled,
            pending = state.pendingField == StyleEditorAppearanceField.COLOR_CONTRAST,
            onSelect = { key -> onSetColorContrast(ColorContrast.valueOf(key)) },
            reset = resetAction(state, StyleEditorAppearanceField.COLOR_CONTRAST, onResetField),
        )
    }
}

@Composable
private fun AppearanceCard(
    title: String,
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
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}

/**
 * One labelled group over a closed option set. Every option is reachable
 * without a gesture, carries `Role.RadioButton` plus its selected state, and
 * names its control in the content description ("Corner scale: Large"), so the
 * label is always available to TalkBack even when option labels repeat across
 * groups.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceChoiceGroup(
    label: String,
    options: List<AppearanceChoice>,
    selectedKey: String,
    enabled: Boolean,
    pending: Boolean,
    onSelect: (String) -> Unit,
    reset: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (pending) {
                Text(
                    text = stringResource(R.string.style_editor_styles_working),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (reset != null) {
                val description = stringResource(R.string.style_editor_appearance_reset_a11y, label)
                TextButton(
                    onClick = reset,
                    modifier = Modifier.semantics {
                        role = Role.Button
                        contentDescription = description
                    },
                ) {
                    Text(stringResource(R.string.style_editor_appearance_reset))
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xxs),
        ) {
            options.forEach { option ->
                val optionLabel = stringResource(option.labelRes)
                val description = stringResource(
                    R.string.style_editor_appearance_choice_a11y,
                    label,
                    optionLabel,
                )
                val selected = option.key == selectedKey
                Row(
                    modifier = Modifier
                        .semantics(mergeDescendants = true) {
                            contentDescription = description
                        }
                        .selectable(
                            selected = selected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onSelect(option.key) },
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
private fun resetAction(
    state: StyleEditorAppearanceState,
    field: StyleEditorAppearanceField,
    onResetField: (StyleEditorAppearanceField) -> Unit,
): (() -> Unit)? = if (state.canReset(field)) {
    { onResetField(field) }
} else {
    null
}

@Composable
private fun AppearanceFailure(
    failure: StyleEditorAppearanceFailure,
    modifier: Modifier = Modifier,
) {
    val spacing = OmnisonicTheme.tokens.spacing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.xxs),
    ) {
        Text(
            text = stringResource(
                R.string.style_editor_appearance_failure,
                stringResource(fieldLabel(failure.field)),
                failure.message,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        Text(
            text = stringResource(
                when (failure.kind) {
                    StyleEditorAppearanceFailureKind.REJECTED ->
                        R.string.style_editor_appearance_failure_rejected

                    StyleEditorAppearanceFailureKind.STALE ->
                        R.string.style_editor_appearance_failure_stale

                    StyleEditorAppearanceFailureKind.NOT_FOUND ->
                        R.string.style_editor_appearance_failure_not_found

                    StyleEditorAppearanceFailureKind.FAILED ->
                        R.string.style_editor_appearance_failure_failed

                    StyleEditorAppearanceFailureKind.PARTIAL ->
                        R.string.style_editor_appearance_failure_partial
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private data class AppearanceChoice(val key: String, val labelRes: Int)

/** The seed swatches: the recorded default plus five distinct hue families. */
private val SeedSwatches = listOf(
    "#7CC4FF",
    "#F2B8C6",
    "#FFD8A8",
    "#A7E8BD",
    "#B7B5F5",
    "#F6F1E7",
)

private val ColorSourceOptions = listOf(
    AppearanceChoice(ColorSource.SYSTEM.name, R.string.style_editor_appearance_color_system),
    AppearanceChoice(ColorSource.SEED.name, R.string.style_editor_appearance_color_seed),
)

private val PaletteOptions = listOf(
    AppearanceChoice(ColorPalette.TONAL_SPOT.name, R.string.style_editor_appearance_palette_tonal_spot),
    AppearanceChoice(ColorPalette.NEUTRAL.name, R.string.style_editor_appearance_palette_neutral),
    AppearanceChoice(ColorPalette.VIBRANT.name, R.string.style_editor_appearance_palette_vibrant),
    AppearanceChoice(ColorPalette.EXPRESSIVE.name, R.string.style_editor_appearance_palette_expressive),
    AppearanceChoice(ColorPalette.RAINBOW.name, R.string.style_editor_appearance_palette_rainbow),
    AppearanceChoice(ColorPalette.FRUIT_SALAD.name, R.string.style_editor_appearance_palette_fruit_salad),
    AppearanceChoice(ColorPalette.MONOCHROME.name, R.string.style_editor_appearance_palette_monochrome),
    AppearanceChoice(ColorPalette.FIDELITY.name, R.string.style_editor_appearance_palette_fidelity),
    AppearanceChoice(ColorPalette.CONTENT.name, R.string.style_editor_appearance_palette_content),
)

private val ContrastOptions = listOf(
    AppearanceChoice(
        ColorContrast.STANDARD.name,
        R.string.style_editor_appearance_contrast_standard,
    ),
    AppearanceChoice(ColorContrast.MEDIUM.name, R.string.style_editor_appearance_contrast_medium),
    AppearanceChoice(ColorContrast.HIGH.name, R.string.style_editor_appearance_contrast_high),
)

private val CornerOptions = listOf(
    AppearanceChoice(CornerRoundness.DEFAULT.name, R.string.style_editor_appearance_corner_default),
    AppearanceChoice(CornerRoundness.MEDIUM.name, R.string.style_editor_appearance_corner_medium),
    AppearanceChoice(CornerRoundness.LARGE.name, R.string.style_editor_appearance_corner_large),
    AppearanceChoice(
        CornerRoundness.EXTRA_LARGE.name,
        R.string.style_editor_appearance_corner_extra_large,
    ),
)

private val FontOptions = StyleFontFamily.entries.map { family ->
    AppearanceChoice(family.ref.orEmpty(), familyLabel(family))
}

private val QualityOptions = listOf(
    AppearanceChoice(QualityTier.AUTO.name, R.string.style_editor_appearance_quality_auto),
    AppearanceChoice(QualityTier.LOW.name, R.string.style_editor_appearance_quality_low),
    AppearanceChoice(QualityTier.HIGH.name, R.string.style_editor_appearance_quality_high),
)

private fun familyLabel(family: StyleFontFamily): Int = when (family) {
    StyleFontFamily.SYSTEM_DEFAULT -> R.string.style_editor_appearance_font_system
    StyleFontFamily.SANS_SERIF -> R.string.style_editor_appearance_font_sans
    StyleFontFamily.SERIF -> R.string.style_editor_appearance_font_serif
    StyleFontFamily.MONOSPACE -> R.string.style_editor_appearance_font_monospace
}

private fun fontLabel(role: StyleEditorFontRole): Int = when (role) {
    StyleEditorFontRole.TITLE -> R.string.style_editor_appearance_font_title
    StyleEditorFontRole.BODY -> R.string.style_editor_appearance_font_body
    StyleEditorFontRole.NAV -> R.string.style_editor_appearance_font_nav
}

private fun fieldLabel(field: StyleEditorAppearanceField): Int = when (field) {
    StyleEditorAppearanceField.COLOR_SOURCE -> R.string.style_editor_appearance_color_source
    StyleEditorAppearanceField.SEED_COLOR -> R.string.style_editor_appearance_seed
    StyleEditorAppearanceField.COLOR_PALETTE -> R.string.style_editor_appearance_palette
    StyleEditorAppearanceField.COLOR_CONTRAST -> R.string.style_editor_appearance_contrast
    StyleEditorAppearanceField.CORNER_SCALE -> R.string.style_editor_appearance_corner_scale
    StyleEditorAppearanceField.FONT_TITLE -> R.string.style_editor_appearance_font_title
    StyleEditorAppearanceField.FONT_BODY -> R.string.style_editor_appearance_font_body
    StyleEditorAppearanceField.FONT_NAV -> R.string.style_editor_appearance_font_nav
    StyleEditorAppearanceField.EFFECTS_QUALITY -> R.string.style_editor_appearance_quality
}
