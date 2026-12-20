package app.omnisonic.shell

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import app.omnisonic.style.DefaultStyleTokens
import app.omnisonic.style.LegibilityShield
import com.google.common.truth.Truth.assertWithMessage
import com.google.common.truth.Truth.assertThat
import kotlin.math.max
import kotlin.math.min
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D-123 Q24 = A: every string shipped for the editor says "style", "styles" or
 * "style profile"; "theme" never appears in user-visible copy. This scans every
 * string resource in `:app` and `:feature-settings`, which is stronger than
 * only the strings TODO 5f touched, so a future editor string cannot
 * reintroduce the word unnoticed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StyleCopyTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun noUserVisibleStyleStringSaysTheme() {
        val resources = mapOf(
            "app" to app.omnisonic.R.string::class.java.fields,
            "feature-settings" to app.omnisonic.feature.settings.R.string::class.java.fields,
        )
        val offenders = mutableListOf<String>()
        resources.forEach { (module, fields) ->
            fields.forEach { field ->
                if (field.type != Int::class.javaPrimitiveType) return@forEach
                val value = context.getString(field.getInt(null))
                if (value.lowercase().contains("theme")) {
                    offenders += "$module:${field.name}=$value"
                }
            }
        }
        assertThat(offenders).isEmpty()
    }

    @Test
    fun theStyleOfferCopyNamesTheStyleEditor() {
        val offer = context.getString(app.omnisonic.R.string.style_offer_open)

        assertThat(offer.lowercase()).contains("style editor")
        assertThat(offer.lowercase()).doesNotContain("theme")
    }

    /**
     * TODO 5f: six default-token text/surface pairs the editor paints — title, body, hint
     * (background/card/chip) and error — clear 4.5:1. This is a spot check of
     * [DefaultStyleTokens], not the active scheme: the light/dark/black role contract across
     * colour sources is `:style` `ContrastRegressionTest` (17 pairs, four modes).
     */
    @Test
    fun editorTextMeetsTheContrastContract() {
        val colors = DefaultStyleTokens.colors
        val pairs = listOf(
            "title/background" to (colors.onBackground to colors.background),
            "body/background" to (colors.onSurface to colors.background),
            "hint/background" to (colors.onSurfaceVariant to colors.background),
            "hint/card" to (colors.onSurfaceVariant to colors.surfaceContainerHigh),
            "hint/chip" to (colors.onSurfaceVariant to colors.surfaceVariant),
            "error/background" to (colors.error to colors.background),
        )
        for ((name, pair) in pairs) {
            val ratio = contrastRatio(pair.first, pair.second)
            assertWithMessage("editor text $name")
                .that(ratio)
                .isAtLeast(LegibilityShield.MIN_CONTRAST_RATIO)
        }
    }

    private fun contrastRatio(first: Color, second: Color): Float {
        val a = first.luminance()
        val b = second.luminance()
        return (max(a, b) + 0.05f) / (min(a, b) + 0.05f)
    }
}
