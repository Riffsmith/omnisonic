package app.omnisonic.style

import androidx.compose.runtime.Immutable
import app.omnisonic.core.model.style.HomeSection
import app.omnisonic.core.model.style.StyleHome

/**
 * The typed resolved Home composition (TODO 7a): the document's ordered,
 * hideable section list as a renderer needs it. Order is document order, and a
 * hidden entry keeps its position so showing it again restores the same place.
 *
 * The input is a decoded — hence duplicate-free — `StyleHome`, so resolution is
 * total and adds no policy of its own.
 *
 * Semantics (`docs/omnisonic/style/style-layout.md` §Home composition):
 * - [sections] holds every entry, hidden ones included, in document order.
 * - [visibleSections] is what the screen renders, in that same order.
 * - An empty document list is [isEmpty] ("nothing is configured"); a list whose
 *   entries are all hidden is [allHidden]. The two are different Home states
 *   (`Empty` vs `AllHidden`), never the same screen.
 * - Each section's [ResolvedHomeSection.key] is the stable lazy key, so a
 *   reorder never invalidates a row's identity.
 */
@Immutable
data class ResolvedHomeLayout(
    val sections: List<ResolvedHomeSection>,
) {
    val visibleSections: List<HomeSection>
        get() = sections.filter { it.visible }.map { it.section }

    val isEmpty: Boolean get() = sections.isEmpty()

    val allHidden: Boolean get() = sections.isNotEmpty() && sections.none { it.visible }
}

@Immutable
data class ResolvedHomeSection(
    val section: HomeSection,
    val visible: Boolean,
) {
    /** Stable across reorder and visibility changes; unique per resolved layout. */
    val key: String get() = section.name
}

fun resolveHomeLayout(home: StyleHome): ResolvedHomeLayout = ResolvedHomeLayout(
    sections = home.sections.map { entry -> ResolvedHomeSection(entry.section, entry.visible) },
)

/**
 * One-step reorder of [section] inside the stored list. The kind is the stable
 * key, so the address is unambiguous. A section the list does not carry, a
 * zero step and an off-the-end move are refused with `null` before any write;
 * a legal move changes order only and can never produce a rejected document.
 */
fun StyleHome.withSectionMoved(section: HomeSection, offset: Int): StyleHome? {
    if (offset != -1 && offset != 1) return null
    val index = sections.indexOfFirst { it.section == section }
    if (index < 0) return null
    val target = index + offset
    if (target !in sections.indices) return null
    val reordered = sections.toMutableList().apply { add(target, removeAt(index)) }
    return copy(sections = reordered)
}

/**
 * Hides or shows one section in place, keeping its list position (so hiding and
 * showing back restores the same order). A section the list does not carry is
 * refused with `null`; an already-equal visibility returns this same value, so
 * the writer can report "nothing changed" instead of committing a no-op.
 */
fun StyleHome.withSectionVisibility(section: HomeSection, visible: Boolean): StyleHome? {
    val index = sections.indexOfFirst { it.section == section }
    if (index < 0) return null
    if (sections[index].visible == visible) return this
    return copy(
        sections = sections.map { entry ->
            if (entry.section == section) entry.copy(visible = visible) else entry
        },
    )
}
