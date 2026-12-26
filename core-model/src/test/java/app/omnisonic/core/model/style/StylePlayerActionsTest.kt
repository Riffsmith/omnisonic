package app.omnisonic.core.model.style

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class StylePlayerActionsTest {

    private fun document(buttons: String): String =
        """{"schemaVersion":4,"id":"style-id","name":"Style name","app":{},"home":{},"pages":{},"nowPlaying":{"compact":{"buttons":[$buttons]}},"navigation":{}}"""

    private fun rejected(json: String): StyleDecodeResult.Rejected =
        StyleDecoder.decode(json) as StyleDecodeResult.Rejected

    @Test
    fun `the registry covers exactly the D-89 action set`() {
        assertThat(PlayerActionRegistry.SUPPORTED_ACTIONS).containsExactly(
            PlayerAction.NONE,
            PlayerAction.PLAY_PAUSE,
            PlayerAction.PREVIOUS,
            PlayerAction.NEXT,
            PlayerAction.SHUFFLE,
            PlayerAction.REPEAT,
            PlayerAction.SEEK_BACK_10,
            PlayerAction.SEEK_FORWARD_10,
            PlayerAction.OPEN_QUEUE,
            PlayerAction.OPEN_LYRICS,
            PlayerAction.STOP,
        ).inOrder()
        assertThat(PlayerAction.entries.toSet() - PlayerActionRegistry.SUPPORTED_ACTIONS)
            .containsExactly(PlayerAction.FAVORITE, PlayerAction.SLEEP_TIMER)
    }

    @Test
    fun `a decodable but unsupported action fails semantic validation with its indexed path`() {
        val result = rejected(document("""{"action":"PLAY_PAUSE"},{"action":"FAVORITE"}"""))

        assertThat(result.errors).hasSize(1)
        assertThat(result.firstMessage).isEqualTo(
            "nowPlaying.compact.buttons[1].action: action 'FAVORITE' is not supported (D-89)",
        )
    }

    @Test
    fun `an unsupported action cannot be persisted through the writer`() {
        val invalid = StyleDocument(id = "style-id", name = "Style name").copy(
            nowPlaying = StyleNowPlaying(
                compact = StyleCompactPlayer(
                    buttons = listOf(
                        StyleControlButton(PlayerAction.PLAY_PAUSE),
                        StyleControlButton(PlayerAction.SLEEP_TIMER),
                    ),
                ),
            ),
        )

        val result = StyleWriter.write(invalid)

        assertThat(result).isInstanceOf(StyleWriteResult.Failed::class.java)
        assertThat((result as StyleWriteResult.Failed).firstMessage).isEqualTo(
            "nowPlaying.compact.buttons[1].action: action 'SLEEP_TIMER' is not supported (D-89)",
        )
    }

    @Test
    fun `a duplicate non-NONE action rejects with its indexed path`() {
        val result = rejected(
            document("""{"action":"NEXT"},{"action":"PLAY_PAUSE"},{"action":"NEXT"}"""),
        )

        assertThat(result.errors).hasSize(1)
        assertThat(result.firstMessage).isEqualTo(
            "nowPlaying.compact.buttons[2].action: duplicate action 'NEXT'; " +
                "each non-NONE action appears at most once (first at [0])",
        )
    }

    @Test
    fun `repeated NONE slots are valid and preserve their order`() {
        val result = StyleDecoder.decode(
            document("""{"action":"NONE"},{"action":"PLAY_PAUSE"},{"action":"NONE"}"""),
        )

        assertThat(result).isInstanceOf(StyleDecodeResult.Decoded::class.java)
        val decoded = result as StyleDecodeResult.Decoded
        assertThat(decoded.document.nowPlaying.compact.buttons.map { it.action }).containsExactly(
            PlayerAction.NONE,
            PlayerAction.PLAY_PAUSE,
            PlayerAction.NONE,
        ).inOrder()
        assertThat(decoded.warnings).isEmpty()
    }
}
