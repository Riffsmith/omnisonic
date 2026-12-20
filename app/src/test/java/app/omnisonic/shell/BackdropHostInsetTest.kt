package app.omnisonic.shell

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test

/**
 * T8E1-D01 decision (2026-12-01, D-120): one deliberate edge-to-edge host
 * policy. The window opts in at the Activity; the player destinations consume
 * no shell system-bar inset (their screen applies the safe-drawing inset to its
 * own content), and every non-player destination keeps the shell's
 * navigation-bar inset.
 *
 * This is a structural guard for the host split. Physical four-edge coverage
 * through both hosts on API 29/31/34/35 stays `[UNKNOWN device]`.
 */
class BackdropHostInsetTest {

    private val app = File("src/main/java/app/omnisonic/shell/OmnisonicApp.kt").readText()
    private val activity = File("src/main/java/app/omnisonic/MainActivity.kt").readText()
    private val screen = File(
        "../feature-library/src/main/java/app/omnisonic/feature/library/ui/NowPlayingScreen.kt",
    ).readText()

    @Test
    fun everyNonPlayerDestinationKeepsTheShellNavigationBarInset() {
        assertThat(shellContentInset(ShellRoutes.HOME))
            .isEqualTo(ShellContentInset.NAVIGATION_BARS)
        assertThat(shellContentInset(ShellRoutes.SETTINGS))
            .isEqualTo(ShellContentInset.NAVIGATION_BARS)
        assertThat(shellContentInset(ShellRoutes.QUEUE))
            .isEqualTo(ShellContentInset.NAVIGATION_BARS)
        assertThat(shellContentInset(null))
            .isEqualTo(ShellContentInset.NAVIGATION_BARS)

        // Both shell layouts read the decision instead of padding unconditionally.
        assertThat(app).contains("val contentInset = shellContentInset(currentRoute)")
        assertThat(
            app.split(
                "then(if (contentInset == ShellContentInset.NAVIGATION_BARS) Modifier.navigationBarsPadding() else Modifier)",
            ).size - 1,
        ).isEqualTo(2)
    }

    @Test
    fun bothPlayerHostsConsumeNoShellInset() {
        assertThat(shellContentInset(ShellRoutes.NOW_PLAYING))
            .isEqualTo(ShellContentInset.NONE)

        // The production sheet is a sibling of the padded layouts.
        assertThat(app).contains("PlayerSheetOverlay(")
        assertThat(app).contains("nowPlaying = nowPlayingSheet")
        // The direct route and the sheet share the one player screen.
        assertThat(app.split("NowPlayingRoute(").size - 1).isEqualTo(2)

        // In landscape the rail keeps its inset when the player drops the
        // content inset, so tab navigation never sits in the gesture area.
        assertThat(app).contains("modifier = if (contentInset == ShellContentInset.NAVIGATION_BARS) {")
    }

    @Test
    fun theWindowOptsIntoEdgeToEdgeAndThePlayerScreenOwnsItsContentInset() {
        assertThat(activity).contains("enableEdgeToEdge()")

        // The player screen's default is the platform safe-drawing inset, so
        // both hosts get gesture-nav and status-bar safety without the shell.
        assertThat(screen).contains("contentInsets: WindowInsets = WindowInsets.safeDrawing")
        assertThat(screen).contains(".windowInsetsPadding(contentInsets)")
        // Full-window backdrop: the surface wraps the inset content.
        assertThat(screen).contains("BackdropSurface(\n        modifier = Modifier.fillMaxSize(),")
    }

    @Test
    fun theSystemBarIconsFollowTheResolvedStyleBackground() {
        assertThat(lightSystemBarIcons(Color.White.luminance())).isTrue()
        assertThat(lightSystemBarIcons(Color.Black.luminance())).isFalse()
        assertThat(lightSystemBarIcons(0.5f)).isFalse()
        assertThat(lightSystemBarIcons(0.51f)).isTrue()
        // The opt-in call is the only window-level edge-to-edge surface.
        assertThat(app).doesNotContain("enableEdgeToEdge")
        assertThat(app).contains("SystemBarAppearance(MaterialTheme.colorScheme.background)")
    }
}
