package dev.detekt.rules.style

import dev.detekt.api.Config
import dev.detekt.test.TestConfig
import dev.detekt.test.junit.KotlinCoreEnvironmentTest
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.KotlinEnvironmentContainer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

@KotlinCoreEnvironmentTest
class RedundantExplicitOperatorCallSpec(val env: KotlinEnvironmentContainer) {
    val subject = RedundantExplicitOperatorCall(Config.empty)

    @Test
    fun `reports explicit call of not`() {
        val code = """
            fun f(flag: Boolean) {
                if (flag.not()) println()
            }
        """.trimIndent()
        val findings = subject.lintWithContext(env, code)
        assertThat(findings).hasSize(1)
        assertThat(findings[0].message)
            .isEqualTo("Explicit call of the operator function `not` can be replaced with `!`.")
    }

    @Test
    fun `reports explicit call of plus`() {
        val code = """
            fun f(a: Int, b: Int) = a.plus(b)
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).hasSize(1)
    }

    @Test
    fun `reports explicit call of unaryMinus`() {
        val code = """
            fun f(a: Int) = a.unaryMinus()
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).hasSize(1)
    }

    @Test
    fun `reports explicit call of a user defined operator function`() {
        val code = """
            class Money(val amount: Int) {
                operator fun times(factor: Int) = Money(amount * factor)
            }

            fun f(money: Money) = money.times(2)
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).hasSize(1)
    }

    @Test
    fun `reports explicit call of an extension operator function`() {
        val code = """
            class Money(val amount: Int)

            operator fun Money.plus(other: Money) = Money(amount + other.amount)

            fun f(a: Money, b: Money) = a.plus(b)
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).hasSize(1)
    }

    @Test
    fun `does not report operator form`() {
        val code = """
            fun f(flag: Boolean, a: Int, b: Int) {
                if (!flag) println(a + b)
            }
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `does not report safe call`() {
        val code = """
            fun f(flag: Boolean?) {
                if (flag?.not() == true) println()
            }
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `does not report call with implicit receiver`() {
        val code = """
            fun f(flag: Boolean) = with(flag) { not() }
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `does not report call followed by another call in a call chain`() {
        val code = """
            fun f() {
                sequenceOf(1, 2, 3)
                    .filter { it % 2 == 0 }
                    .plus(42)
                    .forEach(::println)
            }
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `does not report function with the operator name that is not an operator`() {
        val code = """
            class Flag {
                fun not(): Flag = this
            }

            fun f(flag: Flag) = flag.not()
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `does not report call with named argument`() {
        val code = """
            fun f(a: Int) = a.plus(other = 1)
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `reports only the configured operators`() {
        val code = """
            fun f(flag: Boolean, a: Int, b: Int) {
                if (flag.not()) println(a.plus(b))
            }
        """.trimIndent()
        val subject = RedundantExplicitOperatorCall(TestConfig("operators" to listOf("not")))
        val findings = subject.lintWithContext(env, code)
        assertThat(findings).hasSize(1)
        assertThat(findings[0].message).contains("`not`")
    }

    @Test
    fun `does not report get even when configured`() {
        val code = """
            fun f(map: Map<String, Int>) = map.get("key")
        """.trimIndent()
        val subject = RedundantExplicitOperatorCall(TestConfig("operators" to listOf("get")))
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `does not report property access`() {
        val code = """
            fun f(s: String) = s.length
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `does not report call of a function that is not a supported operator`() {
        val code = """
            fun f(s: String) = s.trim()
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `does not report call with more arguments than the operator form takes`() {
        val code = """
            class A {
                fun plus(a: Int, b: Int): A = this
            }

            fun f(a: A) = a.plus(1, 2)
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `does not report call with a trailing lambda`() {
        val code = """
            class A {
                operator fun plus(block: () -> Unit): A = this
            }

            fun f(a: A) = a.plus { }
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `does not report call with explicit type arguments`() {
        val code = """
            class A {
                operator fun <T> plus(value: T): A = this
            }

            fun f(a: A) = a.plus<Int>(1)
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `does not report call that cannot be resolved`() {
        val code = """
            fun f(a: Unknown) = a.plus(1)
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code, allowCompilationErrors = true)).isEmpty()
    }

    @Test
    fun `does not report operator function whose parameters do not match the operator form`() {
        val code = """
            class A {
                operator fun plus(a: Int, b: Int = 0): A = this
            }

            fun f(a: A) = a.plus(1)
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code, allowCompilationErrors = true)).isEmpty()
    }

    @Test
    fun `does not report plus called on super`() {
        val code = """
            open class Base {
                operator fun plus(other: Int): Base = this
            }

            class Derived : Base() {
                fun f() = super.plus(1)
            }
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `does not report not called on super`() {
        val code = """
            open class Base {
                operator fun not(): Boolean = true
            }

            class Derived : Base() {
                fun f() = super.not()
            }
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `does not report call of a property with a function type`() {
        val code = """
            class A(val plus: (Int) -> Int, val not: () -> Boolean)

            fun f(a: A) = a.plus(1)
            fun g(a: A) = a.not()
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }

    @Test
    fun `does not report call of a property whose type has an invoke operator`() {
        val code = """
            class Subtract {
                operator fun invoke(value: Int): Int = value
            }

            class A(val minus: Subtract)

            fun f(a: A) = a.minus(1)
        """.trimIndent()
        assertThat(subject.lintWithContext(env, code)).isEmpty()
    }
}
