package app.omnisonic.feature.library.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import app.omnisonic.feature.library.browse.LibrarySection
import app.omnisonic.style.LibraryList
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.ResolvedLibraryLayout
import app.omnisonic.style.ResolvedListGeometry

/**
 * The style list a section renders (`docs/omnisonic/style/style-layout.md`
 * §Library). Songs is forward-compatible only and never renders a grid (D-102).
 */
internal fun LibrarySection.styleList(): LibraryList = when (this) {
    LibrarySection.ALBUMS -> LibraryList.ALBUMS
    LibrarySection.ARTISTS -> LibraryList.ARTISTS
    LibrarySection.GENRES -> LibraryList.GENRES
    LibrarySection.PLAYLISTS -> LibraryList.PLAYLISTS
    LibrarySection.SONGS -> LibraryList.SONGS
}

/** Whether this section's body is a cover grid rather than a row list. */
internal fun LibrarySection.rendersGrid(): Boolean = this != LibrarySection.SONGS

/**
 * The one resolved group a section's list and its loading placeholder share, so
 * neither can drift from the other and no composable reads the document.
 */
internal fun ResolvedLibraryLayout.geometryForSection(
    section: LibrarySection,
    isLandscape: Boolean,
): ResolvedListGeometry = geometryFor(section.styleList(), isLandscape)

/** Placeholder tile count for a grid loading body, from its resolved columns. */
internal fun placeholderSlotCount(geometry: ResolvedListGeometry): Int = geometry.columns * 3

@Composable
internal fun isLandscape(): Boolean =
    LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

@Composable
internal fun libraryGeometry(section: LibrarySection): ResolvedListGeometry =
    OmnisonicTheme.tokens.library.geometryForSection(section, isLandscape())
