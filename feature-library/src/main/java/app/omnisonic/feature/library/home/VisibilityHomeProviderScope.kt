package app.omnisonic.feature.library.home

import app.omnisonic.core.data.db.ProfileScope
import app.omnisonic.core.data.search.ProviderVisibilityStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Current provider scope for Home: the user's hidden-provider preference,
 * folded into `ProfileScope` exactly like `SearchRepository` does. Home reads
 * only this preference — provider availability is not consulted, because a
 * Home refresh must not depend on network state.
 */
@Singleton
class VisibilityHomeProviderScope @Inject constructor(
    private val visibility: ProviderVisibilityStore,
) : HomeProviderScope {

    override suspend fun current(): ProfileScope =
        ProfileScope(excludedProviderIds = visibility.hiddenProviderIds.first().toList())
}
