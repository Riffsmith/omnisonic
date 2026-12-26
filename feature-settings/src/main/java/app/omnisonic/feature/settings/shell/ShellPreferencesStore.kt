package app.omnisonic.feature.settings.shell

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.File

/**
 * Onboarding step identifiers. Values are shell-internal step names that double
 * as their navigation routes (reference/docs/UI_SCREENS.md §5). Extend this
 * list with new steps only — the gate itself never changes (D-12).
 */
object OnboardingSteps {
    const val PROVIDER_SETUP = "providerSetup"
    const val LIBRARY_SYNC = "librarySync"
}

data class ShellPreferences(
    val onboardingSteps: List<String>,
    val onboardingComplete: Boolean,
    val networkLoggingEnabled: Boolean = false,
    /**
     * D-123 Q23: whether the one-time post-onboarding editor offer has been
     * presented. It is the only additive storage key TODO 5f introduces; it is
     * marked on first presentation so the offer appears exactly once even if it
     * is dismissed or ignored.
     */
    val styleOfferSeen: Boolean = false,
    /** Editor preference: Hide Settings skips its blocking warning dialog. */
    val hideSettingsWarningSuppressed: Boolean = false,
)

/**
 * Shell-wide user preferences (onboarding state and editor dialog
 * suppression). Navigation composition lives in the style document, not here.
 *
 * Onboarding (D-12): the ordered [ShellPreferences.onboardingSteps] list starts
 * at [DEFAULT_ONBOARDING_STEPS]; [completeOnboardingStep] removes a finished
 * step and sets `onboardingComplete` only when the list is exhausted.
 */
class ShellPreferencesStore(
    private val dataStore: DataStore<Preferences>,
) {

    val preferences: Flow<ShellPreferences> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs ->
            ShellPreferences(
                onboardingSteps = parseSteps(prefs[Keys.ONBOARDING_STEPS]),
                onboardingComplete = prefs[Keys.ONBOARDING_COMPLETE] ?: false,
                networkLoggingEnabled = prefs[Keys.NETWORK_LOGGING] ?: false,
                styleOfferSeen = prefs[Keys.STYLE_OFFER_SEEN] ?: false,
                hideSettingsWarningSuppressed =
                    prefs[Keys.STYLE_EDITOR_NAVIGATION_HIDE_SETTINGS_WARNING] ?: false,
            )
        }

    suspend fun setHideSettingsWarningSuppressed(suppressed: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.STYLE_EDITOR_NAVIGATION_HIDE_SETTINGS_WARNING] = suppressed
        }
    }

    /** Opt-in; HTTP logging stays off until the user turns it on. */
    suspend fun setNetworkLogging(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[Keys.NETWORK_LOGGING] = enabled }
    }

    /** D-123: records that the one-time editor offer was presented. */
    suspend fun markStyleOfferSeen() {
        dataStore.edit { prefs -> prefs[Keys.STYLE_OFFER_SEEN] = true }
    }

    suspend fun completeOnboardingStep(step: String) {
        dataStore.edit { prefs ->
            val remaining = parseSteps(prefs[Keys.ONBOARDING_STEPS]) - step
            prefs[Keys.ONBOARDING_STEPS] = remaining.joinToString(STEP_SEPARATOR)
            prefs[Keys.ONBOARDING_COMPLETE] = remaining.isEmpty()
        }
    }

    private object Keys {
        val ONBOARDING_STEPS = stringPreferencesKey("shell.onboarding_steps")
        val ONBOARDING_COMPLETE = booleanPreferencesKey("shell.onboarding_complete")
        val NETWORK_LOGGING = booleanPreferencesKey("shell.network_logging")
        val STYLE_OFFER_SEEN = booleanPreferencesKey("shell.style_offer_seen")
        val STYLE_EDITOR_NAVIGATION_HIDE_SETTINGS_WARNING =
            booleanPreferencesKey("styleEditor.navigation.hideSettingsWarningSuppressed")
    }

    companion object {
        val DEFAULT_ONBOARDING_STEPS = listOf(
            OnboardingSteps.PROVIDER_SETUP,
            OnboardingSteps.LIBRARY_SYNC,
        )
        const val STEP_SEPARATOR = ","

        fun create(context: Context): ShellPreferencesStore = ShellPreferencesStore(
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
                produceFile = { context.preferencesDataStoreFile("omnisonic_shell") },
            ),
        )

        fun createAt(file: File): ShellPreferencesStore = ShellPreferencesStore(
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
                produceFile = { file },
            ),
        )
    }
}

private fun parseSteps(raw: String?): List<String> {
    if (raw == null) return ShellPreferencesStore.DEFAULT_ONBOARDING_STEPS.toList()
    return raw.split(ShellPreferencesStore.STEP_SEPARATOR)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}
