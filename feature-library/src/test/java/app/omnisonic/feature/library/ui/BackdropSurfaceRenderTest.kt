package app.omnisonic.feature.library.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.omnisonic.core.model.style.ColorSource
import app.omnisonic.core.model.style.DarkMode
import app.omnisonic.core.model.style.StyleApp
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.style.AlbumArtBackdropLayer
import app.omnisonic.style.BackdropPaintSource
import app.omnisonic.style.BackdropRenderPlan
import app.omnisonic.style.BackdropScope
import app.omnisonic.style.BackdropStack
import app.omnisonic.style.ColorEnvironment
import app.omnisonic.style.ColorTokens
import app.omnisonic.style.DefaultBackdropStacks
import app.omnisonic.style.DefaultStyleTokens
import app.omnisonic.style.EffectsQuality
import app.omnisonic.style.LegibilityShield
import app.omnisonic.style.SolidBackdropLayer
import app.omnisonic.style.StyleTokenResolver
import app.omnisonic.style.drawBackdropBase
import app.omnisonic.style.drawBackdropPaint
import app.omnisonic.style.drawBackdropScrim
import app.omnisonic.style.renderPlan
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Paints plans into real bitmaps (D-101): proves the renderer writes pixels for
 * the default stack, art (colour and placeholder), the full-screen base and the
 * legibility scrim — a resolved stack alone is not acceptance.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackdropSurfaceRenderTest {

    private val colors: ColorTokens = DefaultStyleTokens.colors

    private fun render(
        plan: BackdropRenderPlan,
        artColor: Color? = null,
        artBitmap: ImageBitmap? = null,
        colors: ColorTokens = this.colors,
    ): PixelMap {
        val image = ImageBitmap(SIZE, SIZE)
        val canvas = Canvas(image)
        CanvasDrawScope().draw(
            density = Density(1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = canvas,
            size = Size(SIZE.toFloat(), SIZE.toFloat()),
        ) {
            drawBackdropBase(plan, colors)
            plan.paints.forEach { paint -> drawBackdropPaint(paint, colors, artColor, artBitmap) }
            drawBackdropScrim(plan, colors)
        }
        return image.toPixelMap()
    }

    @Test
    fun theDefaultStackPaintsItsBackgroundBase() {
        val plan = DefaultBackdropStacks.SUBTLE.renderPlan(EffectsQuality.HIGH, apiLevel = 34)
        val pixels = render(plan)

        assertThat(plan.paints.map { it.source })
            .containsExactly(BackdropPaintSource.SOLID, BackdropPaintSource.GRADIENT)
            .inOrder()
        assertThat(pixels[SIZE / 2, SIZE - 1]).isEqualTo(colors.background)
    }

    @Test
    fun albumArtColourPaintsItsTintOverTheSurface() {
        val plan = BackdropStack(layers = listOf(AlbumArtBackdropLayer(alpha = 1f)))
            .renderPlan(EffectsQuality.HIGH, apiLevel = 34, artColor = Color.Red)
        val pixels = render(plan, artColor = Color.Red)
        val centre = pixels[SIZE / 2, SIZE / 2]

        assertThat(plan.paints.single().source).isEqualTo(BackdropPaintSource.ART_COLOUR)
        assertThat(centre.alpha).isAtLeast(0.9f)
        assertThat(centre.red).isGreaterThan(0.9f)
        assertThat(centre.green).isLessThan(0.1f)
    }

    @Test
    fun albumArtBitmapPaintsTheCoverSample() {
        val cover = ImageBitmap(4, 4)
        val canvas = Canvas(cover)
        canvas.drawRect(
            left = 0f,
            top = 0f,
            right = 4f,
            bottom = 4f,
            paint = androidx.compose.ui.graphics.Paint().apply { color = Color.Green },
        )
        val plan = BackdropStack(layers = listOf(AlbumArtBackdropLayer(alpha = 1f)))
            .renderPlan(EffectsQuality.HIGH, apiLevel = 34, hasArtBitmap = true)
        val pixels = render(plan, artBitmap = cover)

        assertThat(plan.paints.single().source).isEqualTo(BackdropPaintSource.ART_BITMAP)
        assertThat(pixels[SIZE / 2, SIZE / 2].green).isGreaterThan(0.9f)
    }

    @Test
    fun missingArtPaintsThePlaceholderInsteadOfAnEmptyContainer() {
        val plan = BackdropStack(layers = listOf(AlbumArtBackdropLayer(alpha = 1f)))
            .renderPlan(EffectsQuality.HIGH, apiLevel = 34)
        val pixels = render(plan)

        assertThat(plan.paints.single().source).isEqualTo(BackdropPaintSource.ART_PLACEHOLDER)
        assertThat(pixels[SIZE / 2, SIZE / 2].alpha).isEqualTo(1f)
    }

    @Test
    fun fullScreenScopeFillsTheBaseWhileNowPlayingScopeDoesNot() {
        val layer = SolidBackdropLayer(alpha = 0.5f)
        val full = BackdropStack(scope = BackdropScope.FULL_SCREEN, layers = listOf(layer))
            .renderPlan(EffectsQuality.HIGH, apiLevel = 34)
        val nowPlaying = BackdropStack(layers = listOf(layer))
            .renderPlan(EffectsQuality.HIGH, apiLevel = 34)

        val fullPixels = render(full)
        val nowPlayingPixels = render(nowPlaying)

        assertThat(fullPixels[0, 0].alpha).isEqualTo(1f)
        assertThat(nowPlayingPixels[0, 0].alpha).isWithin(0.01f).of(0.5f)
    }

    @Test
    fun theLegibilityShieldDarkensTheArtBackdrop() {
        fun plan(shield: Boolean): BackdropRenderPlan =
            BackdropStack(layers = listOf(AlbumArtBackdropLayer(alpha = 1f)))
                .renderPlan(
                    quality = EffectsQuality.HIGH,
                    apiLevel = 34,
                    artColor = Color(0xFFB0B0B0),
                    backdropLuminance = 0.69f,
                    textLuminance = 0.95f,
                    manualScrimAlpha = 0.2f,
                    autoShieldEnabled = shield,
                )

        val shielded = plan(shield = true)
        val manual = plan(shield = false)
        val shieldedPixel = render(shielded, artColor = Color(0xFFB0B0B0))[SIZE / 2, SIZE / 2]
        val manualPixel = render(manual, artColor = Color(0xFFB0B0B0))[SIZE / 2, SIZE / 2]

        assertThat(shielded.legibilityScrimAlpha).isGreaterThan(manual.legibilityScrimAlpha)
        assertThat(shieldedPixel.luminance()).isLessThan(manualPixel.luminance())
    }

    @Test
    fun theProductionConsumerRaisesTheScrimAndThePaintedPixelMeetsTheTextContrast() {
        // The exact wiring `BackdropSurface` executes (TODO 6c): the plan is the
        // token-fed consumer overload, never hand-supplied luminances, and the
        // pixels come from the production base/paint/scrim draw path.
        val art = Color(0xFFB0B0B0)
        val effects = DefaultStyleTokens.effects.copy(
            backdropStack = BackdropStack(layers = listOf(AlbumArtBackdropLayer(alpha = 1f))),
            backdropOverlayAlpha = 0.1f,
            backdropLegibilityShield = true,
        )

        for (mode in listOf(DarkMode.DARK, DarkMode.BLACK)) {
            val tokens = StyleTokenResolver.resolve(
                StyleDocument(id = "contrast-$mode", name = "Contrast ${mode.name}")
                    .copy(app = StyleApp(colorSource = ColorSource.SEED, darkMode = mode)),
                ColorEnvironment(apiLevel = 31, systemDark = true),
            )
            val shielded = effects.backdropStack.renderPlan(
                colors = tokens.colors,
                effects = effects,
                apiLevel = 34,
                artColor = art,
            )
            val manual = effects.backdropStack.renderPlan(
                colors = tokens.colors,
                effects = effects.copy(backdropLegibilityShield = false),
                apiLevel = 34,
                artColor = art,
            )
            val shieldedPixel = render(shielded, artColor = art, colors = tokens.colors)[SIZE / 2, SIZE / 2]
            val manualPixel = render(manual, artColor = art, colors = tokens.colors)[SIZE / 2, SIZE / 2]

            assertWithMessage("$mode raised scrim")
                .that(shielded.legibilityScrimAlpha)
                .isGreaterThan(0.1f)
            assertWithMessage("$mode painted darkening")
                .that(shieldedPixel.luminance())
                .isLessThan(manualPixel.luminance())

            // The painted composite (not only the helper's float math) is readable
            // against the resolved onBackground text role.
            val contrast = (tokens.colors.onBackground.luminance() + 0.05f) /
                (shieldedPixel.luminance() + 0.05f)
            assertWithMessage("$mode painted contrast")
                .that(contrast)
                .isAtLeast(LegibilityShield.MIN_CONTRAST_RATIO)
        }
    }

    private companion object {
        const val SIZE = 48
    }
}
