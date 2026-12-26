package dev.detekt.core.suppressors

import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Issue
import dev.detekt.api.RuleSetId
import dev.detekt.api.Severity
import dev.detekt.api.testfixtures.createRuleInstance
import dev.detekt.core.Analyzer
import dev.detekt.core.baseline.baselineId
import dev.detekt.core.createProcessingSettings
import dev.detekt.core.getRules
import dev.detekt.core.rules.createRuleProviders
import dev.detekt.core.yamlConfigFromContent
import dev.detekt.test.utils.compileContentForTest
import dev.detekt.test.utils.compileForTest
import dev.detekt.tooling.api.AnalysisMode
import org.assertj.core.api.Assertions.assertThat
import org.intellij.lang.annotations.Language
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtStringTemplateExpression
import org.jetbrains.kotlin.psi.psiUtil.findDescendantOfType
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.io.path.writeText

class SuppressionsSpec {

    private fun KtElement.isSuppressedBy(): Boolean =
        isSuppressedBy("RuleName", setOf("alias1", "alias2"), RuleSetId("RuleSetId"))

    @Test
    fun `returns the matching argument on the nearest declaration`() {
        val file = compileContentForTest(
            """
                @Suppress("RuleName")
                class OneClass {
                    @Suppress("Other", "detekt:RuleSetId.RuleName")
                    fun function() = Unit
                }
            """.trimIndent()
        )
        val method = requireNotNull(file.findDescendantOfType<KtFunction>())
        val match = method.findSuppression("RuleName", emptySet(), RuleSetId("RuleSetId"))

        assertThat(match).isSameAs(method.annotationEntries.single().valueArguments.last().getArgumentExpression())
    }

    @Test
    fun `does not infer unused suppressions from findings on a copy`() {
        val code = """@Suppress("RuleName") class Example"""
        val file = compileContentForTest(code)
        val copy = compileContentForTest(code)
        val usage = SuppressionUsage(file)
        val argument = requireNotNull(file.findDescendantOfType<KtStringTemplateExpression>())

        usage.recordRule(createRuleInstance("RuleName"), listOf(Finding(Entity.from(copy.getClass()), "Issue")))

        assertThat(usage.isUnused(argument)).isFalse()
    }

    @Nested
    inner class DifferentSuppressLocation {
        @Nested
        inner class AtFile {
            val file = compileContentForTest(
                """
                    @file:Suppress("RuleName")
                    
                    class OneClass {
                        fun function(parameter: String) {
                            val a = 0
                        }
                    }
                    
                    fun topLevelFunction() = Unit
                """.trimIndent()
            )

            @Test
            fun file() {
                assertThat(file.isSuppressedBy()).isTrue()
            }

            @Test
            fun `class`() {
                assertThat(file.getClass().isSuppressedBy()).isTrue()
            }

            @Test
            fun method() {
                assertThat(file.getMethod().isSuppressedBy()).isTrue()
            }

            @Test
            fun methodParameter() {
                assertThat(file.getMethodParameter().isSuppressedBy()).isTrue()
            }

            @Test
            fun function() {
                assertThat(file.getFunction().isSuppressedBy()).isTrue()
            }
        }

        @Nested
        inner class AtClass {
            val file = compileContentForTest(
                """
                    @Suppress("RuleName")
                    class OneClass {
                        fun function(parameter: String) {
                            val a = 0
                        }
                    }
                    
                    fun topLevelFunction() = Unit
                """.trimIndent()
            )

            @Test
            fun file() {
                assertThat(file.isSuppressedBy()).isFalse()
            }

            @Test
            fun `class`() {
                assertThat(file.getClass().isSuppressedBy()).isTrue()
            }

            @Test
            fun method() {
                assertThat(file.getMethod().isSuppressedBy()).isTrue()
            }

            @Test
            fun methodParameter() {
                assertThat(file.getMethodParameter().isSuppressedBy()).isTrue()
            }

            @Test
            fun function() {
                assertThat(file.getFunction().isSuppressedBy()).isFalse()
            }
        }

        @Nested
        inner class AtMethod {
            val file = compileContentForTest(
                """
                    class OneClass {
                        @Suppress("RuleName")
                        fun function(parameter: String) {
                            val a = 0
                        }
                    }
                    
                    fun topLevelFunction() = Unit
                """.trimIndent()
            )

            @Test
            fun file() {
                assertThat(file.isSuppressedBy()).isFalse()
            }

            @Test
            fun `class`() {
                assertThat(file.getClass().isSuppressedBy()).isFalse()
            }

            @Test
            fun method() {
                assertThat(file.getMethod().isSuppressedBy()).isTrue()
            }

            @Test
            fun methodParameter() {
                assertThat(file.getMethodParameter().isSuppressedBy()).isTrue()
            }

            @Test
            fun function() {
                assertThat(file.getFunction().isSuppressedBy()).isFalse()
            }
        }

        @Nested
        inner class AtMethodParameter {
            val file = compileContentForTest(
                """
                    class OneClass {
                        fun function(@Suppress("RuleName") parameter: String) {
                            val a = 0
                        }
                    }
                    
                    fun topLevelFunction() = Unit
                """.trimIndent()
            )

            @Test
            fun file() {
                assertThat(file.isSuppressedBy()).isFalse()
            }

            @Test
            fun `class`() {
                assertThat(file.getClass().isSuppressedBy()).isFalse()
            }

            @Test
            fun method() {
                assertThat(file.getMethod().isSuppressedBy()).isFalse()
            }

            @Test
            fun methodParameter() {
                assertThat(file.getMethodParameter().isSuppressedBy()).isTrue()
            }

            @Test
            fun function() {
                assertThat(file.getFunction().isSuppressedBy()).isFalse()
            }
        }

        @Nested
        inner class AtFunction {
            val file = compileContentForTest(
                """
                    class OneClass {
                        fun function(parameter: String) {
                            val a = 0
                        }
                    }
                    
                    @Suppress("RuleName")
                    fun topLevelFunction() = Unit
                """.trimIndent()
            )

            @Test
            fun file() {
                assertThat(file.isSuppressedBy()).isFalse()
            }

            @Test
            fun `class`() {
                assertThat(file.getClass().isSuppressedBy()).isFalse()
            }

            @Test
            fun method() {
                assertThat(file.getMethod().isSuppressedBy()).isFalse()
            }

            @Test
            fun methodParameter() {
                assertThat(file.getMethodParameter().isSuppressedBy()).isFalse()
            }

            @Test
            fun function() {
                assertThat(file.getFunction().isSuppressedBy()).isTrue()
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["Suppress", "SuppressWarnings"])
    fun `works with both annotations`(annotation: String) {
        assertThat(compileContentForTest("""@file:$annotation("RuleName")""").isSuppressedBy()).isTrue()
    }

    @ParameterizedTest
    @ValueSource(
        strings = ["all", "All", "ALL", "RuleName", "RuleSetId", "RuleSetId.RuleName", "RuleSetId:RuleName", "alias1", "alias2"]
    )
    fun shouldSuppress(value: String) {
        assertThat(compileContentForTest("""@file:Suppress("$value")""").isSuppressedBy()).isTrue()
        assertThat(compileContentForTest("""@file:Suppress("detekt.$value")""").isSuppressedBy()).isTrue()
        assertThat(compileContentForTest("""@file:Suppress("detekt:$value")""").isSuppressedBy()).isTrue()
        assertThat(compileContentForTest("""@file:Suppress("Detekt.$value")""").isSuppressedBy()).isTrue()
    }

    @ParameterizedTest
    @ValueSource(
        strings = ["aLL", "Rulename", "RuleName2", "RuleName.RuleSetId", "RuleSetId.alias1", "RuleSetId:alias2"]
    )
    fun `should not suppress with @Suppress annotation with unexpected value`(value: String) {
        assertThat(compileContentForTest("""@file:Suppress("$value")""").isSuppressedBy()).isFalse()
        assertThat(compileContentForTest("""@file:Suppress("detekt.$value")""").isSuppressedBy()).isFalse()
        assertThat(compileContentForTest("""@file:Suppress("detekt:$value")""").isSuppressedBy()).isFalse()
        assertThat(compileContentForTest("""@file:Suppress("Detekt.$value")""").isSuppressedBy()).isFalse()
    }

    @Test
    fun checkAllAnnotations1() {
        val file = compileContentForTest(
            """
                @file:Suppress("Foo")
                @file:SuppressWarnings("RuleName")
            """.trimIndent()
        )
        assertThat(file.isSuppressedBy()).isTrue()
    }

    @Test
    fun checkAllAnnotations2() {
        val file = compileContentForTest(
            """
                @file:Suppress("RuleName")
                @file:SuppressWarnings("Foo")
            """.trimIndent()
        )
        assertThat(file.isSuppressedBy()).isTrue()
    }

    @Test
    fun neverSuppressForbiddenSuppress() {
        val file = compileContentForTest("""@file:Suppress("ForbiddenSuppress")""")
        assertThat(file.isSuppressedBy("ForbiddenSuppress", emptySet())).isFalse()
    }

    @Test
    fun neverSuppressForbiddenSuppress_withSlashId() {
        val file = compileContentForTest("""@file:Suppress("ForbiddenSuppress/foo")""")
        assertThat(file.isSuppressedBy("ForbiddenSuppress", emptySet())).isFalse()
    }

    @Nested
    inner class UnnecessarySuppress {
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

        @ParameterizedTest
        @ValueSource(strings = ["Suppress", "SuppressWarnings"])
        fun `only the closest matching declaration consumes a finding`(annotation: String) {
            val code = """
                @$annotation("EmptyFunctionBlock")
                class Example {
                    @$annotation("empty-blocks:EmptyFunctionBlock")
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
}

private fun KtFile.getClass(): KtElement = findChildByClass(KtClass::class.java)!!

private fun KtFile.getMethod(): KtElement =
    findChildByClass(KtClass::class.java)!!
        .body!!
        .children
        .single { it is KtFunction }
        .let { it as KtFunction }
        .bodyBlockExpression!!

private fun KtFile.getMethodParameter(): KtElement =
    findChildByClass(KtClass::class.java)!!
        .body!!
        .children
        .single { it is KtFunction }
        .findDescendantOfType<KtParameter>()!!

private fun KtFile.getFunction(): KtElement = findChildByClass(KtFunction::class.java)!!
