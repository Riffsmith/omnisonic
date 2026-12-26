package app.omnisonic.core.model.style

private val columnRange = 1..12
private val spacingRange = 0f..64f
private val unitRange = 0f..1f
private val maxLinesRange = 1..4
private val progressHeightRange = 0f..64f
private val tiltOffsetRange = 0f..64f
private val albumArtScaleRange = 0.1f..4f
private val blurRadiusRange = 0f..128f
private val compactMarginRange = 0f..64f
private val compactCornerRadiusRange = 0f..48f
private val thumbnailCornerPercentRange = 0f..50f
private val seekSecondsRange = 5..60
private val navigationPaddingRange = 0f..32f
private const val maxSongInfoFields = 2

private val appKeys = setOf(
    "colorSource",
    "seedColor",
    "darkMode",
    "colorPalette",
    "colorContrast",
    "cornerScale",
    "fontFamilies",
    "effects",
)
private val fontFamilyKeys = setOf("title", "body", "lyrics", "nav")
private val effectsKeys = setOf(
    "quality",
    "progressiveBlur",
    "overlayAlpha",
    "legibilityShield",
    "artColorFollowing",
    "audioReactive",
    "tiltParallax",
    "tiltParallaxMaxOffsetDp",
)
private val homeKeys = setOf("sections")
private val homeSectionEntryKeys = setOf("section", "visible")
private val pagesKeys = setOf(
    "albums",
    "artists",
    "genres",
    "songs",
    "playlists",
    "albumTracks",
    "artistAlbums",
    "artistSongs",
    "genreSongs",
    "playlistTracks",
    "headerThumbnails",
    "collapsed",
    "chrome",
    "metadata",
)
private val listLayoutKeys = setOf("columns", "spacingDp")
private val headerThumbnailsKeys = setOf("album", "artist", "genre", "playlist")
private val collapsedDefaultsKeys = setOf("artistAlbums", "artistSongs")
private val libraryChromeKeys = setOf("showItemCount")
private val rowMetadataKeys = setOf("songInfo")
private val orientationPairKeys = setOf("portrait", "landscape")
private val nowPlayingKeys = setOf("compact", "expanded", "background")
private val playerKeys = setOf("blocks", "buttons", "text", "progress", "topBar")
private val compactPlayerKeys = playerKeys + setOf("geometry", "thumbnail", "seek", "buttonColor")
private val compactGeometryKeys = setOf("size", "margins", "cornerRadiusDp", "leftHanded")
private val insetsKeys = setOf("top", "start", "end", "bottom")
private val thumbnailKeys = setOf("shape", "cornerPercent", "clickTogglesPlayPause", "showPauseButton", "rotation")
private val seekKeys = setOf("backSeconds", "forwardSeconds")
private val colorChoiceKeys = setOf("role", "customHex")
private val blockKeys = setOf("kind", "visible")
private val buttonKeys = setOf("action", "style", "size")
private val topBarKeys = setOf("text")
private val textBlocksKeys = setOf("title", "subtitle")
private val textBlockKeys = setOf("template", "alignment", "maxLines")
private val progressKeys = setOf("appearance", "heightDp", "showRemainingTime", "color", "invertColors")
private val backdropKeys = setOf("extent", "layers")
private val backdropLayerKeys = setOf("kind", "alpha", "blend")
private val navigationKeys = setOf(
    "tabs",
    "type",
    "inverted",
    "transparency",
    "floatingBar",
    "statusBar",
    "navigationBar",
    "settingsShortcut",
)
private val navigationTabEntryKeys = setOf("tab", "visible")
private val floatingBarKeys = setOf("enabled", "fullWidth", "horizontalPaddingDp")
private val systemBarProtectionKeys = setOf("enabled", "transparency")
private val settingsShortcutKeys = setOf("home", "library")

private val seedColorPattern = Regex("^#(?:[0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$")

internal fun decodeStyleApp(path: String, node: Map<String, Any?>, issues: StyleIssues): StyleApp {
    val defaults = StyleApp()
    issues.unknownKeys(path, node, appKeys)
    return StyleApp(
        colorSource = issues.optionalField(path, node, "colorSource", defaults.colorSource) { valuePath, value ->
            issues.jsonEnum(valuePath, value, ColorSource.entries)
        },
        seedColor = issues.optionalField(path, node, "seedColor", defaults.seedColor) { valuePath, value ->
            issues.seedColor(valuePath, value)
        },
        darkMode = issues.optionalField(path, node, "darkMode", defaults.darkMode) { valuePath, value ->
            issues.jsonEnum(valuePath, value, DarkMode.entries)
        },
        colorPalette = issues.optionalField(path, node, "colorPalette", defaults.colorPalette) { valuePath, value ->
            issues.jsonEnum(valuePath, value, ColorPalette.entries)
        },
        colorContrast = issues.optionalField(path, node, "colorContrast", defaults.colorContrast) { valuePath, value ->
            issues.jsonEnum(valuePath, value, ColorContrast.entries)
        },
        cornerScale = issues.optionalField(path, node, "cornerScale", defaults.cornerScale) { valuePath, value ->
            issues.jsonEnum(valuePath, value, CornerRoundness.entries)
        },
        fontFamilies = issues.optionalField(path, node, "fontFamilies", defaults.fontFamilies) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeStyleFontFamilies(valuePath, it, issues) }
        },
        effects = issues.optionalField(path, node, "effects", defaults.effects) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeStyleEffects(valuePath, it, issues) }
        },
    )
}

private fun StyleIssues.seedColor(path: String, value: Any?): String? {
    val text = jsonString(path, value) ?: return null
    if (!seedColorPattern.matches(text)) {
        error(path, "expected a #RRGGBB or #AARRGGBB colour, got '$text'")
        return null
    }
    return text
}

private fun decodeStyleFontFamilies(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleFontFamilies {
    issues.unknownKeys(path, node, fontFamilyKeys)
    return StyleFontFamilies(
        title = issues.optionalNullableString(path, node, "title"),
        body = issues.optionalNullableString(path, node, "body"),
        lyrics = issues.optionalNullableString(path, node, "lyrics"),
        nav = issues.optionalNullableString(path, node, "nav"),
    )
}

private fun decodeStyleEffects(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleEffects {
    val defaults = StyleEffects()
    issues.unknownKeys(path, node, effectsKeys)
    return StyleEffects(
        quality = issues.optionalField(path, node, "quality", defaults.quality) { valuePath, value ->
            issues.jsonEnum(valuePath, value, QualityTier.entries)
        },
        progressiveBlur = issues.optionalField(path, node, "progressiveBlur", defaults.progressiveBlur) { valuePath, value ->
            issues.jsonEnum(valuePath, value, ProgressiveBlur.entries)
        },
        overlayAlpha = issues.optionalField(path, node, "overlayAlpha", defaults.overlayAlpha) { valuePath, value ->
            issues.jsonFloat(valuePath, value, unitRange)
        },
        legibilityShield = issues.optionalField(path, node, "legibilityShield", defaults.legibilityShield) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
        artColorFollowing = issues.optionalField(path, node, "artColorFollowing", defaults.artColorFollowing) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
        audioReactive = issues.optionalField(path, node, "audioReactive", defaults.audioReactive) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
        tiltParallax = issues.optionalField(path, node, "tiltParallax", defaults.tiltParallax) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
        tiltParallaxMaxOffsetDp = issues.optionalField(
            path,
            node,
            "tiltParallaxMaxOffsetDp",
            defaults.tiltParallaxMaxOffsetDp,
        ) { valuePath, value ->
            issues.jsonFloat(valuePath, value, tiltOffsetRange)
        },
    )
}

internal fun decodeStyleHome(path: String, node: Map<String, Any?>, issues: StyleIssues): StyleHome {
    val defaults = StyleHome()
    issues.unknownKeys(path, node, homeKeys)
    val sections = issues.optionalField(path, node, "sections", defaults.sections) { valuePath, value ->
        val entries = issues.jsonArray(valuePath, value)?.mapIndexed { index, entry ->
            val entryPath = styleIndexPath(valuePath, index)
            issues.jsonObject(entryPath, entry)?.let { decodeHomeSectionEntry(entryPath, it, issues) }
                ?: HomeSectionEntry()
        }.orEmpty()
        // The section kind is the stable lazy key of the resolved Home layout
        // (TODO 7a), so a duplicate rejects with its indexed path instead of
        // reaching composition as two equal keys (F-19; the D-64/D-68 contract
        // has no warn-and-drop exception for Home either).
        val firstIndexOfKind = mutableMapOf<HomeSection, Int>()
        entries.forEachIndexed { index, entry ->
            val first = firstIndexOfKind.putIfAbsent(entry.section, index)
            if (first != null) {
                issues.error(
                    styleIndexPath(valuePath, index),
                    "duplicate home section '${entry.section.name}'; each section appears at most once (first at [$first])",
                )
            }
        }
        entries
    }
    return StyleHome(sections = sections)
}

private fun decodeHomeSectionEntry(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): HomeSectionEntry {
    val defaults = HomeSectionEntry()
    issues.unknownKeys(path, node, homeSectionEntryKeys)
    return HomeSectionEntry(
        section = issues.optionalField(path, node, "section", defaults.section) { valuePath, value ->
            issues.jsonEnum(valuePath, value, HomeSection.entries)
        },
        visible = issues.optionalField(path, node, "visible", defaults.visible) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
    )
}

internal fun decodeStyleNavigation(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleNavigation {
    val defaults = StyleNavigation()
    issues.unknownKeys(path, node, navigationKeys)
    return StyleNavigation(
        tabs = issues.optionalField(path, node, "tabs", defaults.tabs) { valuePath, value ->
            decodeNavigationTabs(valuePath, value, issues)
        },
        type = issues.optionalField(path, node, "type", defaults.type) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { pairNode ->
                decodeOrientationPair(valuePath, pairNode, issues, defaults.type) { itemPath, item ->
                    issues.jsonEnum(itemPath, item, NavigationType.entries)
                }
            }
        },
        inverted = issues.optionalField(path, node, "inverted", defaults.inverted) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
        transparency = issues.optionalField(path, node, "transparency", defaults.transparency) { valuePath, value ->
            issues.jsonFloat(valuePath, value, unitRange)
        },
        floatingBar = issues.optionalField(path, node, "floatingBar", defaults.floatingBar) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeFloatingBar(valuePath, it, issues) }
        },
        statusBar = issues.optionalField(path, node, "statusBar", defaults.statusBar) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeSystemBarProtection(valuePath, it, issues) }
        },
        navigationBar = issues.optionalField(
            path,
            node,
            "navigationBar",
            defaults.navigationBar,
        ) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeSystemBarProtection(valuePath, it, issues) }
        },
        settingsShortcut = issues.optionalField(
            path,
            node,
            "settingsShortcut",
            defaults.settingsShortcut,
        ) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeSettingsShortcut(valuePath, it, issues) }
        },
    )
}

private fun decodeNavigationTabs(path: String, value: Any?, issues: StyleIssues): List<StyleTabEntry> {
    val raw = issues.jsonArray(path, value) ?: return StyleNavigation.DEFAULT_TABS
    if (raw.isEmpty()) {
        issues.error(path, "at least one tab is required")
        return emptyList()
    }
    if (raw.size > NavTab.entries.size) {
        issues.error(path, "value ${raw.size} is out of range 1..${NavTab.entries.size}")
    }
    val entries = raw.mapIndexed { index, entry ->
        val entryPath = styleIndexPath(path, index)
        issues.jsonObject(entryPath, entry)?.let { decodeNavigationTabEntry(entryPath, it, issues) }
            ?: StyleTabEntry()
    }
    val firstIndexOfTab = mutableMapOf<NavTab, Int>()
    entries.forEachIndexed { index, entry ->
        val first = firstIndexOfTab.putIfAbsent(entry.tab, index)
        if (first != null) {
            issues.error(
                styleIndexPath(path, index),
                "duplicate tab '${entry.tab.name}'; each tab appears at most once (first at [$first])",
            )
        }
    }
    return entries
}

private fun decodeNavigationTabEntry(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleTabEntry {
    val defaults = StyleTabEntry()
    issues.unknownKeys(path, node, navigationTabEntryKeys)
    return StyleTabEntry(
        tab = issues.optionalField(path, node, "tab", defaults.tab) { valuePath, value ->
            issues.jsonEnum(valuePath, value, NavTab.entries)
        },
        visible = issues.optionalField(path, node, "visible", defaults.visible) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
    )
}

private fun decodeFloatingBar(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleFloatingBar {
    val defaults = StyleFloatingBar()
    issues.unknownKeys(path, node, floatingBarKeys)
    return StyleFloatingBar(
        enabled = issues.optionalField(path, node, "enabled", defaults.enabled) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
        fullWidth = issues.optionalField(path, node, "fullWidth", defaults.fullWidth) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
        horizontalPaddingDp = issues.optionalField(
            path,
            node,
            "horizontalPaddingDp",
            defaults.horizontalPaddingDp,
        ) { valuePath, value ->
            issues.jsonFloat(valuePath, value, navigationPaddingRange)
        },
    )
}

private fun decodeSystemBarProtection(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleSystemBarProtection {
    val defaults = StyleSystemBarProtection()
    issues.unknownKeys(path, node, systemBarProtectionKeys)
    return StyleSystemBarProtection(
        enabled = issues.optionalField(path, node, "enabled", defaults.enabled) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
        transparency = issues.optionalField(path, node, "transparency", defaults.transparency) { valuePath, value ->
            issues.jsonFloat(valuePath, value, unitRange)
        },
    )
}

private fun decodeSettingsShortcut(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleSettingsShortcut {
    val defaults = StyleSettingsShortcut()
    issues.unknownKeys(path, node, settingsShortcutKeys)
    return StyleSettingsShortcut(
        home = issues.optionalField(path, node, "home", defaults.home) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
        library = issues.optionalField(path, node, "library", defaults.library) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
    )
}

internal fun decodeStylePages(path: String, node: Map<String, Any?>, issues: StyleIssues): StylePages {
    val defaults = StylePages()
    issues.unknownKeys(path, node, pagesKeys)
    return StylePages(
        albums = decodeListLayoutField(path, node, "albums", defaults.albums, issues),
        artists = decodeListLayoutField(path, node, "artists", defaults.artists, issues),
        genres = decodeListLayoutField(path, node, "genres", defaults.genres, issues),
        songs = decodeListLayoutField(path, node, "songs", defaults.songs, issues),
        playlists = decodeListLayoutField(path, node, "playlists", defaults.playlists, issues),
        albumTracks = decodeListLayoutField(path, node, "albumTracks", defaults.albumTracks, issues),
        artistAlbums = decodeListLayoutField(path, node, "artistAlbums", defaults.artistAlbums, issues),
        artistSongs = decodeListLayoutField(path, node, "artistSongs", defaults.artistSongs, issues),
        genreSongs = decodeListLayoutField(path, node, "genreSongs", defaults.genreSongs, issues),
        playlistTracks = decodeListLayoutField(path, node, "playlistTracks", defaults.playlistTracks, issues),
        headerThumbnails = issues.optionalField(
            path,
            node,
            "headerThumbnails",
            defaults.headerThumbnails,
        ) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeHeaderThumbnails(valuePath, it, issues) }
        },
        collapsed = issues.optionalField(path, node, "collapsed", defaults.collapsed) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeCollapsedDefaults(valuePath, it, issues) }
        },
        chrome = issues.optionalField(path, node, "chrome", defaults.chrome) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeLibraryChrome(valuePath, it, issues) }
        },
        metadata = issues.optionalField(path, node, "metadata", defaults.metadata) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeRowMetadata(valuePath, it, issues) }
        },
    )
}

private fun decodeHeaderThumbnails(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleHeaderThumbnails {
    val defaults = StyleHeaderThumbnails()
    issues.unknownKeys(path, node, headerThumbnailsKeys)
    return StyleHeaderThumbnails(
        album = decodeHeaderThumbnailField(path, node, "album", defaults.album, issues),
        artist = decodeHeaderThumbnailField(path, node, "artist", defaults.artist, issues),
        genre = decodeHeaderThumbnailField(path, node, "genre", defaults.genre, issues),
        playlist = decodeHeaderThumbnailField(path, node, "playlist", defaults.playlist, issues),
    )
}

private fun decodeHeaderThumbnailField(
    path: String,
    node: Map<String, Any?>,
    key: String,
    fallback: HeaderThumbnailStyle,
    issues: StyleIssues,
): HeaderThumbnailStyle = issues.optionalField(path, node, key, fallback) { valuePath, value ->
    issues.jsonEnum(valuePath, value, HeaderThumbnailStyle.entries)
}

private fun decodeCollapsedDefaults(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleCollapsedDefaults {
    val defaults = StyleCollapsedDefaults()
    issues.unknownKeys(path, node, collapsedDefaultsKeys)
    return StyleCollapsedDefaults(
        artistAlbums = issues.optionalField(path, node, "artistAlbums", defaults.artistAlbums) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
        artistSongs = issues.optionalField(path, node, "artistSongs", defaults.artistSongs) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
    )
}

private fun decodeLibraryChrome(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleLibraryChrome {
    val defaults = StyleLibraryChrome()
    issues.unknownKeys(path, node, libraryChromeKeys)
    return StyleLibraryChrome(
        showItemCount = issues.optionalField(path, node, "showItemCount", defaults.showItemCount) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
    )
}

private fun decodeRowMetadata(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleRowMetadata {
    val defaults = StyleRowMetadata()
    issues.unknownKeys(path, node, rowMetadataKeys)
    return StyleRowMetadata(
        songInfo = issues.optionalField(path, node, "songInfo", defaults.songInfo) { valuePath, value ->
            decodeSongInfo(valuePath, value, issues)
        },
    )
}

private fun decodeSongInfo(
    path: String,
    value: Any?,
    issues: StyleIssues,
): List<RowInfoField>? {
    val raw = issues.jsonArray(path, value) ?: return null
    if (raw.size > maxSongInfoFields) {
        issues.error(path, "value ${raw.size} is out of range 0..$maxSongInfoFields")
    }
    val firstIndexOfField = mutableMapOf<RowInfoField, Int>()
    val fields = mutableListOf<RowInfoField>()
    raw.forEachIndexed { index, item ->
        val itemPath = styleIndexPath(path, index)
        val field = issues.jsonEnum(itemPath, item, RowInfoField.entries) ?: return@forEachIndexed
        val first = firstIndexOfField.putIfAbsent(field, index)
        if (first != null) {
            issues.error(
                itemPath,
                "duplicate row info field '${field.name}'; each field appears at most once (first at [$first])",
            )
            return@forEachIndexed
        }
        fields += field
    }
    return fields
}

private fun decodeListLayoutField(
    path: String,
    node: Map<String, Any?>,
    key: String,
    fallback: StyleListLayout,
    issues: StyleIssues,
): StyleListLayout = issues.optionalField(path, node, key, fallback) { valuePath, value ->
    issues.jsonObject(valuePath, value)?.let { decodeListLayout(valuePath, it, issues) }
}

private fun decodeListLayout(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleListLayout {
    val defaults = StyleListLayout()
    issues.unknownKeys(path, node, listLayoutKeys)
    return StyleListLayout(
        columns = issues.optionalField(path, node, "columns", defaults.columns) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { pairNode ->
                decodeOrientationPair(valuePath, pairNode, issues, defaults.columns) { itemPath, item ->
                    issues.jsonInt(itemPath, item, columnRange)
                }
            }
        },
        spacingDp = issues.optionalField(path, node, "spacingDp", defaults.spacingDp) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { pairNode ->
                decodeOrientationPair(valuePath, pairNode, issues, defaults.spacingDp) { itemPath, item ->
                    issues.jsonFloat(itemPath, item, spacingRange)
                }
            }
        },
    )
}

private fun <T> decodeOrientationPair(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
    defaults: OrientationPair<T>,
    decodeValue: (String, Any?) -> T?,
): OrientationPair<T> {
    issues.unknownKeys(path, node, orientationPairKeys)
    return OrientationPair(
        portrait = issues.requiredValue(path, node, "portrait", defaults.portrait, decodeValue),
        landscape = issues.requiredValue(path, node, "landscape", defaults.landscape, decodeValue),
    )
}

internal fun decodeStyleNowPlaying(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleNowPlaying {
    val defaults = StyleNowPlaying()
    issues.unknownKeys(path, node, nowPlayingKeys)
    val backgroundPath = stylePath(path, "background")
    val background = when {
        !node.containsKey("background") -> null
        node["background"] == null -> null
        else -> issues.jsonObject(backgroundPath, node["background"])?.let {
            decodeStyleBackdrop(backgroundPath, it, issues)
        }
    }
    return StyleNowPlaying(
        compact = issues.optionalField(path, node, "compact", defaults.compact) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeCompactPlayer(valuePath, it, issues) }
        },
        expanded = issues.optionalField(path, node, "expanded", defaults.expanded) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { pairNode ->
                decodeOrientationPair(valuePath, pairNode, issues, defaults.expanded) { itemPath, item ->
                    issues.jsonObject(itemPath, item)?.let { decodeExpandedPlayer(itemPath, it, issues) }
                }
            }
        },
        background = background,
    )
}

private fun decodeCompactPlayer(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleCompactPlayer {
    val defaults = StyleCompactPlayer()
    issues.unknownKeys(path, node, compactPlayerKeys)
    // T8A-02 migration: the compact player has no independent fixed top bar.
    // Older v1 documents may store a custom compact topBar; drop it on decode
    // so the saved style stays usable. The default is written back on the next
    // save, and the writer still refuses a custom compact topBar in memory.
    return StyleCompactPlayer(
        blocks = decodeBlocks(path, node, defaults.blocks, issues),
        buttons = decodeButtons(path, node, defaults.buttons, issues),
        text = decodeTextBlocks(path, node, defaults.text, issues),
        progress = decodeProgress(path, node, defaults.progress, issues),
        topBar = defaults.topBar,
        geometry = decodeCompactGeometryField(path, node, defaults.geometry, issues),
        thumbnail = decodeThumbnail(path, node, defaults.thumbnail, issues),
        seek = decodeSeek(path, node, defaults.seek, issues),
        buttonColor = decodeColorChoiceField(path, node, "buttonColor", issues),
    )
}

private fun decodeCompactGeometryField(
    path: String,
    node: Map<String, Any?>,
    fallback: StyleCompactGeometry,
    issues: StyleIssues,
): StyleCompactGeometry = issues.optionalField(path, node, "geometry", fallback) { valuePath, value ->
    issues.jsonObject(valuePath, value)?.let { decodeCompactGeometry(valuePath, it, issues) }
}

private fun decodeCompactGeometry(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleCompactGeometry {
    val defaults = StyleCompactGeometry()
    issues.unknownKeys(path, node, compactGeometryKeys)
    return StyleCompactGeometry(
        size = issues.optionalField(path, node, "size", defaults.size) { valuePath, value ->
            issues.jsonEnum(valuePath, value, CompactPlayerSize.entries)
        },
        margins = issues.optionalField(path, node, "margins", defaults.margins) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeInsets(valuePath, it, issues) }
        },
        cornerRadiusDp = issues.optionalField(
            path,
            node,
            "cornerRadiusDp",
            defaults.cornerRadiusDp,
        ) { valuePath, value ->
            issues.jsonFloat(valuePath, value, compactCornerRadiusRange)
        },
        leftHanded = issues.optionalField(path, node, "leftHanded", defaults.leftHanded) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
    )
}

private fun decodeInsets(path: String, node: Map<String, Any?>, issues: StyleIssues): StyleInsets {
    val defaults = StyleInsets()
    issues.unknownKeys(path, node, insetsKeys)
    return StyleInsets(
        top = issues.optionalField(path, node, "top", defaults.top) { valuePath, value ->
            issues.jsonFloat(valuePath, value, compactMarginRange)
        },
        start = issues.optionalField(path, node, "start", defaults.start) { valuePath, value ->
            issues.jsonFloat(valuePath, value, compactMarginRange)
        },
        end = issues.optionalField(path, node, "end", defaults.end) { valuePath, value ->
            issues.jsonFloat(valuePath, value, compactMarginRange)
        },
        bottom = issues.optionalField(path, node, "bottom", defaults.bottom) { valuePath, value ->
            issues.jsonFloat(valuePath, value, compactMarginRange)
        },
    )
}

private fun decodeThumbnail(
    path: String,
    node: Map<String, Any?>,
    fallback: StyleThumbnail,
    issues: StyleIssues,
): StyleThumbnail {
    val thumbnailPath = stylePath(path, "thumbnail")
    if (!node.containsKey("thumbnail")) return fallback
    val thumbnailNode = issues.jsonObject(thumbnailPath, node["thumbnail"]) ?: return fallback
    issues.unknownKeys(thumbnailPath, thumbnailNode, thumbnailKeys)
    val defaults = StyleThumbnail()
    val cornerPercent = when {
        !thumbnailNode.containsKey("cornerPercent") -> fallback.cornerPercent
        thumbnailNode["cornerPercent"] == null -> null
        else -> issues.jsonFloat(
            stylePath(thumbnailPath, "cornerPercent"),
            thumbnailNode["cornerPercent"],
            thumbnailCornerPercentRange,
        ) ?: fallback.cornerPercent
    }
    return StyleThumbnail(
        shape = issues.optionalField(thumbnailPath, thumbnailNode, "shape", defaults.shape) { valuePath, value ->
            issues.jsonEnum(valuePath, value, ThumbnailShape.entries)
        },
        cornerPercent = cornerPercent,
        clickTogglesPlayPause = issues.optionalField(
            thumbnailPath,
            thumbnailNode,
            "clickTogglesPlayPause",
            defaults.clickTogglesPlayPause,
        ) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
        showPauseButton = issues.optionalField(
            thumbnailPath,
            thumbnailNode,
            "showPauseButton",
            defaults.showPauseButton,
        ) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
        rotation = issues.optionalField(thumbnailPath, thumbnailNode, "rotation", defaults.rotation) { valuePath, value ->
            issues.jsonEnum(valuePath, value, ThumbnailRotation.entries)
        },
    )
}

private fun decodeSeek(
    path: String,
    node: Map<String, Any?>,
    fallback: StyleSeek,
    issues: StyleIssues,
): StyleSeek {
    val seekPath = stylePath(path, "seek")
    if (!node.containsKey("seek")) return fallback
    val seekNode = issues.jsonObject(seekPath, node["seek"]) ?: return fallback
    issues.unknownKeys(seekPath, seekNode, seekKeys)
    return StyleSeek(
        backSeconds = issues.optionalField(seekPath, seekNode, "backSeconds", fallback.backSeconds) { valuePath, value ->
            issues.jsonInt(valuePath, value, seekSecondsRange)
        },
        forwardSeconds = issues.optionalField(
            seekPath,
            seekNode,
            "forwardSeconds",
            fallback.forwardSeconds,
        ) { valuePath, value ->
            issues.jsonInt(valuePath, value, seekSecondsRange)
        },
    )
}

private fun decodeColorChoiceField(
    path: String,
    node: Map<String, Any?>,
    key: String,
    issues: StyleIssues,
): StyleColorChoice? {
    if (!node.containsKey(key) || node[key] == null) return null
    val fieldPath = stylePath(path, key)
    val fieldNode = issues.jsonObject(fieldPath, node[key]) ?: return null
    return decodeColorChoice(fieldPath, fieldNode, issues)
}

private fun decodeColorChoice(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleColorChoice {
    val defaults = StyleColorChoice()
    issues.unknownKeys(path, node, colorChoiceKeys)
    val role = issues.optionalField(path, node, "role", defaults.role) { valuePath, value ->
        issues.jsonEnum(valuePath, value, StyleColorRole.entries)
    }
    val hexPath = stylePath(path, "customHex")
    val hexPresent = node.containsKey("customHex") && node["customHex"] != null
    val customHex = if (hexPresent) issues.jsonString(hexPath, node["customHex"]) else null
    when {
        role == StyleColorRole.CUSTOM && !hexPresent ->
            issues.error(hexPath, "required field is missing")

        role == StyleColorRole.CUSTOM && customHex != null && !seedColorPattern.matches(customHex) ->
            issues.error(hexPath, "expected a #RRGGBB or #AARRGGBB colour, got '$customHex'")

        role != StyleColorRole.CUSTOM && hexPresent ->
            issues.error(hexPath, "customHex is only valid with role CUSTOM")
    }
    return StyleColorChoice(role = role, customHex = customHex)
}

private fun decodeExpandedPlayer(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleExpandedPlayer {
    val defaults = StyleExpandedPlayer()
    issues.unknownKeys(path, node, playerKeys)
    return StyleExpandedPlayer(
        blocks = decodeBlocks(path, node, defaults.blocks, issues),
        buttons = decodeButtons(path, node, defaults.buttons, issues),
        text = decodeTextBlocks(path, node, defaults.text, issues),
        progress = decodeProgress(path, node, defaults.progress, issues),
        topBar = decodeTopBar(path, node, defaults.topBar, issues),
    )
}

private fun decodeBlocks(
    path: String,
    node: Map<String, Any?>,
    fallback: List<NowPlayingBlock>,
    issues: StyleIssues,
): List<NowPlayingBlock> {
    if (!node.containsKey("blocks")) return fallback
    val blocksPath = stylePath(path, "blocks")
    val raw = issues.jsonArray(blocksPath, node["blocks"]) ?: return fallback
    val blocks = raw.mapIndexed { index, entry ->
        val entryPath = styleIndexPath(blocksPath, index)
        issues.jsonObject(entryPath, entry)?.let { decodeBlock(entryPath, it, issues) }
    }
    // Block kinds are the stable keys of the resolved layout (D-110), so a
    // duplicate kind rejects with its indexed path instead of warn-and-drop
    // (F-19; the D-64/D-68 contract has no exception here).
    val firstIndexOfKind = mutableMapOf<NowPlayingBlockKind, Int>()
    blocks.forEachIndexed { index, block ->
        if (block == null) return@forEachIndexed
        val first = firstIndexOfKind.putIfAbsent(block.kind, index)
        if (first != null) {
            issues.error(
                styleIndexPath(blocksPath, index),
                "duplicate block kind '${block.kind.name}'; each kind appears at most once (first at [$first])",
            )
        }
    }
    return blocks.filterNotNull()
}

private fun decodeBlock(path: String, node: Map<String, Any?>, issues: StyleIssues): NowPlayingBlock {
    val defaults = NowPlayingBlock()
    issues.unknownKeys(path, node, blockKeys)
    return NowPlayingBlock(
        kind = issues.optionalField(path, node, "kind", defaults.kind) { valuePath, value ->
            issues.jsonEnum(valuePath, value, NowPlayingBlockKind.entries)
        },
        visible = issues.optionalField(path, node, "visible", defaults.visible) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
    )
}

private fun decodeButtons(
    path: String,
    node: Map<String, Any?>,
    fallback: List<StyleControlButton>,
    issues: StyleIssues,
): List<StyleControlButton> = issues.optionalField(path, node, "buttons", fallback) { valuePath, value ->
    issues.jsonArray(valuePath, value)?.mapIndexed { index, entry ->
        val entryPath = styleIndexPath(valuePath, index)
        issues.jsonObject(entryPath, entry)?.let { decodeButton(entryPath, it, issues) }
            ?: StyleControlButton()
    }
}

private fun decodeButton(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleControlButton {
    val defaults = StyleControlButton()
    issues.unknownKeys(path, node, buttonKeys)
    return StyleControlButton(
        action = issues.optionalField(path, node, "action", defaults.action) { valuePath, value ->
            issues.jsonEnum(valuePath, value, PlayerAction.entries)
        },
        style = issues.optionalField(path, node, "style", defaults.style) { valuePath, value ->
            issues.jsonEnum(valuePath, value, ControlButtonStyle.entries)
        },
        size = issues.optionalField(path, node, "size", defaults.size) { valuePath, value ->
            issues.jsonEnum(valuePath, value, ControlButtonSize.entries)
        },
    )
}

private fun decodeTextBlocks(
    path: String,
    node: Map<String, Any?>,
    fallback: StyleTextBlocks,
    issues: StyleIssues,
): StyleTextBlocks {
    val textPath = stylePath(path, "text")
    if (!node.containsKey("text")) return fallback
    val textNode = issues.jsonObject(textPath, node["text"]) ?: return fallback
    return decodeTextBlocksNode(textPath, textNode, fallback, issues)
}

private fun decodeTopBar(
    path: String,
    node: Map<String, Any?>,
    fallback: StyleTopBar,
    issues: StyleIssues,
): StyleTopBar {
    val topBarPath = stylePath(path, "topBar")
    if (!node.containsKey("topBar")) return fallback
    val topBarNode = issues.jsonObject(topBarPath, node["topBar"]) ?: return fallback
    issues.unknownKeys(topBarPath, topBarNode, topBarKeys)
    return StyleTopBar(
        text = issues.optionalField(topBarPath, topBarNode, "text", fallback.text) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeTextBlocksNode(valuePath, it, fallback.text, issues) }
        },
    )
}

private fun decodeTextBlocksNode(
    textPath: String,
    textNode: Map<String, Any?>,
    fallback: StyleTextBlocks,
    issues: StyleIssues,
): StyleTextBlocks {
    issues.unknownKeys(textPath, textNode, textBlocksKeys)
    return StyleTextBlocks(
        title = issues.optionalField(textPath, textNode, "title", fallback.title) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeTextBlock(valuePath, it, issues, fallback.title) }
        },
        subtitle = issues.optionalField(textPath, textNode, "subtitle", fallback.subtitle) { valuePath, value ->
            issues.jsonObject(valuePath, value)?.let { decodeTextBlock(valuePath, it, issues, fallback.subtitle) }
        },
    )
}

private fun decodeTextBlock(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
    defaults: StyleTextBlock,
): StyleTextBlock {
    issues.unknownKeys(path, node, textBlockKeys)
    return StyleTextBlock(
        // TODO 8b: the template grammar validates at decode, so write, import
        // and restore inherit the rejection via re-decode.
        template = issues.optionalField(path, node, "template", defaults.template) { valuePath, value ->
            issues.jsonString(valuePath, value)?.also { template ->
                StyleTemplate.validate(valuePath, template, issues)
            }
        },
        alignment = issues.optionalField(path, node, "alignment", defaults.alignment) { valuePath, value ->
            issues.jsonEnum(valuePath, value, TextAlignment.entries)
        },
        maxLines = issues.optionalField(path, node, "maxLines", defaults.maxLines) { valuePath, value ->
            issues.jsonInt(valuePath, value, maxLinesRange)
        },
    )
}

private fun decodeProgress(
    path: String,
    node: Map<String, Any?>,
    fallback: StyleProgress,
    issues: StyleIssues,
): StyleProgress {
    val progressPath = stylePath(path, "progress")
    if (!node.containsKey("progress")) return fallback
    val progressNode = issues.jsonObject(progressPath, node["progress"]) ?: return fallback
    issues.unknownKeys(progressPath, progressNode, progressKeys)
    return StyleProgress(
        appearance = issues.optionalField(progressPath, progressNode, "appearance", fallback.appearance) { valuePath, value ->
            issues.jsonEnum(valuePath, value, ProgressAppearance.entries)
        },
        heightDp = issues.optionalField(progressPath, progressNode, "heightDp", fallback.heightDp) { valuePath, value ->
            issues.jsonFloat(valuePath, value, progressHeightRange)
        },
        showRemainingTime = issues.optionalField(
            progressPath,
            progressNode,
            "showRemainingTime",
            fallback.showRemainingTime,
        ) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
        color = decodeColorChoiceField(progressPath, progressNode, "color", issues),
        invertColors = issues.optionalField(
            progressPath,
            progressNode,
            "invertColors",
            fallback.invertColors,
        ) { valuePath, value ->
            issues.jsonBoolean(valuePath, value)
        },
    )
}

private fun decodeStyleBackdrop(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleBackdrop {
    val defaults = StyleBackdrop(layers = emptyList())
    issues.unknownKeys(path, node, backdropKeys)
    val extent = issues.optionalField(path, node, "extent", defaults.extent) { valuePath, value ->
        issues.jsonEnum(valuePath, value, BackdropExtent.entries)
    }
    val layersPath = stylePath(path, "layers")
    if (!node.containsKey("layers")) {
        issues.error(layersPath, "required field is missing")
        return StyleBackdrop(extent = extent, layers = emptyList())
    }
    val rawLayers = issues.jsonArray(layersPath, node["layers"])
        ?: return StyleBackdrop(extent = extent, layers = emptyList())
    if (rawLayers.isEmpty()) {
        issues.error(layersPath, "at least one layer is required")
        return StyleBackdrop(extent = extent, layers = emptyList())
    }
    val layers = rawLayers.mapIndexedNotNull { index, entry ->
        val layerPath = styleIndexPath(layersPath, index)
        issues.jsonObject(layerPath, entry)?.let { decodeBackdropLayer(layerPath, it, issues) }
    }
    return StyleBackdrop(extent = extent, layers = layers)
}

private fun decodeBackdropLayer(
    path: String,
    node: Map<String, Any?>,
    issues: StyleIssues,
): StyleBackdropLayer? {
    if (!node.containsKey("kind")) {
        issues.error(stylePath(path, "kind"), "required field is missing")
        return null
    }
    val kind = issues.jsonEnum(stylePath(path, "kind"), node["kind"], BackdropLayerKind.entries)
        ?: return null
    return when (kind) {
        BackdropLayerKind.SOLID -> {
            val defaults = StyleSolidBackdropLayer()
            issues.unknownKeys(path, node, backdropLayerKeys + "color")
            StyleSolidBackdropLayer(
                color = issues.optionalField(path, node, "color", defaults.color) { valuePath, value ->
                    issues.jsonEnum(valuePath, value, BackdropColor.entries)
                },
                alpha = issues.layerAlpha(path, node, defaults.alpha),
                blend = issues.layerBlend(path, node, defaults.blend),
            )
        }

        BackdropLayerKind.GRADIENT -> {
            val defaults = StyleGradientBackdropLayer()
            issues.unknownKeys(path, node, backdropLayerKeys + setOf("anchor", "startColor", "endColor", "artTint"))
            StyleGradientBackdropLayer(
                anchor = issues.optionalField(path, node, "anchor", defaults.anchor) { valuePath, value ->
                    issues.jsonEnum(valuePath, value, BackdropAnchor.entries)
                },
                startColor = issues.optionalField(path, node, "startColor", defaults.startColor) { valuePath, value ->
                    issues.jsonEnum(valuePath, value, BackdropColor.entries)
                },
                endColor = issues.optionalField(path, node, "endColor", defaults.endColor) { valuePath, value ->
                    issues.jsonEnum(valuePath, value, BackdropColor.entries)
                },
                artTint = issues.optionalField(path, node, "artTint", defaults.artTint) { valuePath, value ->
                    issues.jsonFloat(valuePath, value, unitRange)
                },
                alpha = issues.layerAlpha(path, node, defaults.alpha),
                blend = issues.layerBlend(path, node, defaults.blend),
            )
        }

        BackdropLayerKind.ALBUM_ART -> {
            val defaults = StyleAlbumArtBackdropLayer()
            issues.unknownKeys(path, node, backdropLayerKeys + "scale")
            StyleAlbumArtBackdropLayer(
                scale = issues.optionalField(path, node, "scale", defaults.scale) { valuePath, value ->
                    issues.jsonFloat(valuePath, value, albumArtScaleRange)
                },
                alpha = issues.layerAlpha(path, node, defaults.alpha),
                blend = issues.layerBlend(path, node, defaults.blend),
            )
        }

        BackdropLayerKind.BLUR -> {
            val defaults = StyleBlurBackdropLayer()
            issues.unknownKeys(path, node, backdropLayerKeys + setOf("radiusDp", "extent"))
            StyleBlurBackdropLayer(
                radiusDp = issues.optionalField(path, node, "radiusDp", defaults.radiusDp) { valuePath, value ->
                    issues.jsonFloat(valuePath, value, blurRadiusRange)
                },
                extent = issues.optionalField(path, node, "extent", defaults.extent) { valuePath, value ->
                    issues.jsonEnum(valuePath, value, BackdropBlurExtent.entries)
                },
                alpha = issues.layerAlpha(path, node, defaults.alpha),
                blend = issues.layerBlend(path, node, defaults.blend),
            )
        }

        BackdropLayerKind.GRAIN -> {
            val defaults = StyleGrainBackdropLayer()
            issues.unknownKeys(path, node, backdropLayerKeys + "density")
            StyleGrainBackdropLayer(
                density = issues.optionalField(path, node, "density", defaults.density) { valuePath, value ->
                    issues.jsonFloat(valuePath, value, unitRange)
                },
                alpha = issues.layerAlpha(path, node, defaults.alpha),
                blend = issues.layerBlend(path, node, defaults.blend),
            )
        }

        BackdropLayerKind.VIGNETTE -> {
            val defaults = StyleVignetteBackdropLayer()
            issues.unknownKeys(path, node, backdropLayerKeys + "strength")
            StyleVignetteBackdropLayer(
                strength = issues.optionalField(path, node, "strength", defaults.strength) { valuePath, value ->
                    issues.jsonFloat(valuePath, value, unitRange)
                },
                alpha = issues.layerAlpha(path, node, defaults.alpha),
                blend = issues.layerBlend(path, node, defaults.blend),
            )
        }

        BackdropLayerKind.GRADIENT_MESH -> {
            val defaults = StyleGradientMeshBackdropLayer()
            issues.unknownKeys(path, node, backdropLayerKeys + "intensity")
            StyleGradientMeshBackdropLayer(
                intensity = issues.optionalField(path, node, "intensity", defaults.intensity) { valuePath, value ->
                    issues.jsonFloat(valuePath, value, unitRange)
                },
                alpha = issues.layerAlpha(path, node, defaults.alpha),
                blend = issues.layerBlend(path, node, defaults.blend),
            )
        }
    }
}

private fun StyleIssues.layerAlpha(path: String, node: Map<String, Any?>, fallback: Float): Float =
    optionalField(path, node, "alpha", fallback) { valuePath, value ->
        jsonFloat(valuePath, value, unitRange)
    }

private fun StyleIssues.layerBlend(
    path: String,
    node: Map<String, Any?>,
    fallback: BackdropBlendMode,
): BackdropBlendMode = optionalField(path, node, "blend", fallback) { valuePath, value ->
    jsonEnum(valuePath, value, BackdropBlendMode.entries)
}
