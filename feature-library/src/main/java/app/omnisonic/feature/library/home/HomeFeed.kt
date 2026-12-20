package app.omnisonic.feature.library.home

/**
 * The four Home section kinds D-99/D-111 approve. No other kind exists, and
 * nothing here invents a content type: each kind maps to one local read.
 */
enum class HomeSectionKind {
    RECENTLY_PLAYED,
    RECENTLY_ADDED,
    MOST_PLAYED,
    FAVORITES,
}

/**
 * One rendered Home row. [key] is the stable provider/entity identity, so a
 * lazy list or a refresh comparison never depends on list position.
 */
sealed interface HomeItem {

    val key: String

    data class Song(
        val providerId: Long,
        val externalId: String,
        val songRowId: Long?,
        val title: String,
        val artist: String?,
        val albumTitle: String?,
        val imagePath: String?,
        val playedAtMs: Long? = null,
        val favoriteAt: Long? = null,
    ) : HomeItem {
        override val key: String get() = "song:$providerId:$externalId"
    }

    data class Album(
        val albumId: Long,
        val providerId: Long,
        val externalId: String?,
        val title: String,
        val artist: String?,
        val imagePath: String?,
        val playCount: Int = 0,
        val lastPlayed: Long? = null,
    ) : HomeItem {
        override val key: String get() = "album:$providerId:${externalId ?: "#$albumId"}"
    }
}

/**
 * One section's state inside a content feed: either its real rows (which may
 * be empty) or the fact that the caller hid it. Hidden is deliberately not
 * modelled as "zero rows", so an empty visible section and a hidden section
 * stay distinguishable.
 */
sealed interface HomeSection {

    val kind: HomeSectionKind

    data class Rows(
        override val kind: HomeSectionKind,
        val items: List<HomeItem>,
    ) : HomeSection {
        val isEmpty: Boolean get() = items.isEmpty()
    }

    data class Hidden(
        override val kind: HomeSectionKind,
    ) : HomeSection
}

/**
 * Home feed state. [Loading]/[Error] describe the read itself; [Content]
 * carries every section kind in Home order; [Empty] means the visible
 * sections all have zero rows, and [AllHidden] means the caller asked for no
 * section at all. Empty and AllHidden are distinct on purpose (D-99): one
 * renders "nothing to show yet", the other renders no rows because the user
 * hid them.
 */
sealed interface HomeFeedState {

    data object Loading : HomeFeedState

    data class Content(val sections: List<HomeSection>) : HomeFeedState {

        val visibleSections: List<HomeSection.Rows>
            get() = sections.filterIsInstance<HomeSection.Rows>()

        val isEmpty: Boolean get() = visibleSections.all { it.isEmpty }
    }

    data object Empty : HomeFeedState

    data object AllHidden : HomeFeedState

    data object Error : HomeFeedState
}
