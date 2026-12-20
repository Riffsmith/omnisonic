package app.omnisonic.feature.library.nowplaying

import app.omnisonic.playback.api.controller.PlayerCoreState
import app.omnisonic.playback.api.queue.QueueState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * The one current-entry album pipeline shared by the expanded and compact
 * surfaces (TODO 8b). The queue's server identity `(providerId, externalId)` is
 * authoritative: a persisted `songRowId` is only a convenience that can go stale
 * or be reused, so it never selects the album (T8B-03). Emissions are keyed by
 * that identity, so playback-position ticks on the same entry cannot restart
 * the lookup (T8B-04); a missing entry or a missing song/album link emits null
 * and templates render it empty.
 */
internal data class AlbumLookup(
    val providerId: Long,
    val externalId: String,
)

internal fun currentEntryAlbum(
    metadata: NowPlayingMetadataSource,
    playerState: Flow<PlayerCoreState>,
    queueState: Flow<QueueState>,
): Flow<String?> = combine(playerState, queueState) { player, queue ->
    player.current ?: queue.currentEntry
}
    .map { entry -> entry?.let { AlbumLookup(it.providerId, it.externalId) } }
    .distinctUntilChanged()
    .flatMapLatest { lookup ->
        if (lookup == null) {
            flowOf(null)
        } else {
            // Failure contract (T8B-C02/T8R-B1): the failure belongs to this one
            // identity's lookup, so it empties this entry's album without
            // completing the outer player/queue pipeline; the next entry must
            // still resolve.
            metadata.albumTitleByIdentity(lookup.providerId, lookup.externalId)
                .catch { emit(null) }
        }
    }
    // Last-resort guard for the shared player/queue flows themselves (they are
    // not per identity); a metadata failure never reaches this catch.
    .catch { emit(null) }
