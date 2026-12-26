package app.omnisonic.core.model.style

import com.squareup.moshi.JsonWriter
import okio.Buffer
import java.io.IOException
import java.math.BigDecimal

/**
 * Canonical writer: a document becomes normalized text with a fixed key
 * order per section, stable number formatting, two-space indent and a single
 * trailing newline (`docs/omnisonic/style/style-schema.md` §Normalized form).
 *
 * Every value is written from the typed model, so keys the model does not own
 * cannot be passed through. The text is re-decoded before it is returned: the
 * writer never emits something this build's decoder would reject, and a
 * document it cannot represent fails as a whole instead of partly writing.
 */
object StyleWriter {

    private const val INDENT = "  "

    fun write(document: StyleDocument): StyleWriteResult {
        // The compact player has no independent fixed top bar (T8A-02). The
        // decoder drops a stored custom topBar for legacy migration, but a
        // document built in memory must not write one back invisibly.
        if (document.nowPlaying.compact.topBar != StyleTopBar()) {
            return StyleWriteResult.Failed(
                listOf(
                    StyleIssue(
                        stylePath("nowPlaying.compact", "topBar"),
                        COMPACT_TOP_BAR_MESSAGE,
                    ),
                ),
            )
        }
        val text = try {
            encode(document)
        } catch (failure: UnrepresentableValue) {
            return StyleWriteResult.Failed(
                listOf(StyleIssue(STYLE_ROOT_PATH, "unrepresentable document: ${failure.message}")),
            )
        } catch (failure: IOException) {
            return StyleWriteResult.Failed(
                listOf(StyleIssue(STYLE_ROOT_PATH, "unwritable document: ${failure.message}")),
            )
        }
        return when (val decoded = StyleDecoder.decode(text)) {
            is StyleDecodeResult.Rejected -> StyleWriteResult.Failed(decoded.errors)
            is StyleDecodeResult.Decoded -> StyleWriteResult.Written(text)
        }
    }

    private fun encode(document: StyleDocument): String {
        val buffer = Buffer()
        val writer = JsonWriter.of(buffer)
        writer.setIndent(INDENT)
        // A null font family means the platform default and a null background
        // means the resolver's default stack, so the value must be written.
        writer.setSerializeNulls(true)
        writer.writeDocument(document)
        writer.close()
        return buffer.readUtf8().trimEnd('\n') + "\n"
    }

    private fun JsonWriter.writeDocument(document: StyleDocument) {
        writeObject {
            name("schemaVersion").number(document.schemaVersion)
            name("id").value(document.id)
            name("name").value(document.name)
            name("app").writeApp(document.app)
            name("home").writeHome(document.home)
            name("pages").writePages(document.pages)
            name("nowPlaying").writeNowPlaying(document.nowPlaying)
            name("navigation").writeNavigation(document.navigation)
        }
    }

    private fun JsonWriter.writeNavigation(navigation: StyleNavigation) {
        writeObject {
            name("tabs").writeArray {
                navigation.tabs.forEach { entry ->
                    writeObject {
                        name("tab").value(entry.tab.name)
                        name("visible").value(entry.visible)
                    }
                }
            }
            name("type").writeObject {
                name("portrait").value(navigation.type.portrait.name)
                name("landscape").value(navigation.type.landscape.name)
            }
            name("inverted").value(navigation.inverted)
            name("transparency").number(navigation.transparency)
            name("floatingBar").writeObject {
                name("enabled").value(navigation.floatingBar.enabled)
                name("fullWidth").value(navigation.floatingBar.fullWidth)
                name("horizontalPaddingDp").number(navigation.floatingBar.horizontalPaddingDp)
            }
            name("statusBar").writeSystemBarProtection(navigation.statusBar)
            name("navigationBar").writeSystemBarProtection(navigation.navigationBar)
            name("settingsShortcut").writeObject {
                name("home").value(navigation.settingsShortcut.home)
                name("library").value(navigation.settingsShortcut.library)
            }
        }
    }

    private fun JsonWriter.writeSystemBarProtection(protection: StyleSystemBarProtection) {
        writeObject {
            name("enabled").value(protection.enabled)
            name("transparency").number(protection.transparency)
        }
    }

    private fun JsonWriter.writeApp(app: StyleApp) {
        writeObject {
            name("colorSource").value(app.colorSource.name)
            name("seedColor").value(app.seedColor)
            name("darkMode").value(app.darkMode.name)
            name("colorPalette").value(app.colorPalette.name)
            name("colorContrast").value(app.colorContrast.name)
            name("cornerScale").value(app.cornerScale.name)
            name("fontFamilies").writeObject {
                name("title").nullableString(app.fontFamilies.title)
                name("body").nullableString(app.fontFamilies.body)
                name("lyrics").nullableString(app.fontFamilies.lyrics)
                name("nav").nullableString(app.fontFamilies.nav)
            }
            name("effects").writeObject {
                name("quality").value(app.effects.quality.name)
                name("progressiveBlur").value(app.effects.progressiveBlur.name)
                name("overlayAlpha").number(app.effects.overlayAlpha)
                name("legibilityShield").value(app.effects.legibilityShield)
                name("artColorFollowing").value(app.effects.artColorFollowing)
                name("audioReactive").value(app.effects.audioReactive)
                name("tiltParallax").value(app.effects.tiltParallax)
                name("tiltParallaxMaxOffsetDp").number(app.effects.tiltParallaxMaxOffsetDp)
            }
        }
    }

    private fun JsonWriter.writeHome(home: StyleHome) {
        writeObject {
            name("sections").writeArray {
                home.sections.forEach { entry ->
                    writeObject {
                        name("section").value(entry.section.name)
                        name("visible").value(entry.visible)
                    }
                }
            }
        }
    }

    private fun JsonWriter.writePages(pages: StylePages) {
        writeObject {
            name("albums").writeListLayout(pages.albums)
            name("artists").writeListLayout(pages.artists)
            name("genres").writeListLayout(pages.genres)
            name("songs").writeListLayout(pages.songs)
            name("playlists").writeListLayout(pages.playlists)
            name("albumTracks").writeListLayout(pages.albumTracks)
            name("artistAlbums").writeListLayout(pages.artistAlbums)
            name("artistSongs").writeListLayout(pages.artistSongs)
            name("genreSongs").writeListLayout(pages.genreSongs)
            name("playlistTracks").writeListLayout(pages.playlistTracks)
            name("headerThumbnails").writeObject {
                name("album").value(pages.headerThumbnails.album.name)
                name("artist").value(pages.headerThumbnails.artist.name)
                name("genre").value(pages.headerThumbnails.genre.name)
                name("playlist").value(pages.headerThumbnails.playlist.name)
            }
            name("collapsed").writeObject {
                name("artistAlbums").value(pages.collapsed.artistAlbums)
                name("artistSongs").value(pages.collapsed.artistSongs)
            }
            name("chrome").writeObject {
                name("showItemCount").value(pages.chrome.showItemCount)
            }
            name("metadata").writeObject {
                name("songInfo").writeArray {
                    pages.metadata.songInfo.forEach { field -> value(field.name) }
                }
            }
        }
    }

    private fun JsonWriter.writeListLayout(layout: StyleListLayout) {
        writeObject {
            name("columns").writeObject {
                name("portrait").number(layout.columns.portrait)
                name("landscape").number(layout.columns.landscape)
            }
            name("spacingDp").writeObject {
                name("portrait").number(layout.spacingDp.portrait)
                name("landscape").number(layout.spacingDp.landscape)
            }
        }
    }

    private fun JsonWriter.writeNowPlaying(nowPlaying: StyleNowPlaying) {
        writeObject {
            name("compact").writeCompactPlayer(nowPlaying.compact)
            name("expanded").writeObject {
                name("portrait").writePlayer(
                    nowPlaying.expanded.portrait.blocks,
                    nowPlaying.expanded.portrait.buttons,
                    nowPlaying.expanded.portrait.text,
                    nowPlaying.expanded.portrait.progress,
                    nowPlaying.expanded.portrait.topBar,
                )
                name("landscape").writePlayer(
                    nowPlaying.expanded.landscape.blocks,
                    nowPlaying.expanded.landscape.buttons,
                    nowPlaying.expanded.landscape.text,
                    nowPlaying.expanded.landscape.progress,
                    nowPlaying.expanded.landscape.topBar,
                )
            }
            name("background").writeBackdrop(nowPlaying.background)
        }
    }

    private fun JsonWriter.writeCompactPlayer(player: StyleCompactPlayer) {
        writeObject {
            name("blocks").writeBlocks(player.blocks)
            name("buttons").writeButtons(player.buttons)
            name("text").writeTextBlocks(player.text)
            name("progress").writeProgress(player.progress)
            name("topBar").writeObject {
                name("text").writeTextBlocks(player.topBar.text)
            }
            name("geometry").writeObject {
                name("size").value(player.geometry.size.name)
                name("margins").writeObject {
                    name("top").number(player.geometry.margins.top)
                    name("start").number(player.geometry.margins.start)
                    name("end").number(player.geometry.margins.end)
                    name("bottom").number(player.geometry.margins.bottom)
                }
                name("cornerRadiusDp").number(player.geometry.cornerRadiusDp)
                name("leftHanded").value(player.geometry.leftHanded)
            }
            name("thumbnail").writeObject {
                name("shape").value(player.thumbnail.shape.name)
                name("cornerPercent").nullableNumber(player.thumbnail.cornerPercent)
                name("clickTogglesPlayPause").value(player.thumbnail.clickTogglesPlayPause)
                name("showPauseButton").value(player.thumbnail.showPauseButton)
                name("rotation").value(player.thumbnail.rotation.name)
            }
            name("seek").writeObject {
                name("backSeconds").number(player.seek.backSeconds)
                name("forwardSeconds").number(player.seek.forwardSeconds)
            }
            name("buttonColor").writeColorChoice(player.buttonColor)
        }
    }

    private fun JsonWriter.writePlayer(
        blocks: List<NowPlayingBlock>,
        buttons: List<StyleControlButton>,
        text: StyleTextBlocks,
        progress: StyleProgress,
        topBar: StyleTopBar,
    ) {
        writeObject {
            name("blocks").writeBlocks(blocks)
            name("buttons").writeButtons(buttons)
            name("text").writeTextBlocks(text)
            name("progress").writeProgress(progress)
            name("topBar").writeObject {
                name("text").writeTextBlocks(topBar.text)
            }
        }
    }

    private fun JsonWriter.writeBlocks(blocks: List<NowPlayingBlock>) {
        writeArray {
            blocks.forEach { block ->
                writeObject {
                    name("kind").value(block.kind.name)
                    name("visible").value(block.visible)
                }
            }
        }
    }

    private fun JsonWriter.writeButtons(buttons: List<StyleControlButton>) {
        writeArray {
            buttons.forEach { button ->
                writeObject {
                    name("action").value(button.action.name)
                    name("style").value(button.style.name)
                    name("size").value(button.size.name)
                }
            }
        }
    }

    private fun JsonWriter.writeProgress(progress: StyleProgress) {
        writeObject {
            name("appearance").value(progress.appearance.name)
            name("heightDp").number(progress.heightDp)
            name("showRemainingTime").value(progress.showRemainingTime)
            name("color").writeColorChoice(progress.color)
            name("invertColors").value(progress.invertColors)
        }
    }

    private fun JsonWriter.writeColorChoice(choice: StyleColorChoice?) {
        if (choice == null) {
            nullValue()
            return
        }
        writeObject {
            name("role").value(choice.role.name)
            name("customHex").nullableString(choice.customHex)
        }
    }

    private fun JsonWriter.writeTextBlocks(blocks: StyleTextBlocks) {
        writeObject {
            name("title").writeTextBlock(blocks.title)
            name("subtitle").writeTextBlock(blocks.subtitle)
        }
    }

    private fun JsonWriter.writeTextBlock(block: StyleTextBlock) {
        writeObject {
            name("template").value(block.template)
            name("alignment").value(block.alignment.name)
            name("maxLines").number(block.maxLines)
        }
    }

    private fun JsonWriter.writeBackdrop(backdrop: StyleBackdrop?) {
        if (backdrop == null) {
            nullValue()
            return
        }
        writeObject {
            name("extent").value(backdrop.extent.name)
            name("layers").writeArray {
                backdrop.layers.forEach { layer -> writeLayer(layer) }
            }
        }
    }

    private fun JsonWriter.writeLayer(layer: StyleBackdropLayer) {
        writeObject {
            name("kind").value(layer.kind.name)
            when (layer) {
                is StyleSolidBackdropLayer -> name("color").value(layer.color.name)
                is StyleGradientBackdropLayer -> {
                    name("anchor").value(layer.anchor.name)
                    name("startColor").value(layer.startColor.name)
                    name("endColor").value(layer.endColor.name)
                    name("artTint").number(layer.artTint)
                }
                is StyleAlbumArtBackdropLayer -> name("scale").number(layer.scale)
                is StyleBlurBackdropLayer -> {
                    name("radiusDp").number(layer.radiusDp)
                    name("extent").value(layer.extent.name)
                }
                is StyleGrainBackdropLayer -> name("density").number(layer.density)
                is StyleVignetteBackdropLayer -> name("strength").number(layer.strength)
                is StyleGradientMeshBackdropLayer -> name("intensity").number(layer.intensity)
            }
            name("alpha").number(layer.alpha)
            name("blend").value(layer.blend.name)
        }
    }

    private inline fun JsonWriter.writeObject(block: JsonWriter.() -> Unit) {
        beginObject()
        block()
        endObject()
    }

    private inline fun JsonWriter.writeArray(block: JsonWriter.() -> Unit) {
        beginArray()
        block()
        endArray()
    }

    private fun JsonWriter.nullableString(value: String?) {
        if (value == null) nullValue() else value(value)
    }

    private fun JsonWriter.nullableNumber(value: Float?) {
        if (value == null) nullValue() else number(value)
    }

    private fun JsonWriter.number(value: Int) {
        value(value.toLong())
    }

    private fun JsonWriter.number(value: Float) {
        if (!value.isFinite()) throw UnrepresentableValue("non-finite number $value")
        value(BigDecimal(canonicalNumber(value)))
    }

    /**
     * The shortest decimal that reads back as the same `Float`, without
     * insignificant trailing zeros or an exponent, so an integral dp value is
     * written as an integer.
     */
    private fun canonicalNumber(value: Float): String =
        BigDecimal(value.toString()).stripTrailingZeros().toPlainString()

    private class UnrepresentableValue(message: String) : Exception(message)
}
