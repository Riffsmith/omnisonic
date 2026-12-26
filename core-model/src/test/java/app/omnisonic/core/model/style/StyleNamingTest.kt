package app.omnisonic.core.model.style

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

class StyleNamingTest {

    private val reviewedModelTypeNames = setOf(
        "StyleDocument",
        "StyleApp",
        "StyleFontFamilies",
        "StyleEffects",
        "StyleHome",
        "HomeSectionEntry",
        "StylePages",
        "StyleListLayout",
        "StyleHeaderThumbnails",
        "StyleCollapsedDefaults",
        "StyleLibraryChrome",
        "StyleRowMetadata",
        "OrientationPair",
        "StyleNowPlaying",
        "StyleColorChoice",
        "StyleInsets",
        "StyleCompactPlayer",
        "StyleCompactGeometry",
        "StyleThumbnail",
        "StyleSeek",
        "StyleExpandedPlayer",
        "StyleTextBlocks",
        "StyleTextBlock",
        "StyleControlButton",
        "NowPlayingBlock",
        "StyleTopBar",
        "StyleProgress",
        "StyleBackdrop",
        "StyleSolidBackdropLayer",
        "StyleGradientBackdropLayer",
        "StyleAlbumArtBackdropLayer",
        "StyleBlurBackdropLayer",
        "StyleGrainBackdropLayer",
        "StyleVignetteBackdropLayer",
        "StyleGradientMeshBackdropLayer",
        "StyleNavigation",
        "StyleTabEntry",
        "StyleFloatingBar",
        "StyleSystemBarProtection",
        "StyleSettingsShortcut",
    )

    private val documentedTokens: Map<Class<out Enum<*>>, List<String>> = mapOf(
        ColorSource::class.java to listOf("SYSTEM", "SEED"),
        DarkMode::class.java to listOf("SYSTEM", "LIGHT", "DARK", "BLACK"),
        ColorPalette::class.java to listOf(
            "TONAL_SPOT", "NEUTRAL", "VIBRANT", "EXPRESSIVE", "RAINBOW",
            "FRUIT_SALAD", "MONOCHROME", "FIDELITY", "CONTENT",
        ),
        ColorContrast::class.java to listOf("STANDARD", "MEDIUM", "HIGH"),
        CornerRoundness::class.java to listOf("DEFAULT", "MEDIUM", "LARGE", "EXTRA_LARGE"),
        QualityTier::class.java to listOf("AUTO", "LOW", "HIGH"),
        ProgressiveBlur::class.java to listOf("AUTO", "ON", "OFF"),
        HomeSection::class.java to listOf(
            "RECENTLY_PLAYED", "RECENTLY_ADDED", "MOST_PLAYED", "FAVORITES",
        ),
        NowPlayingBlockKind::class.java to listOf(
            "ARTWORK", "TITLE", "SUBTITLE", "PROGRESS", "CONTROLS", "QUEUE", "LYRICS",
        ),
        PlayerAction::class.java to listOf(
            "NONE", "PLAY_PAUSE", "PREVIOUS", "NEXT", "SHUFFLE", "REPEAT", "STOP",
            "SEEK_BACK_10", "SEEK_FORWARD_10", "OPEN_QUEUE", "OPEN_LYRICS", "FAVORITE",
            "SLEEP_TIMER",
        ),
        ControlButtonStyle::class.java to listOf("DEFAULT", "FILLED", "OUTLINED", "TEXT"),
        ControlButtonSize::class.java to listOf("SMALL", "MEDIUM", "LARGE"),
        TextAlignment::class.java to listOf("START", "CENTER", "END"),
        ProgressAppearance::class.java to listOf("SLIDER", "HAIRLINE"),
        CompactPlayerSize::class.java to listOf("SMALL", "DEFAULT", "LARGE"),
        ThumbnailShape::class.java to listOf("SQUARE", "ROUNDED", "CIRCLE"),
        ThumbnailRotation::class.java to listOf("NONE", "SLOW", "FAST"),
        StyleColorRole::class.java to listOf(
            "ON_SURFACE", "ON_SURFACE_VARIANT", "PRIMARY", "SECONDARY", "TERTIARY", "ERROR", "CUSTOM",
        ),
        BackdropLayerKind::class.java to listOf(
            "SOLID", "GRADIENT", "ALBUM_ART", "BLUR", "GRAIN", "VIGNETTE", "GRADIENT_MESH",
        ),
        BackdropBlendMode::class.java to listOf("NORMAL", "MULTIPLY", "SCREEN", "OVERLAY"),
        BackdropColor::class.java to listOf(
            "BACKGROUND", "SURFACE", "SURFACE_DIM", "SURFACE_CONTAINER_LOW",
            "SURFACE_CONTAINER", "SURFACE_CONTAINER_HIGH", "SCRIM", "PRIMARY",
        ),
        BackdropExtent::class.java to listOf("NOW_PLAYING", "FULL_SCREEN"),
        BackdropAnchor::class.java to listOf(
            "TOP", "BOTTOM", "TOP_AND_BOTTOM", "START", "END", "START_AND_END",
        ),
        BackdropBlurExtent::class.java to listOf("NOW_PLAYING", "NAV_BAR", "FULL_SCREEN"),
        NavTab::class.java to listOf("HOME", "LIBRARY", "SEARCH", "SETTINGS"),
        NavigationType::class.java to listOf("BOTTOM_BAR", "NAVIGATION_RAIL"),
        HeaderThumbnailStyle::class.java to listOf("SQUARE", "ROUNDED", "CIRCLE", "HIDDEN"),
        RowInfoField::class.java to listOf(
            "CODEC", "BITRATE", "SAMPLE_RATE", "FILE_FORMAT", "YEAR", "GENRE", "PLAY_COUNT", "LAST_PLAYED",
        ),
    )

    @Test
    fun `value vocabularies are closed and exactly documented`() {
        documentedTokens.forEach { (type, tokens) ->
            val actual = type.enumConstants.map { (it as Enum<*>).name }
            assertWithMessage(type.simpleName)
                .that(actual)
                .containsExactlyElementsIn(tokens)
                .inOrder()
        }
    }

    @Test
    fun `model keys are camelCase and never dotted`() {
        StyleModelSurface.propertyNames.forEach { key ->
            assertWithMessage("key '$key'").that(key).matches("^[a-z][A-Za-z0-9]*$")
        }
    }

    @Test
    fun `every model type is in the reviewed naming inventory`() {
        val unregistered = StyleModelSurface.modelTypes
            .map { it.simpleName }
            .filterNot { it in reviewedModelTypeNames }

        assertThat(unregistered).isEmpty()
    }

    @Test
    fun `seed color default is a portable hex literal`() {
        assertThat(StyleApp.DEFAULT_SEED_COLOR).matches("^#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$")
    }
}
