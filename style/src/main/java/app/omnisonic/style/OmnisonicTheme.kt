package app.omnisonic.style

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf

val LocalStyleTokens = staticCompositionLocalOf { DefaultStyleTokens }

object OmnisonicTheme {
    val tokens: StyleTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalStyleTokens.current
}

@Composable
fun OmnisonicTheme(
    tokens: StyleTokens = DefaultStyleTokens,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalStyleTokens provides tokens) {
        MaterialTheme(
            colorScheme = tokens.colors.toColorScheme(),
            typography = tokens.typography.toTypography(tokens.fonts),
            shapes = tokens.shapes.toShapes(),
            content = content,
        )
    }
}

/**
 * Observing variant of [OmnisonicTheme] (`docs/omnisonic/style/style-profiles.md`
 * §Repaint, D-80): the composition follows [source]'s
 * [ObservableStyleTokenSource.tokenFlow], so an active-profile change repaints
 * in place instead of requiring an activity recreation. The synchronous
 * [ObservableStyleTokenSource.tokens] supplies the first frame until the flow
 * emits.
 */
@Composable
fun OmnisonicTheme(
    source: ObservableStyleTokenSource,
    content: @Composable () -> Unit,
) {
    val tokens by source.tokenFlow.collectAsState(initial = source.tokens())
    OmnisonicTheme(tokens = tokens, content = content)
}

/**
 * Builds the Material scheme from the resolved roles (TODO 6b). The builder is
 * chosen from [ColorTokens.isDark], so a light role set goes through
 * `lightColorScheme` instead of being forced through `darkColorScheme`; every
 * role the tokens carry is then copied onto the result, so direct
 * `tokens.colors` readers and Material components still see one scheme.
 */
fun ColorTokens.toColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = surfaceTint,
        inverseSurface = inverseSurface,
        inverseOnSurface = inverseOnSurface,
        inversePrimary = inversePrimary,
        surfaceDim = surfaceDim,
        surfaceBright = surfaceBright,
        surfaceContainerLowest = surfaceContainerLowest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        outline = outline,
        outlineVariant = outlineVariant,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        scrim = scrim,
    )
}

fun ShapeTokens.toShapes(): Shapes = Shapes(
    extraSmall = RoundedCornerShape(small),
    small = RoundedCornerShape(small),
    medium = RoundedCornerShape(medium),
    large = RoundedCornerShape(large),
    extraLarge = RoundedCornerShape(extraLarge),
)
