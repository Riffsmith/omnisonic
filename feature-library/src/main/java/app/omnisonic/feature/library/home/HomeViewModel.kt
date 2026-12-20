package app.omnisonic.feature.library.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.omnisonic.core.data.db.HomeAlbumRow
import app.omnisonic.core.data.db.HomeSongRow
import app.omnisonic.core.data.home.HomeReadAdapter
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * Home read model (D-99/D-111): composes the ordered, hideable section list
 * from [HomeCompositionSource] with the rows from [HomeRowsSource] into one
 * [HomeFeedState]. Section order is the document's order, so a reorder applies
 * live; a hidden section is never read and is reported as
 * [HomeSection.Hidden].
 *
 * Three states stay distinct: a document with no section at all is
 * [HomeFeedState.Empty] ("nothing configured"), a document whose entries are
 * all hidden is [HomeFeedState.AllHidden], and visible sections with no rows
 * are also [HomeFeedState.Empty] because there is nothing truthful to show. The
 * no-provider setup state is the shell's (`hasProvider`), never duplicated
 * here.
 *
 * Rows are capped by [HomeReadAdapter.ROW_LIMIT]; identity comes from each
 * row's provider/entity key, so a refresh or reorder never renumbers rows.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val source: HomeRowsSource,
    compositionSource: HomeCompositionSource,
) : ViewModel() {

    /**
     * Read-model-only construction for callers with no composition port: the
     * document default order and visibility. Production always injects
     * [compositionSource].
     */
    constructor(source: HomeRowsSource) : this(
        source,
        HomeCompositionSource { flowOf(HomeComposition.DEFAULT) },
    )

    private val _state = MutableStateFlow<HomeFeedState>(HomeFeedState.Loading)
    val state: StateFlow<HomeFeedState> = _state.asStateFlow()

    private var sections: List<HomeSectionKind> = HomeComposition.DEFAULT.sections.map { it.toKind() }
    private var visibleKinds: Set<HomeSectionKind> = HomeComposition.DEFAULT.visibleKinds()
    private var refreshGeneration = 0L
    private var refreshJob: Job? = null

    init {
        viewModelScope.launch {
            compositionSource.composition().collect { composition -> applyComposition(composition) }
        }
        refresh()
    }

    /** Applies the caller's visible kinds; an unchanged set does not re-read. */
    fun setVisibleSections(kinds: Set<HomeSectionKind>) {
        if (kinds == visibleKinds) return
        visibleKinds = kinds
        refresh()
    }

    fun refresh() {
        // A refresh owns one generation: cancelling the previous read is not
        // enough when the source ignores cancellation, so the completion also
        // checks that no newer request has been issued (D-99/D-111).
        refreshGeneration += 1
        val generation = refreshGeneration
        refreshJob?.cancel()
        val snapshotSections = sections
        if (snapshotSections.isEmpty()) {
            _state.value = HomeFeedState.Empty
            return
        }
        val kinds = visibleKinds
        if (kinds.isEmpty()) {
            _state.value = HomeFeedState.AllHidden
            return
        }
        refreshJob = viewModelScope.launch {
            if (generation != refreshGeneration) return@launch
            _state.value = HomeFeedState.Loading
            val next = try {
                feedOf(snapshotSections, kinds, source.rows(kinds, HomeReadAdapter.ROW_LIMIT))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                HomeFeedState.Error
            }
            if (generation == refreshGeneration) {
                _state.value = next
            }
        }
    }

    /**
     * A composition emission is the stored document's order and visibility:
     * hidden sections keep their position in [sections] but are not read, so
     * the look-up set and the render order can never disagree.
     */
    private fun applyComposition(composition: HomeComposition) {
        val nextSections = composition.sections.map { it.toKind() }
        val nextVisible = composition.visibleKinds()
        if (nextSections == sections && nextVisible == visibleKinds) return
        sections = nextSections
        visibleKinds = nextVisible
        refresh()
    }

    private fun feedOf(
        sections: List<HomeSectionKind>,
        kinds: Set<HomeSectionKind>,
        rows: HomeRows,
    ): HomeFeedState {
        val content = HomeFeedState.Content(
            sections = sections.map { kind ->
                if (kind in kinds) {
                    HomeSection.Rows(kind, itemsOf(kind, rows))
                } else {
                    HomeSection.Hidden(kind)
                }
            },
        )
        return if (content.isEmpty) HomeFeedState.Empty else content
    }

    private fun itemsOf(kind: HomeSectionKind, rows: HomeRows): List<HomeItem> = when (kind) {
        HomeSectionKind.RECENTLY_PLAYED -> rows.recentlyPlayed.map { it.toItem() }
        HomeSectionKind.RECENTLY_ADDED -> rows.recentlyAdded.map { it.toItem() }
        HomeSectionKind.MOST_PLAYED -> rows.mostPlayed.map { it.toItem() }
        HomeSectionKind.FAVORITES -> rows.favorites.map { it.toItem() }
    }
}

private fun HomeSongRow.toItem(): HomeItem.Song = HomeItem.Song(
    providerId = providerId,
    externalId = externalId,
    songRowId = songRowId,
    title = title,
    artist = displayArtist,
    albumTitle = albumTitle,
    imagePath = imagePath,
    playedAtMs = playedAtMs,
    favoriteAt = favoriteAt,
)

private fun HomeAlbumRow.toItem(): HomeItem.Album = HomeItem.Album(
    albumId = albumId,
    providerId = providerId,
    externalId = externalId,
    title = title,
    artist = displayArtist,
    imagePath = imagePath,
    playCount = playCount,
    lastPlayed = lastPlayed,
)
