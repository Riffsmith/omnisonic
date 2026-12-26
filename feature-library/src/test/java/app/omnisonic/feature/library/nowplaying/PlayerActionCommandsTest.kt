package app.omnisonic.feature.library.nowplaying

import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.PlayerActionRegistry
import app.omnisonic.feature.library.FakePlaybackController
import app.omnisonic.feature.library.entry
import app.omnisonic.playback.api.controller.PlayerCoreState
import app.omnisonic.playback.api.queue.QueueState
import app.omnisonic.playback.api.queue.RepeatMode
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * TODO 8c dispatch matrix (D-89): every supported action has one production
 * command, STOP clears the queue, and the unsupported values never dispatch.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerActionCommandsTest {

    private val controller = FakePlaybackController()
    private lateinit var viewModel: NowPlayingViewModel
    private val opened = mutableListOf<String>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        controller.player.value = PlayerCoreState(
            current = entry(1),
            isPlaying = true,
            positionMs = 30_000,
            durationMs = 200_000,
        )
        controller.queue.value = QueueState(entries = listOf(entry(1)), repeatMode = RepeatMode.OFF)
        viewModel = NowPlayingViewModel(controller)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun commands() = PlayerActionCommands(
        viewModel = viewModel,
        openQueue = { opened += "queue" },
        openLyrics = { opened += "lyrics" },
    )

    @Test
    fun `every supported action has a production command`() {
        val commands = commands()
        val seen = mutableSetOf<PlayerAction>()

        for (action in PlayerActionRegistry.SUPPORTED_ACTIONS) {
            commands.dispatch(action)
            seen += action
        }

        assertThat(seen).containsExactlyElementsIn(PlayerActionRegistry.SUPPORTED_ACTIONS)
        // NONE is the empty-slot value: no command may fire for it.
        assertThat(controller.playOrPauseCalls).hasSize(1)
        assertThat(controller.nextCalls).hasSize(1)
        assertThat(controller.previousCalls).hasSize(1)
        assertThat(controller.shuffleCalls).hasSize(1)
        assertThat(controller.repeatCalls).hasSize(1)
        assertThat(controller.seeks).containsExactly(20_000L, 40_000L).inOrder()
        assertThat(opened).containsExactly("queue", "lyrics").inOrder()
        assertThat(controller.stopCalls).hasSize(1)
    }

    @Test
    fun `stop and the seek slots only touch their own command`() {
        commands().dispatch(PlayerAction.STOP)

        assertThat(controller.stopCalls).hasSize(1)
        assertThat(controller.playOrPauseCalls).isEmpty()
        assertThat(controller.seeks).isEmpty()
    }

    @Test
    fun `unsupported actions never dispatch`() {
        val commands = commands()

        for (action in listOf(PlayerAction.FAVORITE, PlayerAction.SLEEP_TIMER)) {
            val error = runCatching { commands.dispatch(action) }.exceptionOrNull()

            assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
            assertThat(error).hasMessageThat().contains("'${action.name}' is not supported (D-89)")
        }
        assertThat(controller.playOrPauseCalls).isEmpty()
        assertThat(controller.nextCalls).isEmpty()
        assertThat(controller.seeks).isEmpty()
        assertThat(controller.stopCalls).isEmpty()
        assertThat(opened).isEmpty()
    }

    @Test
    fun `configured seek amounts feed both seek slots`() {
        val commands = PlayerActionCommands(
            viewModel = viewModel,
            openQueue = {},
            openLyrics = {},
            seekBackMs = 5_000L,
            seekForwardMs = 30_000L,
        )

        commands.dispatch(PlayerAction.SEEK_BACK_10)
        commands.dispatch(PlayerAction.SEEK_FORWARD_10)

        assertThat(controller.seeks).containsExactly(25_000L, 60_000L).inOrder()
    }

    @Test
    fun `seek slots clamp to the known duration and floor at zero`() {
        commands().dispatch(PlayerAction.SEEK_BACK_10)
        controller.player.value = controller.player.value.copy(positionMs = 5_000)
        commands().dispatch(PlayerAction.SEEK_BACK_10)
        controller.player.value = controller.player.value.copy(positionMs = 199_000)
        commands().dispatch(PlayerAction.SEEK_FORWARD_10)

        assertThat(controller.seeks).containsExactly(20_000L, 0L, 200_000L).inOrder()
    }
}
