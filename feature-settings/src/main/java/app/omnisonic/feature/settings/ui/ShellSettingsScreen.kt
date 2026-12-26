package app.omnisonic.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.omnisonic.feature.settings.R
import app.omnisonic.feature.settings.downloads.DownloadSettingsSection
import app.omnisonic.feature.settings.downloads.DownloadSettingsViewModel
import app.omnisonic.feature.settings.history.HistorySettingsSection
import app.omnisonic.feature.settings.history.HistorySettingsViewModel
import app.omnisonic.feature.settings.shell.ShellPreferences
import app.omnisonic.feature.settings.shell.ShellSettingsViewModel
import app.omnisonic.feature.settings.sync.LibrarySyncManagerSection
import app.omnisonic.feature.settings.sync.LibrarySyncManagerViewModel
import app.omnisonic.feature.settings.sync.PendingSyncSection
import app.omnisonic.feature.settings.sync.PendingSyncViewModel
import app.omnisonic.feature.settings.transcode.TranscodeSettingsSection
import app.omnisonic.feature.settings.transcode.TranscodeSettingsViewModel
import app.omnisonic.style.OmnisonicTheme

/**
 * Minimal shell settings (UI_SPEC.md §3.7): style editor row, providers group,
 * playback and about rows. Navigation composition now lives in the style
 * document and its editor, so no tab or navigation controls live here.
 */
@Composable
fun ShellSettingsScreen(
    appVersion: String,
    onOpenProviders: () -> Unit,
    onOpenDownloads: () -> Unit = {},
    onOpenStyleEditor: () -> Unit = {},
    downloadSettingsViewModel: DownloadSettingsViewModel? = null,
    syncViewModel: LibrarySyncManagerViewModel,
    pendingSyncViewModel: PendingSyncViewModel,
    viewModel: ShellSettingsViewModel = hiltViewModel(),
    historySettingsViewModel: HistorySettingsViewModel,
    transcodeSettingsViewModel: TranscodeSettingsViewModel? = null,
    onShareLogs: () -> Unit = {},
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val current = prefs
    if (current == null) {
        LoadingPane()
        return
    }
    ShellSettingsContent(
        prefs = current,
        appVersion = appVersion,
        onOpenProviders = onOpenProviders,
        onOpenStyleEditor = onOpenStyleEditor,
        syncViewModel = syncViewModel,
        pendingSyncViewModel = pendingSyncViewModel,
        historySettingsViewModel = historySettingsViewModel,
        onOpenDownloads = onOpenDownloads,
        downloadSettingsViewModel = downloadSettingsViewModel,
        transcodeSettingsViewModel = transcodeSettingsViewModel,
        onShareLogs = onShareLogs,
        onSetNetworkLogging = viewModel::setNetworkLogging,
    )
}

@Composable
private fun ShellSettingsContent(
    prefs: ShellPreferences,
    appVersion: String,
    onOpenProviders: () -> Unit,
    onOpenStyleEditor: () -> Unit,
    syncViewModel: LibrarySyncManagerViewModel,
    pendingSyncViewModel: PendingSyncViewModel,
    historySettingsViewModel: HistorySettingsViewModel,
    onOpenDownloads: () -> Unit,
    downloadSettingsViewModel: DownloadSettingsViewModel?,
    transcodeSettingsViewModel: TranscodeSettingsViewModel?,
    onShareLogs: () -> Unit,
    onSetNetworkLogging: (Boolean) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.xxs),
    ) {
        SectionHeader(stringResource(R.string.settings_group_appearance))
        TextButton(onClick = onOpenStyleEditor) {
            Text(stringResource(R.string.settings_style_editor))
        }
        SectionHeader(stringResource(R.string.settings_group_providers))
        TextButton(onClick = onOpenProviders) {
            Text(stringResource(R.string.settings_manage_providers))
        }
        LibrarySyncManagerSection(viewModel = syncViewModel)
        PendingSyncSection(viewModel = pendingSyncViewModel)
        if (downloadSettingsViewModel != null) {
            DownloadSettingsSection(
                viewModel = downloadSettingsViewModel,
                onOpenDownloads = onOpenDownloads,
            )
        } else {
            SectionHeader(stringResource(R.string.settings_group_downloads))
            TextButton(onClick = onOpenDownloads) {
                Text(stringResource(R.string.settings_open_downloads))
            }
        }
        HistorySettingsSection(viewModel = historySettingsViewModel)
        SectionHeader(stringResource(R.string.settings_group_playback))
        NotificationSettingsRow()
        transcodeSettingsViewModel?.let { TranscodeSettingsSection(viewModel = it) }
        SectionHeader(stringResource(R.string.settings_group_about))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stringResource(R.string.settings_version), style = MaterialTheme.typography.bodyMedium)
            Text(appVersion, style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(onClick = onShareLogs) {
            Text(stringResource(R.string.settings_share_logs))
        }
        NetworkLoggingRow(
            enabled = prefs.networkLoggingEnabled,
            onSetEnabled = onSetNetworkLogging,
        )
    }
}

@Composable
private fun NetworkLoggingRow(
    enabled: Boolean,
    onSetEnabled: (Boolean) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = tokens.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.settings_network_logging),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.settings_network_logging_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = enabled, onCheckedChange = onSetEnabled)
    }
}

@Composable
private fun NotificationSettingsRow() {
    val context = LocalContext.current
    TextButton(
        onClick = {
            context.startActivity(NotificationSettingsIntent.create(context.packageName))
        },
    ) {
        Text(stringResource(R.string.settings_notification_settings))
    }
}

@Composable
private fun SectionHeader(title: String) {
    val tokens = OmnisonicTheme.tokens
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = tokens.spacing.md, bottom = tokens.spacing.xxs),
    )
    HorizontalDivider()
}

@Composable
private fun LoadingPane() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
    }
}
