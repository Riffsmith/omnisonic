package app.omnisonic.shell

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import app.omnisonic.core.data.db.OmnisonicDatabase
import app.omnisonic.core.data.db.OmnisonicDatabaseFactory
import app.omnisonic.core.data.db.entity.AlbumEntity
import app.omnisonic.core.data.db.entity.SongEntity
import app.omnisonic.core.data.repository.SongRepository
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleExpandedPlayer
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.core.model.style.StyleTextBlock
import app.omnisonic.core.model.style.StyleTextBlocks
import app.omnisonic.feature.library.nowplaying.NowPlayingViewModel
import app.omnisonic.feature.library.nowplaying.RepositoryNowPlayingMetadataSource
import app.omnisonic.feature.library.ui.NowPlayingRoute
import app.omnisonic.playback.api.controller.PlayerCoreState
import app.omnisonic.playback.api.queue.PlaybackQueueEntry
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.StyleTokenResolver
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TODO 8b residual coverage: one real database → production metadata source →
 * `NowPlayingViewModel` → rendered `Text` path for the album identity. The song
 * rows carry a linked album, the queue entry carries only the server identity,
 * and the resolved `%album%` subtitle is asserted on screen; changing the
 * current entry must re-resolve from Room without restarting playback.
 *
 * The Hilt graph itself is not instantiated here (no `@HiltAndroidTest`); the
 * metadata source is the same `RepositoryNowPlayingMetadataSource` binding the
 * app module uses, over the production `OmnisonicDatabaseFactory`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class NowPlayingAlbumRoomTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var database: OmnisonicDatabase

    @Before
    fun setUp() {
        database = OmnisonicDatabaseFactory(
            ApplicationProvider.getApplicationContext<Context>(),
        ).openInMemory()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun tokens() = StyleTokenResolver.resolve(
        StyleDocument(
            id = "album-room",
            name = "Album room",
            nowPlaying = StyleNowPlaying(
                expanded = OrientationPair(
                    portrait = StyleExpandedPlayer(
                        text = StyleTextBlocks(subtitle = StyleTextBlock(template = "%album%")),
                    ),
                    landscape = StyleExpandedPlayer(),
                ),
            ),
        ),
    )

    private fun entry(externalId: String, title: String) = PlaybackQueueEntry(
        providerId = 1,
        externalId = externalId,
        queueItemId = 1,
        title = title,
        artistName = "Artist",
        durationMs = 200_000,
    )

    private fun awaitText(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun theLinkedAlbumTitleReachesTheSubtitleAndFollowsTheCurrentEntry() {
        runBlocking {
            val idle = database.albumDao().insertOrIgnore(
                AlbumEntity(providerId = 1, externalId = "al-blue", title = "Blue Lines", updatedAt = 1),
            )
            val mezzanine = database.albumDao().insertOrIgnore(
                AlbumEntity(providerId = 1, externalId = "al-mezz", title = "Mezzanine", updatedAt = 1),
            )
            database.songDao().insertOrIgnore(
                SongEntity(
                    providerId = 1,
                    externalId = "song-harm",
                    albumId = idle,
                    title = "Safe from Harm",
                    updatedAt = 1,
                ),
            )
            database.songDao().insertOrIgnore(
                SongEntity(
                    providerId = 1,
                    externalId = "song-teardrop",
                    albumId = mezzanine,
                    title = "Teardrop",
                    updatedAt = 1,
                ),
            )
        }

        val controller = NoopPlaybackController(
            player = PlayerCoreState(
                current = entry("song-harm", "Safe from Harm"),
                isPlaying = true,
                durationMs = 200_000,
            ),
        )
        val viewModel = NowPlayingViewModel(
            controller,
            RepositoryNowPlayingMetadataSource(SongRepository(database)),
        )

        composeRule.setContent {
            OmnisonicTheme(tokens = tokens()) {
                NowPlayingRoute(
                    viewModel = viewModel,
                    onCollapse = {},
                    onOpenQueue = {},
                    onOpenLibrary = {},
                )
            }
        }
        awaitText("Blue Lines")
        assertThat(composeRule.onAllNodesWithText("Safe from Harm").fetchSemanticsNodes())
            .isNotEmpty()

        // The identity-keyed lookup follows the queue, not a stale row id.
        composeRule.runOnIdle {
            controller.playerStateFlow.value = controller.playerStateFlow.value.copy(
                current = entry("song-teardrop", "Teardrop"),
                durationMs = 200_000,
            )
        }
        awaitText("Mezzanine")
        assertThat(composeRule.onAllNodesWithText("Teardrop").fetchSemanticsNodes()).isNotEmpty()
        assertThat(composeRule.onAllNodesWithText("Blue Lines").fetchSemanticsNodes()).isEmpty()
    }
}
