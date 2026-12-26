package app.omnisonic.core.model.style

/**
 * Production migration chain (`docs/omnisonic/style/style-schema.md` §Versioning).
 *
 * The 1 -> 2 step fills the compact chrome fields and the progress colour
 * fields that version 1 could not express. The 2 -> 3 step inserts the default
 * navigation section. The 3 -> 4 step adds the library detail surfaces, header
 * thumbnails, collapsed defaults, list chrome and row metadata inside an
 * existing pages object. Missing sections or objects are not created by these
 * steps, so a v1 document never gains a player it did not have and a document
 * without pages never gains a pages object.
 */
object StyleMigrations {

    val ALL: List<StyleMigration> = listOf(
        StyleMigration(from = 1, to = 2) { tree -> migrateV1ToV2(tree) },
        StyleMigration(from = 2, to = 3) { tree -> migrateV2ToV3(tree) },
        StyleMigration(from = 3, to = 4) { tree -> migrateV3ToV4(tree) },
    )

    private fun migrateV1ToV2(tree: Map<String, Any?>): StyleMigrationOutcome {
        val nowPlaying = tree["nowPlaying"] as? Map<*, *>
            ?: return StyleMigrationOutcome.Migrated(tree)
        @Suppress("UNCHECKED_CAST")
        val nowPlayingMap = nowPlaying as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val compact = nowPlayingMap["compact"] as? Map<String, Any?>
        val migratedCompact = compact?.let { player ->
            migratedPlayer(player) + mapOf(
                "geometry" to defaultGeometry(),
                "thumbnail" to defaultThumbnail(),
                "seek" to defaultSeek(),
                "buttonColor" to null,
            )
        }
        val expanded = nowPlayingMap["expanded"] as? Map<*, *>
        val migratedExpanded = expanded?.let { raw ->
            @Suppress("UNCHECKED_CAST")
            val expandedMap = raw as Map<String, Any?>
            val copy = LinkedHashMap<String, Any?>(expandedMap.size)
            expandedMap.forEach { (key, value) ->
                @Suppress("UNCHECKED_CAST")
                val player = value as? Map<String, Any?>
                copy[key] = player?.let(::migratedPlayer) ?: value
            }
            copy
        }
        val migratedNowPlaying = LinkedHashMap<String, Any?>(nowPlayingMap.size)
        nowPlayingMap.forEach { (key, value) ->
            migratedNowPlaying[key] = when (key) {
                "compact" -> migratedCompact ?: value
                "expanded" -> migratedExpanded ?: value
                else -> value
            }
        }
        return StyleMigrationOutcome.Migrated(tree + ("nowPlaying" to migratedNowPlaying))
    }

    private fun migratedPlayer(player: Map<String, Any?>): Map<String, Any?> {
        val progress = player["progress"] as? Map<*, *> ?: return player
        @Suppress("UNCHECKED_CAST")
        val progressMap = progress as Map<String, Any?>
        val copy = LinkedHashMap<String, Any?>(player)
        copy["progress"] = progressMap + mapOf("color" to null, "invertColors" to false)
        return copy
    }

    private fun defaultGeometry(): Map<String, Any?> = linkedMapOf(
        "size" to "DEFAULT",
        "margins" to linkedMapOf("top" to 0, "start" to 0, "end" to 0, "bottom" to 0),
        "cornerRadiusDp" to 0,
        "leftHanded" to false,
    )

    private fun defaultThumbnail(): Map<String, Any?> = linkedMapOf(
        "shape" to "ROUNDED",
        "cornerPercent" to null,
        "clickTogglesPlayPause" to false,
        "showPauseButton" to false,
        "rotation" to "NONE",
    )

    private fun defaultSeek(): Map<String, Any?> = linkedMapOf(
        "backSeconds" to 10,
        "forwardSeconds" to 10,
    )

    private fun migrateV2ToV3(tree: Map<String, Any?>): StyleMigrationOutcome =
        StyleMigrationOutcome.Migrated(tree + ("navigation" to defaultNavigation()))

    private fun migrateV3ToV4(tree: Map<String, Any?>): StyleMigrationOutcome {
        val pages = tree["pages"] as? Map<*, *> ?: return StyleMigrationOutcome.Migrated(tree)
        @Suppress("UNCHECKED_CAST")
        val pagesMap = pages as Map<String, Any?>
        val migratedPages = LinkedHashMap<String, Any?>(pagesMap)
        // Only missing v4 keys are inserted. Existing keys stay untouched,
        // and no key is copied from another surface's geometry.
        putDefault(migratedPages, "albumTracks", defaultListLayout())
        putDefault(migratedPages, "artistAlbums", defaultListLayout())
        putDefault(migratedPages, "artistSongs", defaultListLayout())
        putDefault(migratedPages, "genreSongs", defaultListLayout())
        putDefault(migratedPages, "playlistTracks", defaultListLayout())
        putDefault(migratedPages, "headerThumbnails", defaultHeaderThumbnails())
        putDefault(migratedPages, "collapsed", defaultCollapsed())
        putDefault(migratedPages, "chrome", defaultChrome())
        putDefault(migratedPages, "metadata", defaultMetadata())
        return StyleMigrationOutcome.Migrated(tree + ("pages" to migratedPages))
    }

    private fun putDefault(target: MutableMap<String, Any?>, key: String, value: Any?) {
        if (!target.containsKey(key)) target[key] = value
    }

    private fun defaultListLayout(): Map<String, Any?> = linkedMapOf(
        "columns" to linkedMapOf(
            "portrait" to StyleListLayout.DEFAULT_COLUMNS.portrait,
            "landscape" to StyleListLayout.DEFAULT_COLUMNS.landscape,
        ),
        "spacingDp" to linkedMapOf(
            "portrait" to StyleListLayout.DEFAULT_SPACING.portrait,
            "landscape" to StyleListLayout.DEFAULT_SPACING.landscape,
        ),
    )

    private fun defaultHeaderThumbnails(): Map<String, Any?> {
        val defaults = StyleHeaderThumbnails()
        return linkedMapOf(
            "album" to defaults.album.name,
            "artist" to defaults.artist.name,
            "genre" to defaults.genre.name,
            "playlist" to defaults.playlist.name,
        )
    }

    private fun defaultCollapsed(): Map<String, Any?> {
        val defaults = StyleCollapsedDefaults()
        return linkedMapOf(
            "artistAlbums" to defaults.artistAlbums,
            "artistSongs" to defaults.artistSongs,
        )
    }

    private fun defaultChrome(): Map<String, Any?> {
        val defaults = StyleLibraryChrome()
        return linkedMapOf("showItemCount" to defaults.showItemCount)
    }

    private fun defaultMetadata(): Map<String, Any?> {
        val defaults = StyleRowMetadata()
        return linkedMapOf("songInfo" to defaults.songInfo.map { it.name })
    }

    private fun defaultNavigation(): Map<String, Any?> = linkedMapOf(
        "tabs" to NavTab.DEFAULT.map { tab ->
            linkedMapOf(
                "tab" to tab.name,
                "visible" to true,
            )
        },
        "type" to linkedMapOf(
            "portrait" to NavigationType.BOTTOM_BAR.name,
            "landscape" to NavigationType.NAVIGATION_RAIL.name,
        ),
        "inverted" to false,
        "transparency" to 0,
        "floatingBar" to linkedMapOf(
            "enabled" to false,
            "fullWidth" to false,
            "horizontalPaddingDp" to 16,
        ),
        "statusBar" to linkedMapOf(
            "enabled" to false,
            "transparency" to 0,
        ),
        "navigationBar" to linkedMapOf(
            "enabled" to false,
            "transparency" to 0,
        ),
        "settingsShortcut" to linkedMapOf(
            "home" to false,
            "library" to false,
        ),
    )
}
