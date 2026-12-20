package app.omnisonic.feature.library.home

import app.omnisonic.core.data.style.StyleProfileState
import app.omnisonic.core.data.style.StyleProfileStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Production composition port: the active style's already merged and validated
 * document (`StyleProfileStore.activeProfile`, D-72/D-73) resolved into the
 * Home layout. A profile that cannot be resolved falls back to the document
 * default rather than an invented order, and equal resolutions collapse to one
 * emission.
 */
@Singleton
class StyleHomeCompositionSource @Inject constructor(
    private val profileStore: StyleProfileStore,
) : HomeCompositionSource {

    override fun composition(): Flow<HomeComposition> = profileStore.activeProfile
        .map { state ->
            when (state) {
                is StyleProfileState.Resolved -> HomeComposition.of(state.document.home)
                is StyleProfileState.Unavailable -> HomeComposition.DEFAULT
            }
        }
        .distinctUntilChanged()
}
