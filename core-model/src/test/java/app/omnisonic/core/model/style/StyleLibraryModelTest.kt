package app.omnisonic.core.model.style

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class StyleLibraryModelTest {

    private fun document(pages: String = "{}", schemaVersion: String = "4"): String =
        """{"schemaVersion":$schemaVersion,"id":"style-id","name":"Style name","app":{},"home":{},"pages":$pages,"nowPlaying":{},"navigation":{}}"""

    private fun accepted(json: String): StyleDecodeResult.Decoded =
        when (val result = StyleDecoder.decode(json)) {
            is StyleDecodeResult.Decoded -> result
            is StyleDecodeResult.Rejected ->
                throw AssertionError("expected a decoded document, got ${result.errors.map { it.message }}")
        }

    private fun rejected(json: String): StyleDecodeResult.Rejected =
        when (val result = StyleDecoder.decode(json)) {
            is StyleDecodeResult.Rejected -> result
            is StyleDecodeResult.Decoded -> throw AssertionError("expected a rejection, got ${result.document}")
        }

    private fun written(document: StyleDocument): String =
        when (val result = StyleWriter.write(document)) {
            is StyleWriteResult.Written -> result.text
            is StyleWriteResult.Failed ->
                throw AssertionError("expected text, got ${result.errors.map { it.message }}")
        }

    private fun keyOf(line: String): String =
        line.trim().removePrefix("\"").substringBefore("\":")

    @Test
    fun `library defaults preserve the existing look`() {
        val pages = StylePages()
        val defaults = listOf(
            pages.albums,
            pages.artists,
            pages.genres,
            pages.songs,
            pages.playlists,
            pages.albumTracks,
            pages.artistAlbums,
            pages.artistSongs,
            pages.genreSongs,
            pages.playlistTracks,
        )

        defaults.forEach { layout ->
            assertThat(layout.columns).isEqualTo(OrientationPair(portrait = 3, landscape = 5))
            assertThat(layout.spacingDp).isEqualTo(OrientationPair(portrait = 8f, landscape = 8f))
        }
        assertThat(pages.headerThumbnails).isEqualTo(
            StyleHeaderThumbnails(
                album = HeaderThumbnailStyle.ROUNDED,
                artist = HeaderThumbnailStyle.ROUNDED,
                genre = HeaderThumbnailStyle.ROUNDED,
                playlist = HeaderThumbnailStyle.ROUNDED,
            ),
        )
        assertThat(pages.collapsed).isEqualTo(
            StyleCollapsedDefaults(artistAlbums = false, artistSongs = false),
        )
        assertThat(pages.chrome).isEqualTo(StyleLibraryChrome(showItemCount = true))
        assertThat(pages.metadata).isEqualTo(StyleRowMetadata(songInfo = emptyList()))
    }

    @Test
    fun `library fields decode by name on every surface and orientation`() {
        val decoded = accepted(
            document(
                pages = """
                    {
                      "albumTracks": {
                        "columns": {"portrait": 1, "landscape": 12},
                        "spacingDp": {"portrait": 0, "landscape": 64}
                      },
                      "artistAlbums": {"spacingDp": {"portrait": 8.5, "landscape": 1}},
                      "artistSongs": {"spacingDp": {"portrait": 2, "landscape": 3}},
                      "genreSongs": {"spacingDp": {"portrait": 4, "landscape": 5}},
                      "playlistTracks": {"spacingDp": {"portrait": 6, "landscape": 7}},
                      "headerThumbnails": {
                        "album": "SQUARE",
                        "artist": "CIRCLE",
                        "genre": "HIDDEN",
                        "playlist": "ROUNDED"
                      },
                      "collapsed": {"artistAlbums": true, "artistSongs": true},
                      "chrome": {"showItemCount": false},
                      "metadata": {"songInfo": ["BITRATE", "SAMPLE_RATE"]}
                    }
                """.trimIndent(),
            ),
        )
        val pages = decoded.document.pages

        assertThat(pages.albumTracks).isEqualTo(
            StyleListLayout(
                columns = OrientationPair(portrait = 1, landscape = 12),
                spacingDp = OrientationPair(portrait = 0f, landscape = 64f),
            ),
        )
        assertThat(pages.artistAlbums.spacingDp).isEqualTo(OrientationPair(portrait = 8.5f, landscape = 1f))
        assertThat(pages.artistAlbums.columns).isEqualTo(StyleListLayout.DEFAULT_COLUMNS)
        assertThat(pages.artistSongs.spacingDp).isEqualTo(OrientationPair(portrait = 2f, landscape = 3f))
        assertThat(pages.genreSongs.spacingDp).isEqualTo(OrientationPair(portrait = 4f, landscape = 5f))
        assertThat(pages.playlistTracks.spacingDp).isEqualTo(OrientationPair(portrait = 6f, landscape = 7f))
        assertThat(pages.headerThumbnails).isEqualTo(
            StyleHeaderThumbnails(
                album = HeaderThumbnailStyle.SQUARE,
                artist = HeaderThumbnailStyle.CIRCLE,
                genre = HeaderThumbnailStyle.HIDDEN,
                playlist = HeaderThumbnailStyle.ROUNDED,
            ),
        )
        assertThat(pages.collapsed).isEqualTo(
            StyleCollapsedDefaults(artistAlbums = true, artistSongs = true),
        )
        assertThat(pages.chrome.showItemCount).isFalse()
        assertThat(pages.metadata.songInfo)
            .containsExactly(RowInfoField.BITRATE, RowInfoField.SAMPLE_RATE)
            .inOrder()
        assertThat(decoded.warnings).isEmpty()
    }

    @Test
    fun `unknown keys inside the new library objects warn and drop`() {
        val decoded = accepted(
            document(
                pages = """
                    {
                      "albumTracks": {"mystery": 1},
                      "headerThumbnails": {"mystery": "SQUARE"},
                      "collapsed": {"mystery": true},
                      "chrome": {"mystery": true},
                      "metadata": {"mystery": true}
                    }
                """.trimIndent(),
            ),
        )

        assertThat(decoded.warnings.map { it.path }).containsExactly(
            "pages.albumTracks.mystery",
            "pages.headerThumbnails.mystery",
            "pages.collapsed.mystery",
            "pages.chrome.mystery",
            "pages.metadata.mystery",
        ).inOrder()
        assertThat(decoded.document.pages).isEqualTo(StylePages())
    }

    @Test
    fun `a new list surface rejects wrong types and out-of-range spacing`() {
        assertThat(rejected(document(pages = """{"albumTracks":[]}""")).firstMessage)
            .isEqualTo("pages.albumTracks: expected object, got array")

        assertThat(
            rejected(
                document(
                    pages = """{"artistAlbums":{"spacingDp":{"portrait":-0.5,"landscape":8}}}""",
                ),
            ).firstMessage,
        ).isEqualTo("pages.artistAlbums.spacingDp.portrait: value -0.5 is out of range 0.0..64.0")

        assertThat(
            rejected(
                document(
                    pages = """{"genreSongs":{"spacingDp":{"portrait":8,"landscape":65}}}""",
                ),
            ).firstMessage,
        ).isEqualTo("pages.genreSongs.spacingDp.landscape: value 65.0 is out of range 0.0..64.0")

        assertThat(
            rejected(
                document(
                    pages = """{"playlistTracks":{"columns":{"portrait":13,"landscape":5}}}""",
                ),
            ).firstMessage,
        ).isEqualTo("pages.playlistTracks.columns.portrait: value 13 is out of range 1..12")

        assertThat(
            rejected(
                document(pages = """{"artistSongs":{"spacingDp":{"portrait":8}}}"""),
            ).firstMessage,
        ).isEqualTo("pages.artistSongs.spacingDp.landscape: required field is missing")
    }

    @Test
    fun `header thumbnail tokens and booleans reject at exact paths`() {
        assertThat(
            rejected(
                document(pages = """{"headerThumbnails":{"album":"OVAL"}}"""),
            ).firstMessage,
        ).isEqualTo(
            "pages.headerThumbnails.album: unknown value 'OVAL'; expected one of SQUARE, ROUNDED, CIRCLE, HIDDEN",
        )
        assertThat(
            rejected(
                document(pages = """{"headerThumbnails":{"genre":7}}"""),
            ).firstMessage,
        ).isEqualTo("pages.headerThumbnails.genre: expected string, got number")
        assertThat(
            rejected(
                document(pages = """{"headerThumbnails":[]}"""),
            ).firstMessage,
        ).isEqualTo("pages.headerThumbnails: expected object, got array")
        assertThat(
            rejected(
                document(pages = """{"collapsed":{"artistAlbums":"yes"}}"""),
            ).firstMessage,
        ).isEqualTo("pages.collapsed.artistAlbums: expected boolean, got string")
        assertThat(
            rejected(
                document(pages = """{"chrome":{"showItemCount":0}}"""),
            ).firstMessage,
        ).isEqualTo("pages.chrome.showItemCount: expected boolean, got number")
        assertThat(
            rejected(
                document(pages = """{"metadata":{"songInfo":"CODEC"}}"""),
            ).firstMessage,
        ).isEqualTo("pages.metadata.songInfo: expected array, got string")
    }

    @Test
    fun `song info rejects unknown tokens, duplicates and more than two fields`() {
        assertThat(
            rejected(
                document(pages = """{"metadata":{"songInfo":["CODEC","TRACK_GAIN"]}}"""),
            ).firstMessage,
        ).isEqualTo(
            "pages.metadata.songInfo[1]: unknown value 'TRACK_GAIN'; expected one of " +
                "CODEC, BITRATE, SAMPLE_RATE, FILE_FORMAT, YEAR, GENRE, PLAY_COUNT, LAST_PLAYED",
        )
        assertThat(
            rejected(
                document(pages = """{"metadata":{"songInfo":[7]}}"""),
            ).firstMessage,
        ).isEqualTo("pages.metadata.songInfo[0]: expected string, got number")
        assertThat(
            rejected(
                document(pages = """{"metadata":{"songInfo":["CODEC","YEAR","CODEC"]}}"""),
            ).errors.map { it.message },
        ).containsExactly(
            "pages.metadata.songInfo: value 3 is out of range 0..2",
            "pages.metadata.songInfo[2]: duplicate row info field 'CODEC'; each field appears at most once (first at [0])",
        ).inOrder()
        assertThat(
            rejected(
                document(pages = """{"metadata":{"songInfo":["YEAR","YEAR"]}}"""),
            ).firstMessage,
        ).isEqualTo(
            "pages.metadata.songInfo[1]: duplicate row info field 'YEAR'; each field appears at most once (first at [0])",
        )
    }

    @Test
    fun `empty song info round-trips through the writer`() {
        val document = StyleDocument(id = "style-id", name = "Style name")

        val text = written(document)

        assertThat(text).contains("\"songInfo\": []")
        val decoded = StyleDecoder.decode(text) as StyleDecodeResult.Decoded
        assertThat(decoded.document).isEqualTo(document)
        assertThat(decoded.warnings).isEmpty()
    }

    @Test
    fun `the writer fixes the pages key order and nested object order`() {
        val text = written(StyleDocument(id = "id", name = "name"))
        val pagesBlock = text.substring(text.indexOf("\"pages\": {"), text.indexOf("\"nowPlaying\": {"))
        val pagesKeys = pagesBlock.lines().filter { it.startsWith("    \"") }.map(::keyOf)

        assertThat(pagesKeys).containsExactly(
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
        ).inOrder()
        val headerKeys = pagesBlock.substring(
            pagesBlock.indexOf("\"headerThumbnails\": {"),
            pagesBlock.indexOf("\"collapsed\": {"),
        ).lines().filter { it.startsWith("      \"") }.map(::keyOf)
        assertThat(headerKeys).containsExactly("album", "artist", "genre", "playlist").inOrder()
    }

    @Test
    fun `the writer rejects an in-memory song info list the decoder would reject`() {
        val duplicate = StyleDocument(id = "id", name = "name").copy(
            pages = StylePages(
                metadata = StyleRowMetadata(
                    songInfo = listOf(RowInfoField.CODEC, RowInfoField.CODEC),
                ),
            ),
        )
        val duplicateFailure = StyleWriter.write(duplicate) as StyleWriteResult.Failed
        assertThat(duplicateFailure.firstMessage).isEqualTo(
            "pages.metadata.songInfo[1]: duplicate row info field 'CODEC'; each field appears at most once (first at [0])",
        )

        val oversized = StyleDocument(id = "id", name = "name").copy(
            pages = StylePages(
                metadata = StyleRowMetadata(
                    songInfo = listOf(
                        RowInfoField.CODEC,
                        RowInfoField.BITRATE,
                        RowInfoField.YEAR,
                    ),
                ),
            ),
        )
        val oversizedFailure = StyleWriter.write(oversized) as StyleWriteResult.Failed
        assertThat(oversizedFailure.firstMessage)
            .isEqualTo("pages.metadata.songInfo: value 3 is out of range 0..2")
    }

    @Test
    fun `library normalization is idempotent and keeps unknown keys out`() {
        val loose = """
            {
              "name": "Loose library",
              "schemaVersion": 4,
              "id": "style-loose",
              "pages": {
                "headerThumbnails": {"playlist": "CIRCLE", "album": "SQUARE", "trailing": true},
                "albumTracks": {
                  "spacingDp": {"landscape": 9, "portrait": 3},
                  "columns": {"landscape": 4, "portrait": 2}
                },
                "metadata": {"songInfo": ["YEAR", "GENRE"]},
                "chrome": {"showItemCount": false},
                "collapsed": {"artistSongs": true, "artistAlbums": false}
              },
              "nowPlaying": {},
              "navigation": {},
              "home": {},
              "app": {}
            }
        """.trimIndent()

        val once = when (val result = StyleNormalizer.normalize(loose)) {
            is StyleWriteResult.Written -> result.text
            is StyleWriteResult.Failed ->
                throw AssertionError("expected normalized text, got ${result.errors.map { it.message }}")
        }
        val twice = when (val result = StyleNormalizer.normalize(once)) {
            is StyleWriteResult.Written -> result.text
            is StyleWriteResult.Failed ->
                throw AssertionError("expected normalized text, got ${result.errors.map { it.message }}")
        }

        assertThat(twice).isEqualTo(once)
        assertThat(once).doesNotContain("trailing")
        assertThat(once).contains("\"songInfo\": [")
        assertThat(once).contains("\"YEAR\"")
        assertThat(once).contains("\"GENRE\"")
        val decoded = StyleDecoder.decode(once) as StyleDecodeResult.Decoded
        assertThat(decoded.warnings).isEmpty()
        assertThat(decoded.document.pages.metadata.songInfo)
            .containsExactly(RowInfoField.YEAR, RowInfoField.GENRE)
            .inOrder()
        assertThat(decoded.document.pages.albumTracks.spacingDp)
            .isEqualTo(OrientationPair(portrait = 3f, landscape = 9f))
        assertThat(decoded.document.pages.headerThumbnails).isEqualTo(
            StyleHeaderThumbnails(
                album = HeaderThumbnailStyle.SQUARE,
                artist = HeaderThumbnailStyle.ROUNDED,
                genre = HeaderThumbnailStyle.ROUNDED,
                playlist = HeaderThumbnailStyle.CIRCLE,
            ),
        )
    }
}
