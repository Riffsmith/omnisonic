package app.omnisonic.core.model.style

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * TODO 8a: ordered now-playing blocks with stable kind keys, the F-19 strict
 * rejection contract (duplicate kinds and unknown kinds reject with indexed
 * paths, no warn-and-drop) and the D-90 essential-control invariant, plus the
 * fixed top bar and the writer round-trip.
 */
class StyleNowPlayingBlocksTest {

    private fun document(nowPlaying: String): String =
        """{"schemaVersion":4,"id":"style-id","name":"Style name","app":{},"home":{},"pages":{},"nowPlaying":$nowPlaying,"navigation":{}}"""

    private fun rejected(json: String): StyleDecodeResult.Rejected =
        when (val result = StyleDecoder.decode(json)) {
            is StyleDecodeResult.Rejected -> result
            is StyleDecodeResult.Decoded -> throw AssertionError("expected a rejection, got ${result.document}")
        }

    private fun accepted(json: String): StyleDecodeResult.Decoded =
        when (val result = StyleDecoder.decode(json)) {
            is StyleDecodeResult.Decoded -> result
            is StyleDecodeResult.Rejected ->
                throw AssertionError("expected a decoded document, got ${result.errors.map { it.message }}")
        }

    private fun written(document: StyleDocument): String =
        when (val result = StyleWriter.write(document)) {
            is StyleWriteResult.Written -> result.text
            is StyleWriteResult.Failed -> throw AssertionError("expected text, got ${result.errors.map { it.message }}")
        }

    @Test
    fun `a duplicate block kind rejects with its indexed path`() {
        val rejected = rejected(
            document(
                """{"compact":{"blocks":[
                    {"kind":"ARTWORK"},{"kind":"TITLE"},{"kind":"SUBTITLE"},{"kind":"TITLE"},{"kind":"CONTROLS"}
                ]}}""",
            ),
        )

        assertThat(rejected.errors).hasSize(1)
        assertThat(rejected.firstMessage).isEqualTo(
            "nowPlaying.compact.blocks[3]: duplicate block kind 'TITLE'; " +
                "each kind appears at most once (first at [1])",
        )
    }

    @Test
    fun `a duplicate block kind in an expanded orientation rejects with its orientation path`() {
        val rejected = rejected(
            document(
                """{"expanded":{
                    "portrait":{},
                    "landscape":{"blocks":[{"kind":"ARTWORK"},{"kind":"CONTROLS"},{"kind":"QUEUE"},{"kind":"QUEUE"}]}
                }}""",
            ),
        )

        assertThat(rejected.errors).hasSize(1)
        assertThat(rejected.firstMessage).startsWith("nowPlaying.expanded.landscape.blocks[3]: duplicate block kind 'QUEUE'")
    }

    @Test
    fun `an unknown block kind rejects with the closed vocabulary`() {
        val rejected = rejected(
            document("""{"compact":{"blocks":[{"kind":"CONTROLS"},{"kind":"VISUALIZER"}]}}"""),
        )

        assertThat(rejected.errors).hasSize(1)
        assertThat(rejected.firstMessage).isEqualTo(
            "nowPlaying.compact.blocks[1].kind: unknown value 'VISUALIZER'; expected one of " +
                "ARTWORK, TITLE, SUBTITLE, PROGRESS, CONTROLS, QUEUE, LYRICS",
        )
    }

    @Test
    fun `a composition without a visible CONTROLS block rejects (D-90)`() {
        val rejected = rejected(
            document("""{"compact":{"blocks":[{"kind":"ARTWORK"},{"kind":"CONTROLS","visible":false}]}}"""),
        )

        assertThat(rejected.errors).hasSize(1)
        assertThat(rejected.firstMessage).isEqualTo(
            "nowPlaying.compact.blocks: requires a visible CONTROLS block so play/pause stays reachable (D-90)",
        )
    }

    @Test
    fun `a visible CONTROLS block without a PLAY_PAUSE slot rejects (D-90)`() {
        val rejected = rejected(
            document(
                """{"compact":{
                    "blocks":[{"kind":"CONTROLS"}],
                    "buttons":[{"action":"PREVIOUS"},{"action":"NEXT"}]
                }}""",
            ),
        )

        assertThat(rejected.errors).hasSize(1)
        assertThat(rejected.firstMessage).isEqualTo(
            "nowPlaying.compact.buttons: requires a PLAY_PAUSE slot in the visible CONTROLS block (D-90)",
        )
    }

    @Test
    fun `each expanded orientation is validated independently (D-90)`() {
        val rejected = rejected(
            document(
                """{"expanded":{"portrait":{},"landscape":{"blocks":[{"kind":"ARTWORK"}]}}}""",
            ),
        )

        assertThat(rejected.errors).hasSize(1)
        assertThat(rejected.firstMessage).startsWith("nowPlaying.expanded.landscape.blocks:")
    }

    @Test
    fun `the expanded top bar decodes independently of the TITLE and SUBTITLE text`() {
        val decoded = accepted(
            document(
                """{"expanded":{"portrait":{
                    "text":{"title":{"template":"%artist%"}},
                    "topBar":{"text":{"title":{"template":"%album%","maxLines":2}}}
                },"landscape":{}}}""",
            ),
        )

        val portrait = decoded.document.nowPlaying.expanded.portrait
        assertThat(portrait.text.title.template).isEqualTo("%artist%")
        assertThat(portrait.topBar.text.title).isEqualTo(
            StyleTextBlock(template = "%album%", alignment = TextAlignment.START, maxLines = 2),
        )
        assertThat(portrait.topBar.text.subtitle).isEqualTo(StyleTextBlock(template = "%artist%"))
        assertThat(decoded.warnings).isEmpty()
    }

    @Test
    fun `a stored custom compact top bar is dropped on decode so the style stays usable`() {
        // T8A-02 migration: an older saved style may carry a custom compact
        // topBar; dropping it keeps the rest of the document usable.
        val decoded = accepted(
            document(
                """{"compact":{
                    "topBar":{"text":{"title":{"template":"%album%"}}}
                }}""",
            ),
        )

        assertThat(decoded.document.nowPlaying.compact.topBar).isEqualTo(StyleTopBar())
        assertThat(decoded.warnings).isEmpty()

        val text = written(decoded.document)
        val compact = text.substringAfter("\"compact\": {").substringBefore("\"expanded\"")
        assertThat(compact).doesNotContain("%album%")
        assertThat(accepted(text).document).isEqualTo(decoded.document)
    }

    @Test
    fun `an in-memory compact top bar with its own text rejects before it can be written`() {
        val failedWrite = StyleWriter.write(
            StyleDocument(id = "compact-top-bar", name = "Compact top bar").copy(
                nowPlaying = StyleNowPlaying(
                    compact = StyleCompactPlayer(
                        topBar = StyleTopBar(
                            text = StyleTextBlocks(
                                title = StyleTextBlock(template = "%album%"),
                            ),
                        ),
                    ),
                ),
            ),
        )

        val failed = failedWrite as? StyleWriteResult.Failed
            ?: throw AssertionError("expected a failure, got $failedWrite")
        assertThat(failed.errors).hasSize(1)
        assertThat(failed.firstMessage).isEqualTo(
            "nowPlaying.compact.topBar: the compact player has no independent fixed top bar; " +
                "edit the compact text blocks instead",
        )
    }

    @Test
    fun `compact QUEUE and LYRICS blocks reject because there is no secondary row`() {
        // T8A-03: the mini player never painted their resolved actions.
        val queue = rejected(
            document("""{"compact":{"blocks":[{"kind":"CONTROLS"},{"kind":"QUEUE"}]}}"""),
        )
        assertThat(queue.firstMessage).isEqualTo(
            "nowPlaying.compact.blocks: block kind 'QUEUE' is not supported in the compact " +
                "player; it has no secondary action row",
        )

        val lyrics = rejected(
            document("""{"compact":{"blocks":[{"kind":"CONTROLS"},{"kind":"LYRICS"}]}}"""),
        )
        assertThat(lyrics.firstMessage).isEqualTo(
            "nowPlaying.compact.blocks: block kind 'LYRICS' is not supported in the compact " +
                "player; it has no secondary action row",
        )
    }

    @Test
    fun `a reordered block list and custom top bar round-trip through the writer`() {
        val document = StyleDocument(id = "reordered", name = "Reordered").copy(
            nowPlaying = StyleNowPlaying(
                compact = StyleCompactPlayer(
                    blocks = listOf(
                        NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                        NowPlayingBlock(NowPlayingBlockKind.PROGRESS),
                        NowPlayingBlock(NowPlayingBlockKind.ARTWORK, visible = false),
                        NowPlayingBlock(NowPlayingBlockKind.TITLE),
                        NowPlayingBlock(NowPlayingBlockKind.SUBTITLE),
                    ),
                ),
                expanded = OrientationPair(
                    portrait = StyleExpandedPlayer(
                        blocks = listOf(
                            NowPlayingBlock(NowPlayingBlockKind.QUEUE),
                            NowPlayingBlock(NowPlayingBlockKind.LYRICS),
                            NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                            NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                            NowPlayingBlock(NowPlayingBlockKind.TITLE),
                            NowPlayingBlock(NowPlayingBlockKind.SUBTITLE),
                            NowPlayingBlock(NowPlayingBlockKind.PROGRESS),
                        ),
                        topBar = StyleTopBar(
                            text = StyleTextBlocks(title = StyleTextBlock(template = "%album%")),
                        ),
                    ),
                    landscape = StyleExpandedPlayer(),
                ),
            ),
        )

        val text = written(document)
        val decoded = accepted(text)

        assertThat(decoded.document).isEqualTo(document)
        assertThat(decoded.warnings).isEmpty()
        assertThat(written(decoded.document)).isEqualTo(text)
        val compactBlocks = text.substringAfter("\"compact\": {").substringBefore("\"buttons\"")
        assertThat(compactBlocks.indexOf("\"CONTROLS\"")).isLessThan(compactBlocks.indexOf("\"ARTWORK\""))
        val portrait = text.substringAfter("\"portrait\": {").substringBefore("\"landscape\"")
        assertThat(portrait.indexOf("\"QUEUE\"")).isLessThan(portrait.indexOf("\"CONTROLS\""))
        assertThat(portrait).contains("\"template\": \"%album%\"")
    }

    @Test
    fun `the writer rejects a D-90-invalid or duplicate document as a whole`() {
        val noControls = StyleDocument(id = "id", name = "name").copy(
            nowPlaying = StyleNowPlaying(
                compact = StyleCompactPlayer(blocks = listOf(NowPlayingBlock(NowPlayingBlockKind.ARTWORK))),
            ),
        )
        val failedNoControls = when (val result = StyleWriter.write(noControls)) {
            is StyleWriteResult.Failed -> result
            is StyleWriteResult.Written -> throw AssertionError("expected a failure, got:\n${result.text}")
        }
        assertThat(failedNoControls.firstMessage).isEqualTo(
            "nowPlaying.compact.blocks: requires a visible CONTROLS block so play/pause stays reachable (D-90)",
        )

        val duplicate = StyleDocument(id = "id", name = "name").copy(
            nowPlaying = StyleNowPlaying(
                compact = StyleCompactPlayer(
                    blocks = listOf(
                        NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                        NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                    ),
                ),
            ),
        )
        val failedDuplicate = when (val result = StyleWriter.write(duplicate)) {
            is StyleWriteResult.Failed -> result
            is StyleWriteResult.Written -> throw AssertionError("expected a failure, got:\n${result.text}")
        }
        assertThat(failedDuplicate.firstMessage).startsWith(
            "nowPlaying.compact.blocks[1]: duplicate block kind 'CONTROLS'",
        )
    }
}
