package app.omnisonic.core.model.style

/**
 * A document with no field left at its default, used by the writer and
 * normalization tests so a round-trip exercises every section and layer kind.
 */
internal fun fullStyleDocument(): StyleDocument = StyleDocument(
    id = "style-full",
    name = "Full style",
    app = StyleApp(
        colorSource = ColorSource.SEED,
        seedColor = "#112233",
        darkMode = DarkMode.BLACK,
        colorPalette = ColorPalette.VIBRANT,
        colorContrast = ColorContrast.HIGH,
        cornerScale = CornerRoundness.LARGE,
        fontFamilies = StyleFontFamilies(
            title = "Heading Face",
            body = null,
            lyrics = "Lyric Face",
            nav = "Nav Face",
        ),
        effects = StyleEffects(
            quality = QualityTier.HIGH,
            progressiveBlur = ProgressiveBlur.OFF,
            overlayAlpha = 0.25f,
            legibilityShield = false,
            artColorFollowing = true,
            audioReactive = true,
            tiltParallax = true,
            tiltParallaxMaxOffsetDp = 20f,
        ),
    ),
    home = StyleHome(
        sections = listOf(
            HomeSectionEntry(HomeSection.MOST_PLAYED),
            HomeSectionEntry(HomeSection.FAVORITES, visible = false),
        ),
    ),
    pages = StylePages(
        albums = StyleListLayout(
            columns = OrientationPair(portrait = 2, landscape = 4),
            spacingDp = OrientationPair(portrait = 4f, landscape = 12f),
        ),
        albumTracks = StyleListLayout(
            columns = OrientationPair(portrait = 1, landscape = 2),
            spacingDp = OrientationPair(portrait = 5f, landscape = 6f),
        ),
        artistAlbums = StyleListLayout(
            columns = OrientationPair(portrait = 2, landscape = 3),
            spacingDp = OrientationPair(portrait = 7f, landscape = 8.5f),
        ),
        artistSongs = StyleListLayout(
            columns = OrientationPair(portrait = 3, landscape = 4),
            spacingDp = OrientationPair(portrait = 9f, landscape = 10f),
        ),
        genreSongs = StyleListLayout(
            columns = OrientationPair(portrait = 4, landscape = 5),
            spacingDp = OrientationPair(portrait = 11f, landscape = 12f),
        ),
        playlistTracks = StyleListLayout(
            columns = OrientationPair(portrait = 5, landscape = 6),
            spacingDp = OrientationPair(portrait = 13f, landscape = 14f),
        ),
        headerThumbnails = StyleHeaderThumbnails(
            album = HeaderThumbnailStyle.SQUARE,
            artist = HeaderThumbnailStyle.CIRCLE,
            genre = HeaderThumbnailStyle.HIDDEN,
            playlist = HeaderThumbnailStyle.SQUARE,
        ),
        collapsed = StyleCollapsedDefaults(artistAlbums = true, artistSongs = true),
        chrome = StyleLibraryChrome(showItemCount = false),
        metadata = StyleRowMetadata(songInfo = listOf(RowInfoField.CODEC, RowInfoField.YEAR)),
    ),
    nowPlaying = StyleNowPlaying(
        compact = StyleCompactPlayer(
            blocks = listOf(
                NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                NowPlayingBlock(NowPlayingBlockKind.TITLE, visible = false),
            ),
            buttons = listOf(
                StyleControlButton(PlayerAction.PREVIOUS),
                StyleControlButton(
                    action = PlayerAction.PLAY_PAUSE,
                    style = ControlButtonStyle.FILLED,
                    size = ControlButtonSize.LARGE,
                ),
            ),
            text = StyleTextBlocks(
                title = StyleTextBlock(
                    template = "%title%",
                    alignment = TextAlignment.CENTER,
                    maxLines = 2,
                ),
                subtitle = StyleTextBlock(template = "%artist%", alignment = TextAlignment.END),
            ),
            progress = StyleProgress(
                appearance = ProgressAppearance.HAIRLINE,
                heightDp = 1f,
                showRemainingTime = false,
                color = StyleColorChoice(role = StyleColorRole.PRIMARY),
                invertColors = true,
            ),
            geometry = StyleCompactGeometry(
                size = CompactPlayerSize.LARGE,
                margins = StyleInsets(top = 4f, start = 8f, end = 12f, bottom = 16f),
                cornerRadiusDp = 12f,
                leftHanded = true,
            ),
            thumbnail = StyleThumbnail(
                shape = ThumbnailShape.CIRCLE,
                cornerPercent = 25f,
                clickTogglesPlayPause = true,
                showPauseButton = true,
                rotation = ThumbnailRotation.FAST,
            ),
            seek = StyleSeek(backSeconds = 15, forwardSeconds = 30),
            buttonColor = StyleColorChoice(role = StyleColorRole.CUSTOM, customHex = "#AABBCC"),
            // T8A-02: the compact surface has no independent fixed top bar; the
            // custom top bar below is the expanded portrait one.
        ),
        expanded = OrientationPair(
            portrait = StyleExpandedPlayer(
                blocks = listOf(
                    NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                    NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                ),
                topBar = StyleTopBar(
                    text = StyleTextBlocks(subtitle = StyleTextBlock(template = "%artist%", alignment = TextAlignment.END)),
                ),
                progress = StyleProgress(
                    color = StyleColorChoice(role = StyleColorRole.SECONDARY),
                    invertColors = true,
                ),
            ),
            landscape = StyleExpandedPlayer(
                blocks = listOf(
                    NowPlayingBlock(NowPlayingBlockKind.QUEUE),
                    NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                ),
            ),
        ),
        background = StyleBackdrop(
            extent = BackdropExtent.FULL_SCREEN,
            layers = listOf(
                StyleSolidBackdropLayer(color = BackdropColor.SCRIM, alpha = 0.5f),
                StyleGradientBackdropLayer(
                    anchor = BackdropAnchor.TOP_AND_BOTTOM,
                    artTint = 0.25f,
                    blend = BackdropBlendMode.SCREEN,
                ),
                StyleAlbumArtBackdropLayer(scale = 1.5f),
                StyleBlurBackdropLayer(radiusDp = 32f, extent = BackdropBlurExtent.FULL_SCREEN),
                StyleGrainBackdropLayer(density = 0.25f),
                StyleVignetteBackdropLayer(strength = 0.75f),
                StyleGradientMeshBackdropLayer(intensity = 0.5f),
            ),
        ),
    ),
    navigation = StyleNavigation(
        tabs = listOf(
            StyleTabEntry(NavTab.HOME),
            StyleTabEntry(NavTab.LIBRARY),
            StyleTabEntry(NavTab.SEARCH, visible = false),
            StyleTabEntry(NavTab.SETTINGS, visible = false),
        ),
        type = OrientationPair(
            portrait = NavigationType.BOTTOM_BAR,
            landscape = NavigationType.NAVIGATION_RAIL,
        ),
        inverted = true,
        transparency = 0.25f,
        floatingBar = StyleFloatingBar(enabled = true, fullWidth = true, horizontalPaddingDp = 24f),
        statusBar = StyleSystemBarProtection(enabled = true, transparency = 0.2f),
        navigationBar = StyleSystemBarProtection(enabled = true, transparency = 0.4f),
        settingsShortcut = StyleSettingsShortcut(home = true, library = false),
    ),
)
