package app.omnisonic.shell

/**
 * D-120: the player hosts (the shell-level sheet and the direct `NOW_PLAYING`
 * destination) consume zero shell system-bar insets, so a `FULL_SCREEN` backdrop
 * can paint to the window edges; every other destination keeps the shell's
 * navigation-bar inset. The player screen applies its own [androidx.compose.foundation.layout.safeDrawing]
 * inset to its interactive content instead.
 */
internal enum class ShellContentInset { NAVIGATION_BARS, NONE }

internal fun shellContentInset(route: String?): ShellContentInset =
    if (route == ShellRoutes.NOW_PLAYING) ShellContentInset.NONE else ShellContentInset.NAVIGATION_BARS
