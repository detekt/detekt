package dev.detekt.rules.potentialbugs

import dev.detekt.api.Config
import dev.detekt.test.lint
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class UncheckedReifiedCastSpec {

    private val subject = UncheckedReifiedCast(Config.empty)

    @Nested
    inner class `reports casts to reified type parameters` {

        @Test
        fun `reports casts inside an inline function with reified type parameter`() {
            val code = """
                inline fun <reified T> Any?.assumeIs(op: (T) -> Unit) {
                    op(this as T)
                }
            """.trimIndent()
            assertThat(subject.lint(code)).hasSize(1)
        }

        @Test
        fun `reports safe casts inside an inline function with reified type parameter`() {
            val code = """
                inline fun <reified T> Any?.assumeIsOrNull(op: (T?) -> Unit) {
                    op(this as? T)
                }
            """.trimIndent()
            assertThat(subject.lint(code)).hasSize(1)
        }

        @Test
        fun `reports casts to nullable reified type parameters inside an inline function`() {
            val code = """
                inline fun <reified T> Any?.assumeIsNullable(): T? {
                    return this as T?
                }
            """.trimIndent()
            assertThat(subject.lint(code)).hasSize(1)
        }

        @Test
        fun `reports casts inside lambdas of the inline function`() {
            val code = """
                inline fun <reified T> Any?.inNestedScopes() {
                    val lambda = { x: Any? -> x as T }
                    lambda(this)
                }
            """.trimIndent()
            assertThat(subject.lint(code)).hasSize(1)
        }

        @Test
        fun `reports only casts to the reified type parameter`() {
            val code = """
                inline fun <reified T> Any?.mixedCasts() {
                    println(this as T)
                    println(this as String)
                }
            """.trimIndent()
            assertThat(subject.lint(code)).hasSize(1)
        }

        @Test
        fun `reports casts inside an inline property getter`() {
            val code = """
                inline val <reified T> List<T>.firstAsT: T
                    get() {
                        val value: Any? = firstOrNull()
                        return value as T
                    }
            """.trimIndent()
            assertThat(subject.lint(code)).hasSize(1)
        }

        @Test
        fun `reports casts inside an inline property getter and setter`() {
            val code = """
                inline var <reified T> MutableList<T>.head: Any?
                    get() {
                        val value: Any? = firstOrNull()
                        return value as T
                    }
                    set(value) {
                        add(value as T)
                    }
            """.trimIndent()
            assertThat(subject.lint(code)).hasSize(2)
        }

        @Test
        fun `reports casts inside inline property accessors`() {
            val code = """
                var <reified T> MutableList<T>.head: Any?
                    inline get() {
                        val value: Any? = firstOrNull()
                        return value as T
                    }
                    inline set(value) {
                        add(value as T)
                    }
            """.trimIndent()
            assertThat(subject.lint(code)).hasSize(2)
        }

        @Test
        fun `reports casts to definitely non-nullable reified type parameter`() {
            val code = """
                inline fun <reified T> Any?.assumeNonNull(): T & Any {
                    return this as (T & Any)
                }
            """.trimIndent()
            assertThat(subject.lint(code)).hasSize(1)
        }
    }

    @Nested
    inner class `does not report other casts` {

        @Test
        fun `does not report casts in non-inline functions`() {
            val code = """
                fun <T> Any?.assumeIs(op: (T) -> Unit) {
                    op(this as T)
                }
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }

        @Test
        fun `does not report casts in inline functions without reified type parameter`() {
            val code = """
                inline fun <T> Any?.assumeIs(op: (T) -> Unit) {
                    op(this as T)
                }
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }

        @Test
        fun `does not report reified casts outside the inline function`() {
            val code = """
                inline fun <reified T> Any?.assumeIs(): T = this as T

                fun other(x: Any?) {
                    println(x as Int)
                }
            """.trimIndent()
            assertThat(subject.lint(code)).hasSize(1)
        }

        @Test
        fun `does not report type checks with is`() {
            val code = """
                inline fun <reified T> Any?.isCheck(): Boolean {
                    return this is T
                }
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }

        @Test
        fun `does not report casts to a qualified type with the same simple name`() {
            val code = """
                class Outer {
                    class T
                }

                inline fun <reified T> castToQualified(x: Any): Outer.T = x as Outer.T
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }

        @Test
        fun `does not report casts to a parameterized type`() {
            val code = """
                class Outer {
                    class T<A>
                }

                inline fun <reified T> castToParameterized(x: Any) {
                    println(x as List<*>)
                    println(x as Outer.T<*>)
                }
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }

        @Test
        fun `does not report casts to a function type`() {
            val code = """
                inline fun <reified T> castToFunction(x: Any): () -> Unit = x as () -> Unit
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }

        @Test
        fun `does not report casts in properties without reified type parameters`() {
            val code = """
                inline val <T> List<T>.firstAsT: T
                    get() {
                        val value: Any? = firstOrNull()
                        return value as T
                    }

                val <T> List<T>.nonInlineFirstAsT: T
                    get() {
                        val value: Any? = firstOrNull()
                        return value as T
                    }
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }
    }
}
