package app.omnisonic

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import app.omnisonic.core.data.providers.LibrarySyncLauncher
import app.omnisonic.core.data.sync.OutboxSyncControl
import app.omnisonic.feature.downloads.service.DownloadNotificationActions
import app.omnisonic.feature.downloads.service.DownloadServiceStarter
import app.omnisonic.shell.OmnisonicApp
import app.omnisonic.style.ObservableStyleTokenSource
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.flow.MutableStateFlow

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var outboxSync: Provider<OutboxSyncControl>

    @Inject
    lateinit var downloadStarter: Provider<DownloadServiceStarter>

    @Inject
    lateinit var librarySync: Provider<LibrarySyncLauncher>

    @Inject
    lateinit var styleTokenSource: ObservableStyleTokenSource

    /** A notification tap is a one-shot request; the shell reports consumption. */
    private val openDownloads = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // D-120: one deliberate edge-to-edge host policy. The window reaches every
        // physical edge on API 29+; non-player content keeps its own bar insets.
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            val request by openDownloads.collectAsState()
            OmnisonicApp(
                openDownloadsRequest = request,
                onOpenDownloadsHandled = { openDownloads.value = false },
                tokenSource = styleTokenSource,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        outboxSync.get().requestDrain()
        downloadStarter.get().start()
        librarySync.get().syncOnAppOpen()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == DownloadNotificationActions.ACTION_OPEN_DOWNLOADS) {
            openDownloads.value = true
        }
    }
}
