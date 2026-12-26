package app.omnisonic.core.model.style

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import org.junit.jupiter.api.Test

class StyleMigrationTest {

    private val treeAdapter: JsonAdapter<Any> = Moshi.Builder().build().adapter(Any::class.java)

    private val currentText: String = when (val written = StyleWriter.write(fullStyleDocument())) {
        is StyleWriteResult.Written -> written.text
        is StyleWriteResult.Failed -> throw AssertionError(written.errors.map { it.message })
    }

    private val legacyV1Text: String = """
        {
          "schemaVersion": 1,
          "id": "style-v1",
          "name": "Legacy style",
          "app": {},
          "home": {},
          "pages": {},
          "nowPlaying": {
            "compact": {
              "blocks": [{"kind": "CONTROLS"}],
              "buttons": [{"action": "PLAY_PAUSE"}],
              "progress": {"appearance": "HAIRLINE", "heightDp": 2, "showRemainingTime": false},
              "geometry": {"size": "LARGE", "cornerRadiusDp": 48, "leftHanded": true},
              "thumbnail": {"shape": "CIRCLE", "cornerPercent": 50},
              "seek": {"backSeconds": 60, "forwardSeconds": 5},
              "buttonColor": {"role": "PRIMARY"}
            },
            "expanded": {
              "portrait": {
                "progress": {"showRemainingTime": true}
              },
              "landscape": {}
            }
          }
        }
    """.trimIndent()

    private val expectedMigratedV1: StyleDocument = StyleDocument(
        id = "style-v1",
        name = "Legacy style",
        nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(
                blocks = listOf(NowPlayingBlock(NowPlayingBlockKind.CONTROLS)),
                buttons = listOf(StyleControlButton(PlayerAction.PLAY_PAUSE)),
                progress = StyleProgress(
                    appearance = ProgressAppearance.HAIRLINE,
                    heightDp = 2f,
                    showRemainingTime = false,
                ),
            ),
            expanded = OrientationPair(
                portrait = StyleExpandedPlayer(),
                landscape = StyleExpandedPlayer(),
            ),
        ),
    )

    @Suppress("UNCHECKED_CAST")
    private fun tree(text: String): Map<String, Any?> = treeAdapter.fromJson(text) as Map<String, Any?>

    private fun migrated(result: StyleMigrationResult): String =
        when (result) {
            is StyleMigrationResult.Migrated -> result.text
            is StyleMigrationResult.Failed -> throw AssertionError(result.errors.map { it.message })
        }

    private fun failed(result: StyleMigrationResult): StyleMigrationResult.Failed =
        when (result) {
            is StyleMigrationResult.Failed -> result
            is StyleMigrationResult.Migrated -> throw AssertionError("expected a failure, got:\n${result.text}")
        }

    private fun appValue(text: String, key: String): Any? = (tree(text)["app"] as? Map<*, *>)?.get(key)

    @Suppress("UNCHECKED_CAST")
    private fun appStep(from: Int, to: Int, key: String, value: Any?): StyleMigration =
        StyleMigration(from, to) { node ->
            val app = (node["app"] as? Map<String, Any?>).orEmpty().toMutableMap()
            app[key] = value
            StyleMigrationOutcome.Migrated(node + ("app" to app))
        }

    @Test
    fun `a document at the current version passes through untouched`() {
        val result = StyleMigrator().migrate(currentText)

        assertThat(migrated(result)).isEqualTo(currentText)
        val decoded = StyleDecoder.decode(migrated(result)) as StyleDecodeResult.Decoded
        assertThat(decoded.document).isEqualTo(fullStyleDocument())
        assertThat(decoded.warnings).isEmpty()
    }

    @Test
    fun `the production chain has exactly the 1 to 2, 2 to 3 and 3 to 4 steps`() {
        assertThat(StyleMigrations.ALL).hasSize(3)
        assertThat(StyleMigrations.ALL[0].from).isEqualTo(1)
        assertThat(StyleMigrations.ALL[0].to).isEqualTo(2)
        assertThat(StyleMigrations.ALL[1].from).isEqualTo(2)
        assertThat(StyleMigrations.ALL[1].to).isEqualTo(3)
        assertThat(StyleMigrations.ALL[2].from).isEqualTo(3)
        assertThat(StyleMigrations.ALL[2].to).isEqualTo(4)
    }

    @Test
    fun `a v1 document migrates to the v4 defaults and equals an equivalent v4 document`() {
        val result = migrated(StyleMigrator().migrate(legacyV1Text))

        assertThat(tree(result)["schemaVersion"]).isEqualTo(4.0)
        val decoded = StyleDecoder.decode(result) as StyleDecodeResult.Decoded
        assertThat(decoded.document).isEqualTo(expectedMigratedV1)
        assertThat(decoded.warnings).isEmpty()

        val expectedText = when (val written = StyleWriter.write(expectedMigratedV1)) {
            is StyleWriteResult.Written -> written.text
            is StyleWriteResult.Failed -> throw AssertionError(written.errors.map { it.message })
        }
        val normalized = StyleNormalizer.normalize(result) as StyleWriteResult.Written
        assertThat(normalized.text).isEqualTo(expectedText)
    }

    @Test
    fun `migrating a v1 document never creates missing sections or objects`() {
        val minimal = """
            {"schemaVersion":1,"id":"min","name":"Minimal","app":{},"home":{},"pages":{},"nowPlaying":{"compact":{}}}
        """.trimIndent()

        val migratedText = migrated(StyleMigrator().migrate(minimal))
        val result = tree(migratedText)
        val nowPlaying = result["nowPlaying"] as Map<*, *>
        val compact = nowPlaying["compact"] as Map<*, *>

        assertThat(nowPlaying).doesNotContainKey("expanded")
        assertThat(compact).doesNotContainKey("progress")
        assertThat(compact).containsKey("geometry")
        assertThat(compact).containsKey("thumbnail")
        assertThat(compact).containsKey("seek")
        assertThat(result).containsKey("navigation")
        val pages = result["pages"] as Map<*, *>
        assertThat(pages).containsKey("albumTracks")
        assertThat(pages).containsKey("headerThumbnails")
        assertThat(pages).containsKey("collapsed")
        assertThat(pages).containsKey("chrome")
        assertThat(pages).containsKey("metadata")
        val decoded = StyleDecoder.decode(migratedText) as StyleDecodeResult.Decoded
        assertThat(decoded.document.navigation).isEqualTo(StyleNavigation())
        assertThat(decoded.document.nowPlaying.compact.buttonColor).isNull()
        assertThat(decoded.document.nowPlaying.compact.thumbnail.cornerPercent).isNull()
        assertThat(decoded.document.nowPlaying.compact.geometry).isEqualTo(StyleCompactGeometry())
        assertThat(decoded.document.nowPlaying.compact.seek).isEqualTo(StyleSeek())
    }

    @Test
    fun `a v1 fixture migrates to the synthetic v2`() {
        val migrator = StyleMigrator(
            migrations = listOf(appStep(from = 1, to = 2, key = "seedColor", value = "#445566")),
            targetVersion = 2,
        )

        val text = migrated(migrator.migrate(legacyV1Text))

        assertThat(tree(text)["schemaVersion"]).isEqualTo(2.0)
        assertThat(appValue(text, "seedColor")).isEqualTo("#445566")
        assertThat(text).isNotEqualTo(legacyV1Text)
    }

    @Test
    fun `steps run in version order regardless of declaration order`() {
        val migrator = StyleMigrator(
            migrations = listOf(
                appStep(from = 3, to = 4, key = "colorPalette", value = "VIBRANT"),
                StyleMigration(from = 2, to = 3) { node ->
                    @Suppress("UNCHECKED_CAST")
                    val app = (node["app"] as? Map<String, Any?>).orEmpty().toMutableMap()
                    app["darkMode"] = "LIGHT"
                    StyleMigrationOutcome.Migrated(
                        node + ("app" to app) + ("navigation" to emptyMap<String, Any?>()),
                    )
                },
                appStep(from = 1, to = 2, key = "seedColor", value = "#111111"),
            ),
            targetVersion = 4,
        )

        val text = migrated(migrator.migrate(legacyV1Text))

        assertThat(tree(text)["schemaVersion"]).isEqualTo(4.0)
        assertThat(appValue(text, "seedColor")).isEqualTo("#111111")
        assertThat(appValue(text, "darkMode")).isEqualTo("LIGHT")
        assertThat(appValue(text, "colorPalette")).isEqualTo("VIBRANT")
    }

    @Test
    fun `a v2 document gains only the later defaults`() {
        val legacyV2 = """
            {"schemaVersion":2,"id":"style-v2","name":"V2 style","app":{},"home":{},"pages":{},"nowPlaying":{}}
        """.trimIndent()

        val result = migrated(StyleMigrator().migrate(legacyV2))

        assertThat(tree(result)["schemaVersion"]).isEqualTo(4.0)
        val decoded = StyleDecoder.decode(result) as StyleDecodeResult.Decoded
        assertThat(decoded.document).isEqualTo(StyleDocument(id = "style-v2", name = "V2 style"))
        assertThat(decoded.document.navigation).isEqualTo(StyleNavigation())
        assertThat(decoded.document.pages).isEqualTo(StylePages())
        assertThat(decoded.warnings).isEmpty()
    }

    @Test
    fun `a v3 document gains only the v4 library defaults`() {
        val legacyV3 = """
            {
              "schemaVersion": 3,
              "id": "style-v3",
              "name": "V3 style",
              "app": {},
              "home": {},
              "pages": {
                "albums": {
                  "columns": {"portrait": 2, "landscape": 4},
                  "spacingDp": {"portrait": 4, "landscape": 12}
                },
                "artists": {
                  "columns": {"portrait": 1, "landscape": 2},
                  "spacingDp": {"portrait": 0, "landscape": 64}
                }
              },
              "nowPlaying": {},
              "navigation": {}
            }
        """.trimIndent()

        val result = migrated(StyleMigrator().migrate(legacyV3))

        assertThat(tree(result)["schemaVersion"]).isEqualTo(4.0)
        val decoded = StyleDecoder.decode(result) as StyleDecodeResult.Decoded
        val pages = decoded.document.pages
        assertThat(pages.albums).isEqualTo(
            StyleListLayout(
                columns = OrientationPair(portrait = 2, landscape = 4),
                spacingDp = OrientationPair(portrait = 4f, landscape = 12f),
            ),
        )
        assertThat(pages.artists).isEqualTo(
            StyleListLayout(
                columns = OrientationPair(portrait = 1, landscape = 2),
                spacingDp = OrientationPair(portrait = 0f, landscape = 64f),
            ),
        )
        listOf(
            pages.albumTracks,
            pages.artistAlbums,
            pages.artistSongs,
            pages.genreSongs,
            pages.playlistTracks,
        ).forEach { layout ->
            assertThat(layout).isEqualTo(StyleListLayout())
            assertThat(layout.spacingDp).isEqualTo(StyleListLayout.DEFAULT_SPACING)
            assertThat(layout.spacingDp.portrait).isNotEqualTo(pages.albums.spacingDp.portrait)
        }
        assertThat(pages.headerThumbnails).isEqualTo(StyleHeaderThumbnails())
        assertThat(pages.headerThumbnails.album).isEqualTo(HeaderThumbnailStyle.ROUNDED)
        assertThat(pages.collapsed).isEqualTo(StyleCollapsedDefaults())
        assertThat(pages.chrome).isEqualTo(StyleLibraryChrome())
        assertThat(pages.chrome.showItemCount).isTrue()
        assertThat(pages.metadata).isEqualTo(StyleRowMetadata())
        assertThat(pages.metadata.songInfo).isEmpty()
        assertThat(decoded.warnings).isEmpty()
    }

    @Test
    fun `a v3 document keeps existing keys that share a v4 name`() {
        val legacyV3 = """
            {
              "schemaVersion": 3,
              "id": "style-v3-keys",
              "name": "V3 keys",
              "app": {},
              "home": {},
              "pages": {
                "albumTracks": {
                  "columns": {"portrait": 2, "landscape": 2},
                  "spacingDp": {"portrait": 1, "landscape": 2}
                },
                "chrome": {"showItemCount": false},
                "metadata": {"songInfo": ["CODEC", "BITRATE"]}
              },
              "nowPlaying": {},
              "navigation": {}
            }
        """.trimIndent()

        val decoded = StyleDecoder.decode(migrated(StyleMigrator().migrate(legacyV3)))
            as StyleDecodeResult.Decoded
        val pages = decoded.document.pages

        assertThat(pages.albumTracks).isEqualTo(
            StyleListLayout(
                columns = OrientationPair(portrait = 2, landscape = 2),
                spacingDp = OrientationPair(portrait = 1f, landscape = 2f),
            ),
        )
        assertThat(pages.artistAlbums).isEqualTo(StyleListLayout())
        assertThat(pages.chrome.showItemCount).isFalse()
        assertThat(pages.metadata.songInfo).containsExactly(RowInfoField.CODEC, RowInfoField.BITRATE).inOrder()
    }

    @Test
    fun `migrating a v3 document without pages never creates the pages object`() {
        val legacyV3 = """
            {"schemaVersion":3,"id":"no-pages","name":"No pages","app":{},"home":{},"nowPlaying":{},"navigation":{}}
        """.trimIndent()

        val failure = failed(StyleMigrator().migrate(legacyV3))

        assertThat(failure.firstMessage).isEqualTo("pages: required field is missing")
    }

    @Test
    fun `a failing step surfaces its error and returns no text`() {
        val migrator = StyleMigrator(
            migrations = listOf(
                StyleMigration(from = 1, to = 2) {
                    StyleMigrationOutcome.Failed("seed colour cannot be carried forward")
                },
            ),
            targetVersion = 2,
        )

        val failure = failed(migrator.migrate(legacyV1Text))

        assertThat(failure.firstMessage)
            .isEqualTo("$: migration 1 -> 2 failed: seed colour cannot be carried forward")
    }

    @Test
    fun `an unknown future version is rejected with the version in the message`() {
        val future = legacyV1Text.replace("\"schemaVersion\": 1", "\"schemaVersion\": 5")

        val failure = failed(StyleMigrator().migrate(future))

        assertThat(failure.firstMessage)
            .isEqualTo("schemaVersion: unsupported schema version 5; this build reads version 4")
        assertThat(failure.errors).hasSize(1)
    }

    @Test
    fun `a missing step between versions is a gap`() {
        val migrator = StyleMigrator(
            migrations = listOf(appStep(from = 1, to = 2, key = "seedColor", value = "#111111")),
            targetVersion = 3,
        )

        assertThat(failed(migrator.migrate(legacyV1Text)).firstMessage)
            .isEqualTo("$: no migration step from version 2 to version 3")
    }

    @Test
    fun `a step that skips a version is rejected`() {
        val migrator = StyleMigrator(
            migrations = listOf(appStep(from = 1, to = 3, key = "seedColor", value = "#111111")),
            targetVersion = 3,
        )

        assertThat(failed(migrator.migrate(legacyV1Text)).firstMessage)
            .isEqualTo("$: migration 1 -> 3 targets version 3; the next step must target version 2")
    }

    @Test
    fun `two steps from the same version are rejected`() {
        val migrator = StyleMigrator(
            migrations = listOf(
                appStep(from = 1, to = 2, key = "seedColor", value = "#111111"),
                appStep(from = 1, to = 2, key = "darkMode", value = "LIGHT"),
            ),
            targetVersion = 2,
        )

        assertThat(failed(migrator.migrate(legacyV1Text)).firstMessage)
            .isEqualTo("$: more than one migration step from version 1")
    }

    @Test
    fun `a migrated document still passes the decoder and writer`() {
        val original = legacyV1Text.replace("\"schemaVersion\": 1", "\"schemaVersion\": 0")
        val migrator = StyleMigrator(
            migrations = listOf(StyleMigration(0, 1) { StyleMigrationOutcome.Migrated(it) }) + StyleMigrations.ALL,
        )

        val text = migrated(migrator.migrate(original))

        val decoded = StyleDecoder.decode(text) as StyleDecodeResult.Decoded
        val written = StyleWriter.write(decoded.document) as StyleWriteResult.Written
        val normalized = StyleNormalizer.normalize(text) as StyleWriteResult.Written
        val expectedText = (StyleWriter.write(expectedMigratedV1) as StyleWriteResult.Written).text

        assertThat(decoded.document).isEqualTo(expectedMigratedV1)
        assertThat(written.text).isEqualTo(expectedText)
        assertThat(normalized.text).isEqualTo(expectedText)
    }

    @Test
    fun `invalid migrated output is rejected by the build-version decoder`() {
        val original = legacyV1Text.replace("\"schemaVersion\": 1", "\"schemaVersion\": 0")
        val migrator = StyleMigrator(
            migrations = listOf(
                appStep(from = 0, to = 1, key = "darkMode", value = 7),
            ) + StyleMigrations.ALL,
        )

        val failure = failed(migrator.migrate(original))

        assertThat(failure.firstMessage).isEqualTo("app.darkMode: expected string, got number")
    }
}
