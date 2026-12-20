package app.omnisonic.shell

import android.app.Activity
import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import app.omnisonic.core.model.style.ColorSource
import app.omnisonic.core.model.style.DarkMode
import app.omnisonic.core.model.style.StyleDecodeResult
import app.omnisonic.core.model.style.StyleDecoder
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.style.ColorEnvironment
import app.omnisonic.style.ColorSeed
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.ProfileStyleTokenSource
import app.omnisonic.style.StyleTokenResolver
import app.omnisonic.style.StyleTokens
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TODO 6c live repaint: switching either colour input — the colour source the
 * Colour card writes, or the dark mode the model resolves — republishes the one
 * token flow once and recomposes the existing tree. No control exists for dark
 * mode (`style-profiles.md` §6), so both cases drive the same production
 * document flow an editor write produces; no screen reinterprets a colour enum.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
class ContrastRepaintTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun document(): StyleDocument {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val text = context.assets.open("styles/builtin-default.json")
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        val result = StyleDecoder.decode(text)
        assertThat(result).isInstanceOf(StyleDecodeResult.Decoded::class.java)
        return (result as StyleDecodeResult.Decoded).document
    }

    /** The label a probe can assert: both scheme metadata and a real role. */
    private fun label(tokens: StyleTokens): String =
        "dark=${tokens.colors.isDark} background=${ColorSeed.format(tokens.colors.background.toArgb())}"

    private fun label(document: StyleDocument): String =
        label(StyleTokenResolver.resolve(document, ColorEnvironment()))

    @Composable
    private fun ColourProbe() {
        Text(label(OmnisonicTheme.tokens))
    }

    /**
     * Composes the observing theme over one real source, collects the flow it
     * republishes and records the host + a remembered marker so recreation is
     * observable.
     */
    private fun composeObserving(
        documents: MutableStateFlow<StyleDocument?>,
        emissions: MutableList<StyleTokens>,
        hosts: MutableList<Activity>,
        markers: MutableList<Any>,
    ): ProfileStyleTokenSource {
        val source = ProfileStyleTokenSource(documents)
        composeRule.setContent {
            LaunchedEffect(source) { source.tokenFlow.collect { emissions += it } }
            OmnisonicTheme(source) {
                hosts += LocalContext.current as Activity
                markers += remember { Any() }
                ColourProbe()
            }
        }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5_000) { emissions.isNotEmpty() }
        return source
    }

    @Test
    fun switchingTheDarkModeRepaintsInPlaceExactlyOnce() {
        val before = document().copy(app = document().app.copy(darkMode = DarkMode.SYSTEM))
        val after = before.copy(id = "contrast-black", app = before.app.copy(darkMode = DarkMode.BLACK))
        val documents = MutableStateFlow<StyleDocument?>(before)
        val emissions = mutableListOf<StyleTokens>()
        val hosts = mutableListOf<Activity>()
        val markers = mutableListOf<Any>()

        composeObserving(documents, emissions, hosts, markers)
        composeRule.onNodeWithText(label(before)).assertExists()
        assertThat(emissions).hasSize(1)

        documents.value = after
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5_000) { emissions.size >= 2 }

        composeRule.onNodeWithText(label(after)).assertExists()
        composeRule.onNodeWithText(label(before)).assertDoesNotExist()
        assertThat(emissions).hasSize(2)
        assertThat(emissions.toSet()).hasSize(2)

        // A document change that resolves the same tokens publishes nothing.
        documents.value = after.copy(id = "contrast-black-renamed")
        composeRule.waitForIdle()
        assertThat(emissions).hasSize(2)

        // Repainted in place: one host Activity, one remembered composition marker.
        assertThat(hosts.toSet()).hasSize(1)
        assertThat(markers.toSet()).hasSize(1)
    }

    @Test
    fun switchingTheColourSourceRepaintsInPlaceExactlyOnce() {
        val before = document().copy(
            app = document().app.copy(colorSource = ColorSource.SYSTEM, darkMode = DarkMode.LIGHT),
        )
        // A non-default seed, so the switch resolves a genuinely different role set
        // (SYSTEM's light fallback is the library's default seed palette).
        val after = before.copy(
            id = "contrast-seed",
            app = before.app.copy(colorSource = ColorSource.SEED, seedColor = "#112233"),
        )
        val documents = MutableStateFlow<StyleDocument?>(before)
        val emissions = mutableListOf<StyleTokens>()
        val hosts = mutableListOf<Activity>()
        val markers = mutableListOf<Any>()

        composeObserving(documents, emissions, hosts, markers)
        composeRule.onNodeWithText(label(before)).assertExists()
        assertThat(emissions).hasSize(1)

        documents.value = after
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5_000) { emissions.size >= 2 }

        composeRule.onNodeWithText(label(after)).assertExists()
        composeRule.onNodeWithText(label(before)).assertDoesNotExist()
        assertThat(emissions).hasSize(2)
        assertThat(emissions.toSet()).hasSize(2)
        assertThat(hosts.toSet()).hasSize(1)
        assertThat(markers.toSet()).hasSize(1)
    }
}
