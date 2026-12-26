package app.omnisonic.feature.settings.shell

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class OnboardingGateTest {

    private fun prefs(
        steps: List<String> = ShellPreferencesStore.DEFAULT_ONBOARDING_STEPS,
        complete: Boolean = false,
    ) = ShellPreferences(
        onboardingSteps = steps,
        onboardingComplete = complete,
    )

    @Test
    fun `flag unset lands on the first remaining step (fresh install to providerSetup)`() {
        assertThat(OnboardingGate.startRoute(prefs()))
            .isEqualTo(OnboardingSteps.PROVIDER_SETUP)
    }

    @Test
    fun `flag set lands on home (later launches)`() {
        assertThat(OnboardingGate.startRoute(prefs(complete = true)))
            .isEqualTo(OnboardingGate.HOME_ROUTE)
    }

    @Test
    fun `an inserted step routes before the later ones without touching the gate`() {
        val withTutorial = prefs(steps = listOf("tour", OnboardingSteps.PROVIDER_SETUP))
        assertThat(OnboardingGate.startRoute(withTutorial)).isEqualTo("tour")
    }

    @Test
    fun `empty step list with flag unset degrades to home`() {
        assertThat(OnboardingGate.startRoute(prefs(steps = emptyList())))
            .isEqualTo(OnboardingGate.HOME_ROUTE)
    }
}
