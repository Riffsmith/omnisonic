package app.omnisonic.feature.library.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.omnisonic.core.data.db.entity.AlbumEntity
import app.omnisonic.core.data.db.entity.ArtistEntity
import app.omnisonic.core.data.db.entity.SongEntity
import app.omnisonic.feature.library.R
import app.omnisonic.feature.library.browse.BrowseUiState
import app.omnisonic.feature.library.detail.DetailKind
import app.omnisonic.feature.library.detail.DetailUiState
import app.omnisonic.feature.library.detail.DetailViewModel
import app.omnisonic.provider.api.CoverImageKey
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.ResolvedListGeometry

/**
 * Artist detail (UI_SPEC.md §3.5): header, top tracks (most played first),
 * then the artist's albums strip — one scrollable body so both sections
 * share the page. "Appears on" is reserved (Phase 9).
 */
@Composable
fun ArtistDetailScreen(
    state: DetailUiState,
    onPlayAll: () -> Unit,
    onPlayFrom: (Int) -> Unit,
    onShuffle: () -> Unit,
    onLoadMoreTracks: () -> Unit,
    onLoadMoreAlbums: () -> Unit,
    onRetryTracks: () -> Unit,
    onRetryAlbums: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val trackGeometry = libraryGeometry(DetailKind.ARTIST.trackList())
    val albumGeometry = libraryGeometry(artistAlbumStripList)
    when (val current = state) {
        DetailUiState.Loading -> DetailLoadingBody(trackGeometry)
        DetailUiState.Missing -> DetailMissingBody(onBack)
        DetailUiState.Error -> DetailErrorBody(onRetry)
        is DetailUiState.Artist -> Column(modifier = modifier.fillMaxSize()) {
            val tokens = OmnisonicTheme.tokens
            var tracksExpanded by remember(current.header.id) {
                mutableStateOf(!tokens.library.collapsed.artistSongs)
            }
            var albumsExpanded by remember(current.header.id) {
                mutableStateOf(!tokens.library.collapsed.artistAlbums)
            }
            DetailHeader(
                cover = current.header.imagePath?.let { CoverImageKey(current.header.providerId, it) },
                title = current.header.title,
                subtitle = null,
                meta = artistMeta(current.header),
                onPlay = onPlayAll,
                onShuffle = onShuffle,
                headerThumbnail = tokens.library.headerThumbnails.artist,
            )
            ArtistBody(
                tracks = current.tracks,
                albums = current.albums,
                tracksExpanded = tracksExpanded,
                albumsExpanded = albumsExpanded,
                onToggleTracks = { tracksExpanded = !tracksExpanded },
                onToggleAlbums = { albumsExpanded = !albumsExpanded },
                onPlayFrom = onPlayFrom,
                onLoadMoreTracks = onLoadMoreTracks,
                onLoadMoreAlbums = onLoadMoreAlbums,
                onRetryTracks = onRetryTracks,
                onRetryAlbums = onRetryAlbums,
                onOpenAlbum = onOpenAlbum,
                trackGeometry = trackGeometry,
                albumGeometry = albumGeometry,
                modifier = Modifier.weight(1f),
            )
        }
        is DetailUiState.Album, is DetailUiState.Genre, is DetailUiState.Playlist -> Unit
    }
}

@Composable
fun ArtistDetailRoute(
    viewModel: DetailViewModel,
    artistId: Long,
    onOpenAlbum: (Long) -> Unit = {},
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(viewModel, artistId) { viewModel.load(DetailKind.ARTIST, artistId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    ArtistDetailScreen(
        state = state,
        onPlayAll = viewModel::playAll,
        onPlayFrom = viewModel::playFrom,
        onShuffle = viewModel::shuffleAll,
        onLoadMoreTracks = viewModel::loadMoreTracks,
        onLoadMoreAlbums = viewModel::loadMoreAlbums,
        onRetryTracks = viewModel::retryTracks,
        onRetryAlbums = viewModel::retryAlbums,
        onOpenAlbum = onOpenAlbum,
        onRetry = { viewModel.load(DetailKind.ARTIST, artistId) },
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
private fun ArtistBody(
    tracks: BrowseUiState<SongEntity>,
    albums: BrowseUiState<AlbumEntity>,
    tracksExpanded: Boolean,
    albumsExpanded: Boolean,
    onToggleTracks: () -> Unit,
    onToggleAlbums: () -> Unit,
    onPlayFrom: (Int) -> Unit,
    onLoadMoreTracks: () -> Unit,
    onLoadMoreAlbums: () -> Unit,
    onRetryTracks: () -> Unit,
    onRetryAlbums: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    trackGeometry: ResolvedListGeometry,
    albumGeometry: ResolvedListGeometry,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier.fillMaxSize()) {
        item(key = "tracks-title") {
            DetailSectionHeader(
                titleRes = R.string.detail_artist_top_tracks,
                expanded = tracksExpanded,
                onToggle = onToggleTracks,
            )
        }
        if (tracksExpanded) {
            when (tracks) {
                is BrowseUiState.Content -> {
                    itemsIndexed(tracks.items, key = { _, song -> song.id }) { index, song ->
                        TrackRow(
                            song = song,
                            geometry = trackGeometry,
                            onClick = { onPlayFrom(index) },
                        )
                    }
                    if (tracks.hasMore) {
                        item(key = "tracks-more") {
                            LoadMoreFooter(
                                appending = tracks.appending,
                                appendFailed = tracks.appendFailed,
                                onLoadMore = onLoadMoreTracks,
                            )
                        }
                    }
                }
                BrowseUiState.Loading -> item(key = "tracks-loading") {
                    TrackPlaceholders(
                        modifier = Modifier.fillParentMaxHeight(ARTIST_SECTION_MAX_FRACTION),
                        geometry = trackGeometry,
                    )
                }
                BrowseUiState.Empty -> item(key = "tracks-empty") {
                    DetailMessageBody(
                        text = stringResource(R.string.detail_body_empty),
                        modifier = Modifier.fillParentMaxHeight(ARTIST_SECTION_MAX_FRACTION),
                    )
                }
                BrowseUiState.Error -> item(key = "tracks-error") {
                    DetailErrorBody(
                        onRetry = onRetryTracks,
                        modifier = Modifier.fillParentMaxHeight(ARTIST_SECTION_MAX_FRACTION),
                    )
                }
            }
        }
        item(key = "albums-title") {
            DetailSectionHeader(
                titleRes = R.string.detail_artist_albums,
                expanded = albumsExpanded,
                onToggle = onToggleAlbums,
            )
        }
        if (albumsExpanded) {
            when (albums) {
                is BrowseUiState.Content -> item(key = "albums-strip") {
                    AlbumStrip(
                        content = albums,
                        geometry = albumGeometry,
                        onOpenAlbum = onOpenAlbum,
                        onLoadMore = onLoadMoreAlbums,
                    )
                }
                BrowseUiState.Error -> item(key = "albums-error") {
                    TextButton(onClick = onRetryAlbums) {
                        Text(stringResource(R.string.library_retry))
                    }
                }
                BrowseUiState.Loading, BrowseUiState.Empty -> Unit
            }
        }
    }
}

/** Compact horizontal album strip with its own paging surface. */
@Composable
private fun AlbumStrip(
    content: BrowseUiState.Content<AlbumEntity>,
    geometry: ResolvedListGeometry,
    onOpenAlbum: (Long) -> Unit,
    onLoadMore: () -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    // The strip is its own artist-albums surface: spacing is the horizontal gap,
    // and columns are ignored.
    LazyRow(
        contentPadding = PaddingValues(horizontal = tokens.layout.pagePadding),
        horizontalArrangement = Arrangement.spacedBy(geometry.spacing),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(content.items, key = { it.id }) { album ->
            AlbumStripTile(
                album = album,
                onClick = { onOpenAlbum(album.id) },
            )
        }
        if (content.hasMore) {
            item(key = "load-more") {
                LoadMoreFooter(
                    appending = content.appending,
                    appendFailed = content.appendFailed,
                    onLoadMore = onLoadMore,
                )
            }
        }
    }
}

@Composable
private fun AlbumStripTile(
    album: AlbumEntity,
    onClick: () -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val tileWidth = tokens.imagery.listThumbSize * 2
    Column(
        modifier = Modifier
            .width(tileWidth)
            .clickable(onClick = onClick)
            .padding(vertical = tokens.spacing.sm),
    ) {
        CoverImage(
            cover = album.imagePath?.let { CoverImageKey(album.providerId, it) },
            contentDescription = null,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(tokens.imagery.gridAspectRatio),
        )
        Text(
            text = album.title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = tokens.spacing.xs),
        )
    }
}

/** Placeholder/error bodies inside the artist body cap their height so the albums section stays reachable. */
private const val ARTIST_SECTION_MAX_FRACTION = 0.5f

@Composable
private fun DetailSectionHeader(
    titleRes: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val title = stringResource(titleRes)
    val actionLabel = stringResource(
        if (expanded) R.string.detail_artist_section_hide else R.string.detail_artist_section_show,
    )
    val actionDescription = stringResource(
        if (expanded) R.string.detail_artist_hide_a11y else R.string.detail_artist_show_a11y,
        title,
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = tokens.layout.pagePadding,
                end = tokens.layout.pagePadding,
                top = tokens.spacing.sm,
                bottom = tokens.spacing.sm,
            ),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onToggle,
            modifier = Modifier.semantics {
                role = Role.Button
                contentDescription = actionDescription
            },
        ) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun artistMeta(header: ArtistEntity): String? =
    metaLine(
        listOf(
            header.albumCount.takeIf { it > 0 }?.let { pluralMeta(R.plurals.detail_meta_albums, it) },
            header.songCount.takeIf { it > 0 }?.let { pluralMeta(R.plurals.detail_meta_songs, it) },
        ),
    )
