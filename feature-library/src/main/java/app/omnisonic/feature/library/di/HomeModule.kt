package app.omnisonic.feature.library.di

import app.omnisonic.feature.library.home.HomeCompositionSource
import app.omnisonic.feature.library.home.HomeProviderScope
import app.omnisonic.feature.library.home.HomeRowsSource
import app.omnisonic.feature.library.home.RepositoryHomeRowsSource
import app.omnisonic.feature.library.home.StyleHomeCompositionSource
import app.omnisonic.feature.library.home.VisibilityHomeProviderScope
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class HomeModule {

    @Binds
    @Singleton
    abstract fun homeRowsSource(impl: RepositoryHomeRowsSource): HomeRowsSource

    @Binds
    @Singleton
    abstract fun homeProviderScope(impl: VisibilityHomeProviderScope): HomeProviderScope

    @Binds
    @Singleton
    abstract fun homeCompositionSource(impl: StyleHomeCompositionSource): HomeCompositionSource
}
