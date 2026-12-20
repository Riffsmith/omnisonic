package app.omnisonic.di

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import app.omnisonic.style.ColorEnvironment
import app.omnisonic.style.SystemDynamicSchemes
import app.omnisonic.style.toColorTokens
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * The Android side of the colour environment (`docs/omnisonic/style/style-profiles.md`
 * §Colour source, D-88/D-119). It is the only place that reads the API level,
 * the system light/dark flag or a platform dynamic scheme; `:style` receives the
 * resulting [ColorEnvironment] as a value and never touches Android itself.
 *
 * [flow] re-reads the environment on every configuration change and collapses
 * equal snapshots, so a light/dark switch (or a wallpaper change that arrives
 * as a configuration change) repaints through the one token flow exactly once.
 * [current] is the synchronous snapshot the flow starts with.
 */
class SystemColorEnvironment(private val context: Context) {

    fun current(): ColorEnvironment = ColorEnvironment(
        apiLevel = Build.VERSION.SDK_INT,
        systemDark = isSystemDark(context),
        dynamicSchemes = dynamicSchemes(),
    )

    val flow: Flow<ColorEnvironment> = callbackFlow {
        trySend(current())
        val application = context.applicationContext as? Application
        if (application == null) {
            awaitClose { }
            return@callbackFlow
        }
        val callbacks = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) {
                trySend(current())
            }

            override fun onLowMemory() = Unit

            override fun onTrimMemory(level: Int) = Unit
        }
        application.registerComponentCallbacks(callbacks)
        awaitClose { application.unregisterComponentCallbacks(callbacks) }
    }.distinctUntilChanged()

    /**
     * The system dynamic role sets from API 31 (Q11 = A). Below the floor the
     * set stays empty, which is the resolver's deterministic token/default
     * fallback rather than a partial or invented scheme.
     */
    private fun dynamicSchemes(): SystemDynamicSchemes {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return SystemDynamicSchemes()
        // A platform that cannot supply a usable scheme is not an error: the
        // resolver's deterministic token/default fallback then applies (D-88).
        return runCatching {
            SystemDynamicSchemes(
                light = dynamicLightColorScheme(context).toColorTokens(dark = false),
                dark = dynamicDarkColorScheme(context).toColorTokens(dark = true),
            )
        }.getOrDefault(SystemDynamicSchemes())
    }

    private fun isSystemDark(context: Context): Boolean {
        val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }
}
