package app.omnisonic.shell

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.omnisonic.style.AlbumArtBackdropLayer
import app.omnisonic.style.BackdropBlend
import app.omnisonic.style.BackdropBlurNode
import app.omnisonic.style.BackdropBlurScope
import app.omnisonic.style.BackdropColorRole
import app.omnisonic.style.BackdropGradientAnchor
import app.omnisonic.style.BackdropLayer
import app.omnisonic.style.BackdropPaintNode
import app.omnisonic.style.BackdropScope
import app.omnisonic.style.BackdropStack
import app.omnisonic.style.BackdropSurface
import app.omnisonic.style.BlurBackdropLayer
import app.omnisonic.style.ColorTokens
import app.omnisonic.style.DefaultBackdropStacks
import app.omnisonic.style.DefaultStyleTokens
import app.omnisonic.style.EffectsQuality
import app.omnisonic.style.GradientBackdropLayer
import app.omnisonic.style.GradientMeshBackdropLayer
import app.omnisonic.style.GrainBackdropLayer
import app.omnisonic.style.LegibilityShield
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.SolidBackdropLayer
import app.omnisonic.style.VignetteBackdropLayer
import app.omnisonic.style.backdropComposition
import app.omnisonic.style.passes
import app.omnisonic.style.renderPlan
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * T8E1-002/004/006/C01: pixel evidence through [BackdropSurface] itself, so the
 * composition, the layer alpha and the plan keys are exercised — not a
 * hand-rolled paint loop.
 *
 * [UNKNOWN device] note: Robolectric's software canvas does not apply
 * `RenderEffect`, so `Modifier.blur` paints no blur here. These tests prove the
 * composition contract (the sharp prefix survives at full strength at any blur
 * alpha, a second blur wraps the whole prefix) and the scrim pixels; the
 * blurred contribution's *appearance* is device-only evidence.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackdropSurfaceComposeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun solidBitmap(color: Color, size: Int = 16): ImageBitmap {
        val bitmap = ImageBitmap(size, size)
        Canvas(bitmap).drawRect(
            left = 0f,
            top = 0f,
            right = size.toFloat(),
            bottom = size.toFloat(),
            paint = Paint().apply { this.color = color },
        )
        return bitmap
    }

    /** A dark sample with a white rectangle in its top-left third. */
    private fun darkWithBrightCorner(size: Int = 30): ImageBitmap {
        val bitmap = ImageBitmap(size, size)
        Canvas(bitmap).drawRect(
            left = 0f,
            top = 0f,
            right = size.toFloat(),
            bottom = size.toFloat(),
            paint = Paint().apply { color = Color(0xFF050505) },
        )
        Canvas(bitmap).drawRect(
            left = 0f,
            top = 0f,
            right = size / 3f,
            bottom = size / 3f,
            paint = Paint().apply { color = Color.White },
        )
        return bitmap
    }

    private fun tokens(
        stack: BackdropStack,
        shield: Boolean = false,
        overlayAlpha: Float = 0f,
        colors: ColorTokens = DefaultStyleTokens.colors,
    ) = DefaultStyleTokens.copy(
        colors = colors,
        effects = DefaultStyleTokens.effects.copy(
            backdropStack = stack,
            backdropOverlayAlpha = overlayAlpha,
            backdropLegibilityShield = shield,
        ),
    )

    private fun captureContent(): Bitmap {
        lateinit var bitmap: Bitmap
        composeRule.runOnUiThread {
            val view = composeRule.activity.findViewById<View>(android.R.id.content)
            bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(AndroidCanvas(bitmap))
        }
        return bitmap
    }

    private fun centrePixel(tag: String): Color = pixelAt(tag, 0.5f, 0.5f)

    private fun pixelAt(tag: String, fx: Float, fy: Float): Color {
        val bitmap = captureContent()
        val bounds = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val x = (bounds.left + bounds.width * fx).toInt().coerceIn(0, bitmap.width - 1)
        val y = (bounds.top + bounds.height * fy).toInt().coerceIn(0, bitmap.height - 1)
        return Color(bitmap.getPixel(x, y))
    }

    private fun blurStack(alpha: Float) = BackdropStack(
        layers = listOf(
            AlbumArtBackdropLayer(alpha = 1f),
            BlurBackdropLayer(radiusDp = 24.dp, scope = BackdropBlurScope.NOW_PLAYING, alpha = alpha),
        ),
    )

    @Test
    fun blurAlphaZeroKeepsTheSharpPrefixAtFullStrength() {
        val art = solidBitmap(Color.Red)
        val plain = BackdropStack(layers = listOf(AlbumArtBackdropLayer(alpha = 1f)))
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens(plain)) {
                Row {
                    Box(Modifier.size(100.dp).background(Color.Red).testTag("ref"))
                    Box(Modifier.size(100.dp).testTag("plain")) {
                        BackdropSurface(
                            modifier = Modifier.matchParentSize(),
                            stack = plain,
                            artBitmap = art,
                        )
                    }
                    Box(Modifier.size(100.dp).testTag("alpha0")) {
                        BackdropSurface(
                            modifier = Modifier.matchParentSize(),
                            stack = blurStack(alpha = 0f),
                            artBitmap = art,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val ref = centrePixel("ref")
        val plainPixel = centrePixel("plain")
        val alpha0Pixel = centrePixel("alpha0")

        assertThat(plainPixel.red).isWithin(0.02f).of(ref.red)
        assertThat(plainPixel.green).isWithin(0.02f).of(ref.green)
        // Regression guard: on a renderer that honours the layer alpha this fails
        // against the old single-copy shape (the prefix faded to nothing at alpha
        // 0). Robolectric drops that alpha once `Modifier.blur` is present, so the
        // defect-detecting evidence is `BackdropBlurPassTest`, not this pixel.
        assertThat(alpha0Pixel.red).isWithin(0.02f).of(plainPixel.red)
        assertThat(alpha0Pixel.green).isWithin(0.02f).of(plainPixel.green)
    }

    @Test
    fun artworkPlayerBlurAlphaKeepsTheSharpContribution() {
        val art = solidBitmap(Color.Red)
        val stack = blurStack(alpha = 0.6f)
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens(stack)) {
                Box(Modifier.size(100.dp).background(Color.Red).testTag("ref"))
            }
            OmnisonicTheme(tokens = tokens(stack)) {
                Box(Modifier.size(100.dp).testTag("alpha06")) {
                    BackdropSurface(
                        modifier = Modifier.matchParentSize(),
                        stack = stack,
                        artBitmap = art,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val pixel = centrePixel("alpha06")
        // The Artwork Player's 0.6 is the crossfade weight, not an attenuation of
        // the art itself: the sharp copy underneath keeps the cover at full
        // strength. On a renderer that honours the layer alpha this separates the
        // fix (red ~1.0) from the old single attenuated copy (~0.6 over the
        // window); Robolectric drops that alpha with `Modifier.blur` present, so
        // this is a regression guard, not defect evidence.
        assertThat(pixel.red).isGreaterThan(0.9f)
        assertThat(pixel.green).isLessThan(0.1f)
    }

    @Test
    fun aColourOnlyTokenChangeRecomputesTheScrim() {
        val art = Color(0xFFB0B0B0)
        val stack = BackdropStack(layers = listOf(AlbumArtBackdropLayer(alpha = 1f)))
        val brightText = DefaultStyleTokens.colors.copy(
            onSurfaceVariant = Color(0xFFB0ABA6),
        )
        val dimText = brightText.copy(onSurfaceVariant = Color(0xFF6E6A66))
        var current by mutableStateOf(
            tokens(stack = stack, shield = true, colors = dimText),
        )
        composeRule.setContent {
            val tokens = current
            OmnisonicTheme(tokens = tokens) {
                Box(Modifier.size(100.dp).testTag("scrim")) {
                    BackdropSurface(
                        modifier = Modifier.matchParentSize(),
                        stack = stack,
                        artColor = art,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val before = centrePixel("scrim").luminance()

        current = tokens(stack = stack, shield = true, colors = brightText)
        composeRule.waitForIdle()
        val after = centrePixel("scrim").luminance()

        // A stale remembered plan kept the old scrim: only the paint (identical
        // here, since the art tint and base roles did not change) would repaint.
        assertThat(after).isLessThan(before - 0.02f)
    }

    @Test
    fun theShieldMeasuresTheBrightRegionBehindTextThroughTheSurface() {
        val bitmap = darkWithBrightCorner()
        val stack = BackdropStack(
            layers = listOf(
                AlbumArtBackdropLayer(alpha = 1f),
                GradientBackdropLayer(
                    anchor = BackdropGradientAnchor.TOP,
                    startColorRole = BackdropColorRole.SURFACE_CONTAINER_HIGH,
                    endColorRole = BackdropColorRole.BACKGROUND,
                    artTint = 0.2f,
                    alpha = 0.5f,
                ),
            ),
        )
        val colors = DefaultStyleTokens.colors
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens(stack = stack, shield = true, colors = colors)) {
                Box(Modifier.size(100.dp).testTag("shield")) {
                    BackdropSurface(
                        modifier = Modifier.matchParentSize(),
                        stack = stack,
                        artColor = Color(0xFF050505),
                        artBitmap = bitmap,
                        artLuminanceBound = 1f,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val brightPixel = pixelAt("shield", 0.1f, 0.1f)
        for (text in listOf(colors.onSurface, colors.onSurfaceVariant)) {
            val contrast = (text.luminance() + 0.05f) / (brightPixel.luminance() + 0.05f)
            assertWithMessage("contrast for ${Integer.toHexString(text.toArgb())}")
                .that(contrast)
                .isAtLeast(LegibilityShield.MIN_CONTRAST_RATIO)
        }
    }

    @Test
    fun everyLayerKindChangesThePaintedSurface() {
        val art = solidBitmap(Color(0xFF3366CC))
        val baseLayer = SolidBackdropLayer(colorRole = BackdropColorRole.SURFACE, alpha = 1f)
        val cases = listOf<Pair<String, BackdropLayer>>(
            "solid" to SolidBackdropLayer(colorRole = BackdropColorRole.PRIMARY, alpha = 1f),
            "gradient-top" to GradientBackdropLayer(
                anchor = BackdropGradientAnchor.TOP,
                startColorRole = BackdropColorRole.SURFACE_CONTAINER_HIGH,
                endColorRole = BackdropColorRole.BACKGROUND,
                alpha = 1f,
            ),
            "gradient-bottom" to GradientBackdropLayer(
                anchor = BackdropGradientAnchor.BOTTOM,
                startColorRole = BackdropColorRole.SURFACE_CONTAINER_HIGH,
                endColorRole = BackdropColorRole.BACKGROUND,
                alpha = 1f,
            ),
            "art" to AlbumArtBackdropLayer(alpha = 1f),
        )
        var stack by mutableStateOf(BackdropStack(layers = listOf(baseLayer)))
        composeRule.setContent {
            val current = stack
            // A light base so a MULTIPLY vignette and dark layers are observable.
            OmnisonicTheme(
                tokens = tokens(current, colors = DefaultStyleTokens.colors.copy(surface = Color.White)),
            ) {
                Box(Modifier.size(100.dp).testTag("layer")) {
                    BackdropSurface(
                        modifier = Modifier.matchParentSize(),
                        stack = current,
                        artColor = Color(0xFF3366CC),
                        artBitmap = art,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val baselineCentre = centrePixel("layer")
        val baselineCorner = pixelAt("layer", 0.03f, 0.03f)
        val tops = mutableMapOf<String, Color>()
        val bottoms = mutableMapOf<String, Color>()
        for ((name, layer) in cases) {
            stack = BackdropStack(layers = listOf(baseLayer, layer))
            composeRule.waitForIdle()
            val centre = centrePixel("layer")
            val corner = pixelAt("layer", 0.03f, 0.03f)
            tops[name] = pixelAt("layer", 0.5f, 0.05f)
            bottoms[name] = pixelAt("layer", 0.5f, 0.95f)

            assertWithMessage("layer $name paints something")
                .that(centre != baselineCentre || corner != baselineCorner)
                .isTrue()
        }

        stack = BackdropStack(layers = listOf(baseLayer, AlbumArtBackdropLayer(alpha = 1f)))
        composeRule.waitForIdle()
        assertThat(centrePixel("layer").blue).isGreaterThan(0.7f)

        // Anchor direction is real geometry, not a label.
        assertThat(tops.getValue("gradient-top").luminance())
            .isGreaterThan(bottoms.getValue("gradient-top").luminance())
        assertThat(bottoms.getValue("gradient-bottom").luminance())
            .isGreaterThan(tops.getValue("gradient-bottom").luminance())

        // Radial-brush layers (vignette, gradient mesh) are plan-covered here:
        // Robolectric's software canvas paints radial-gradient brushes as no-ops,
        // so their *appearance* is [UNKNOWN device] and grain has its own
        // dedicated pixel suite (`BackdropGrainTest`).
        val plan = BackdropStack(
            layers = listOf(
                SolidBackdropLayer(),
                AlbumArtBackdropLayer(),
                BlurBackdropLayer(radiusDp = 8.dp),
                GrainBackdropLayer(),
                VignetteBackdropLayer(),
                GradientMeshBackdropLayer(),
            ),
        ).renderPlan(EffectsQuality.HIGH, apiLevel = 34)
        assertThat(plan.unsupported).isEmpty()
        assertThat(plan.paints.map { it.source }).containsExactly(
            app.omnisonic.style.BackdropPaintSource.SOLID,
            app.omnisonic.style.BackdropPaintSource.ART_PLACEHOLDER,
            app.omnisonic.style.BackdropPaintSource.BLUR_OVER_PRECEDING,
            app.omnisonic.style.BackdropPaintSource.GRAIN,
            app.omnisonic.style.BackdropPaintSource.VIGNETTE,
            app.omnisonic.style.BackdropPaintSource.GRADIENT_MESH,
        ).inOrder()
    }

    @Test
    fun theProductionPlanReportsAndPaintsTheShippedLayerKinds() {
        val plan = DefaultStyleTokens.effects.backdropStack
            .renderPlan(EffectsQuality.HIGH, apiLevel = 34)

        assertThat(plan.paints.size).isAtLeast(2)
        assertThat(plan.unsupported).isEmpty()
    }

    private fun twoBlurStack(lastAlpha: Float = 1f) = BackdropStack(
        layers = listOf(
            SolidBackdropLayer(colorRole = BackdropColorRole.PRIMARY),
            BlurBackdropLayer(radiusDp = 8.dp, alpha = 0.5f),
            SolidBackdropLayer(colorRole = BackdropColorRole.SURFACE_CONTAINER_HIGH),
            BlurBackdropLayer(radiusDp = 12.dp, alpha = 0.5f),
            SolidBackdropLayer(colorRole = BackdropColorRole.BACKGROUND, alpha = lastAlpha),
        ),
    )

    private fun expandedLeaves(nodes: List<app.omnisonic.style.BackdropNode>): Int = nodes.sumOf { node ->
        when (node) {
            is BackdropPaintNode -> 1
            is BackdropBlurNode -> node.passes().sumOf { expandedLeaves(it.children) }
        }
    }

    @Test
    fun aTwoBlurCompositionKeepsThePrefixAndPaintsTheTailLast() {
        // T8E1-002/003 + T8R-E1: the emitted tree nests the second blur over the
        // first, expands to a bounded number of leaves, and the tail paints last.
        val plan = twoBlurStack().renderPlan(EffectsQuality.HIGH, apiLevel = 34)
        val nodes = plan.paints.backdropComposition()

        assertThat(nodes).hasSize(2)
        val second = nodes[0] as BackdropBlurNode
        assertThat(second.children[0]).isInstanceOf(BackdropBlurNode::class.java)
        assertThat(second.children[1]).isInstanceOf(BackdropPaintNode::class.java)
        assertThat(nodes[1]).isInstanceOf(BackdropPaintNode::class.java)
        assertThat(expandedLeaves(nodes)).isEqualTo(7)

        var stack by mutableStateOf(twoBlurStack(lastAlpha = 1f))
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens(stack)) {
                Box(Modifier.size(100.dp).testTag("multi-blur")) {
                    BackdropSurface(modifier = Modifier.matchParentSize(), stack = stack)
                }
            }
        }
        composeRule.waitForIdle()
        // An opaque tail is the last paint, so it wins over the whole prefix.
        assertThat(centrePixel("multi-blur")).isEqualTo(DefaultStyleTokens.colors.background)

        stack = twoBlurStack(lastAlpha = 0f)
        composeRule.waitForIdle()
        // Without the tail the last opaque paint before it is what is visible.
        assertThat(centrePixel("multi-blur"))
            .isEqualTo(DefaultStyleTokens.colors.surfaceContainerHigh)
    }

    @Test
    fun aThreeBlurCompositionStillNestsTheWholePrefixAndPaintsTheTailLast() {
        // T8E1-C01: the multi-blur tree at three blurs, not only two.
        val stack = BackdropStack(
            layers = listOf(
                SolidBackdropLayer(colorRole = BackdropColorRole.PRIMARY),
                BlurBackdropLayer(radiusDp = 8.dp, alpha = 0.5f),
                SolidBackdropLayer(colorRole = BackdropColorRole.SURFACE_CONTAINER_HIGH),
                BlurBackdropLayer(radiusDp = 12.dp, alpha = 0.5f),
                SolidBackdropLayer(colorRole = BackdropColorRole.SURFACE),
                BlurBackdropLayer(radiusDp = 16.dp, alpha = 0.5f),
                SolidBackdropLayer(colorRole = BackdropColorRole.BACKGROUND, alpha = 1f),
            ),
        )
        val nodes = stack.renderPlan(EffectsQuality.HIGH, apiLevel = 34).paints.backdropComposition()

        var depth = 0
        var node = nodes[0]
        while (node is BackdropBlurNode) {
            depth += 1
            node = node.children[0]
        }
        assertThat(depth).isEqualTo(3)
        assertThat(node).isInstanceOf(BackdropPaintNode::class.java)
        assertThat(expandedLeaves(nodes)).isEqualTo(15)
        assertThat(nodes[1]).isInstanceOf(BackdropPaintNode::class.java)

        composeRule.setContent {
            OmnisonicTheme(tokens = tokens(stack)) {
                Box(Modifier.size(100.dp).testTag("three-blur")) {
                    BackdropSurface(modifier = Modifier.matchParentSize(), stack = stack)
                }
            }
        }
        composeRule.waitForIdle()
        assertThat(centrePixel("three-blur")).isEqualTo(DefaultStyleTokens.colors.background)
    }

    @Test
    fun fullBleedPaintsOnlyTheBoundsItsHostSupplies() {
        // T8E1-D01: `fullBleed` is a base inside the surface's own bounds, not a
        // window-wide paint. A sibling keeps its own pixels.
        val stack = DefaultBackdropStacks.FULL_BAR
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens(stack)) {
                Row {
                    Box(Modifier.size(100.dp).background(Color.Green).testTag("sibling"))
                    Box(Modifier.size(100.dp).testTag("bleed")) {
                        BackdropSurface(modifier = Modifier.matchParentSize(), stack = stack)
                    }
                }
            }
        }
        composeRule.waitForIdle()

        assertThat(centrePixel("sibling")).isEqualTo(Color.Green)
        assertThat(centrePixel("bleed")).isEqualTo(DefaultStyleTokens.colors.surface)
    }

    private fun bandContainsGrain(tag: String, from: Float, to: Float): Boolean {
        val bitmap = captureContent()
        val bounds = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val base = DefaultStyleTokens.colors.surface.toArgb()
        val x0 = (bounds.left + 1f).toInt()
        val x1 = (bounds.right - 1f).toInt()
        val y0 = (bounds.top + bounds.height * from).toInt().coerceAtLeast(0)
        val y1 = (bounds.top + bounds.height * to).toInt().coerceAtMost(bitmap.height - 1)
        for (y in y0..y1) {
            for (x in x0..x1) {
                if (bitmap.getPixel(x, y) != base) return true
            }
        }
        return false
    }

    @Test
    fun grainPaintsAcrossTheComposedSurfaceThroughTheSurface() {
        val stack = BackdropStack(
            layers = listOf(
                SolidBackdropLayer(colorRole = BackdropColorRole.SURFACE, alpha = 1f),
                GrainBackdropLayer(density = 1f, alpha = 1f),
            ),
        )
        composeRule.setContent {
            OmnisonicTheme(
                tokens = tokens(stack).copy(
                    effects = DefaultStyleTokens.effects.copy(
                        backdropStack = stack,
                        effectsQuality = EffectsQuality.HIGH,
                    ),
                ),
            ) {
                Box(Modifier.size(200.dp).testTag("grain-surface")) {
                    BackdropSurface(modifier = Modifier.matchParentSize(), stack = stack)
                }
            }
        }
        composeRule.waitForIdle()

        val plan = stack.renderPlan(EffectsQuality.HIGH, apiLevel = 34)
        assertThat(plan.paints.last().source)
            .isEqualTo(app.omnisonic.style.BackdropPaintSource.GRAIN)
        assertThat(bandContainsGrain("grain-surface", 0.02f, 0.14f)).isTrue()
        assertThat(bandContainsGrain("grain-surface", 0.44f, 0.56f)).isTrue()
        assertThat(bandContainsGrain("grain-surface", 0.86f, 0.98f)).isTrue()
    }

    @Test
    fun theLayerBlendAndAnchorMatrixPaintsThroughTheSurface() {
        val base = SolidBackdropLayer(colorRole = BackdropColorRole.SURFACE, alpha = 1f)
        fun gradient(anchor: BackdropGradientAnchor) = GradientBackdropLayer(
            anchor = anchor,
            startColorRole = BackdropColorRole.SURFACE_CONTAINER_HIGH,
            endColorRole = BackdropColorRole.BACKGROUND,
            alpha = 1f,
        )
        var stack by mutableStateOf(BackdropStack(layers = listOf(base, gradient(BackdropGradientAnchor.TOP))))
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens(stack)) {
                Box(Modifier.size(100.dp).testTag("matrix")) {
                    BackdropSurface(modifier = Modifier.matchParentSize(), stack = stack)
                }
            }
        }
        composeRule.waitForIdle()

        // Six anchors: one assertion block over the resolved direction.
        val directions = mapOf(
            BackdropGradientAnchor.TOP to { anchor: BackdropGradientAnchor ->
                stack = BackdropStack(layers = listOf(base, gradient(anchor)))
                composeRule.waitForIdle()
                pixelAt("matrix", 0.5f, 0.08f).luminance() >
                    pixelAt("matrix", 0.5f, 0.92f).luminance()
            },
            BackdropGradientAnchor.BOTTOM to { anchor: BackdropGradientAnchor ->
                stack = BackdropStack(layers = listOf(base, gradient(anchor)))
                composeRule.waitForIdle()
                pixelAt("matrix", 0.5f, 0.92f).luminance() >
                    pixelAt("matrix", 0.5f, 0.08f).luminance()
            },
            BackdropGradientAnchor.TOP_AND_BOTTOM to { anchor: BackdropGradientAnchor ->
                stack = BackdropStack(layers = listOf(base, gradient(anchor)))
                composeRule.waitForIdle()
                pixelAt("matrix", 0.5f, 0.08f).luminance() >
                    pixelAt("matrix", 0.5f, 0.5f).luminance() &&
                    pixelAt("matrix", 0.5f, 0.92f).luminance() >
                    pixelAt("matrix", 0.5f, 0.5f).luminance()
            },
            BackdropGradientAnchor.START to { anchor: BackdropGradientAnchor ->
                stack = BackdropStack(layers = listOf(base, gradient(anchor)))
                composeRule.waitForIdle()
                pixelAt("matrix", 0.08f, 0.5f).luminance() >
                    pixelAt("matrix", 0.92f, 0.5f).luminance()
            },
            BackdropGradientAnchor.END to { anchor: BackdropGradientAnchor ->
                stack = BackdropStack(layers = listOf(base, gradient(anchor)))
                composeRule.waitForIdle()
                pixelAt("matrix", 0.92f, 0.5f).luminance() >
                    pixelAt("matrix", 0.08f, 0.5f).luminance()
            },
            BackdropGradientAnchor.START_AND_END to { anchor: BackdropGradientAnchor ->
                stack = BackdropStack(layers = listOf(base, gradient(anchor)))
                composeRule.waitForIdle()
                pixelAt("matrix", 0.08f, 0.5f).luminance() >
                    pixelAt("matrix", 0.5f, 0.5f).luminance() &&
                    pixelAt("matrix", 0.92f, 0.5f).luminance() >
                    pixelAt("matrix", 0.5f, 0.5f).luminance()
            },
        )
        for ((anchor, paints) in directions) {
            assertWithMessage("anchor $anchor").that(paints(anchor)).isTrue()
        }

        // Four blends: each changes the painted result, and the modes differ.
        stack = BackdropStack(layers = listOf(base))
        composeRule.waitForIdle()
        val plain = centrePixel("matrix")
        val blended = mutableSetOf<Color>()
        for (blend in BackdropBlend.values()) {
            stack = BackdropStack(
                layers = listOf(
                    base,
                    SolidBackdropLayer(colorRole = BackdropColorRole.PRIMARY, alpha = 0.5f, blend = blend),
                ),
            )
            composeRule.waitForIdle()
            val painted = centrePixel("matrix")
            assertWithMessage("blend $blend paints")
                .that(painted)
                .isNotEqualTo(plain)
            blended += painted
        }
        assertThat(blended.size).isAtLeast(3)
    }
}
