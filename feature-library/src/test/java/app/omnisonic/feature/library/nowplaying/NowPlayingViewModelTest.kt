package app.omnisonic.feature.library.nowplaying

import app.omnisonic.feature.library.FakePlaybackController
import app.omnisonic.feature.library.entry
import app.omnisonic.playback.api.controller.PlayerCoreState
import app.omnisonic.playback.api.queue.QueueState
import app.omnisonic.playback.api.queue.RepeatMode
import app.omnisonic.playback.api.queue.ShuffleState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NowPlayingViewModelTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `maps the playing entry from player and queue state`() {
        val controller = FakePlaybackController()
        controller.player.value = PlayerCoreState(
            current = entry(1, title = "Night Ride"),
            isPlaying = true,
            positionMs = 30_000,
            durationMs = 200_000,
        )
        controller.queue.value = QueueState(
            entries = listOf(entry(1)),
            shuffle = ShuffleState(order = listOf(0), seed = 7),
            repeatMode = RepeatMode.ALL,
        )

        val state = NowPlayingViewModel(controller).state.value

        assertThat(state.isEmpty).isFalse()
        assertThat(state.entry?.title).isEqualTo("Night Ride")
        assertThat(state.entry?.artistName).isEqualTo("Artist 1")
        assertThat(state.entry?.cover?.imageId).isEqualTo("cover-1")
        assertThat(state.isPlaying).isTrue()
        assertThat(state.positionMs).isEqualTo(30_000L)
        assertThat(state.durationMs).isEqualTo(200_000L)
        assertThat(state.shuffleEnabled).isTrue()
        assertThat(state.repeatMode).isEqualTo(RepeatMode.ALL)
        assertThat(state.progress).isWithin(0.001f).of(0.15f)
    }

    @Test
    fun `empty state when nothing is queued`() {
        val state = NowPlayingViewModel(FakePlaybackController()).state.value

        assertThat(state.isEmpty).isTrue()
        assertThat(state.progress).isEqualTo(0f)
    }

    @Test
    fun `queue changes flow into the state`() {
        val controller = FakePlaybackController()
        val viewModel = NowPlayingViewModel(controller)
        assertThat(viewModel.state.value.isEmpty).isTrue()

        controller.player.value = PlayerCoreState(current = entry(2), isPlaying = false)
        controller.queue.value = QueueState(entries = listOf(entry(2)))

        assertThat(viewModel.state.value.entry?.queueItemId).isEqualTo(2L)
        assertThat(viewModel.state.value.isPlaying).isFalse()
    }

    @Test
    fun `toggle play pause dispatches the controller toggle`() {
        val controller = FakePlaybackController()
        val viewModel = NowPlayingViewModel(controller)

        viewModel.togglePlayPause()

        assertThat(controller.playOrPauseCalls).hasSize(1)
    }

    @Test
    fun `transport buttons dispatch next and previous`() {
        val controller = FakePlaybackController()
        val viewModel = NowPlayingViewModel(controller)

        viewModel.next()
        viewModel.previous()

        assertThat(controller.nextCalls).hasSize(1)
        assertThat(controller.previousCalls).hasSize(1)
    }

    @Test
    fun `shuffle toggles against the current queue state`() {
        val controller = FakePlaybackController()
        val viewModel = NowPlayingViewModel(controller)

        viewModel.toggleShuffle()
        assertThat(controller.shuffleCalls).containsExactly(true)

        controller.queue.value = QueueState(shuffle = ShuffleState(order = listOf(0), seed = 1))
        viewModel.toggleShuffle()
        assertThat(controller.shuffleCalls).containsExactly(true, false).inOrder()
    }

    @Test
    fun `repeat cycles off all one off`() {
        val controller = FakePlaybackController()
        val viewModel = NowPlayingViewModel(controller)

        viewModel.cycleRepeat()
        controller.queue.value = QueueState(repeatMode = RepeatMode.ALL)
        viewModel.cycleRepeat()
        controller.queue.value = QueueState(repeatMode = RepeatMode.ONE)
        viewModel.cycleRepeat()

        assertThat(controller.repeatCalls)
            .containsExactly(RepeatMode.ALL, RepeatMode.ONE, RepeatMode.OFF)
            .inOrder()
    }

    @Test
    fun `seek clamps to the known duration`() {
        val controller = FakePlaybackController()
        controller.player.value = PlayerCoreState(
            current = entry(1),
            durationMs = 200_000,
        )
        val viewModel = NowPlayingViewModel(controller)

        viewModel.seekTo(300_000)
        viewModel.seekTo(-40)

        assertThat(controller.seeks).containsExactly(200_000L, 0L).inOrder()
    }

    @Test
    fun `seek without a duration only floors at zero`() {
        val controller = FakePlaybackController()
        controller.player.value = PlayerCoreState(current = entry(1, durationMs = null))
        val viewModel = NowPlayingViewModel(controller)

        viewModel.seekTo(9_999)

        assertThat(controller.seeks).containsExactly(9_999L)
    }

    @Test
    fun `album title resolves the current entry by its server identity`() {
        val controller = FakePlaybackController()
        val metadata = FakeMetadataSource()
        controller.player.value = PlayerCoreState(current = entry(5), isPlaying = true)
        val viewModel = NowPlayingViewModel(controller, metadata)

        metadata.byIdentity.value = "Neon Sky"

        assertThat(viewModel.albumTitle.value).isEqualTo("Neon Sky")
        assertThat(metadata.identityCalls).containsExactly(1L to "ext-5")
        // T8B-03: the row id is only a convenience and never selects the album.
        assertThat(metadata.songRowCalls).isEmpty()
    }

    @Test
    fun `a stale non-null row id recovers the album through the identity`() {
        val controller = FakePlaybackController()
        val metadata = FakeMetadataSource()
        controller.player.value = PlayerCoreState(current = entry(11), isPlaying = true)
        val viewModel = NowPlayingViewModel(controller, metadata)

        // Row 11 is stale/deleted, but the same server identity exists again.
        metadata.bySongRow.value = null
        metadata.byIdentity.value = "Recovered"

        assertThat(viewModel.albumTitle.value).isEqualTo("Recovered")
        assertThat(metadata.songRowCalls).isEmpty()
    }

    @Test
    fun `a row id owned by another external id cannot leak its album`() {
        val controller = FakePlaybackController()
        val metadata = FakeMetadataSource()
        controller.player.value = PlayerCoreState(
            current = entry(11).copy(providerId = 7, externalId = "song-11"),
        )
        val viewModel = NowPlayingViewModel(controller, metadata)

        // Row 11 now belongs to a different song; identity says nothing.
        metadata.bySongRow.value = "Someone Else's Album"
        metadata.byIdentity.value = null

        assertThat(viewModel.albumTitle.value).isNull()
        assertThat(metadata.songRowCalls).isEmpty()
    }

    @Test
    fun `album title falls back to the server identity when the entry has no song row id`() {
        val controller = FakePlaybackController()
        val metadata = FakeMetadataSource()
        controller.player.value = PlayerCoreState(current = entry(6, songRowId = null))
        val viewModel = NowPlayingViewModel(controller, metadata)

        metadata.byIdentity.value = "Fallback Album"

        assertThat(viewModel.albumTitle.value).isEqualTo("Fallback Album")
        assertThat(metadata.identityCalls).containsExactly(1L to "ext-6")
        assertThat(metadata.songRowCalls).isEmpty()
    }

    @Test
    fun `album title is null when nothing is playing or the link is missing`() {
        val controller = FakePlaybackController()
        val metadata = FakeMetadataSource()
        val viewModel = NowPlayingViewModel(controller, metadata)
        assertThat(viewModel.albumTitle.value).isNull()

        controller.player.value = PlayerCoreState(current = entry(7))

        assertThat(viewModel.albumTitle.value).isNull()
        assertThat(metadata.identityCalls).containsExactly(1L to "ext-7")
    }

    @Test
    fun `playback position ticks do not restart the album lookup`(): Unit = runTest {
        val controller = FakePlaybackController()
        val metadata = CountingMetadataSource()
        controller.player.value = PlayerCoreState(current = entry(5), positionMs = 0)
        val viewModel = NowPlayingViewModel(controller, metadata)
        advanceUntilIdle()
        assertThat(viewModel.albumTitle.value).isEqualTo("Album ext-5")
        assertThat(metadata.subscriptions).isEqualTo(1)

        controller.player.value = controller.player.value.copy(positionMs = 500)
        advanceUntilIdle()
        controller.player.value = controller.player.value.copy(positionMs = 1_000)
        advanceUntilIdle()

        // T8B-04: the same entry keeps exactly one subscription.
        assertThat(metadata.subscriptions).isEqualTo(1)
        assertThat(metadata.lookups).containsExactly(1L to "ext-5")
    }

    @Test
    fun `an identity change restarts the lookup exactly once`(): Unit = runTest {
        val controller = FakePlaybackController()
        val metadata = CountingMetadataSource()
        controller.player.value = PlayerCoreState(current = entry(5))
        val viewModel = NowPlayingViewModel(controller, metadata)
        advanceUntilIdle()

        controller.player.value = PlayerCoreState(current = entry(6))
        advanceUntilIdle()

        assertThat(metadata.subscriptions).isEqualTo(2)
        assertThat(metadata.lookups).containsExactly(1L to "ext-5", 1L to "ext-6").inOrder()
        assertThat(viewModel.albumTitle.value).isEqualTo("Album ext-6")
    }

    @Test
    fun `a late emission from the previous track cannot overwrite the new album`(): Unit = runTest {
        val controller = FakePlaybackController()
        val metadata = DelayedMetadataSource()
        controller.player.value = PlayerCoreState(current = entry(5))
        val viewModel = NowPlayingViewModel(controller, metadata)
        advanceTimeBy(10)

        controller.player.value = PlayerCoreState(current = entry(6))
        advanceUntilIdle()
        assertThat(viewModel.albumTitle.value).isEqualTo("Album ext-6")

        // The old track's emission arrives well after its subscription died.
        advanceTimeBy(2_000)
        assertThat(viewModel.albumTitle.value).isEqualTo("Album ext-6")
        assertThat(metadata.cancellations).isAtLeast(1)
    }

    @Test
    fun `album title follows the current entry when it changes`() {
        val controller = FakePlaybackController()
        val metadata = FakeMetadataSource()
        controller.player.value = PlayerCoreState(current = entry(5))
        val viewModel = NowPlayingViewModel(controller, metadata)
        metadata.byIdentity.value = "First Album"
        assertThat(viewModel.albumTitle.value).isEqualTo("First Album")

        controller.player.value = PlayerCoreState(current = entry(6, songRowId = null))
        metadata.byIdentity.value = "Second Album"

        assertThat(viewModel.albumTitle.value).isEqualTo("Second Album")
        assertThat(metadata.identityCalls)
            .containsExactly(1L to "ext-5", 1L to "ext-6")
            .inOrder()
    }

    @Test
    fun `the lyrics pane starts on the cover and toggles`() {
        val controller = FakePlaybackController()
        val viewModel = NowPlayingViewModel(controller)

        assertThat(viewModel.pane.value).isEqualTo(NowPlayingPane.COVER)
        assertThat(viewModel.lyrics.value.isEmpty).isTrue()

        viewModel.togglePane()
        assertThat(viewModel.pane.value).isEqualTo(NowPlayingPane.LYRICS)

        viewModel.togglePane()
        assertThat(viewModel.pane.value).isEqualTo(NowPlayingPane.COVER)
    }

    /** Counts identity subscriptions so a restart is measurable, not guessed. */
    private class CountingMetadataSource : NowPlayingMetadataSource {
        var subscriptions = 0
        val lookups = mutableListOf<Pair<Long, String>>()

        override fun albumTitleBySongRow(songRowId: Long): Flow<String?> =
            error("the row id is not an album lookup key (T8B-03)")

        override fun albumTitleByIdentity(providerId: Long, externalId: String): Flow<String?> {
            lookups += providerId to externalId
            return MutableStateFlow("Album $externalId").onStart { subscriptions += 1 }
        }
    }

    /** Per-identity delayed flows: the old track's value arrives last. */
    private class DelayedMetadataSource : NowPlayingMetadataSource {
        var cancellations = 0
        val lookups = mutableListOf<Pair<Long, String>>()

        override fun albumTitleBySongRow(songRowId: Long): Flow<String?> =
            error("the row id is not an album lookup key (T8B-03)")

        override fun albumTitleByIdentity(providerId: Long, externalId: String): Flow<String?> {
            lookups += providerId to externalId
            return flow {
                try {
                    delay(if (externalId == "ext-5") 1_000 else 50)
                    emit("Album $externalId")
                } finally {
                    cancellations += 1
                }
            }
        }
    }

    /**
     * Fails only for the named identities, so one entry's metadata read can
     * fail while the next entry's read still produces an album (T8R-B1).
     */
    private class FailingIdentityMetadataSource(
        private val failing: Set<String>,
        private val emitBeforeFailing: Boolean = false,
    ) : NowPlayingMetadataSource {
        val lookups = mutableListOf<Pair<Long, String>>()

        override fun albumTitleBySongRow(songRowId: Long): Flow<String?> =
            error("the row id is not an album lookup key (T8B-03)")

        override fun albumTitleByIdentity(providerId: Long, externalId: String): Flow<String?> {
            lookups += providerId to externalId
            return flow {
                if (emitBeforeFailing && externalId in failing) emit("Album $externalId")
                if (externalId in failing) throw IllegalStateException("album query failed")
                emit("Album $externalId")
            }
        }
    }

    @Test
    fun `a failing metadata flow leaves the album empty and playback usable`() {
        val controller = FakePlaybackController()
        val metadata = object : NowPlayingMetadataSource {
            override fun albumTitleBySongRow(songRowId: Long): Flow<String?> = flowOf(null)

            override fun albumTitleByIdentity(providerId: Long, externalId: String): Flow<String?> =
                kotlinx.coroutines.flow.flow { throw IllegalStateException("album query failed") }
        }
        controller.player.value = PlayerCoreState(current = entry(7), isPlaying = true)
        val viewModel = NowPlayingViewModel(controller, metadata)

        assertThat(viewModel.albumTitle.value).isNull()
        assertThat(viewModel.state.value.entry?.title).isEqualTo("Track 7")
        assertThat(viewModel.state.value.isPlaying).isTrue()
    }

    @Test
    fun `a failing lookup for the current entry does not disable the next entry`(): Unit = runTest {
        val controller = FakePlaybackController()
        val metadata = FailingIdentityMetadataSource(failing = setOf("ext-5"))
        controller.player.value = PlayerCoreState(current = entry(5), isPlaying = true)
        val viewModel = NowPlayingViewModel(controller, metadata)
        advanceUntilIdle()

        // T8R-B1: the failure contract is per identity, not per flow.
        assertThat(viewModel.albumTitle.value).isNull()
        assertThat(viewModel.state.value.entry?.title).isEqualTo("Track 5")
        assertThat(viewModel.state.value.isPlaying).isTrue()

        controller.player.value = PlayerCoreState(current = entry(6), isPlaying = true)
        advanceUntilIdle()

        assertThat(viewModel.albumTitle.value).isEqualTo("Album ext-6")
        assertThat(metadata.lookups)
            .containsExactly(1L to "ext-5", 1L to "ext-6")
            .inOrder()
    }

    @Test
    fun `an entry that emits then fails leaves empty and the next entry still resolves`(): Unit =
        runTest {
            val controller = FakePlaybackController()
            val metadata = FailingIdentityMetadataSource(
                failing = setOf("ext-5"),
                emitBeforeFailing = true,
            )
            controller.player.value = PlayerCoreState(current = entry(5), isPlaying = true)
            val viewModel = NowPlayingViewModel(controller, metadata)
            advanceUntilIdle()

            // The value the failing read produced is discarded, not shown.
            assertThat(viewModel.albumTitle.value).isNull()

            controller.player.value = PlayerCoreState(current = entry(6), isPlaying = true)
            advanceUntilIdle()

            assertThat(viewModel.albumTitle.value).isEqualTo("Album ext-6")
            assertThat(metadata.lookups)
                .containsExactly(1L to "ext-5", 1L to "ext-6")
                .inOrder()
        }

    @Test
    fun `cancelling the previous entry's delayed lookup still lets the next emit`(): Unit = runTest {
        val controller = FakePlaybackController()
        val metadata = DelayedMetadataSource()
        controller.player.value = PlayerCoreState(current = entry(5))
        val viewModel = NowPlayingViewModel(controller, metadata)
        advanceTimeBy(10)

        controller.player.value = PlayerCoreState(current = entry(6))
        advanceUntilIdle()

        // The old track's child flow is cancelled, which must not look like a
        // failure that ends the outer player/queue pipeline.
        assertThat(viewModel.albumTitle.value).isEqualTo("Album ext-6")
        assertThat(metadata.lookups).containsExactly(1L to "ext-5", 1L to "ext-6").inOrder()
    }

    private class FakeMetadataSource : NowPlayingMetadataSource {
        val bySongRow = MutableStateFlow<String?>(null)
        val byIdentity = MutableStateFlow<String?>(null)
        val songRowCalls = mutableListOf<Long>()
        val identityCalls = mutableListOf<Pair<Long, String>>()

        override fun albumTitleBySongRow(songRowId: Long): Flow<String?> {
            songRowCalls += songRowId
            return bySongRow
        }

        override fun albumTitleByIdentity(providerId: Long, externalId: String): Flow<String?> {
            identityCalls += providerId to externalId
            return byIdentity
        }
    }
}
