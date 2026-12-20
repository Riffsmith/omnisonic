package app.omnisonic.shell

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.omnisonic.feature.settings.styleeditor.StyleEditorHubScreen
import app.omnisonic.feature.settings.styleeditor.StyleEditorViewModel
import app.omnisonic.style.OmnisonicTheme

/**
 * Debug-only host for the editor session lifecycle test. The Activity owns its
 * Compose content, so `recreate()` genuinely re-runs `onCreate` and the
 * `styleEditor` back stack entry is restored by `rememberNavController`.
 * A test supplies [newViewModel]; the ViewModel is still resolved through the
 * entry's ViewModelStore, so a configuration change returns the retained one.
 */
class StyleEditorHostActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val create = checkNotNull(newViewModel) { "no editor ViewModel factory supplied" }
        val factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return create() as T
            }
        }
        setContent {
            OmnisonicTheme {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = EDITOR_ROUTE) {
                    composable(EDITOR_ROUTE) {
                        val viewModel: StyleEditorViewModel = viewModel(factory = factory)
                        probe = viewModel
                        val state by viewModel.hubState.collectAsState()
                        StyleEditorHubScreen(
                            state = state,
                            onOpenArea = {},
                            onUndo = viewModel::undo,
                            onBack = {},
                        )
                    }
                }
            }
        }
    }

    companion object {
        const val EDITOR_ROUTE: String = "styleEditor"

        @Volatile
        var newViewModel: (() -> StyleEditorViewModel)? = null

        /** The ViewModel the last composition resolved, for identity assertions. */
        @Volatile
        var probe: StyleEditorViewModel? = null
    }
}
