package dev.detekt.core.suppressors

import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RuleSetId
import dev.detekt.api.testfixtures.createRuleInstance
import dev.detekt.test.utils.compileContentForTest
import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtStringTemplateExpression
import org.jetbrains.kotlin.psi.psiUtil.findDescendantOfType
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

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
