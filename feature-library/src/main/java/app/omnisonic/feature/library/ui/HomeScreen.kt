package app.omnisonic.feature.library.ui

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.omnisonic.feature.library.R
import app.omnisonic.feature.library.home.HomeFeedState
import app.omnisonic.feature.library.home.HomeItem
import app.omnisonic.feature.library.home.HomeSection
import app.omnisonic.feature.library.home.HomeSectionKind
import app.omnisonic.feature.library.home.HomeViewModel
import app.omnisonic.feature.library.home.rowKey
import app.omnisonic.provider.api.CoverImageKey
import app.omnisonic.style.OmnisonicTheme

/**
 * Home destination (TODO 7a): the ordered, hideable sections from the style
 * document, rendered over the 7a0 read model. The screen renders configuration
 * and content only — reordering and hiding belong to the style editor (TODO
 * 7c) and already apply here through the composition port, and the
 * no-provider setup state belongs to the shell, which decides whether to show
 * this screen at all.
 */
@Composable
fun HomeRoute(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    HomeScreen(
        state = state,
        onRetry = viewModel::refresh,
        modifier = modifier,
    )
}

@Composable
fun HomeScreen(
    state: HomeFeedState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        HomeFeedState.Loading -> Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }

        HomeFeedState.Empty -> DetailMessageBody(
            text = stringResource(R.string.home_nothing_yet),
            modifier = modifier,
        )

        HomeFeedState.AllHidden -> DetailMessageBody(
            text = stringResource(R.string.home_all_hidden),
            modifier = modifier,
        )

        HomeFeedState.Error -> DetailErrorBody(onRetry = onRetry, modifier = modifier)

        is HomeFeedState.Content -> HomeContent(
            content = state,
            modifier = modifier,
        )
    }
}

@Composable
private fun HomeContent(
    content: HomeFeedState.Content,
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
        content.sections.forEach { section ->
            val rows = section as? HomeSection.Rows ?: return@forEach
            // A configured section with no rows is still a fact of the read
            // model, but an empty header is not content: it is omitted.
            if (rows.items.isEmpty()) return@forEach
            item(key = "home-section:${rows.kind.name}") {
                HomeSectionHeader(rows.kind)
            }
            items(rows.items, key = { item -> rows.kind.rowKey(item) }) { item ->
                HomeItemRow(item)
            }
        }
    }
}

@Composable
private fun HomeSectionHeader(kind: HomeSectionKind) {
    val tokens = OmnisonicTheme.tokens
    Text(
        text = stringResource(kind.titleRes()),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(top = tokens.spacing.lg, bottom = tokens.spacing.sm),
    )
}

@Composable
private fun HomeItemRow(item: HomeItem) {
    val tokens = OmnisonicTheme.tokens
    val row = when (item) {
        is HomeItem.Song -> HomeRowContent(
            title = item.title,
            subtitle = item.artist,
            imagePath = item.imagePath,
            providerId = item.providerId,
        )

        is HomeItem.Album -> HomeRowContent(
            title = item.title,
            subtitle = item.artist,
            imagePath = item.imagePath,
            providerId = item.providerId,
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(tokens.spacing.md),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = tokens.layout.listRowMinHeight)
            .padding(vertical = tokens.spacing.sm),
    ) {
        CoverImage(
            cover = row.imagePath?.let { CoverImageKey(row.providerId, it) },
            contentDescription = null,
            modifier = Modifier.size(tokens.imagery.listThumbSize),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            row.subtitle?.let { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(tokens.spacing.xs))
    }
}

private data class HomeRowContent(
    val title: String,
    val subtitle: String?,
    val imagePath: String?,
    val providerId: Long,
)

private fun HomeSectionKind.titleRes(): Int = when (this) {
    HomeSectionKind.RECENTLY_PLAYED -> R.string.home_section_recently_played
    HomeSectionKind.RECENTLY_ADDED -> R.string.home_section_recently_added
    HomeSectionKind.MOST_PLAYED -> R.string.home_section_most_played
    HomeSectionKind.FAVORITES -> R.string.home_section_favorites
}
