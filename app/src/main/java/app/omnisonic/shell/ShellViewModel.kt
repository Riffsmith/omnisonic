package app.omnisonic.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.omnisonic.core.data.db.OmnisonicDatabase
import app.omnisonic.core.model.log.LogSink
import app.omnisonic.core.model.log.OmnisonicLogger
import app.omnisonic.log.AppEventLog
import app.omnisonic.feature.settings.shell.MainTab
import app.omnisonic.feature.settings.shell.OnboardingGate
import app.omnisonic.feature.settings.shell.ShellPreferencesStore
import app.omnisonic.style.NavigationLayout
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import dagger.hilt.android.lifecycle.HiltViewModel

data class ShellUiState(
    val tabs: List<MainTab>,
    val startRoute: String,
    val onboardingComplete: Boolean,
    val hasProvider: Boolean,
    val portraitNavOverride: NavigationLayout?,
    val landscapeNavOverride: NavigationLayout?,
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
) : ViewModel() {

    fun logNavigation(route: String) = appEventLog.navigation(route)

    fun logUserAction(action: String) = appEventLog.userAction(action)

    private val providerCount = database.providerDao().countFlow()

    val state: StateFlow<ShellUiState?> = combine(
        shellPreferences.preferences,
        providerCount,
    ) { prefs, count ->
        ShellUiState(
            tabs = prefs.visibleTabs,
            startRoute = OnboardingGate.startRoute(prefs),
            onboardingComplete = prefs.onboardingComplete,
            hasProvider = count > 0,
            portraitNavOverride = prefs.portraitNavOverride,
            landscapeNavOverride = prefs.landscapeNavOverride,
            styleOfferVisible = prefs.onboardingComplete && !prefs.styleOfferSeen,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** D-123 Q23: marks the one-time editor offer as presented. */
    fun markStyleOfferSeen() {
        viewModelScope.launch { shellPreferences.markStyleOfferSeen() }
    }
}
