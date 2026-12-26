package app.omnisonic.feature.settings.shell

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class ShellPreferencesStoreTest {

    @TempDir
    lateinit var tempDir: File

    private var scope: CoroutineScope? = null

    @AfterEach
    fun tearDown() {
        scope?.cancel()
        scope = null
    }

    private fun newScope(): CoroutineScope {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        return scope!!
    }

    private fun newStore(): ShellPreferencesStore = ShellPreferencesStore(
        PreferenceDataStoreFactory.create(
            scope = newScope(),
            produceFile = { File(tempDir, "shell-${System.nanoTime()}.preferences_pb") },
        ),
    )

    /**
     * Seeds the raw steps key through a throwaway DataStore so store-level tests
     * can start from non-default step lists (a Phase 9 tutorial insertion).
     */
    private suspend fun storeWithSteps(steps: List<String>, file: File): ShellPreferencesStore {
        val seedJob = SupervisorJob()
        val seedScope = CoroutineScope(seedJob + Dispatchers.IO)
        val seed = PreferenceDataStoreFactory.create(scope = seedScope, produceFile = { file })
        seed.edit {
            it[stringPreferencesKey("shell.onboarding_steps")] = steps.joinToString(",")
        }
        seedJob.cancel()
        withTimeoutOrNull(2_000) { while (seedJob.children.any()) delay(10) }
        return ShellPreferencesStore(
            PreferenceDataStoreFactory.create(scope = newScope(), produceFile = { file }),
        )
    }

    @Test
    fun `fresh store yields defaults`() = runTest {
        val store = newStore()

        val prefs = store.preferences.first()

        assertThat(prefs.hideSettingsWarningSuppressed).isFalse()
        assertThat(prefs.onboardingSteps)
            .isEqualTo(ShellPreferencesStore.DEFAULT_ONBOARDING_STEPS)
        assertThat(prefs.onboardingComplete).isFalse()
    }

    @Test
    fun `the style offer is unseen by default and marked when presented (D-123)`() = runTest {
        val store = newStore()

        assertThat(store.preferences.first().styleOfferSeen).isFalse()

        store.markStyleOfferSeen()

        assertThat(store.preferences.first().styleOfferSeen).isTrue()
    }

    @Test
    fun `hide settings warning suppression persists`() = runTest {
        val store = newStore()

        store.setHideSettingsWarningSuppressed(true)

        assertThat(store.preferences.first().hideSettingsWarningSuppressed).isTrue()
    }

    @Test
    fun `completing the last onboarding step exhausts the list and sets the flag (D-12)`() = runTest {
        val store = newStore()

        store.completeOnboardingStep(OnboardingSteps.PROVIDER_SETUP)
        val mid = store.preferences.first()
        assertThat(mid.onboardingSteps).containsExactly(OnboardingSteps.LIBRARY_SYNC)
        assertThat(mid.onboardingComplete).isFalse()
        assertThat(OnboardingGate.startRoute(mid)).isEqualTo(OnboardingSteps.LIBRARY_SYNC)

        store.completeOnboardingStep(OnboardingSteps.LIBRARY_SYNC)

        val prefs = store.preferences.first()
        assertThat(prefs.onboardingSteps).isEmpty()
        assertThat(prefs.onboardingComplete).isTrue()
        assertThat(OnboardingGate.startRoute(prefs)).isEqualTo(OnboardingGate.HOME_ROUTE)
    }

    @Test
    fun `completing a step that is not last keeps the gate on the next step`() = runTest {
        val store = storeWithSteps(
            listOf(OnboardingSteps.PROVIDER_SETUP, "tour"),
            File(tempDir, "steps.preferences_pb"),
        )

        store.completeOnboardingStep(OnboardingSteps.PROVIDER_SETUP)

        val prefs = store.preferences.first()
        assertThat(prefs.onboardingSteps).containsExactly("tour")
        assertThat(prefs.onboardingComplete).isFalse()
        assertThat(OnboardingGate.startRoute(prefs)).isEqualTo("tour")
    }

    @Test
    fun `preferences persist across store instances on one file`() = runTest {
        val file = File(tempDir, "shared.preferences_pb")
        val firstJob = SupervisorJob()
        scope = CoroutineScope(firstJob + Dispatchers.IO)
        val first = ShellPreferencesStore(
            PreferenceDataStoreFactory.create(scope = scope!!, produceFile = { file }),
        )
        first.setHideSettingsWarningSuppressed(true)
        first.completeOnboardingStep(OnboardingSteps.PROVIDER_SETUP)
        first.completeOnboardingStep(OnboardingSteps.LIBRARY_SYNC)
        scope?.cancel()
        withTimeoutOrNull(2_000) { while (firstJob.children.any()) delay(10) }

        val second = ShellPreferencesStore(
            PreferenceDataStoreFactory.create(scope = newScope(), produceFile = { file }),
        )
        val prefs = second.preferences.first()
        assertThat(prefs.hideSettingsWarningSuppressed).isTrue()
        assertThat(prefs.onboardingComplete).isTrue()
    }
}
