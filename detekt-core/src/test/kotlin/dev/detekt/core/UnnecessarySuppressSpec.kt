package dev.detekt.core

import dev.detekt.api.Issue
import dev.detekt.api.Severity
import dev.detekt.core.baseline.baselineId
import dev.detekt.core.rules.createRuleProviders
import dev.detekt.test.utils.compileForTest
import dev.detekt.tooling.api.AnalysisMode
import org.assertj.core.api.Assertions.assertThat
import org.intellij.lang.annotations.Language
import org.jetbrains.kotlin.psi.KtFile
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.io.path.writeText

class UnnecessarySuppressSpec {
    @TempDir
    @Suppress("VarCouldBeVal")
    private lateinit var tempDir: Path

    private val config = yamlConfigFromContent(
        """
            style:
              UnnecessarySuppress:
                active: true
                severity: warning
              EqualsNullCall:
                active: true
              UnusedParameter:
                active: true
              MagicNumber:
                active: false
              WildcardImport:
                active: true
                excludes: ['**/*.kt']
            empty-blocks:
              EmptyFunctionBlock:
                active: true
                aliases: ['OtherName']
        """.trimIndent()
    )

    @ParameterizedTest
    @ValueSource(
        strings = ["EmptyFunctionBlock", "detekt:EmptyFunctionBlock", "detekt.empty-blocks.EmptyFunctionBlock"]
    )
    fun `distinguishes individual arguments and preserves unrelated findings`(id: String) {
        val code = """
            @Suppress("EqualsNullCall", "$id")
            fun check(value: String) = value.equals(null)

            fun empty() {}
        """.trimIndent()

        val issues = analyze(sourceFile(code))

        assertThat(issues.map { it.ruleInstance.id })
            .containsExactlyInAnyOrder("UnnecessarySuppress", "EmptyFunctionBlock")
        val unused = issues.single { it.ruleInstance.id == "UnnecessarySuppress" }
        assertThat(unused.severity).isEqualTo(Severity.Warning)
        assertThat(unused.location.source.line).isEqualTo(1)
        assertThat(unused.message).contains(id)
    }

    @Test
    fun `only the closest matching declaration consumes a finding`() {
        val code = """
            @Suppress("EmptyFunctionBlock")
            class Example {
                @Suppress("empty-blocks:EmptyFunctionBlock")
                fun empty() {}
            }
        """.trimIndent()

        val issues = analyze(sourceFile(code))

        assertThat(issues.single().ruleInstance.id).isEqualTo("UnnecessarySuppress")
        assertThat(issues.single().location.source.line).isEqualTo(1)
    }

    @Test
    fun `ignores aliases and rules that did not run on this file`() {
        val code = """
            @file:Suppress("EqualsNullCall")

            @Suppress("EqualsNullCall", "UnusedParameter", "MagicNumber", "WildcardImport",
                "UNUSED_PARAMETER", "OtherName", "empty-blocks", "Unknown")
            fun example() = Unit
        """.trimIndent()

        assertThat(analyze(sourceFile(code))).isEmpty()
    }

    @Test
    fun `the same unused suppression on different declarations has distinct baseline IDs`() {
        val code = """
            @Suppress("EmptyFunctionBlock")
            fun first() = Unit

            @Suppress("EmptyFunctionBlock")
            fun second() = Unit
        """.trimIndent()

        val issues = analyze(sourceFile(code))

        assertThat(issues.map { it.baselineId }).hasSize(2).doesNotHaveDuplicates()
    }

    @Test
    fun `the rule can itself be suppressed`() {
        val code = """
            @Suppress("UnnecessarySuppress", "EmptyFunctionBlock")
            fun example() = Unit
        """.trimIndent()

        assertThat(analyze(sourceFile(code))).isEmpty()
    }

    @Test
    fun `tracks used suppressions independently for each file in parallel`() {
        val used = sourceFile("""@Suppress("EmptyFunctionBlock") fun foo() {}""", "Used.kt")
        val unused = sourceFile("""@Suppress("EmptyFunctionBlock") fun bar() = Unit""", "Unused.kt")

        val issues = analyze(used, unused)

        assertThat(issues.single().ruleInstance.id).isEqualTo("UnnecessarySuppress")
        assertThat(issues.single().location.path.fileName.toString()).isEqualTo("Unused.kt")
    }

    private fun sourceFile(@Language("kotlin") code: String, name: String = "Test.kt"): KtFile {
        val path = tempDir.resolve(name)
        path.writeText(code)
        return compileForTest(path)
    }

    private fun analyze(vararg files: KtFile): List<Issue> =
        createProcessingSettings(config = config) {
            project { basePath = tempDir }
            execution {
                parallelAnalysis = files.size > 1
                executorService = null
            }
        }.use { settings ->
            val rules = getRules(AnalysisMode.Light, settings.createRuleProviders(), config, settings::debug)
                .filter { it.ruleInstance.active }
            Analyzer(settings, rules, emptyList(), AnalysisMode.Light).run(files.toList())
        }
}
