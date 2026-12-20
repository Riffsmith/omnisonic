package app.omnisonic.style

import app.omnisonic.core.model.style.ColorContrast
import app.omnisonic.core.model.style.ColorPalette
import app.omnisonic.core.model.style.ColorSource
import app.omnisonic.core.model.style.DarkMode
import app.omnisonic.core.model.style.StyleApp
import app.omnisonic.core.model.style.StyleDecodeResult
import app.omnisonic.core.model.style.StyleDecoder
import app.omnisonic.core.model.style.StyleDocument
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * Pins the profile-backed observable source (`docs/omnisonic/style/style-profiles.md`
 * §Wiring, D-79): resolution comes only from the active document, an unusable
 * profile is skipped, and one switch yields exactly one new emission.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileStyleTokenSourceTest {

    private val assetDir = File("src/main/assets/styles")

    private fun document(id: String): StyleDocument {
        val result = StyleDecoder.decode(File(assetDir, "$id.json").readText())
        assertThat(result).isInstanceOf(StyleDecodeResult.Decoded::class.java)
        return (result as StyleDecodeResult.Decoded).document
    }

    @Test
    fun synchronousReadServesTheLegacyDefault() {
        val source = ProfileStyleTokenSource(MutableStateFlow<StyleDocument?>(null))

        assertThat(source.tokens()).isSameInstanceAs(DefaultStyleTokens)
    }

    @Test
    fun tokenFlowEmitsTheResolvedTokensForTheActiveDocument() = runTest {
        val compact = document("builtin-compact-list")
        val source = ProfileStyleTokenSource(MutableStateFlow<StyleDocument?>(compact))

        val tokens = source.tokenFlow.first()

        assertThat(tokens).isEqualTo(StyleTokenResolver.resolve(compact))
        assertThat(tokens.library.albums.portrait.columns).isEqualTo(4)
        assertThat(tokens.library.albums.landscape.columns).isEqualTo(6)
    }

    @Test
    fun aProfileSwitchProducesExactlyOneNewEmission() = runTest {
        val documents = MutableStateFlow<StyleDocument?>(document("builtin-compact-list"))
        val source = ProfileStyleTokenSource(documents)
        val emissions = mutableListOf<StyleTokens>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.tokenFlow.collect { emissions += it }
        }
        runCurrent()
        assertThat(emissions).hasSize(1)

        documents.value = document("builtin-large-cover")
        runCurrent()

        assertThat(emissions).hasSize(2)
        assertThat(emissions[0].library.albums.portrait.columns).isEqualTo(4)
        assertThat(emissions[1].library.albums.portrait.columns).isEqualTo(2)
        assertThat(emissions[1].library.albums.portrait.spacing.value).isWithin(0.001f).of(12f)
    }

    @Test
    fun anUnusableProfileNeverReplacesTheLastGoodTokens() = runTest {
        val compact = document("builtin-compact-list")
        val large = document("builtin-large-cover")
        val documents = MutableStateFlow<StyleDocument?>(compact)
        val source = ProfileStyleTokenSource(documents)
        val emissions = mutableListOf<StyleTokens>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.tokenFlow.collect { emissions += it }
        }
        runCurrent()

        documents.value = null
        runCurrent()
        assertThat(emissions).hasSize(1)
        assertThat(emissions.single()).isEqualTo(StyleTokenResolver.resolve(compact))

        documents.value = compact
        runCurrent()
        assertThat(emissions).hasSize(1)

        documents.value = large
        runCurrent()
        assertThat(emissions).hasSize(2)
        assertThat(emissions.last().library.albums.portrait.columns).isEqualTo(2)
    }

    @Test
    fun anEnvironmentOnlyChangeEmitsOncePerEffectiveChange() = runTest {
        val compact = document("builtin-compact-list")
        val light = ColorSchemeDerivation.tokensFor(
            0xFF7CC4FF.toInt(),
            ColorPalette.TONAL_SPOT,
            ColorContrast.STANDARD,
            dark = false,
        )
        val dark = ColorSchemeDerivation.tokensFor(
            0xFF7CC4FF.toInt(),
            ColorPalette.TONAL_SPOT,
            ColorContrast.STANDARD,
            dark = true,
        )
        val environment = MutableStateFlow(
            ColorEnvironment(
                apiLevel = 31,
                systemDark = true,
                dynamicSchemes = SystemDynamicSchemes(light = light, dark = dark),
            ),
        )
        val source = ProfileStyleTokenSource(MutableStateFlow<StyleDocument?>(compact), environment)
        val emissions = mutableListOf<StyleTokens>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.tokenFlow.collect { emissions += it }
        }
        runCurrent()
        assertThat(emissions).hasSize(1)
        assertThat(emissions.single().colors).isEqualTo(dark)

        environment.value = environment.value.copy(systemDark = false)
        runCurrent()
        assertThat(emissions).hasSize(2)
        assertThat(emissions.last().colors).isEqualTo(light)

        // A repeated equal snapshot resolves equal tokens and emits nothing.
        environment.value = environment.value.copy(systemDark = false)
        runCurrent()
        assertThat(emissions).hasSize(2)

        // Dropping below API 31 keeps the requested light mode, and the
        // TODO 6b mode-aware fallback resolves the same light tokens the supplied
        // dynamic scheme did, so there is no effective change and no emission.
        environment.value = ColorEnvironment(apiLevel = 29, systemDark = false)
        runCurrent()
        assertThat(emissions).hasSize(2)
        assertThat(emissions.last().colors)
            .isEqualTo(ColorSchemeDerivation.defaultTokens(dark = false))

        // Below the floor the system flag now selects the dark default: one more.
        environment.value = environment.value.copy(systemDark = true)
        runCurrent()
        assertThat(emissions).hasSize(3)
        assertThat(emissions.last().colors)
            .isEqualTo(ColorSchemeDerivation.defaultTokens(dark = true))

        // A repeated equal snapshot resolves equal tokens and emits nothing.
        environment.value = environment.value.copy(systemDark = true)
        runCurrent()
        assertThat(emissions).hasSize(3)
    }

    @Test
    fun aSeedChangeRepaintsLiveThroughTheSameFlow() = runTest {
        val seedStyle = StyleApp(
            colorSource = ColorSource.SEED,
            seedColor = "#112233",
            colorPalette = ColorPalette.VIBRANT,
            colorContrast = ColorContrast.MEDIUM,
        )
        val documents = MutableStateFlow<StyleDocument?>(
            document("builtin-default").copy(app = seedStyle),
        )
        val source = ProfileStyleTokenSource(documents)
        val emissions = mutableListOf<StyleTokens>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.tokenFlow.collect { emissions += it }
        }
        runCurrent()
        assertThat(emissions).hasSize(1)
        val first = emissions.single().colors

        documents.value = documents.value?.copy(app = seedStyle.copy(seedColor = "#C2185B"))
        runCurrent()

        assertThat(emissions).hasSize(2)
        assertThat(emissions.last().colors).isNotEqualTo(first)
        assertThat(emissions.last().colors.progressActive)
            .isEqualTo(emissions.last().colors.primary)
    }

    @Test
    fun aDarkModeSwitchRepaintsLiveExactlyOnce() = runTest {
        val lightApp = StyleApp(
            colorSource = ColorSource.SEED,
            seedColor = "#112233",
            darkMode = DarkMode.LIGHT,
        )
        val documents = MutableStateFlow<StyleDocument?>(
            document("builtin-default").copy(app = lightApp),
        )
        val source = ProfileStyleTokenSource(documents)
        val emissions = mutableListOf<StyleTokens>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.tokenFlow.collect { emissions += it }
        }
        runCurrent()
        assertThat(emissions).hasSize(1)
        assertThat(emissions.single().colors.isDark).isFalse()

        documents.value = documents.value?.copy(app = lightApp.copy(darkMode = DarkMode.DARK))
        runCurrent()

        assertThat(emissions).hasSize(2)
        assertThat(emissions.last().colors.isDark).isTrue()
        assertThat(emissions.last().colors).isNotEqualTo(emissions.first().colors)

        // Re-selecting the same mode is not an effective change.
        documents.value = documents.value?.copy(app = lightApp.copy(darkMode = DarkMode.DARK))
        runCurrent()
        assertThat(emissions).hasSize(2)
    }

    @Test
    fun systemModeFollowsTheEnvironmentWhileAnExplicitModeDoesNot() = runTest {
        val systemApp = StyleApp(
            colorSource = ColorSource.SEED,
            seedColor = "#112233",
            darkMode = DarkMode.SYSTEM,
        )
        val documents = MutableStateFlow<StyleDocument?>(
            document("builtin-default").copy(app = systemApp),
        )
        val environment = MutableStateFlow(ColorEnvironment(apiLevel = 31, systemDark = false))
        val source = ProfileStyleTokenSource(documents, environment)
        val emissions = mutableListOf<StyleTokens>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.tokenFlow.collect { emissions += it }
        }
        runCurrent()
        assertThat(emissions).hasSize(1)
        assertThat(emissions.single().colors.isDark).isFalse()

        environment.value = environment.value.copy(systemDark = true)
        runCurrent()
        assertThat(emissions).hasSize(2)
        assertThat(emissions.last().colors.isDark).isTrue()

        // Switching the document to an explicit light mode overrides the dark system
        // and is one more effective change.
        documents.value = documents.value?.copy(app = systemApp.copy(darkMode = DarkMode.LIGHT))
        runCurrent()
        assertThat(emissions).hasSize(3)
        assertThat(emissions.last().colors.isDark).isFalse()

        // With an explicit mode an environment-only system change resolves the same
        // tokens, so it must not repaint.
        environment.value = environment.value.copy(systemDark = false)
        runCurrent()
        assertThat(emissions).hasSize(3)
        environment.value = environment.value.copy(systemDark = true)
        runCurrent()
        assertThat(emissions).hasSize(3)
    }

    @Test
    fun aUsableDocumentAfterAnUnusableStartBeginsEmission() = runTest {
        val documents = MutableStateFlow<StyleDocument?>(null)
        val source = ProfileStyleTokenSource(documents)
        val emissions = mutableListOf<StyleTokens>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            source.tokenFlow.collect { emissions += it }
        }
        runCurrent()
        assertThat(emissions).isEmpty()

        documents.value = document("builtin-tablet-wide")
        runCurrent()

        assertThat(emissions).hasSize(1)
        assertThat(emissions.single().library.albums.portrait.columns).isEqualTo(5)
        assertThat(emissions.single().shapes.cornerScale).isEqualTo(CornerScale.LARGE)
    }
}
