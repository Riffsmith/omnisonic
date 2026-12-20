package app.omnisonic.feature.library.nowplaying

import app.omnisonic.core.data.repository.SongRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * TODO 8b (F-21): read-only album metadata for the current queue entry. The
 * `%album%` template value comes from the song→album link keyed by song row id
 * or by (providerId, externalId) — never from a queue entry's
 * [app.omnisonic.playback.api.queue.PlaybackQueueEntry.albumExternalId], which
 * is often unpopulated. Decouples [NowPlayingViewModel] from Room so plain
 * JVM tests can fake the flows; [NONE] keeps old call sites source-compatible.
 */
interface NowPlayingMetadataSource {

    fun albumTitleBySongRow(songRowId: Long): Flow<String?>

    fun albumTitleByIdentity(providerId: Long, externalId: String): Flow<String?>

    companion object {
        val NONE: NowPlayingMetadataSource = object : NowPlayingMetadataSource {
            override fun albumTitleBySongRow(songRowId: Long): Flow<String?> = flowOf(null)

            override fun albumTitleByIdentity(providerId: Long, externalId: String): Flow<String?> =
                flowOf(null)
        }
    }
}

/** Production [NowPlayingMetadataSource] over [SongRepository]'s song→album link. */
@Singleton
class RepositoryNowPlayingMetadataSource @Inject constructor(
    private val songRepository: SongRepository,
) : NowPlayingMetadataSource {

    override fun albumTitleBySongRow(songRowId: Long): Flow<String?> =
        songRepository.observeAlbumTitleBySongRow(songRowId)

    override fun albumTitleByIdentity(providerId: Long, externalId: String): Flow<String?> =
        songRepository.observeAlbumTitleByIdentity(providerId, externalId)
}
