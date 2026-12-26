package app.omnisonic.feature.settings.di

import android.content.Context
import app.omnisonic.feature.settings.shell.ShellPreferencesStore
import app.omnisonic.feature.settings.styleeditor.NavigationWarningPreferences
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.flow.map

@Module
@InstallIn(SingletonComponent::class)
object ShellPreferencesModule {

    @Provides
    @Singleton
    fun shellPreferencesStore(@ApplicationContext context: Context): ShellPreferencesStore =
        ShellPreferencesStore.create(context)

    @Provides
    @Singleton
    fun navigationWarningPreferences(store: ShellPreferencesStore): NavigationWarningPreferences =
        object : NavigationWarningPreferences {
            override val hideSettingsWarningSuppressed =
                store.preferences.map { it.hideSettingsWarningSuppressed }

            override suspend fun setHideSettingsWarningSuppressed(suppressed: Boolean) {
                store.setHideSettingsWarningSuppressed(suppressed)
            }
        }
}
