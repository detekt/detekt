package dev.detekt.core.tooling

import dev.detekt.test.utils.StringPrintStream
import dev.detekt.test.utils.resourceAsPath
import dev.detekt.tooling.api.AnalysisMode
import dev.detekt.tooling.api.spec.ProcessingSpec
import dev.detekt.tooling.dsl.CompilerSpecBuilder
import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.kotlin.config.LanguageVersion
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class LifecycleSpec {

    @Test
    fun `warns with the effective language and API version when no language version is set`() {
        val output = analyzeFull { apiVersion = "2.3" }

        assertThat(output)
            .contains("No language version is set.")
            .contains("language version ${LanguageVersion.LATEST_STABLE} and API version 2.3")
    }

    @Test
    fun `does not warn when a language version is set`() {
        val output = analyzeFull { languageVersion = "2.3" }

        assertThat(output).isEmpty()
    }

    @ParameterizedTest
    @ValueSource(strings = ["-language-version 2.3", "-language-version=2.3"])
    fun `does not warn when a language version is set in the free compiler arguments`(args: String) {
        val output = analyzeFull { freeCompilerArgs = args.split(" ") }

        assertThat(output).isEmpty()
    }

    private fun analyzeFull(compilerSpec: CompilerSpecBuilder.() -> Unit): String {
        val actual = StringPrintStream()
        val spec = ProcessingSpec {
            project {
                basePath = resourceAsPath("")
                inputPaths = listOf(resourceAsPath("cases/Default.kt"))
                analysisMode = AnalysisMode.Full
            }
            compiler(compilerSpec)
            logging {
                outputChannel = actual
            }
        }

        val result = AnalysisFacade(spec).run()

        assertThat(result.error).isNull()
        return actual.toString()
    }
}
