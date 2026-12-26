package app.omnisonic.core.model.style

import java.lang.reflect.Modifier

internal object StyleModelSurface {

    val modelTypes: List<Class<*>> = listOf(
        StyleDocument::class.java,
        StyleApp::class.java,
        StyleFontFamilies::class.java,
        StyleEffects::class.java,
        StyleHome::class.java,
        HomeSectionEntry::class.java,
        StylePages::class.java,
        StyleListLayout::class.java,
        StyleHeaderThumbnails::class.java,
        StyleCollapsedDefaults::class.java,
        StyleLibraryChrome::class.java,
        StyleRowMetadata::class.java,
        OrientationPair::class.java,
        StyleNowPlaying::class.java,
        StyleColorChoice::class.java,
        StyleInsets::class.java,
        StyleCompactPlayer::class.java,
        StyleCompactGeometry::class.java,
        StyleThumbnail::class.java,
        StyleSeek::class.java,
        StyleExpandedPlayer::class.java,
        StyleTextBlocks::class.java,
        StyleTextBlock::class.java,
        StyleControlButton::class.java,
        NowPlayingBlock::class.java,
        StyleTopBar::class.java,
        StyleProgress::class.java,
        StyleBackdrop::class.java,
        StyleSolidBackdropLayer::class.java,
        StyleGradientBackdropLayer::class.java,
        StyleAlbumArtBackdropLayer::class.java,
        StyleBlurBackdropLayer::class.java,
        StyleGrainBackdropLayer::class.java,
        StyleVignetteBackdropLayer::class.java,
        StyleGradientMeshBackdropLayer::class.java,
        StyleNavigation::class.java,
        StyleTabEntry::class.java,
        StyleFloatingBar::class.java,
        StyleSystemBarProtection::class.java,
        StyleSettingsShortcut::class.java,
    )

    val propertyNames: List<String> = modelTypes.flatMap { type ->
        type.declaredFields
            .filterNot { Modifier.isStatic(it.modifiers) }
            .map { it.name }
    }
}
