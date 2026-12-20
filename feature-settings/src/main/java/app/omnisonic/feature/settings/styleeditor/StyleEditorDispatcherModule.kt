package app.omnisonic.feature.settings.styleeditor

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * The dispatcher the style editor runs style-document I/O on (T8E2-003). It is
 * a qualifier rather than a global so the background card's commit and read
 * paths can be proven off Main with a recording repository.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class StyleEditorIo

@Module
@InstallIn(SingletonComponent::class)
object StyleEditorDispatcherModule {

    @Provides
    @StyleEditorIo
    fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO
}
