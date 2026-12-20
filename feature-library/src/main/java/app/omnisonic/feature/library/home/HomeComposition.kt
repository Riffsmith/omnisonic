package app.omnisonic.feature.library.home

import app.omnisonic.core.model.style.HomeSection as StyleHomeSection
import app.omnisonic.core.model.style.StyleHome
import app.omnisonic.style.ResolvedHomeLayout
import app.omnisonic.style.resolveHomeLayout
import kotlinx.coroutines.flow.Flow

/**
 * The ordered, hideable Home composition TODO 7a renders (D-99/D-111): the
 * style document's `home.sections` resolved into a typed layout. The screen
 * reads this for order and visibility and [HomeRowsSource] for content, so the
 * two stay separate: composition is configuration, rows are catalog data.
 */
data class HomeComposition(val layout: ResolvedHomeLayout) {

    /** Every section the document lists, hidden ones included, in document order. */
    val sections: List<StyleHomeSection> get() = layout.sections.map { it.section }

    /** The sections the screen renders, in document order. */
    val visibleSections: List<StyleHomeSection> get() = layout.visibleSections

    /** A document with no section at all — "nothing configured", not "all hidden". */
    val isEmpty: Boolean get() = layout.isEmpty

    /** Sections exist but every one is hidden. */
    val allHidden: Boolean get() = layout.allHidden

    fun visibleKinds(): Set<HomeSectionKind> = visibleSections.map { it.toKind() }.toSet()

    companion object {
        val DEFAULT: HomeComposition = of(StyleHome())

        fun of(home: StyleHome): HomeComposition = HomeComposition(resolveHomeLayout(home))
    }
}

/** The composition entry's kind in the read model's vocabulary. */
fun StyleHomeSection.toKind(): HomeSectionKind = when (this) {
    StyleHomeSection.RECENTLY_PLAYED -> HomeSectionKind.RECENTLY_PLAYED
    StyleHomeSection.RECENTLY_ADDED -> HomeSectionKind.RECENTLY_ADDED
    StyleHomeSection.MOST_PLAYED -> HomeSectionKind.MOST_PLAYED
    StyleHomeSection.FAVORITES -> HomeSectionKind.FAVORITES
}

/**
 * Lazy key for one rendered row. The section kind is part of the key because
 * the same song or album can legitimately appear in more than one section; the
 * item's own key then keeps it stable across a refresh and a reorder.
 */
fun HomeSectionKind.rowKey(item: HomeItem): String = "${name}:${item.key}"

/**
 * The Home screen's composition port. Production observes the active style's
 * resolved `home` list, so an order or visibility write applies live; a test
 * supplies its own flow.
 */
fun interface HomeCompositionSource {
    fun composition(): Flow<HomeComposition>
}
