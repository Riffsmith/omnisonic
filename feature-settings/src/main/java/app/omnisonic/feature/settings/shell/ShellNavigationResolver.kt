package app.omnisonic.feature.settings.shell

/**
 * First-run landing decision (D-12): an onboarding-completed shell lands on
 * `home`; an incomplete one lands on the first remaining step of the ordered
 * onboarding list. `home` is expressed as a route string so the gate stays
 * navigation-agnostic; today the only steps route to `providerSetup`.
 */
object OnboardingGate {

    const val HOME_ROUTE = "home"

    fun startRoute(prefs: ShellPreferences): String {
        if (prefs.onboardingComplete) return HOME_ROUTE
        return prefs.onboardingSteps.firstOrNull() ?: HOME_ROUTE
    }
}

