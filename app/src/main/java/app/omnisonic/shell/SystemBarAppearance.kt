package app.omnisonic.shell

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * D-120: with the deliberate edge-to-edge opt-in the system bars are transparent,
 * so their icons follow the *resolved style background* rather than the device
 * night mode. The app can force light/dark/black independently of the system.
 */
@Composable
internal fun SystemBarAppearance(background: Color) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val lightIcons = lightSystemBarIcons(background.luminance())
    SideEffect {
        val activity = view.context.activityOrNull() ?: return@SideEffect
        WindowCompat.getInsetsController(activity.window, view).apply {
            isAppearanceLightStatusBars = lightIcons
            isAppearanceLightNavigationBars = lightIcons
        }
    }
}

/** A light background needs dark icons; a dark background needs light icons. */
internal fun lightSystemBarIcons(backgroundLuminance: Float): Boolean =
    backgroundLuminance > 0.5f

private fun Context.activityOrNull(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
