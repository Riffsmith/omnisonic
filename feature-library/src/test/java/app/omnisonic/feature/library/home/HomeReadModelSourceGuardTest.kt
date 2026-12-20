package app.omnisonic.feature.library.home

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Assert.fail
import org.junit.Test

/**
 * TODO 7a0: the Home read model is data-only. No composable queries the
 * catalog, no Home file outside `:core-data` touches Room, and the adapter
 * itself reaches no provider or network client, so a Home refresh is a local
 * read that works offline.
 */
class HomeReadModelSourceGuardTest {

    @Test
    fun `the home read model has no composable and no database access`() {
        val files = featureHomeFiles()

        val violations = files.flatMap { file ->
            forbiddenIn(
                file,
                listOf(
                    "androidx.compose.",
                    "androidx.room.",
                    "OmnisonicDatabase",
                    "core.data.db.dao",
                ),
            )
        }

        if (violations.isNotEmpty()) {
            fail("Home read model must not compose or query:\n" + violations.joinToString("\n"))
        }
    }

    @Test
    fun `the home adapter reaches no provider or network client`() {
        val files = featureHomeFiles() + coreHomeFiles()

        val violations = files.flatMap { file ->
            forbiddenIn(
                file,
                listOf(
                    "app.omnisonic.provider",
                    "app.omnisonic.core.network",
                    "okhttp3",
                    "ProviderClient",
                ),
            )
        }

        if (violations.isNotEmpty()) {
            fail("Home adapter must stay a local read:\n" + violations.joinToString("\n"))
        }
    }

    @Test
    fun `the guard scans the real home source set`() {
        val featureNames = featureHomeFiles().map { it.name }
        val coreNames = coreHomeFiles().map { it.name }

        assertThat(featureNames).containsAtLeastElementsIn(
            listOf("HomeFeed.kt", "HomeRowsSource.kt", "HomeViewModel.kt"),
        )
        assertThat(coreNames).containsAtLeastElementsIn(listOf("HomeReadAdapter.kt"))
    }

    private fun forbiddenIn(file: File, tokens: List<String>): List<String> {
        val name = file.name
        return file.readLines().mapIndexedNotNull { index, line ->
            if (tokens.any { it in line }) "$name:${index + 1}" else null
        }
    }

    private fun featureHomeFiles(): List<File> =
        sourceFiles("feature-library/src/main/java/app/omnisonic/feature/library/home")

    private fun coreHomeFiles(): List<File> =
        sourceFiles("core-data/src/main/java/app/omnisonic/core/data/home")

    private fun sourceFiles(relative: String): List<File> {
        val directory = repositoryRoot().resolve(relative)
        val files = directory.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        if (files.isEmpty()) fail("no Home source files under $relative")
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
