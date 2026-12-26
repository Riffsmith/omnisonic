package app.omnisonic.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.omnisonic.core.data.db.OmnisonicDatabase
import app.omnisonic.core.model.log.LogSink
import app.omnisonic.core.model.log.OmnisonicLogger
import app.omnisonic.feature.settings.shell.MainTab
import app.omnisonic.feature.settings.shell.OnboardingGate
import app.omnisonic.feature.settings.shell.ShellPreferencesStore
import app.omnisonic.feature.settings.shell.toMainTab
import app.omnisonic.log.AppEventLog
import app.omnisonic.style.DefaultStyleTokenSource
import app.omnisonic.style.ObservableStyleTokenSource
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ShellUiState(
    val tabs: List<MainTab>,
    val startRoute: String,
    val onboardingComplete: Boolean,
    val hasProvider: Boolean,
    /**
     * D-123 Q23: the one-time, non-blocking editor offer is shown only once
     * onboarding completed and until it has been presented. It defaults to false
     * so fixed shell states (and captured goldens) never show it.
     */
    val styleOfferVisible: Boolean = false,
)

@HiltViewModel
class ShellViewModel @Inject constructor(
    private val shellPreferences: ShellPreferencesStore,
    database: OmnisonicDatabase,
    private val appEventLog: AppEventLog = AppEventLog(
        OmnisonicLogger(LogSink { _, _, _, _ -> }),
    ),
    private val tokenSource: ObservableStyleTokenSource = DefaultStyleTokenSource,
) : ViewModel() {

    fun logNavigation(route: String) = appEventLog.navigation(route)

    fun logUserAction(action: String) = appEventLog.userAction(action)

    private val providerCount = database.providerDao().countFlow()

    val state: StateFlow<ShellUiState?> = combine(
        shellPreferences.preferences,
        providerCount,
        tokenSource.tokenFlow,
    ) { prefs, count, tokens ->
        ShellUiState(
            tabs = tokens.navigation.visibleTabs.map { it.toMainTab() },
            startRoute = OnboardingGate.startRoute(prefs),
            onboardingComplete = prefs.onboardingComplete,
            hasProvider = count > 0,
            styleOfferVisible = prefs.onboardingComplete && !prefs.styleOfferSeen,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** D-123 Q23: marks the one-time editor offer as presented. */
    fun markStyleOfferSeen() {
        viewModelScope.launch { shellPreferences.markStyleOfferSeen() }
    }
}
