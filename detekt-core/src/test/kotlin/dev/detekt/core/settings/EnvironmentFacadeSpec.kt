package dev.detekt.core.settings

import dev.detekt.core.createNullLoggingSpec
import dev.detekt.tooling.dsl.ProcessingSpecBuilder
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatIllegalArgumentException
import org.assertj.core.api.Assertions.assertThatIllegalStateException
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.components.KaDiagnosticCheckerFilter
import org.jetbrains.kotlin.analysis.api.diagnostics.KaSeverity
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.toPath
import kotlin.io.path.writeText

class EnvironmentFacadeSpec(@param:TempDir private val root: Path) {

    private val stdlib = CharRange::class.java.protectionDomain.codeSource.location.toURI().toPath()

    private fun writeExpectActualSources(): Pair<Path, Path> {
        val common = root.resolve("src/commonMain/kotlin").createDirectories()
        val jvm = root.resolve("src/jvmMain/kotlin").createDirectories()

        common.resolve("Sample.kt").writeText(
            """
                package sample

                expect fun defaultLanguage(): String

                fun greeting(): String = "Hello " + defaultLanguage()
            """.trimIndent()
        )

        jvm.resolve("Sample.jvm.kt").writeText(
            """
                package sample

                actual fun defaultLanguage(): String = "en"
            """.trimIndent()
        )

        return common to jvm
    }

    private fun errorsOf(init: ProcessingSpecBuilder.() -> Unit): List<String> {
        val spec = createNullLoggingSpec(init)

        return EnvironmentFacade(spec.projectSpec, spec.compilerSpec, spec.loggingSpec).use { facade ->
            facade.ktFiles.flatMap { file ->
                analyze(file) {
                    file.collectDiagnostics(KaDiagnosticCheckerFilter.ONLY_COMMON_CHECKERS)
                        .filter { it.severity == KaSeverity.ERROR }
                        .map { "${file.name}: ${it.defaultMessage}" }
                }
            }
        }
    }

    @Test
    fun `expect and actual in separate fragments are resolved without errors`() {
        val (common, jvm) = writeExpectActualSources()

        val errors = errorsOf {
            project { inputPaths = listOf(common, jvm) }
            compiler {
                classpath = listOf(stdlib)
                freeCompilerArgs = listOf(
                    "-Xmulti-platform",
                    "-Xfragments=commonMain,jvmMain",
                    "-Xfragment-sources=commonMain:$common,jvmMain:$jvm",
                    "-Xfragment-refines=jvmMain:commonMain",
                )
            }
        }

        assertThat(errors).isEmpty()
    }

    @Test
    fun `all files of all fragments are analysed`() {
        val (common, jvm) = writeExpectActualSources()

        val spec = createNullLoggingSpec {
            project { inputPaths = listOf(common, jvm) }
            compiler {
                classpath = listOf(stdlib)
                freeCompilerArgs = listOf(
                    "-Xmulti-platform",
                    "-Xfragments=commonMain,jvmMain",
                    "-Xfragment-sources=commonMain:$common,jvmMain:$jvm",
                    "-Xfragment-refines=jvmMain:commonMain",
                )
            }
        }

        val names = EnvironmentFacade(spec.projectSpec, spec.compilerSpec, spec.loggingSpec).use { facade ->
            facade.ktFiles.map { it.name }
        }

        assertThat(names).containsExactlyInAnyOrder("Sample.kt", "Sample.jvm.kt")
    }

    @Test
    fun `expect and actual without fragment information are reported as one module`() {
        val (common, jvm) = writeExpectActualSources()

        val errors = errorsOf {
            project { inputPaths = listOf(common, jvm) }
            compiler {
                classpath = listOf(stdlib)
                freeCompilerArgs = listOf("-Xmulti-platform")
            }
        }

        assertThat(errors).isNotEmpty()
    }

    @Test
    fun `sources without fragment information are analysed as before`() {
        val dir = root.resolve("src/main/kotlin").createDirectories()
        dir.resolve("Plain.kt").writeText("fun plain(): String = \"plain\"")

        val errors = errorsOf {
            project { inputPaths = listOf(dir) }
            compiler { classpath = listOf(stdlib) }
        }

        assertThat(errors).isEmpty()
    }

    @Test
    fun `fragment sources can be single files as passed by the Kotlin Gradle plugin`() {
        val (common, jvm) = writeExpectActualSources()

        val errors = errorsOf {
            project { inputPaths = listOf(common, jvm) }
            compiler {
                classpath = listOf(stdlib)
                freeCompilerArgs = listOf(
                    "-Xmulti-platform",
                    "-Xfragments=commonMain,jvmMain",
                    "-Xfragment-sources=" +
                        "commonMain:${common.resolve("Sample.kt")},jvmMain:${jvm.resolve("Sample.jvm.kt")}",
                    "-Xfragment-refines=jvmMain:commonMain",
                )
            }
        }

        assertThat(errors).isEmpty()
    }

    @Test
    fun `files outside of all fragments can use declarations of the fragments`() {
        val (common, jvm) = writeExpectActualSources()
        val other = root.resolve("src/other").createDirectories()
        other.resolve("Other.kt").writeText(
            """
                package sample

                fun other(): String = greeting() + defaultLanguage()
            """.trimIndent()
        )

        val errors = errorsOf {
            project { inputPaths = listOf(common, jvm, other) }
            compiler {
                classpath = listOf(stdlib)
                freeCompilerArgs = listOf(
                    "-Xmulti-platform",
                    "-Xfragments=commonMain,jvmMain",
                    "-Xfragment-sources=commonMain:$common,jvmMain:$jvm",
                    "-Xfragment-refines=jvmMain:commonMain",
                )
            }
        }

        assertThat(errors).isEmpty()
    }

    @Test
    fun `fragment sources must name a declared fragment`() {
        val (common, jvm) = writeExpectActualSources()

        assertThatIllegalStateException().isThrownBy {
            errorsOf {
                project { inputPaths = listOf(common, jvm) }
                compiler {
                    freeCompilerArgs = listOf("-Xfragments=commonMain", "-Xfragment-sources=jvmMain:$jvm")
                }
            }
        }.withMessageContaining("jvmMain")
    }

    @Test
    fun `fragment arguments must have a fragment name and a value`() {
        val (common, jvm) = writeExpectActualSources()

        assertThatIllegalArgumentException().isThrownBy {
            errorsOf {
                project { inputPaths = listOf(common, jvm) }
                compiler {
                    freeCompilerArgs = listOf("-Xfragments=commonMain", "-Xfragment-refines=commonMain")
                }
            }
        }.withMessageContaining("-Xfragment-refines")
    }

    @Test
    fun `cyclic fragment refines are rejected`() {
        val (common, jvm) = writeExpectActualSources()

        assertThatIllegalStateException().isThrownBy {
            errorsOf {
                project { inputPaths = listOf(common, jvm) }
                compiler {
                    freeCompilerArgs = listOf(
                        "-Xfragments=commonMain,jvmMain",
                        "-Xfragment-sources=commonMain:$common,jvmMain:$jvm",
                        "-Xfragment-refines=jvmMain:commonMain,commonMain:jvmMain",
                    )
                }
            }
        }.withMessageContaining("Cyclic -Xfragment-refines: commonMain -> jvmMain -> commonMain")
    }
}
