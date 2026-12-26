package dev.detekt.rules.ktlintwrapper

import dev.detekt.api.Config
import dev.detekt.rules.ktlintwrapper.wrappers.FunctionSignature
import dev.detekt.rules.ktlintwrapper.wrappers.NoEmptyFirstLineInClassBody
import dev.detekt.rules.ktlintwrapper.wrappers.TrailingCommaOnDeclarationSite
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * The entity signature is part of the baseline ID, so it has to stay stable across releases.
 * It is built from the node ktlint was visiting when it reported the finding, not from the leaf element at the
 * reported offset, which is often whitespace (#10017).
 */
class KtlintSignatureSpec {

    private val code = """
        interface BadClass {

            val property: String
        }

        fun badFun(
            arg1: String,
            arg2: String
        ) = arg1 + arg2
    """.trimIndent()

    @Test
    fun `NoEmptyFirstLineInClassBody uses the class body as signature`() {
        val findings = NoEmptyFirstLineInClassBody(Config.empty).lint(code, "BadClass.kt")

        assertThat(findings.map { it.entity.signature }).containsExactly("BadClass\${ val property: String }")
    }

    @Test
    fun `TrailingCommaOnDeclarationSite uses the parameter list as signature`() {
        val findings = TrailingCommaOnDeclarationSite(Config.empty).lint(code, "BadClass.kt")

        assertThat(findings.map { it.entity.signature }).containsExactly("( arg1: String, arg2: String )")
    }

    @Test
    fun `findings of one rule in different declarations get different signatures`() {
        val code = """
            fun first(
                a: String
            ) = a

            fun second(
                b: String
            ) = b
        """.trimIndent()

        val findings = TrailingCommaOnDeclarationSite(Config.empty).lint(code, "BadClass.kt")

        assertThat(findings.map { it.entity.signature }).containsExactly("( a: String )", "( b: String )")
    }

    @Test
    fun `FunctionSignature uses the function as signature`() {
        val findings = FunctionSignature(Config.empty).lint(code, "BadClass.kt")

        assertThat(findings.map { it.entity.signature }).containsOnly("fun badFun")
    }
}
