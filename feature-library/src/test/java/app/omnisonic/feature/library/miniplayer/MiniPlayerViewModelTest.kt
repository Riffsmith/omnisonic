package app.omnisonic.feature.library.miniplayer

import app.omnisonic.feature.library.FakePlaybackController
import app.omnisonic.feature.library.entry
import app.omnisonic.feature.library.nowplaying.NowPlayingMetadataSource
import app.omnisonic.playback.api.controller.PlayerCoreState
import app.omnisonic.playback.api.queue.QueueState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * TODO 8b T8B-02: the compact bar's album comes from the same identity-keyed
 * current-entry pipeline as the expanded player, not from a second lookup.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MiniPlayerViewModelTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `album follows the identity of the playing entry`() {
        val controller = FakePlaybackController()
        val metadata = FakeMetadataSource(mapOf("ext-7" to "Neon Sky", "ext-8" to "Other"))
        controller.player.value = PlayerCoreState(current = entry(7), isPlaying = true)
        controller.queue.value = QueueState(entries = listOf(entry(7)))

        val viewModel = MiniPlayerViewModel(controller, metadata)

        assertThat(viewModel.albumTitle.value).isEqualTo("Neon Sky")

        controller.player.value = PlayerCoreState(current = entry(8), isPlaying = true)
        assertThat(viewModel.albumTitle.value).isEqualTo("Other")
        assertThat(metadata.calls).containsExactly(1L to "ext-7", 1L to "ext-8").inOrder()
    }

    @Test
    fun `a removed album link renders empty`() {
        val controller = FakePlaybackController()
        controller.player.value = PlayerCoreState(current = entry(7))
        val metadata = FakeMetadataSource(mapOf("ext-7" to "Neon Sky"))
        val viewModel = MiniPlayerViewModel(controller, metadata)
        assertThat(viewModel.albumTitle.value).isEqualTo("Neon Sky")

        metadata.albums.getValue("ext-7").value = null

        assertThat(viewModel.albumTitle.value).isNull()
    }

    @Test
    fun `a failing lookup for the current entry does not disable the compact bar`() = runTest {
        val controller = FakePlaybackController()
        val metadata = FailingIdentityMetadataSource(failing = setOf("ext-7"))
        controller.player.value = PlayerCoreState(current = entry(7), isPlaying = true)
        controller.queue.value = QueueState(entries = listOf(entry(7)))

        val viewModel = MiniPlayerViewModel(controller, metadata)
        advanceUntilIdle()
        assertThat(viewModel.albumTitle.value).isNull()
        assertThat(viewModel.state.value.entry?.title).isEqualTo("Track 7")

        controller.player.value = PlayerCoreState(current = entry(8), isPlaying = true)
        advanceUntilIdle()

        // T8R-B1: the compact surface shares the pipeline, so it must recover too.
        assertThat(viewModel.albumTitle.value).isEqualTo("Album ext-8")
        assertThat(metadata.lookups)
            .containsExactly(1L to "ext-7", 1L to "ext-8")
            .inOrder()
    }

    /** Fails only for the named identity, so the next entry can still resolve. */
    private class FailingIdentityMetadataSource(private val failing: Set<String>) :
        NowPlayingMetadataSource {
        val lookups = mutableListOf<Pair<Long, String>>()

        override fun albumTitleBySongRow(songRowId: Long): Flow<String?> =
            error("the compact bar uses the entry identity (T8B-03)")

        override fun albumTitleByIdentity(providerId: Long, externalId: String): Flow<String?> {
            lookups += providerId to externalId
            return flow {
                if (externalId in failing) throw IllegalStateException("album query failed")
                emit("Album $externalId")
            }
        }
    }

    private class FakeMetadataSource(albums: Map<String, String>) : NowPlayingMetadataSource {
        val albums: MutableMap<String, MutableStateFlow<String?>> =
            albums.mapValuesTo(mutableMapOf()) { (_, title) -> MutableStateFlow<String?>(title) }
        val calls = mutableListOf<Pair<Long, String>>()

        override fun albumTitleBySongRow(songRowId: Long): Flow<String?> =
            error("the compact bar uses the entry identity (T8B-03)")

        override fun albumTitleByIdentity(providerId: Long, externalId: String): Flow<String?> {
            calls += providerId to externalId
            return albums.getOrPut(externalId) { MutableStateFlow(null) }
        }
    }
}
