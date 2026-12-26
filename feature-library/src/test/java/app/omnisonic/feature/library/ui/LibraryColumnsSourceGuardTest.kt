package app.omnisonic.feature.library.ui

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Assert.fail
import org.junit.Test

/**
 * TODO 7b: screens read typed resolved data only (GR-2). No Library screen
 * touches a `StyleDocument`, the raw `pages` values, or the removed global grid
 * pair, and `:style` publishes the per-list groups instead.
 */
class LibraryColumnsSourceGuardTest {

    @Test
    fun `no library screen reads the document or a raw pages value`() {
        val violations = libraryUiFiles().flatMap { file ->
            forbiddenIn(
                file,
                listOf(
                    "StyleDocument",
                    ".pages",
                    "gridColumns",
                    "gridSpacing",
                ),
            )
        }

        if (violations.isNotEmpty()) {
            fail("Library screens must read the resolved group only:\n" + violations.joinToString("\n"))
        }
    }

    @Test
    fun `detail row surfaces never read a column count`() {
        val detailFiles = listOf(
            "AlbumDetailScreen.kt",
            "ArtistDetailScreen.kt",
            "GenreDetailScreen.kt",
            "PlaylistDetailScreen.kt",
            "DetailScaffold.kt",
        ).map { repositoryRoot().resolve("feature-library/src/main/java/app/omnisonic/feature/library/ui/$it") }
        val violations = detailFiles.flatMap { file -> forbiddenIn(file, listOf(".columns")) }

        if (violations.isNotEmpty()) {
            fail("Detail row surfaces must ignore columns:\n" + violations.joinToString("\n"))
        }
    }

    @Test
    fun `the style module carries no global grid pair`() {
        val tokens = repositoryRoot().resolve("style/src/main/java/app/omnisonic/style/StyleTokens.kt")
        val violations = forbiddenIn(tokens, listOf("gridColumns", "gridSpacing", "gridColumnsFor"))

        if (violations.isNotEmpty()) {
            fail("StyleTokens must not keep a screen-level grid pair:\n" + violations.joinToString("\n"))
        }
    }

    @Test
    fun `the guard scans the real library ui source set`() {
        assertThat(libraryUiFiles().map { it.name }).containsAtLeast(
            "LibraryHubScreen.kt",
            "LibrarySectionScreen.kt",
            "LibrarySectionRoute.kt",
            "LibraryColumns.kt",
        )
    }

    private fun forbiddenIn(file: File, tokens: List<String>): List<String> {
        val name = file.name
        return file.readLines().mapIndexedNotNull { index, line ->
            if (tokens.any { it in line }) "$name:${index + 1}" else null
        }
    }

    private fun libraryUiFiles(): List<File> {
        val directory = repositoryRoot()
            .resolve("feature-library/src/main/java/app/omnisonic/feature/library/ui")
        val files = directory.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        if (files.isEmpty()) fail("no Library ui source files under ${directory.path}")
        return files
    }

    private fun repositoryRoot(): File {
        var candidate: File? = File("").absoluteFile
        while (candidate != null) {
            if (File(candidate, "settings.gradle.kts").isFile) return candidate
            candidate = candidate.parentFile
        }
        throw AssertionError("repository root not found from ${File("").absolutePath}")
    }
}
