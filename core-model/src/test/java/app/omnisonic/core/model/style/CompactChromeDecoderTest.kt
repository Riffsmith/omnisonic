package app.omnisonic.core.model.style

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class CompactChromeDecoderTest {

    private fun document(compact: String): String =
        """{"schemaVersion":4,"id":"style-id","name":"Style name","app":{},"home":{},"pages":{},"nowPlaying":{"compact":{$compact}},"navigation":{}}"""

    private fun accepted(compact: String): StyleDecodeResult.Decoded =
        when (val result = StyleDecoder.decode(document(compact))) {
            is StyleDecodeResult.Decoded -> result
            is StyleDecodeResult.Rejected ->
                throw AssertionError("expected a decoded document, got ${result.errors.map { it.message }}")
        }

    private fun rejected(compact: String): StyleDecodeResult.Rejected =
        when (val result = StyleDecoder.decode(document(compact))) {
            is StyleDecodeResult.Rejected -> result
            is StyleDecodeResult.Decoded -> throw AssertionError("expected a rejection, got ${result.document}")
        }

    private fun written(document: StyleDocument): String =
        when (val result = StyleWriter.write(document)) {
            is StyleWriteResult.Written -> result.text
            is StyleWriteResult.Failed -> throw AssertionError(result.errors.map { it.message })
        }

    @Test
    fun `a document without compact chrome decodes to the shipped defaults`() {
        val decoded = accepted("")

        val compact = decoded.document.nowPlaying.compact
        assertThat(decoded.warnings).isEmpty()
        assertThat(compact.geometry).isEqualTo(StyleCompactGeometry())
        assertThat(compact.thumbnail).isEqualTo(StyleThumbnail())
        assertThat(compact.seek).isEqualTo(StyleSeek())
        assertThat(compact.buttonColor).isNull()
        assertThat(compact.progress.color).isNull()
        assertThat(compact.progress.invertColors).isFalse()
        assertThat(compact.thumbnail.cornerPercent).isNull()
    }

    @Test
    fun `a document with missing sub keys keeps each sub key default`() {
        val decoded = accepted(
            """
            "geometry":{"margins":{"top":4}},
            "thumbnail":{"shape":"CIRCLE"},
            "seek":{"forwardSeconds":30},
            "progress":{"color":{"role":"PRIMARY"},"invertColors":true}
            """.trimIndent(),
        )

        val compact = decoded.document.nowPlaying.compact
        assertThat(compact.geometry.margins).isEqualTo(StyleInsets(top = 4f))
        assertThat(compact.geometry.size).isEqualTo(CompactPlayerSize.DEFAULT)
        assertThat(compact.geometry.cornerRadiusDp).isEqualTo(0f)
        assertThat(compact.thumbnail.shape).isEqualTo(ThumbnailShape.CIRCLE)
        assertThat(compact.thumbnail.rotation).isEqualTo(ThumbnailRotation.NONE)
        assertThat(compact.seek).isEqualTo(StyleSeek(backSeconds = 10, forwardSeconds = 30))
        assertThat(compact.progress.color).isEqualTo(StyleColorChoice(StyleColorRole.PRIMARY))
        assertThat(compact.progress.invertColors).isTrue()
    }

    @Test
    fun `unknown compact chrome enum tokens are rejected at their paths`() {
        val cases = listOf(
            """"geometry":{"size":"HUGE"}""" to "nowPlaying.compact.geometry.size",
            """"thumbnail":{"shape":"STAR"}""" to "nowPlaying.compact.thumbnail.shape",
            """"thumbnail":{"rotation":"WARP"}""" to "nowPlaying.compact.thumbnail.rotation",
            """"buttonColor":{"role":"RAINBOW"}""" to "nowPlaying.compact.buttonColor.role",
            """"progress":{"color":{"role":"NOPE"}}""" to "nowPlaying.compact.progress.color.role",
        )
        for ((compact, path) in cases) {
            val rejected = rejected(compact)

            assertThat(rejected.errors.first().path).isEqualTo(path)
            assertThat(rejected.errors.first().detail).contains("unknown value")
        }
    }

    @Test
    fun `out of range compact chrome numbers are rejected at their paths`() {
        val cases = listOf(
            """"geometry":{"margins":{"top":-1}}""" to "nowPlaying.compact.geometry.margins.top",
            """"geometry":{"margins":{"start":65}}""" to "nowPlaying.compact.geometry.margins.start",
            """"geometry":{"margins":{"end":65}}""" to "nowPlaying.compact.geometry.margins.end",
            """"geometry":{"margins":{"bottom":-0.5}}""" to "nowPlaying.compact.geometry.margins.bottom",
            """"geometry":{"cornerRadiusDp":49}""" to "nowPlaying.compact.geometry.cornerRadiusDp",
            """"thumbnail":{"cornerPercent":51}""" to "nowPlaying.compact.thumbnail.cornerPercent",
            """"thumbnail":{"cornerPercent":-1}""" to "nowPlaying.compact.thumbnail.cornerPercent",
            """"seek":{"backSeconds":4}""" to "nowPlaying.compact.seek.backSeconds",
            """"seek":{"forwardSeconds":61}""" to "nowPlaying.compact.seek.forwardSeconds",
        )
        for ((compact, path) in cases) {
            val rejected = rejected(compact)

            assertThat(rejected.errors.first().path).isEqualTo(path)
            assertThat(rejected.errors.first().detail).contains("range")
        }
    }

    @Test
    fun `colour choice rules reject missing, invalid and misplaced custom hex`() {
        val missing = rejected(""""buttonColor":{"role":"CUSTOM"}""")
        assertThat(missing.errors.first().message).contains("nowPlaying.compact.buttonColor.customHex")
        assertThat(missing.errors.first().detail).contains("required field is missing")

        val invalid = rejected(""""buttonColor":{"role":"CUSTOM","customHex":"#123"}""")
        assertThat(invalid.errors.first().path).isEqualTo("nowPlaying.compact.buttonColor.customHex")
        assertThat(invalid.errors.first().detail).contains("#RRGGBB")

        val nonCustom = rejected(""""progress":{"color":{"role":"PRIMARY","customHex":"#112233"}}""")
        assertThat(nonCustom.errors.first().path).isEqualTo("nowPlaying.compact.progress.color.customHex")
        assertThat(nonCustom.errors.first().detail)
            .isEqualTo("customHex is only valid with role CUSTOM")

        val acceptedCustom = accepted(
            """"buttonColor":{"role":"CUSTOM","customHex":"#80112233"}""",
        )
        assertThat(acceptedCustom.document.nowPlaying.compact.buttonColor)
            .isEqualTo(StyleColorChoice(StyleColorRole.CUSTOM, "#80112233"))
    }

    @Test
    fun `wrong types in compact chrome are rejected at their paths`() {
        val cases = listOf(
            """"geometry":{"margins":{"top":"4"}}""" to "nowPlaying.compact.geometry.margins.top",
            """"seek":{"backSeconds":"10"}""" to "nowPlaying.compact.seek.backSeconds",
            """"thumbnail":{"clickTogglesPlayPause":"yes"}"""
                to "nowPlaying.compact.thumbnail.clickTogglesPlayPause",
            """"progress":{"invertColors":1}""" to "nowPlaying.compact.progress.invertColors",
            """"buttonColor":"PRIMARY"""" to "nowPlaying.compact.buttonColor",
        )
        for ((compact, path) in cases) {
            val rejected = rejected(compact)

            assertThat(rejected.errors.first().path).isEqualTo(path)
        }
    }

    @Test
    fun `unknown keys inside compact chrome objects warn and are dropped`() {
        val decoded = accepted(
            """
            "geometry":{"size":"LARGE","elephant":1},
            "thumbnail":{"shape":"SQUARE","elephant":1},
            "seek":{"backSeconds":20,"elephant":1},
            "buttonColor":{"role":"PRIMARY","elephant":1},
            "progress":{"appearance":"HAIRLINE","heightDp":2,"color":{"role":"ERROR","elephant":1}}
            """.trimIndent(),
        )

        assertThat(decoded.warnings.map { it.path }).containsAtLeast(
            "nowPlaying.compact.geometry.elephant",
            "nowPlaying.compact.thumbnail.elephant",
            "nowPlaying.compact.seek.elephant",
            "nowPlaying.compact.buttonColor.elephant",
            "nowPlaying.compact.progress.color.elephant",
        )
        assertThat(decoded.document.nowPlaying.compact.geometry.size).isEqualTo(CompactPlayerSize.LARGE)
        assertThat(decoded.document.nowPlaying.compact.thumbnail.shape).isEqualTo(ThumbnailShape.SQUARE)
        assertThat(decoded.document.nowPlaying.compact.seek.backSeconds).isEqualTo(20)
    }

    @Test
    fun `compact chrome keys inside an expanded player warn and are dropped`() {
        val json = """
            {
              "schemaVersion": 4,
              "id": "style-id",
              "name": "Style name",
              "app": {},
              "home": {},
              "pages": {},
              "nowPlaying": {
                "expanded": {
                  "portrait": {
                    "geometry": {"size": "LARGE"},
                    "thumbnail": {"shape": "CIRCLE"},
                    "buttonColor": {"role": "PRIMARY"}
                  },
                  "landscape": {}
                }
              },
              "navigation": {}
            }
        """.trimIndent()
        val decoded = StyleDecoder.decode(json) as StyleDecodeResult.Decoded

        assertThat(decoded.warnings.map { it.path }).containsExactly(
            "nowPlaying.expanded.portrait.geometry",
            "nowPlaying.expanded.portrait.thumbnail",
            "nowPlaying.expanded.portrait.buttonColor",
        ).inOrder()
    }

    @Test
    fun `a non-default document writes the canonical v2 key order and round-trips`() {
        val document = StyleDocument(
            id = "style-id",
            name = "Style name",
            nowPlaying = StyleNowPlaying(
                compact = StyleCompactPlayer(
                    geometry = StyleCompactGeometry(
                        size = CompactPlayerSize.LARGE,
                        margins = StyleInsets(top = 4f, start = 8f, end = 12f, bottom = 16f),
                        cornerRadiusDp = 20f,
                        leftHanded = true,
                    ),
                    thumbnail = StyleThumbnail(
                        shape = ThumbnailShape.ROUNDED,
                        cornerPercent = 25f,
                        clickTogglesPlayPause = true,
                        showPauseButton = true,
                        rotation = ThumbnailRotation.FAST,
                    ),
                    seek = StyleSeek(backSeconds = 15, forwardSeconds = 30),
                    buttonColor = StyleColorChoice(StyleColorRole.CUSTOM, "#112233"),
                    progress = StyleProgress(
                        appearance = ProgressAppearance.HAIRLINE,
                        heightDp = 2f,
                        color = StyleColorChoice(StyleColorRole.SECONDARY),
                        invertColors = true,
                    ),
                ),
            ),
        )

        val text = written(document)
        val decoded = StyleDecoder.decode(text) as StyleDecodeResult.Decoded
        assertThat(decoded.warnings).isEmpty()
        assertThat(decoded.document).isEqualTo(document)
        assertThat(written(decoded.document)).isEqualTo(text)

        val geometryIndex = text.indexOf("\"geometry\":")
        val thumbnailIndex = text.indexOf("\"thumbnail\":")
        val seekIndex = text.indexOf("\"seek\":")
        val buttonColorIndex = text.indexOf("\"buttonColor\":")
        assertThat(geometryIndex).isGreaterThan(0)
        assertThat(thumbnailIndex).isGreaterThan(geometryIndex)
        assertThat(seekIndex).isGreaterThan(thumbnailIndex)
        assertThat(buttonColorIndex).isGreaterThan(seekIndex)

        val geometryBlock = text.substring(geometryIndex, thumbnailIndex)
        val geometryKeys = listOf(
            "\"size\"",
            "\"margins\"",
            "\"top\"",
            "\"start\"",
            "\"end\"",
            "\"bottom\"",
            "\"cornerRadiusDp\"",
            "\"leftHanded\"",
        )
        for (index in 0 until geometryKeys.lastIndex) {
            assertThat(geometryBlock.indexOf(geometryKeys[index + 1]))
                .isGreaterThan(geometryBlock.indexOf(geometryKeys[index]))
        }

        val thumbnailBlock = text.substring(thumbnailIndex, seekIndex)
        val thumbnailKeys = listOf(
            "\"shape\"",
            "\"cornerPercent\"",
            "\"clickTogglesPlayPause\"",
            "\"showPauseButton\"",
            "\"rotation\"",
        )
        for (index in 0 until thumbnailKeys.lastIndex) {
            assertThat(thumbnailBlock.indexOf(thumbnailKeys[index + 1]))
                .isGreaterThan(thumbnailBlock.indexOf(thumbnailKeys[index]))
        }

        val seekBlock = text.substring(seekIndex, buttonColorIndex)
        assertThat(seekBlock.indexOf("\"forwardSeconds\""))
            .isGreaterThan(seekBlock.indexOf("\"backSeconds\""))

        val buttonColorBlock = text.substring(buttonColorIndex)
        assertThat(buttonColorBlock.indexOf("\"customHex\""))
            .isGreaterThan(buttonColorBlock.indexOf("\"role\""))

        val progressIndex = text.indexOf("\"progress\":")
        val progressBlock = text.substring(progressIndex, progressIndex + 400)
        val progressKeys = listOf(
            "\"appearance\"",
            "\"heightDp\"",
            "\"showRemainingTime\"",
            "\"color\"",
            "\"invertColors\"",
        )
        for (index in 0 until progressKeys.lastIndex) {
            assertThat(progressBlock.indexOf(progressKeys[index + 1]))
                .isGreaterThan(progressBlock.indexOf(progressKeys[index]))
        }
        assertThat(progressBlock.indexOf("\"customHex\""))
            .isGreaterThan(progressBlock.indexOf("\"color\""))
    }

    @Test
    fun `valid boundary values decode without warnings and round-trip`() {
        val decoded = accepted(
            """
            "geometry":{
              "size":"SMALL",
              "margins":{"top":0,"start":64,"end":0,"bottom":64},
              "cornerRadiusDp":48,
              "leftHanded":true
            },
            "thumbnail":{
              "shape":"CIRCLE",
              "cornerPercent":50,
              "clickTogglesPlayPause":true,
              "showPauseButton":true,
              "rotation":"FAST"
            },
            "seek":{"backSeconds":5,"forwardSeconds":60},
            "buttonColor":{"role":"CUSTOM","customHex":"#AABBCC"},
            "progress":{
              "appearance":"HAIRLINE",
              "heightDp":2,
              "color":{"role":"CUSTOM","customHex":"#11223344"},
              "invertColors":true
            }
            """.trimIndent(),
        )

        val compact = decoded.document.nowPlaying.compact
        assertThat(decoded.warnings).isEmpty()
        assertThat(compact.geometry.margins).isEqualTo(
            StyleInsets(top = 0f, start = 64f, end = 0f, bottom = 64f),
        )
        assertThat(compact.geometry.cornerRadiusDp).isEqualTo(48f)
        assertThat(compact.thumbnail.cornerPercent).isEqualTo(50f)
        assertThat(compact.seek).isEqualTo(StyleSeek(backSeconds = 5, forwardSeconds = 60))

        val second = when (val result = StyleDecoder.decode(written(decoded.document))) {
            is StyleDecodeResult.Decoded -> result
            is StyleDecodeResult.Rejected ->
                throw AssertionError("expected a decoded round-trip, got ${result.errors.map { it.message }}")
        }
        assertThat(second.document).isEqualTo(decoded.document)
        assertThat(second.warnings).isEmpty()
    }

    @Test
    fun `unsupported capability keys warn and never enter the persisted document`() {
        val decoded = accepted(
            """
            "geometry":{
              "floating":true,
              "floatingProtection":true,
              "floatingShadow":true,
              "adaptivePrimaryColor":true
            },
            "thumbnail":{"preferAnimated":true},
            "swipeToSkip":true,
            "progress":{"appearance":"HAIRLINE","heightDp":2,"noBuffer":true}
            """.trimIndent(),
        )

        assertThat(decoded.warnings.map { it.path }).containsAtLeast(
            "nowPlaying.compact.geometry.floating",
            "nowPlaying.compact.geometry.floatingProtection",
            "nowPlaying.compact.geometry.floatingShadow",
            "nowPlaying.compact.geometry.adaptivePrimaryColor",
            "nowPlaying.compact.thumbnail.preferAnimated",
            "nowPlaying.compact.swipeToSkip",
            "nowPlaying.compact.progress.noBuffer",
        )
        val text = written(decoded.document)
        for (token in listOf("\"floating\":", "\"adaptivePrimaryColor\":", "\"preferAnimated\":", "\"swipeToSkip\":", "\"noBuffer\":")) {
            assertThat(text).doesNotContain(token)
        }
    }

    @Test
    fun `a default document writes explicit defaults and expanded players gain no compact keys`() {
        val text = written(StyleDocument(id = "style-id", name = "Style name"))

        assertThat(text).contains("\"cornerPercent\": null")
        assertThat(text).contains("\"buttonColor\": null")
        assertThat(text).contains("\"color\": null")
        assertThat(text).contains("\"invertColors\": false")
        assertThat(Regex("\"geometry\"").findAll(text).count()).isEqualTo(1)
        assertThat(Regex("\"thumbnail\"").findAll(text).count()).isEqualTo(1)
        assertThat(Regex("\"seek\"").findAll(text).count()).isEqualTo(1)
        assertThat(Regex("\"leftHanded\"").findAll(text).count()).isEqualTo(1)
        val compactKeys = listOf("geometry=", "thumbnail=", "seek=", "buttonColor=")
        assertThat(compactKeys).hasSize(4)
        val decoded = StyleDecoder.decode(text) as StyleDecodeResult.Decoded
        assertThat(decoded.document).isEqualTo(StyleDocument(id = "style-id", name = "Style name"))
    }
}
