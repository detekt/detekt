package dev.detekt.rules.style

import dev.detekt.api.Config
import dev.detekt.api.ValueWithReason
import dev.detekt.test.TestConfig
import dev.detekt.test.assertj.assertThat
import dev.detekt.test.junit.KotlinCoreEnvironmentTest
import dev.detekt.test.lintWithContext
import dev.detekt.test.toConfig
import dev.detekt.test.utils.KotlinEnvironmentContainer
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

private const val RETURN_TYPES = "returnTypes"

@KotlinCoreEnvironmentTest
class ForbiddenReturnTypeSpec(private val env: KotlinEnvironmentContainer) {

    @Nested
    inner class `functions and properties` {

        private val subject = ForbiddenReturnType(
            TestConfig(RETURN_TYPES to listOf("kotlin.Pair", "kotlin.Result"))
        )

        @Test
        fun `reports a function with an explicit forbidden return type`() {
            val code = """
                fun query(): Pair<Int, String> = 1 to "a"
            """.trimIndent()
            val findings = subject.lintWithContext(env, code)
            assertThat(findings).hasSize(1)
            assertThat(findings.first()).hasTextLocation("query")
        }

        @Test
        fun `reports a function with an inferred forbidden return type`() {
            val code = """
                fun query() = 1 to "a"
            """.trimIndent()
            val findings = subject.lintWithContext(env, code)
            assertThat(findings).hasSize(1)
            assertThat(findings.first()).hasTextLocation("query")
        }

        @Test
        fun `reports a function with a nullable forbidden return type`() {
            val code = """
                fun query(): Pair<Int, String>? = null
            """.trimIndent()
            assertThat(subject.lintWithContext(env, code)).hasSize(1)
        }

        @Test
        fun `reports a suspend function with a forbidden return type`() {
            val code = """
                suspend fun load(): Result<String> = Result.success("ok")
            """.trimIndent()
            assertThat(subject.lintWithContext(env, code)).hasSize(1)
        }

        @Test
        fun `reports a property with an explicit or inferred forbidden return type`() {
            val code = """
                val explicitProp: Pair<Int, String> = 1 to "a"
                val inferredProp = 1 to "a"
                class Holder {
                    val memberProp: Pair<Int, String>
                        get() = 1 to "a"
                }
            """.trimIndent()
            assertThat(subject.lintWithContext(env, code)).hasSize(3)
        }

        @Test
        fun `does not report a primary constructor property with a forbidden type`() {
            val code = """
                class Holder(val pair: Pair<Int, String>, var result: Result<Int>)
            """.trimIndent()
            assertThat(subject.lintWithContext(env, code)).isEmpty()
        }

        @Test
        fun `does not report non-property parameters or local variables`() {
            val code = """
                class Holder(pair: Pair<Int, String>) {
                    val first: Int = pair.first

                    fun process(input: Pair<Int, String>): Int {
                        val local = 1 to "a"
                        return input.first + local.first
                    }
                }
            """.trimIndent()
            assertThat(subject.lintWithContext(env, code)).isEmpty()
        }

        @Test
        fun `does not report overridden functions or properties`() {
            val code = """
                interface Base {
                    fun query(): Pair<Int, String>
                    val value: Pair<Int, String>
                }

                class Impl : Base {
                    override val value: Pair<Int, String> = 1 to "a"
                    override fun query(): Pair<Int, String> = value
                }
            """.trimIndent()
            val findings = subject.lintWithContext(env, code)
            assertThat(findings).hasSize(2)
            assertThat(findings[0]).hasStartSourceLocation(line = 2, column = 9)
            assertThat(findings[1]).hasStartSourceLocation(line = 3, column = 9)
        }

        @Test
        fun `does not report a forbidden type used only as a generic type argument`() {
            val code = """
                fun items(): List<Pair<Int, String>> = emptyList()
                fun <T> identity(value: T): T = value
            """.trimIndent()
            assertThat(subject.lintWithContext(env, code)).isEmpty()
        }

        @Test
        fun `reports a return type resolving to a forbidden type through a typealias`() {
            val code = """
                typealias IntString = Pair<Int, String>

                fun query(): IntString = 1 to "a"
            """.trimIndent()
            assertThat(subject.lintWithContext(env, code)).hasSize(1)
        }
    }

    @Nested
    inner class `typealias configured directly` {

        private val subject = ForbiddenReturnType(
            TestConfig(RETURN_TYPES to listOf("com.example.MyPair"))
        )

        @Test
        fun `reports a function returning a forbidden typealias`() {
            val code = """
                package com.example

                typealias MyPair = Pair<Int, String>

                fun query(): MyPair = 1 to "a"
                fun other(): Pair<Int, String> = 1 to "a"
            """.trimIndent()
            val findings = subject.lintWithContext(env, code)
            assertThat(findings).hasSize(1)
            assertThat(findings.first()).hasTextLocation("query")
        }
    }

    @Nested
    inner class `glob patterns` {

        private val subject = ForbiddenReturnType(
            TestConfig(RETURN_TYPES to listOf("com.example.internal.*", "com.example.?esult"))
        )

        @Test
        fun `reports return types matching wildcard patterns`() {
            val code = """
                fun first(): com.example.internal.Secret = com.example.internal.Secret()
                fun second(): com.example.Result = com.example.Result()
                fun allowed(): com.example.api.PublicData = com.example.api.PublicData()
            """.trimIndent()
            val findings = subject.lintWithContext(
                env,
                code,
                RESULT_DEPENDENCY,
                INTERNAL_DEPENDENCY,
                API_DEPENDENCY,
            )
            assertThat(findings).hasSize(2)
            assertThat(findings[0]).hasTextLocation("first")
            assertThat(findings[1]).hasTextLocation("second")
        }
    }

    @Nested
    inner class reasons {

        private val subject = ForbiddenReturnType(
            TestConfig(
                RETURN_TYPES to listOf(
                    ValueWithReason("kotlin.Pair", "Use a dedicated data class instead of Pair.").toConfig(),
                    "kotlin.Triple",
                )
            )
        )

        @Test
        fun `includes the configured reason in the finding`() {
            val code = """fun query(): Pair<Int, String> = 1 to "a""""
            val findings = subject.lintWithContext(env, code)
            assertThat(findings.first()).hasMessage(
                "The return type `kotlin.Pair` has been forbidden: Use a dedicated data class instead of Pair."
            )
        }

        @Test
        fun `includes the default reason when no reason is configured`() {
            val code = """fun query(): Triple<Int, String, Boolean> = Triple(1, "a", true)"""
            val findings = subject.lintWithContext(env, code)
            assertThat(findings.first()).hasMessage(
                "The return type `kotlin.Triple` has been forbidden in the detekt config."
            )
        }
    }

    @Nested
    inner class `empty configuration and suppression` {

        @Test
        fun `reports nothing when the rule has an empty configuration`() {
            val subject = ForbiddenReturnType(Config.empty)
            val code = """fun query(): Pair<Int, String> = 1 to "a""""
            assertThat(subject.lintWithContext(env, code)).isEmpty()
        }

        @Test
        fun `suppressed declaration is not reported`() {
            val subject = ForbiddenReturnType(
                TestConfig(RETURN_TYPES to listOf("kotlin.Pair"))
            )
            val code = """
                @Suppress("ForbiddenReturnType")
                fun query(): Pair<Int, String> = 1 to "a"
            """.trimIndent()
            assertThat(subject.lintWithContext(env, code)).isEmpty()
        }
    }

    private companion object {
        val RESULT_DEPENDENCY = """
            package com.example

            class Result
        """.trimIndent()

        val INTERNAL_DEPENDENCY = """
            package com.example.internal

            class Secret
        """.trimIndent()

        val API_DEPENDENCY = """
            package com.example.api

            class PublicData
        """.trimIndent()
    }
}
