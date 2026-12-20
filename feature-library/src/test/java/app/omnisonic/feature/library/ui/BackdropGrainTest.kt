package app.omnisonic.feature.library.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.omnisonic.style.BackdropStack
import app.omnisonic.style.DefaultStyleTokens
import app.omnisonic.style.EffectsQuality
import app.omnisonic.style.GrainBackdropLayer
import app.omnisonic.style.drawBackdropPaint
import app.omnisonic.style.renderPlan
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * T8E1-008 / T8R-E4: grain must cover the whole surface with a density that is
 * monotone and never saturates, instead of locking to one column residue and
 * capping the accept threshold at 1. Coverage is measured as the cells whose
 * top-left pixel differs from the same surface painted without grain.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackdropGrainTest {

    private val colors = DefaultStyleTokens.colors

    private val columns = WIDTH / CELL
    private val rows = HEIGHT / CELL

    private fun render(density: Float?): ImageBitmap {
        val image = ImageBitmap(WIDTH, HEIGHT)
        val grainPaint = density?.let {
            BackdropStack(layers = listOf(GrainBackdropLayer(density = it, alpha = 1f)))
                .renderPlan(EffectsQuality.HIGH, apiLevel = 34)
                .paints
                .single()
        }
        CanvasDrawScope().draw(
            density = Density(1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = Canvas(image),
            size = Size(WIDTH.toFloat(), HEIGHT.toFloat()),
        ) {
            drawRect(Color(0xFF808080)) // mid grey so OVERLAY grain is observable
            grainPaint?.let { drawBackdropPaint(it, colors, artColor = null, artBitmap = null) }
        }
        return image
    }

    /** Cell indices whose painted top-left pixel differs from the plain surface. */
    private fun dots(density: Float): Set<Int> {
        val plain = render(null).toPixelMap()
        val grained = render(density).toPixelMap()
        val result = mutableSetOf<Int>()
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val x = column * CELL + 1
                val y = row * CELL + 1
                if (plain[x, y] != grained[x, y]) result += row * columns + column
            }
        }
        return result
    }

    private fun rowsDiffer(a: ImageBitmap, b: ImageBitmap, yFrom: Int, yTo: Int): Boolean {
        val left: PixelMap = a.toPixelMap()
        val right = b.toPixelMap()
        for (y in yFrom until yTo) {
            for (x in 0 until WIDTH) {
                if (left[x, y] != right[x, y]) return true
            }
        }
        return false
    }

    @Test
    fun grainPaintsTopMiddleAndBottomOfAPhoneSizedSurface() {
        val plain = render(null)
        val grained = render(1f)

        assertThat(rowsDiffer(plain, grained, 0, 120)).isTrue()
        assertThat(rowsDiffer(plain, grained, HEIGHT / 2 - 60, HEIGHT / 2 + 60)).isTrue()
        assertThat(rowsDiffer(plain, grained, HEIGHT - 120, HEIGHT)).isTrue()
    }

    @Test
    fun theSameSeedProducesIdenticalOutput() {
        val first = render(1f).toPixelMap()
        val second = render(1f).toPixelMap()

        for (y in 0 until HEIGHT step 97) {
            for (x in 0 until WIDTH step 89) {
                assertThat(first[x, y]).isEqualTo(second[x, y])
            }
        }
    }

    @Test
    fun halfDensityPaintsFewerDotsThanFullDensityWithoutSaturating() {
        val half = dots(0.5f)
        val full = dots(1f)

        assertThat(half).isNotEmpty()
        assertThat(full.size).isGreaterThan(half.size)
        // Half the density is half the coverage (±20%), not the same output.
        assertThat(full.size).isAtLeast((half.size * 1.4f).toInt())
    }

    @Test
    fun everyColumnReceivesGrainAtFullDensity() {
        val perColumn = IntArray(columns)
        dots(1f).forEach { perColumn[it % columns] += 1 }

        assertThat(perColumn.filter { it == 0 }).isEmpty()
        val min = perColumn.min()
        val max = perColumn.max()
        assertWithMessage("per-column coverage $min..$max")
            .that(min)
            .isAtLeast(1)
        // No column is starved or wildly over-sampled by a residue lock.
        assertThat(max).isAtMost(min * 6)
    }

    @Test
    fun grainSpreadsAcrossEveryHorizontalBand() {
        val bands = IntArray(10)
        dots(1f).forEach { index -> bands[(index / columns) * 10 / rows] += 1 }

        assertWithMessage("band coverage ${bands.toList()}")
            .that(bands.count { it == 0 })
            .isEqualTo(0)
    }

    private companion object {
        const val CELL = 4
        const val WIDTH = 1080
        const val HEIGHT = 2400
    }
}
