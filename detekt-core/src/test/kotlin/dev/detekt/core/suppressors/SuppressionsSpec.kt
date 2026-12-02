package dev.detekt.core.suppressors

import dev.detekt.api.RuleSetId
import dev.detekt.test.utils.compileContentForTest
import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.psiUtil.findDescendantOfType
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class SuppressionsSpec {

    private fun KtElement.isSuppressedBy(): Boolean =
        checkSuppressed("RuleName", setOf("alias1", "alias2"), RuleSetId("RuleSetId"))

    /** Whether [isSuppressedBy] says so, checking that a [SuppressionCache] agrees, before and after caching. */
    private fun KtElement.checkSuppressed(id: String, aliases: Set<String>, ruleSetId: RuleSetId?): Boolean {
        val uncached = isSuppressedBy(id, aliases, ruleSetId)
        val cache = SuppressionCache()
        assertThat(cache.isSuppressed(this, id, aliases, ruleSetId)).isEqualTo(uncached)
        assertThat(cache.isSuppressed(this, id, aliases, ruleSetId)).isEqualTo(uncached)
        return uncached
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
        strings = [
            "all",
            "All",
            "ALL",
            "RuleName",
            "RuleSetId",
            "RuleSetId.RuleName",
            "RuleSetId:RuleName",
            "alias1",
            "alias2",
        ]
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
    fun `rule set ids only suppress when the rule set is known`() {
        val file = compileContentForTest("""@file:Suppress("RuleSetId", "RuleSetId.Other", "RuleSetId:Other")""")
        assertThat(file.checkSuppressed("Other", emptySet(), null)).isFalse()
        assertThat(file.checkSuppressed("Third", emptySet(), RuleSetId("RuleSetId"))).isTrue()
        assertThat(file.checkSuppressed("Other", emptySet(), RuleSetId("OtherSet"))).isFalse()
    }

    @Test
    fun `one cache answers for different rules of a file`() {
        val file = compileContentForTest(
            """
                @Suppress("RuleA", "Set2")
                class OneClass {
                    @SuppressWarnings("detekt:RuleB")
                    fun function(parameter: String) = Unit
                }
            """.trimIndent()
        )
        val cache = SuppressionCache()
        val parameter = file.getMethodParameter()
        val set1 = RuleSetId("Set1")
        assertThat(cache.isSuppressed(parameter, "RuleA", emptySet(), set1)).isTrue()
        assertThat(cache.isSuppressed(parameter, "RuleB", emptySet(), set1)).isTrue()
        assertThat(cache.isSuppressed(parameter, "RuleC", emptySet(), set1)).isFalse()
        assertThat(cache.isSuppressed(parameter, "RuleC", setOf("RuleB"), set1)).isTrue()
        assertThat(cache.isSuppressed(parameter, "RuleC", emptySet(), RuleSetId("Set2"))).isTrue()
        assertThat(cache.isSuppressed(file.getClass(), "RuleB", emptySet(), set1)).isFalse()
        assertThat(cache.isSuppressed(file, "RuleA", emptySet(), set1)).isFalse()
    }

    @Test
    fun neverSuppressForbiddenSuppress() {
        val file = compileContentForTest("""@file:Suppress("ForbiddenSuppress")""")
        assertThat(file.checkSuppressed("ForbiddenSuppress", emptySet(), null)).isFalse()
    }

    @Test
    fun neverSuppressForbiddenSuppress_withSlashId() {
        val file = compileContentForTest("""@file:Suppress("ForbiddenSuppress/foo")""")
        assertThat(file.checkSuppressed("ForbiddenSuppress", emptySet(), null)).isFalse()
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
