package app.omnisonic.feature.settings.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ShellSettingsViewModel @Inject constructor(
    private val store: ShellPreferencesStore,
) : ViewModel() {

    val preferences: StateFlow<ShellPreferences?> = store.preferences
        .map<ShellPreferences, ShellPreferences?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setNetworkLogging(enabled: Boolean) {
        viewModelScope.launch { store.setNetworkLogging(enabled) }
    }
}
