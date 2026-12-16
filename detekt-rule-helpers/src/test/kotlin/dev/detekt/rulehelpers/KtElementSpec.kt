package dev.detekt.rulehelpers

import dev.detekt.test.utils.compileContentForTest
import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtLiteralStringTemplateEntry
import org.jetbrains.kotlin.psi.KtParenthesizedExpression
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.jetbrains.kotlin.psi.psiUtil.findDescendantOfType
import org.junit.jupiter.api.Test

internal class KtElementSpec {

    @Test
    fun `returns callee for call expression`() {
        val call = compileContentForTest("fun test() { foo() }")
            .findDescendantOfType<KtCallExpression>()!!
        assertThat(call.getCalleeExpressionIfAny()?.text).isEqualTo("foo")
    }

    @Test
    fun `returns callee for qualified call expression`() {
        val qualified = compileContentForTest("fun test(a: Any) { a.toString() }")
            .findDescendantOfType<KtDotQualifiedExpression>()!!
        assertThat(qualified.getCalleeExpressionIfAny()?.text).isEqualTo("toString")
    }

    @Test
    fun `returns callee for parenthesized call expression`() {
        val parenthesized = compileContentForTest("fun test() { (foo()) }")
            .findDescendantOfType<KtParenthesizedExpression>()!!
        assertThat(parenthesized.getCalleeExpressionIfAny()?.text).isEqualTo("foo")
    }

    @Test
    fun `returns self for simple name expression`() {
        val name = compileContentForTest("fun test(a: Int) = a")
            .findDescendantOfType<KtSimpleNameExpression>()!!
        assertThat(name.getCalleeExpressionIfAny()).isSameAs(name)
    }

    @Test
    fun `returns operation reference for binary expression`() {
        val binary = compileContentForTest("fun test(a: Int, b: Int) = a + b")
            .findDescendantOfType<KtBinaryExpression>()!!
        assertThat(binary.getCalleeExpressionIfAny()?.text).isEqualTo("+")
    }

    @Test
    fun `returns null for expression without callee`() {
        val literal = compileContentForTest("""val s = "foo"""")
            .findDescendantOfType<KtLiteralStringTemplateEntry>()!!
        assertThat(literal.getCalleeExpressionIfAny()).isNull()
    }
}
