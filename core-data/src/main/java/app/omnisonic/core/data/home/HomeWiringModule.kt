package app.omnisonic.core.data.home

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class HomeWiringModule {

    @Binds
    @Singleton
    abstract fun homeReadAdapter(impl: RoomHomeReadAdapter): HomeReadAdapter
}
