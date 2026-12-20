package app.omnisonic.feature.library.di

import app.omnisonic.feature.library.nowplaying.NowPlayingMetadataSource
import app.omnisonic.feature.library.nowplaying.RepositoryNowPlayingMetadataSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class NowPlayingModule {

    @Binds
    @Singleton
    abstract fun nowPlayingMetadataSource(impl: RepositoryNowPlayingMetadataSource): NowPlayingMetadataSource
}
