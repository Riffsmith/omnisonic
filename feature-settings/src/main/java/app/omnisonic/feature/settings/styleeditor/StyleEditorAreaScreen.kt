package app.omnisonic.feature.settings.styleeditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import app.omnisonic.core.model.style.ColorContrast
import app.omnisonic.core.model.style.ColorPalette
import app.omnisonic.core.model.style.ColorSource
import app.omnisonic.core.model.style.CornerRoundness
import app.omnisonic.core.model.style.HeaderThumbnailStyle
import app.omnisonic.core.model.style.HomeSection
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.RowInfoField
import app.omnisonic.core.model.style.QualityTier
import app.omnisonic.core.model.style.StyleTemplatePlaceholder
import app.omnisonic.feature.settings.R
import app.omnisonic.style.LibraryList
import app.omnisonic.style.OmnisonicTheme

/**
 * One area sub-screen of the nested editor stack (D-114 Q1 back chain:
 * Settings → hub → area). Areas whose controls land with their owning child
 * show a labelled placeholder instead of a control that does nothing; the
 * areas with a real screen carry the D-100/D-109 preview action. Styles has
 * its real screen since TODO 5b WP02 (`style-editor.md` §6).
 */
@Composable
fun StyleEditorAreaRoute(
    area: StyleEditorArea,
    onBack: () -> Unit,
    stylesState: StyleEditorStylesState = StyleEditorStylesState(),
    onPickStyle: (String) -> Unit = {},
    onDuplicateStyle: (String) -> Unit = {},
    onBeginRenameStyle: (String) -> Unit = {},
    onRenameDraftChange: (String) -> Unit = {},
    onConfirmRename: () -> Unit = {},
    onCancelRename: () -> Unit = {},
    onBeginDeleteStyle: (String) -> Unit = {},
    onResetDamagedStyle: (String) -> Unit = {},
    onExportRawStyle: (String) -> Unit = {},
    onDismissRawExport: () -> Unit = {},
    onConfirmLifecycle: () -> Unit = {},
    onCancelConfirm: () -> Unit = {},
    onPreviewHome: () -> Unit = {},
    onPreviewLibrary: () -> Unit = {},
    onPreviewNowPlaying: () -> Unit = {},
    homeState: StyleEditorHomeState = StyleEditorHomeState(),
    onMoveHomeSection: (HomeSection, Int) -> Unit = { _, _ -> },
    onSetHomeSectionVisible: (HomeSection, Boolean) -> Unit = { _, _ -> },
    libraryState: StyleEditorLibraryState = StyleEditorLibraryState(),
    onStepLibraryColumns: (LibraryList, StyleEditorLibraryOrientation, Int) -> Unit =
        { _, _, _ -> },
    onStepLibrarySpacing: (LibraryList, StyleEditorLibraryOrientation, Int) -> Unit =
        { _, _, _ -> },
    onSetHeaderThumbnail: (StyleEditorLibraryHeader, HeaderThumbnailStyle) -> Unit = { _, _ -> },
    onSetLibraryCollapsed: (StyleEditorLibraryCollapsedSection, Boolean) -> Unit = { _, _ -> },
    onSetLibraryShowItemCount: (Boolean) -> Unit = {},
    onSetLibrarySongInfo: (List<RowInfoField>) -> Unit = {},
    onResetLibraryField: (StyleEditorLibraryResetField) -> Unit = {},
    onResetLibrary: () -> Unit = {},
    navigationState: StyleEditorNavigationState = StyleEditorNavigationState(),
    navigationCallbacks: StyleEditorNavigationCallbacks = StyleEditorNavigationCallbacks(),
    appearanceState: StyleEditorAppearanceState = StyleEditorAppearanceState(),
    onSetColorSource: (ColorSource) -> Unit = {},
    onSetSeedColor: (String) -> Unit = {},
    onSetColorPalette: (ColorPalette) -> Unit = {},
    onSetColorContrast: (ColorContrast) -> Unit = {},
    onSetCornerScale: (CornerRoundness) -> Unit = {},
    onSetFontFamily: (StyleEditorFontRole, String?) -> Unit = { _, _ -> },
    onSetEffectsQuality: (QualityTier) -> Unit = {},
    onResetAppearanceField: (StyleEditorAppearanceField) -> Unit = {},
    onResetAppearanceScreen: () -> Unit = {},
    backgroundState: StyleEditorBackgroundState = StyleEditorBackgroundState(),
    onSetBackgroundPreset: (StyleEditorBackgroundPreset) -> Unit = {},
    onSetLegibilityShield: (Boolean) -> Unit = {},
    onResetBackground: () -> Unit = {},
    onResetBackgroundTo: (String) -> Unit = {},
    nowPlayingState: StyleEditorNowPlayingState = StyleEditorNowPlayingState(),
    compactState: StyleEditorCompactState = StyleEditorCompactState(),
    compactCallbacks: StyleEditorCompactCallbacks = StyleEditorCompactCallbacks(),
    onSelectNowPlayingSurface: (StyleEditorPlayerSurface) -> Unit = {},
    onMoveNowPlayingBlock: (NowPlayingBlockKind, Int) -> Unit = { _, _ -> },
    onSetNowPlayingBlockVisible: (NowPlayingBlockKind, Boolean) -> Unit = { _, _ -> },
    onInsertNowPlayingBlock: (NowPlayingBlockKind) -> Unit = {},
    onResetNowPlayingBlock: (NowPlayingBlockKind) -> Unit = {},
    onResetNowPlayingButton: (Int) -> Unit = {},
    onResetNowPlayingScreen: () -> Unit = {},
    onInsertNowPlayingPlaceholder: (StyleEditorTextSlot, Int, StyleTemplatePlaceholder) -> Unit =
        { _, _, _ -> },
    onSetShowRemainingTime: (Boolean) -> Unit = {},
    onResetShowRemainingTime: () -> Unit = {},
    importExportState: StyleEditorImportExportState = StyleEditorImportExportState(),
    importExportCallbacks: StyleEditorImportExportCallbacks = StyleEditorImportExportCallbacks(),
    advancedState: StyleEditorAdvancedState = StyleEditorAdvancedState(),
) {
    StyleEditorAreaScreen(
        area = area,
        onBack = onBack,
        stylesState = stylesState,
        onPickStyle = onPickStyle,
        onDuplicateStyle = onDuplicateStyle,
        onBeginRenameStyle = onBeginRenameStyle,
        onRenameDraftChange = onRenameDraftChange,
        onConfirmRename = onConfirmRename,
        onCancelRename = onCancelRename,
        onBeginDeleteStyle = onBeginDeleteStyle,
        onResetDamagedStyle = onResetDamagedStyle,
        onExportRawStyle = onExportRawStyle,
        onDismissRawExport = onDismissRawExport,
        onConfirmLifecycle = onConfirmLifecycle,
        onCancelConfirm = onCancelConfirm,
        onPreviewHome = onPreviewHome,
        onPreviewLibrary = onPreviewLibrary,
        onPreviewNowPlaying = onPreviewNowPlaying,
        homeState = homeState,
        onMoveHomeSection = onMoveHomeSection,
        onSetHomeSectionVisible = onSetHomeSectionVisible,
        libraryState = libraryState,
        onStepLibraryColumns = onStepLibraryColumns,
        onStepLibrarySpacing = onStepLibrarySpacing,
        onSetHeaderThumbnail = onSetHeaderThumbnail,
        onSetLibraryCollapsed = onSetLibraryCollapsed,
        onSetLibraryShowItemCount = onSetLibraryShowItemCount,
        onSetLibrarySongInfo = onSetLibrarySongInfo,
        onResetLibraryField = onResetLibraryField,
        onResetLibrary = onResetLibrary,
        navigationState = navigationState,
        navigationCallbacks = navigationCallbacks,
        appearanceState = appearanceState,
        onSetColorSource = onSetColorSource,
        onSetSeedColor = onSetSeedColor,
        onSetColorPalette = onSetColorPalette,
        onSetColorContrast = onSetColorContrast,
        onSetCornerScale = onSetCornerScale,
        onSetFontFamily = onSetFontFamily,
        onSetEffectsQuality = onSetEffectsQuality,
        onResetAppearanceField = onResetAppearanceField,
        onResetAppearanceScreen = onResetAppearanceScreen,
        backgroundState = backgroundState,
        onSetBackgroundPreset = onSetBackgroundPreset,
        onSetLegibilityShield = onSetLegibilityShield,
        onResetBackground = onResetBackground,
        onResetBackgroundTo = onResetBackgroundTo,
        nowPlayingState = nowPlayingState,
        compactState = compactState,
        compactCallbacks = compactCallbacks,
        onSelectNowPlayingSurface = onSelectNowPlayingSurface,
        onMoveNowPlayingBlock = onMoveNowPlayingBlock,
        onSetNowPlayingBlockVisible = onSetNowPlayingBlockVisible,
        onInsertNowPlayingBlock = onInsertNowPlayingBlock,
        onResetNowPlayingBlock = onResetNowPlayingBlock,
        onResetNowPlayingButton = onResetNowPlayingButton,
        onResetNowPlayingScreen = onResetNowPlayingScreen,
        onInsertNowPlayingPlaceholder = onInsertNowPlayingPlaceholder,
        onSetShowRemainingTime = onSetShowRemainingTime,
        onResetShowRemainingTime = onResetShowRemainingTime,
        importExportState = importExportState,
        importExportCallbacks = importExportCallbacks,
        advancedState = advancedState,
    )
}

@Composable
fun StyleEditorAreaScreen(
    area: StyleEditorArea,
    onBack: () -> Unit,
    stylesState: StyleEditorStylesState = StyleEditorStylesState(),
    onPickStyle: (String) -> Unit = {},
    onDuplicateStyle: (String) -> Unit = {},
    onBeginRenameStyle: (String) -> Unit = {},
    onRenameDraftChange: (String) -> Unit = {},
    onConfirmRename: () -> Unit = {},
    onCancelRename: () -> Unit = {},
    onBeginDeleteStyle: (String) -> Unit = {},
    onResetDamagedStyle: (String) -> Unit = {},
    onExportRawStyle: (String) -> Unit = {},
    onDismissRawExport: () -> Unit = {},
    onConfirmLifecycle: () -> Unit = {},
    onCancelConfirm: () -> Unit = {},
    onPreviewHome: () -> Unit = {},
    onPreviewLibrary: () -> Unit = {},
    onPreviewNowPlaying: () -> Unit = {},
    homeState: StyleEditorHomeState = StyleEditorHomeState(),
    onMoveHomeSection: (HomeSection, Int) -> Unit = { _, _ -> },
    onSetHomeSectionVisible: (HomeSection, Boolean) -> Unit = { _, _ -> },
    libraryState: StyleEditorLibraryState = StyleEditorLibraryState(),
    onStepLibraryColumns: (LibraryList, StyleEditorLibraryOrientation, Int) -> Unit =
        { _, _, _ -> },
    onStepLibrarySpacing: (LibraryList, StyleEditorLibraryOrientation, Int) -> Unit =
        { _, _, _ -> },
    onSetHeaderThumbnail: (StyleEditorLibraryHeader, HeaderThumbnailStyle) -> Unit = { _, _ -> },
    onSetLibraryCollapsed: (StyleEditorLibraryCollapsedSection, Boolean) -> Unit = { _, _ -> },
    onSetLibraryShowItemCount: (Boolean) -> Unit = {},
    onSetLibrarySongInfo: (List<RowInfoField>) -> Unit = {},
    onResetLibraryField: (StyleEditorLibraryResetField) -> Unit = {},
    onResetLibrary: () -> Unit = {},
    navigationState: StyleEditorNavigationState = StyleEditorNavigationState(),
    navigationCallbacks: StyleEditorNavigationCallbacks = StyleEditorNavigationCallbacks(),
    appearanceState: StyleEditorAppearanceState = StyleEditorAppearanceState(),
    onSetColorSource: (ColorSource) -> Unit = {},
    onSetSeedColor: (String) -> Unit = {},
    onSetColorPalette: (ColorPalette) -> Unit = {},
    onSetColorContrast: (ColorContrast) -> Unit = {},
    onSetCornerScale: (CornerRoundness) -> Unit = {},
    onSetFontFamily: (StyleEditorFontRole, String?) -> Unit = { _, _ -> },
    onSetEffectsQuality: (QualityTier) -> Unit = {},
    onResetAppearanceField: (StyleEditorAppearanceField) -> Unit = {},
    onResetAppearanceScreen: () -> Unit = {},
    backgroundState: StyleEditorBackgroundState = StyleEditorBackgroundState(),
    onSetBackgroundPreset: (StyleEditorBackgroundPreset) -> Unit = {},
    onSetLegibilityShield: (Boolean) -> Unit = {},
    onResetBackground: () -> Unit = {},
    onResetBackgroundTo: (String) -> Unit = {},
    nowPlayingState: StyleEditorNowPlayingState = StyleEditorNowPlayingState(),
    compactState: StyleEditorCompactState = StyleEditorCompactState(),
    compactCallbacks: StyleEditorCompactCallbacks = StyleEditorCompactCallbacks(),
    onSelectNowPlayingSurface: (StyleEditorPlayerSurface) -> Unit = {},
    onMoveNowPlayingBlock: (NowPlayingBlockKind, Int) -> Unit = { _, _ -> },
    onSetNowPlayingBlockVisible: (NowPlayingBlockKind, Boolean) -> Unit = { _, _ -> },
    onInsertNowPlayingBlock: (NowPlayingBlockKind) -> Unit = {},
    onResetNowPlayingBlock: (NowPlayingBlockKind) -> Unit = {},
    onResetNowPlayingButton: (Int) -> Unit = {},
    onResetNowPlayingScreen: () -> Unit = {},
    onInsertNowPlayingPlaceholder: (StyleEditorTextSlot, Int, StyleTemplatePlaceholder) -> Unit =
        { _, _, _ -> },
    onSetShowRemainingTime: (Boolean) -> Unit = {},
    onResetShowRemainingTime: () -> Unit = {},
    importExportState: StyleEditorImportExportState = StyleEditorImportExportState(),
    importExportCallbacks: StyleEditorImportExportCallbacks = StyleEditorImportExportCallbacks(),
    advancedState: StyleEditorAdvancedState = StyleEditorAdvancedState(),
    modifier: Modifier = Modifier,
) {
    if (area == StyleEditorArea.ADVANCED) {
        StyleEditorAdvancedScreen(
            state = advancedState,
            onBack = onBack,
            modifier = modifier,
        )
        return
    }
    if (area == StyleEditorArea.STYLES) {
        StyleEditorStylesScreen(
            state = stylesState,
            onPick = onPickStyle,
            onDuplicate = onDuplicateStyle,
            onBeginRename = onBeginRenameStyle,
            onRenameDraftChange = onRenameDraftChange,
            onConfirmRename = onConfirmRename,
            onCancelRename = onCancelRename,
            onBeginDelete = onBeginDeleteStyle,
            onResetDamaged = onResetDamagedStyle,
            onExportRaw = onExportRawStyle,
            onDismissRawExport = onDismissRawExport,
            onConfirmLifecycle = onConfirmLifecycle,
            onCancelConfirm = onCancelConfirm,
            onBack = onBack,
            modifier = modifier,
        )
        return
    }
    if (area == StyleEditorArea.APPEARANCE) {
        StyleEditorAppearanceScreen(
            state = appearanceState,
            onBack = onBack,
            onSetColorSource = onSetColorSource,
            onSetSeedColor = onSetSeedColor,
            onSetColorPalette = onSetColorPalette,
            onSetColorContrast = onSetColorContrast,
            onSetCornerScale = onSetCornerScale,
            onSetFontFamily = onSetFontFamily,
            onSetEffectsQuality = onSetEffectsQuality,
            onResetField = onResetAppearanceField,
            onResetScreen = onResetAppearanceScreen,
            modifier = modifier,
        )
        return
    }
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.xxs),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.provider_setup_back),
                    )
                }
                Text(
                    text = area.label(),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
            }
            when (area) {
                // Styles renders its own full screen and returns above (D-116 Q9).
                StyleEditorArea.STYLES -> Unit

                StyleEditorArea.HOME -> {
                    StyleEditorHomeCard(
                        state = homeState,
                        onMoveSection = onMoveHomeSection,
                        onSetSectionVisible = onSetHomeSectionVisible,
                        modifier = Modifier.padding(top = spacing.sm),
                        settingsShortcutAvailable = true,
                        settingsShortcutEnabled =
                            navigationState.navigation.settingsShortcut.home,
                        canResetSettingsShortcut = navigationState.canReset(
                            StyleEditorNavigationField.HOME_SETTINGS_SHORTCUT,
                        ),
                        onSetSettingsShortcut =
                            navigationCallbacks.onSetHomeSettingsShortcut,
                        onResetSettingsShortcut = {
                            navigationCallbacks.onResetField(
                                StyleEditorNavigationField.HOME_SETTINGS_SHORTCUT,
                            )
                        },
                    )
                    navigationState.failure?.let { failure ->
                        Text(
                            text = stringResource(
                                R.string.style_editor_navigation_failure,
                                failure.message,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    TextButton(
                        onClick = onPreviewHome,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.style_editor_preview_home))
                    }
                }

                StyleEditorArea.LIBRARY -> {
                    StyleEditorLibraryCard(
                        state = libraryState,
                        onStepColumns = onStepLibraryColumns,
                        onStepSpacing = onStepLibrarySpacing,
                        onSetHeaderThumbnail = onSetHeaderThumbnail,
                        onResetField = onResetLibraryField,
                        onResetLibrary = onResetLibrary,
                        modifier = Modifier.padding(top = spacing.sm),
                        settingsShortcutAvailable = true,
                        settingsShortcutEnabled =
                            navigationState.navigation.settingsShortcut.library,
                        canResetSettingsShortcut = navigationState.canReset(
                            StyleEditorNavigationField.LIBRARY_SETTINGS_SHORTCUT,
                        ),
                        onSetSettingsShortcut =
                            navigationCallbacks.onSetLibrarySettingsShortcut,
                        onResetSettingsShortcut = {
                            navigationCallbacks.onResetField(
                                StyleEditorNavigationField.LIBRARY_SETTINGS_SHORTCUT,
                            )
                        },
                    )
                    StyleEditorLibraryChromeCard(
                        state = libraryState,
                        onSetShowItemCount = onSetLibraryShowItemCount,
                        onResetField = onResetLibraryField,
                        modifier = Modifier.padding(top = spacing.sm),
                    )
                    StyleEditorLibraryRowInfoCard(
                        state = libraryState,
                        onSetSongInfo = onSetLibrarySongInfo,
                        onResetField = onResetLibraryField,
                        modifier = Modifier.padding(top = spacing.sm),
                    )
                    StyleEditorLibraryCollapsedCard(
                        state = libraryState,
                        onSetCollapsed = onSetLibraryCollapsed,
                        onResetField = onResetLibraryField,
                        modifier = Modifier.padding(top = spacing.sm),
                    )
                    navigationState.failure?.let { failure ->
                        Text(
                            text = stringResource(
                                R.string.style_editor_navigation_failure,
                                failure.message,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    TextButton(
                        onClick = onPreviewLibrary,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.style_editor_preview_library))
                    }
                }

                StyleEditorArea.NAVIGATION -> {
                    StyleEditorNavigationSection(
                        state = navigationState,
                        callbacks = navigationCallbacks,
                        onPreviewHome = onPreviewHome,
                        onPreviewLibrary = onPreviewLibrary,
                        modifier = Modifier.padding(top = spacing.sm),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        TextButton(
                            onClick = onPreviewHome,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.style_editor_preview_home))
                        }
                        TextButton(
                            onClick = onPreviewLibrary,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.style_editor_preview_library))
                        }
                    }
                }

                StyleEditorArea.NOW_PLAYING -> {
                    StyleEditorNowPlayingCard(
                        state = nowPlayingState,
                        onSelectSurface = onSelectNowPlayingSurface,
                        onMoveBlock = onMoveNowPlayingBlock,
                        onSetBlockVisible = onSetNowPlayingBlockVisible,
                        onInsertBlock = onInsertNowPlayingBlock,
                        onResetBlock = onResetNowPlayingBlock,
                        onResetButton = onResetNowPlayingButton,
                        onInsertPlaceholder = onInsertNowPlayingPlaceholder,
                        onSetShowRemainingTime = onSetShowRemainingTime,
                        onResetShowRemainingTime = onResetShowRemainingTime,
                        modifier = Modifier.padding(top = spacing.sm),
                    )
                    StyleEditorCompactCard(
                        state = compactState,
                        callbacks = compactCallbacks,
                        modifier = Modifier.padding(top = spacing.sm),
                    )
                    if (nowPlayingState.canResetScreen) {
                        val resetScreenDescription = stringResource(
                            R.string.style_editor_now_playing_reset_screen_a11y,
                        )
                        TextButton(
                            onClick = onResetNowPlayingScreen,
                            enabled = !nowPlayingState.pending,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    role = Role.Button
                                    contentDescription = resetScreenDescription
                                },
                        ) {
                            Text(stringResource(R.string.style_editor_now_playing_reset_screen))
                        }
                    }
                    StyleEditorBackgroundCard(
                        state = backgroundState,
                        onSelectPreset = onSetBackgroundPreset,
                        onSetLegibilityShield = onSetLegibilityShield,
                        onResetBackground = onResetBackground,
                        onResetBackgroundTo = onResetBackgroundTo,
                        modifier = Modifier.padding(top = spacing.sm, bottom = spacing.sm),
                    )
                    TextButton(onClick = onPreviewNowPlaying, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.style_editor_preview_now_playing))
                    }
                }

                StyleEditorArea.APPEARANCE -> Unit

                StyleEditorArea.IMPORT_EXPORT -> StyleEditorImportExportCard(
                    state = importExportState,
                    callbacks = importExportCallbacks,
                    modifier = Modifier.padding(top = spacing.sm, bottom = spacing.sm),
                )

                StyleEditorArea.ADVANCED -> Unit
            }
        }
    }
}
