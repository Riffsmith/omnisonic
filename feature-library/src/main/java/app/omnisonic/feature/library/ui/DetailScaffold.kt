package app.omnisonic.feature.library.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import app.omnisonic.core.data.db.entity.PlaylistEntryEntity
import app.omnisonic.core.data.db.entity.SongEntity
import app.omnisonic.core.data.downloads.DownloadDestination
import app.omnisonic.core.model.style.HeaderThumbnailStyle
import app.omnisonic.feature.library.R
import app.omnisonic.feature.library.downloads.LibraryDownloadNotice
import app.omnisonic.feature.library.browse.BrowseUiState
import app.omnisonic.provider.api.CoverImageKey
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.ResolvedListGeometry
import kotlinx.coroutines.delay

/** Header download entry points; null on screens that do not offer downloads. */
data class DetailDownloadActionsUi(
    val enabled: Boolean,
    val busy: Boolean,
    val preferredDestination: DownloadDestination,
    val ruleEnabled: Boolean,
    val ruleSupported: Boolean,
    val notice: LibraryDownloadNotice?,
    val onDownloadPreferred: () -> Unit,
    val onKeepOffline: () -> Unit,
    val onExport: () -> Unit,
    val onToggleRule: () -> Unit,
    val onDismissNotice: () -> Unit,
)

/** Per-song entries for the same two destinations. */
data class SongDownloadActionsUi(
    val onKeepOffline: (Long) -> Unit,
    val onExport: (Long) -> Unit,
)

/**
 * Detail header (UI_SPEC.md §3.5): art/placeholder, title, subtitle, meta
 * line, play + shuffle. Sizes and colors come from tokens only; the
 * favorite action has no write path yet and stays out until the favorites
 * phase ships it. [downloadActions] adds the task-9c entry points below Play.
 */
@Composable
internal fun DetailHeader(
    cover: CoverImageKey?,
    title: String,
    subtitle: String?,
    meta: String?,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    headerThumbnail: HeaderThumbnailStyle = HeaderThumbnailStyle.ROUNDED,
    downloadActions: DetailDownloadActionsUi? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    val thumbnail = headerThumbnailGeometry(
        style = headerThumbnail,
        coverCorner = tokens.shapes.cover,
        artSize = tokens.imagery.detailArtSize,
    )
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(
                horizontal = tokens.layout.pagePadding,
                vertical = tokens.spacing.md,
            ),
        ) {
            if (thumbnail.visible) {
                CoverImage(
                    cover = cover,
                    contentDescription = null,
                    cornerRadius = thumbnail.cornerRadius,
                    modifier = Modifier.size(tokens.imagery.detailArtSize),
                )
                Spacer(Modifier.width(tokens.spacing.lg))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                subtitle?.let { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = tokens.spacing.xs),
                    )
                }
                meta?.let { text ->
                    Text(
                        text = text,
                        style = OmnisonicTheme.tokens.typography.caption.toTextStyle(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = tokens.spacing.xs),
                    )
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
            modifier = Modifier.padding(horizontal = tokens.layout.pagePadding),
        ) {
            DetailActionButton(
                label = stringResource(R.string.detail_play),
                onClick = onPlay,
            )
            DetailActionButton(
                label = stringResource(R.string.detail_shuffle),
                onClick = onShuffle,
            )
        }
        downloadActions?.let { actions ->
            HeaderDownloadRow(actions)
        }
    }
}

@Composable
private fun HeaderDownloadRow(actions: DetailDownloadActionsUi) {
    val tokens = OmnisonicTheme.tokens
    var menuOpen by remember { mutableStateOf(false) }
    val primaryLabel = stringResource(
        if (actions.preferredDestination == DownloadDestination.OFFLINE) {
            R.string.detail_download_keep_offline
        } else {
            R.string.detail_download_export
        },
    )
    LaunchedEffect(actions.notice) {
        if (actions.notice != null) {
            delay(NOTICE_DWELL_MS)
            actions.onDismissNotice()
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = tokens.layout.pagePadding),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = actions.onDownloadPreferred, enabled = actions.enabled && !actions.busy) {
                Text(primaryLabel)
            }
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    enabled = actions.enabled && !actions.busy,
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.detail_download_more),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.detail_download_keep_offline)) },
                        onClick = {
                            menuOpen = false
                            actions.onKeepOffline()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.detail_download_export)) },
                        onClick = {
                            menuOpen = false
                            actions.onExport()
                        },
                    )
                }
            }
            TextButton(
                onClick = actions.onToggleRule,
                enabled = actions.ruleSupported && !actions.busy,
            ) {
                Text(
                    stringResource(
                        if (actions.ruleEnabled) {
                            R.string.detail_download_automatic_on
                        } else {
                            R.string.detail_download_automatic
                        },
                    ),
                )
            }
        }
        actions.notice?.let { notice ->
            Text(
                text = stringResource(notice.text()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LibraryDownloadNotice.text(): Int = when (this) {
    LibraryDownloadNotice.QUEUED -> R.string.detail_notice_queued
    LibraryDownloadNotice.PARTIAL -> R.string.detail_notice_partial
    LibraryDownloadNotice.BLOCKED -> R.string.detail_notice_blocked
    LibraryDownloadNotice.UNSUPPORTED -> R.string.detail_notice_unsupported
    LibraryDownloadNotice.DESTINATION_CONFLICT -> R.string.detail_notice_conflict
    LibraryDownloadNotice.EMPTY -> R.string.detail_notice_empty
    LibraryDownloadNotice.RULE_ENABLED -> R.string.detail_notice_rule_on
    LibraryDownloadNotice.RULE_DISABLED -> R.string.detail_notice_rule_off
    LibraryDownloadNotice.RULE_FAILED -> R.string.detail_notice_rule_failed
}

@Composable
private fun DetailActionButton(
    label: String,
    onClick: () -> Unit,
) {
    Button(onClick = onClick) {
        Text(label)
    }
}

@Composable
internal fun DetailLoadingBody(geometry: ResolvedListGeometry? = null) {
    TrackPlaceholders(geometry = geometry)
}

/** Deleted on the server (UI_SPEC.md §3.5 empty state): friendly copy + back. */
@Composable
internal fun DetailMissingBody(onBack: () -> Unit) {
    val tokens = OmnisonicTheme.tokens
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.md),
            modifier = Modifier.padding(horizontal = tokens.layout.pagePadding),
        ) {
            Text(
                text = stringResource(R.string.detail_missing_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.detail_missing_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onBack) {
                Text(stringResource(R.string.detail_back))
            }
        }
    }
}

@Composable
internal fun DetailErrorBody(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.md),
            modifier = Modifier.padding(horizontal = tokens.layout.pagePadding),
        ) {
            Text(
                text = stringResource(R.string.detail_error_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onRetry) {
                Text(stringResource(R.string.library_retry))
            }
        }
    }
}

@Composable
internal fun DetailEmptyTracksBody(modifier: Modifier = Modifier) {
    DetailMessageBody(
        text = stringResource(R.string.detail_body_empty),
        modifier = modifier,
    )
}

@Composable
internal fun DetailMessageBody(
    text: String,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = tokens.layout.pagePadding),
        )
    }
}

/** Static placeholder rows for a loading detail body (not scrollable by itself). */
@Composable
internal fun TrackPlaceholders(
    modifier: Modifier = Modifier,
    geometry: ResolvedListGeometry? = null,
) {
    val tokens = OmnisonicTheme.tokens
    val rowSpacing = geometry?.spacing ?: tokens.spacing.sm
    Column(modifier = modifier.fillMaxSize()) {
        repeat(PLACEHOLDER_ROW_COUNT) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = tokens.layout.listRowMinHeight)
                    .padding(
                        horizontal = tokens.layout.pagePadding,
                        vertical = rowSpacing,
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .size(tokens.imagery.listThumbSize)
                        .detailPlaceholderBackground(),
                )
                Spacer(Modifier.width(tokens.spacing.md))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = tokens.spacing.lg)
                        .detailPlaceholderBackground(),
                )
            }
        }
    }
}

private const val PLACEHOLDER_ROW_COUNT = 6


/**
 * Plural meta fragments for the detail meta line ("12 songs", "3 albums").
 */
@Composable
internal fun pluralMeta(pluralRes: Int, count: Int): String =
    pluralStringResource(pluralRes, count, count)

internal fun metaLine(parts: List<String?>): String? =
    parts.filterNotNull().filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.joinToString(META_SEPARATOR)

private const val META_SEPARATOR = " · "

private const val NOTICE_DWELL_MS = 4_000L


@Composable
private fun Modifier.detailPlaceholderBackground(): Modifier {
    val tokens = OmnisonicTheme.tokens
    return background(
        tokens.colors.coverPlaceholder.copy(alpha = tokens.imagery.placeholderTintAlpha),
        shape = MaterialTheme.shapes.small,
    )
}

/** Paged track list; a row tap plays from that row (UI_SPEC.md §3.5 actions). */
@Composable
internal fun TrackListBody(
    content: BrowseUiState.Content<SongEntity>,
    geometry: ResolvedListGeometry,
    onPlayFrom: (Int) -> Unit,
    onLoadMore: () -> Unit,
    songActions: SongDownloadActionsUi? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            horizontal = tokens.layout.pagePadding,
            vertical = tokens.spacing.md,
        ),
    ) {
        itemsIndexed(content.items, key = { _, song -> song.id }) { index, song ->
            TrackRow(
                song = song,
                geometry = geometry,
                onClick = { onPlayFrom(index) },
                downloadActions = songActions,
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
internal fun TrackRow(
    song: SongEntity,
    geometry: ResolvedListGeometry,
    onClick: () -> Unit,
    downloadActions: SongDownloadActionsUi? = null,
) {
    val tokens = OmnisonicTheme.tokens
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = tokens.layout.listRowMinHeight)
            .clickable(onClick = onClick)
            .padding(vertical = geometry.spacing),
    ) {
        CoverImage(
            cover = song.imagePath?.let { CoverImageKey(song.providerId, it) },
            contentDescription = null,
            modifier = Modifier.size(tokens.imagery.listThumbSize),
        )
        Spacer(Modifier.width(tokens.spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            songRowSubtitle(song, tokens.library.metadata.songInfo)?.let { subtitle ->
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        song.durationMs?.let { duration ->
            Spacer(Modifier.width(tokens.spacing.sm))
            Text(
                text = formatDuration(duration),
                style = OmnisonicTheme.tokens.typography.caption.toTextStyle(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (downloadActions != null) {
            SongDownloadMenu(
                title = song.title,
                onKeepOffline = { downloadActions.onKeepOffline(song.id) },
                onExport = { downloadActions.onExport(song.id) },
            )
        }
    }
}

@Composable
private fun SongDownloadMenu(
    title: String,
    onKeepOffline: () -> Unit,
    onExport: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.detail_song_actions, title),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.detail_download_keep_offline)) },
                onClick = {
                    open = false
                    onKeepOffline()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.detail_download_export)) },
                onClick = {
                    open = false
                    onExport()
                },
            )
        }
    }
}

/** Playlist entry list in `position` order (UI_SPEC.md §3.5 body). */
@Composable
internal fun EntryListBody(
    content: BrowseUiState.Content<PlaylistEntryEntity>,
    geometry: ResolvedListGeometry,
    onPlayFrom: (Int) -> Unit,
    onLoadMore: () -> Unit,
    songActions: SongDownloadActionsUi? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            horizontal = tokens.layout.pagePadding,
            vertical = tokens.spacing.md,
        ),
    ) {
        itemsIndexed(content.items, key = { _, entry -> entry.id }) { index, entry ->
            EntryRow(
                entry = entry,
                geometry = geometry,
                onClick = { onPlayFrom(index) },
                downloadActions = songActions,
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
internal fun EntryRow(
    entry: PlaylistEntryEntity,
    geometry: ResolvedListGeometry,
    onClick: () -> Unit,
    downloadActions: SongDownloadActionsUi? = null,
) {
    val tokens = OmnisonicTheme.tokens
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = tokens.layout.listRowMinHeight)
            .clickable(onClick = onClick)
            .padding(vertical = geometry.spacing),
    ) {
        CoverImage(
            cover = entry.imagePath?.let { CoverImageKey(entry.providerId, it) },
            contentDescription = null,
            modifier = Modifier.size(tokens.imagery.listThumbSize),
        )
        Spacer(Modifier.width(tokens.spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            entry.displayArtist?.let { artist ->
                Text(
                    text = artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        entry.durationMs?.let { duration ->
            Spacer(Modifier.width(tokens.spacing.sm))
            Text(
                text = formatDuration(duration),
                style = OmnisonicTheme.tokens.typography.caption.toTextStyle(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val entrySongId = entry.songId
        if (downloadActions != null && entrySongId != null) {
            SongDownloadMenu(
                title = entry.title,
                onKeepOffline = { downloadActions.onKeepOffline(entrySongId) },
                onExport = { downloadActions.onExport(entrySongId) },
            )
        }
    }
}
