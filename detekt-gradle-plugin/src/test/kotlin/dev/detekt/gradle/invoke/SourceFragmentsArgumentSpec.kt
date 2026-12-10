package dev.detekt.gradle.invoke

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SourceFragmentsArgumentSpec(@param:TempDir private val projectDir: File) {

    @Test
    fun `no fragments produce no arguments`() {
        val subject = SourceFragmentsArgument(emptyList(), projectDir)

        assertThat(subject.toArgument()).isEmpty()
    }

    @Test
    fun `fragments are passed with absolute sources and refines edges`() {
        val subject = SourceFragmentsArgument(
            listOf(
                SourceFragment("commonMain", listOf("src/commonMain/kotlin"), emptyList()),
                SourceFragment("jvmMain", listOf("src/jvmMain/kotlin", "src/jvmMain/extra"), listOf("commonMain")),
            ),
            projectDir,
        )

        assertThat(subject.toArgument()).containsExactly(
            "-Xfragments=commonMain,jvmMain",
            "-Xfragment-sources=" + listOf(
                "commonMain:${projectDir.resolve("src/commonMain/kotlin").absolutePath}",
                "jvmMain:${projectDir.resolve("src/jvmMain/kotlin").absolutePath}",
                "jvmMain:${projectDir.resolve("src/jvmMain/extra").absolutePath}",
            ).joinToString(","),
            "-Xfragment-refines=jvmMain:commonMain",
        )
    }

    @Test
    fun `sources outside of the project directory stay absolute`() {
        val outside = File(projectDir.parentFile, "generated").absoluteFile
        val subject = SourceFragmentsArgument(
            listOf(SourceFragment("main", listOf(outside.path), emptyList())),
            projectDir,
        )

        assertThat(subject.toArgument()).containsExactly(
            "-Xfragments=main",
            "-Xfragment-sources=main:${outside.path}",
        )
    }
}
