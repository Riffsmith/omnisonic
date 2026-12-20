package app.omnisonic.style

import app.omnisonic.core.model.style.HomeSection
import app.omnisonic.core.model.style.HomeSectionEntry
import app.omnisonic.core.model.style.StyleHome
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * TODO 7a: the resolved Home composition keeps the document's order and
 * visibility, and the two persistence edits (one-step move, in-place hide) are
 * pure list transforms over the stored document.
 */
class StyleHomeLayoutTest {

    @Test
    fun `the default home resolves the four section kinds in document order`() {
        val layout = resolveHomeLayout(StyleHome())

        assertThat(layout.sections.map { it.section }).containsExactly(
            HomeSection.RECENTLY_PLAYED,
            HomeSection.RECENTLY_ADDED,
            HomeSection.MOST_PLAYED,
            HomeSection.FAVORITES,
        ).inOrder()
        assertThat(layout.sections.all { it.visible }).isTrue()
        assertThat(layout.visibleSections).hasSize(4)
    }

    @Test
    fun `a hidden entry keeps its position but leaves the visible sections`() {
        val layout = resolveHomeLayout(
            StyleHome(
                sections = listOf(
                    HomeSectionEntry(HomeSection.FAVORITES, visible = false),
                    HomeSectionEntry(HomeSection.RECENTLY_PLAYED),
                ),
            ),
        )

        assertThat(layout.sections.map { it.section })
            .containsExactly(HomeSection.FAVORITES, HomeSection.RECENTLY_PLAYED).inOrder()
        assertThat(layout.sections.map { it.visible }).containsExactly(false, true).inOrder()
        assertThat(layout.visibleSections).containsExactly(HomeSection.RECENTLY_PLAYED)
    }

    @Test
    fun `an empty document list is empty and is not all hidden`() {
        val layout = resolveHomeLayout(StyleHome(sections = emptyList()))

        assertThat(layout.isEmpty).isTrue()
        assertThat(layout.allHidden).isFalse()
        assertThat(layout.visibleSections).isEmpty()
    }

    @Test
    fun `all sections hidden is all hidden and is not empty`() {
        val layout = resolveHomeLayout(
            StyleHome(
                sections = HomeSection.entries.map { HomeSectionEntry(it, visible = false) },
            ),
        )

        assertThat(layout.isEmpty).isFalse()
        assertThat(layout.allHidden).isTrue()
        assertThat(layout.visibleSections).isEmpty()
    }

    @Test
    fun `section keys are the kind names and stay unique`() {
        val layout = resolveHomeLayout(StyleHome())

        val keys = layout.sections.map { it.key }
        assertThat(keys).containsExactly(
            HomeSection.RECENTLY_PLAYED.name,
            HomeSection.RECENTLY_ADDED.name,
            HomeSection.MOST_PLAYED.name,
            HomeSection.FAVORITES.name,
        ).inOrder()
        assertThat(keys).containsNoDuplicates()
    }

    @Test
    fun `a one-step move reorders the list and keeps each entry's visibility`() {
        val home = StyleHome(
            sections = listOf(
                HomeSectionEntry(HomeSection.FAVORITES, visible = false),
                HomeSectionEntry(HomeSection.RECENTLY_PLAYED),
            ),
        )

        val moved = home.withSectionMoved(HomeSection.RECENTLY_PLAYED, -1)

        assertThat(moved).isNotNull()
        assertThat(moved!!.sections.map { it.section })
            .containsExactly(HomeSection.RECENTLY_PLAYED, HomeSection.FAVORITES).inOrder()
        assertThat(moved.sections.map { it.visible }).containsExactly(true, false).inOrder()
        assertThat(home.sections.map { it.section })
            .containsExactly(HomeSection.FAVORITES, HomeSection.RECENTLY_PLAYED).inOrder()
    }

    @Test
    fun `illegal moves are refused before any write`() {
        val home = StyleHome()

        assertThat(home.withSectionMoved(HomeSection.RECENTLY_PLAYED, -1)).isNull()
        assertThat(home.withSectionMoved(HomeSection.FAVORITES, 1)).isNull()
        assertThat(home.withSectionMoved(HomeSection.RECENTLY_PLAYED, 0)).isNull()
        assertThat(home.withSectionMoved(HomeSection.RECENTLY_PLAYED, 2)).isNull()
        assertThat(StyleHome(sections = emptyList()).withSectionMoved(HomeSection.FAVORITES, 1)).isNull()
    }

    @Test
    fun `hiding a section changes it in place without moving it`() {
        val home = StyleHome()

        val hidden = home.withSectionVisibility(HomeSection.RECENTLY_ADDED, false)

        assertThat(hidden).isNotNull()
        assertThat(hidden!!.sections.map { it.section }).isEqualTo(
            home.sections.map { it.section },
        )
        assertThat(hidden.sections.map { it.visible })
            .containsExactly(true, false, true, true).inOrder()
    }

    @Test
    fun `an unchanged visibility and an unknown section are both reported truthfully`() {
        val home = StyleHome()

        assertThat(home.withSectionVisibility(HomeSection.FAVORITES, true)).isSameInstanceAs(home)
        assertThat(home.withSectionVisibility(HomeSection.FAVORITES, false)).isNotSameInstanceAs(home)
        assertThat(StyleHome(sections = emptyList()).withSectionVisibility(HomeSection.FAVORITES, false))
            .isNull()
    }
}
