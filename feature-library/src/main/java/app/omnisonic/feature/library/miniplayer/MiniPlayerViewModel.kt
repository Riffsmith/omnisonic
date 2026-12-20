package app.omnisonic.feature.library.miniplayer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.omnisonic.feature.library.nowplaying.NowPlayingMetadataSource
import app.omnisonic.feature.library.nowplaying.currentEntryAlbum
import app.omnisonic.playback.api.controller.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Mini-player state and commands (UI_SPEC.md §3.10). Shell-hoisted so the bar
 * survives tab and detail navigation; commands go through [PlaybackController]
 * so the bar never sees engine or session types.
 */
@HiltViewModel
class MiniPlayerViewModel @Inject constructor(
    private val controller: PlaybackController,
    private val metadata: NowPlayingMetadataSource = NowPlayingMetadataSource.NONE,
) : ViewModel() {

    val state: StateFlow<MiniPlayerUiState> = combine(
        controller.playerState,
        controller.queueState,
    ) { player, queue -> MiniPlayerUiState.from(player, queue) }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            MiniPlayerUiState.from(controller.playerState.value, controller.queueState.value),
        )

    /**
     * TODO 8b T8B-02: the same current-entry album flow the expanded player
     * uses, so compact templates can render `%album%` instead of always null.
     */
    val albumTitle: StateFlow<String?> = currentEntryAlbum(
        metadata,
        controller.playerState,
        controller.queueState,
    ).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun togglePlayPause() = controller.playOrPause()

    fun previous() = controller.skipPrevious()

    fun next() = controller.skipNext()
}
