package dev.detekt.rules.style

import dev.detekt.api.Config
import dev.detekt.api.Configuration
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import dev.detekt.api.config
import org.jetbrains.kotlin.analysis.api.KaContextParameterApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.components.resolveToCall
import org.jetbrains.kotlin.analysis.api.resolution.singleFunctionCallOrNull
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedFunctionSymbol
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtSuperExpression

/**
 * Reports explicit calls of an `operator fun` where its operator form can be used instead.
 * See [Operator overloading](https://kotlinlang.org/docs/operator-overloading.html).
 *
 * The functions that are reported are configurable with `operators`. The supported operators are
 * `not`, `unaryPlus`, `unaryMinus`, `plus`, `minus`, `times`, `div` and `rem`.
 * The `get` and `set` functions are covered by the [ExplicitCollectionElementAccessMethod] rule.
 *
 * The rule does not report:
 * - safe calls (`a?.not()`), as an operator can't be called on a nullable type,
 * - calls with an implicit receiver (`with(a) { not() }`),
 * - calls on `super` (`super.plus(other)`), as the operator syntax can't be used on `super`,
 * - calls that are followed by another call in a call chain (`a.plus(b).forEach { }`),
 * - calls of functions that are not marked as `operator`.
 *
 * <noncompliant>
 * val isEnabled = true
 * if (isEnabled.not()) { }
 * val sum = 1.plus(2)
 * </noncompliant>
 *
 * <compliant>
 * val isEnabled = true
 * if (!isEnabled) { }
 * val sum = 1 + 2
 * </compliant>
 */
class RedundantExplicitOperatorCall(config: Config) :
    Rule(
        config,
        "Explicit call of an operator function can be replaced with its operator form."
    ),
    RequiresAnalysisApi {

    @Configuration(
        "operator functions whose explicit call is reported. " +
            "Supported values: `not`, `unaryPlus`, `unaryMinus`, `plus`, `minus`, `times`, `div`, `rem`."
    )
    private val operators: Set<String> by config(
        listOf("not", "unaryPlus", "unaryMinus", "plus", "minus", "times", "div", "rem")
    ) { it.toSet() }

    override fun visitDotQualifiedExpression(expression: KtDotQualifiedExpression) {
        super.visitDotQualifiedExpression(expression)
        val call = expression.selectorExpression as? KtCallExpression ?: return
        val name = call.calleeExpression?.text ?: return
        val operator = SUPPORTED_OPERATORS[name] ?: return
        if (name in operators && expression.isExplicitOperatorCall(call, name, operator)) {
            report(
                Finding(
                    Entity.from(expression),
                    "Explicit call of the operator function `$name` can be replaced with `${operator.symbol}`."
                )
            )
        }
    }

    private fun KtDotQualifiedExpression.isExplicitOperatorCall(
        call: KtCallExpression,
        name: String,
        operator: SupportedOperator,
    ): Boolean =
        receiverExpression !is KtSuperExpression &&
            call.hasPlainArguments(operator.argumentCount) &&
            !isFollowedByAnotherCall() &&
            analyze(call) { call.isOperatorCall(name, operator.argumentCount) }

    private fun KtCallExpression.hasPlainArguments(expectedCount: Int): Boolean =
        valueArguments.size == expectedCount &&
            lambdaArguments.isEmpty() &&
            typeArguments.isEmpty() &&
            valueArguments.none { it.isNamed() || it.isSpread }

    // `a.plus(b).forEach { }` is common in functional style code, and the operator form would need parentheses.
    private fun KtDotQualifiedExpression.isFollowedByAnotherCall(): Boolean =
        (parent as? KtQualifiedExpression)?.receiverExpression == this

    @OptIn(KaContextParameterApi::class)
    context(_: KaSession)
    private fun KtCallExpression.isOperatorCall(name: String, expectedCount: Int): Boolean {
        val function = resolveToCall()?.singleFunctionCallOrNull()?.symbol as? KaNamedFunctionSymbol
        // Calling a property (`val plus: (Int) -> Int`) resolves to `invoke`, which is an operator too.
        return function != null &&
            function.isOperator &&
            function.name.asString() == name &&
            function.valueParameters.size == expectedCount
    }

    private data class SupportedOperator(val symbol: String, val argumentCount: Int)

    private companion object {
        val SUPPORTED_OPERATORS = mapOf(
            "not" to SupportedOperator("!", 0),
            "unaryPlus" to SupportedOperator("+", 0),
            "unaryMinus" to SupportedOperator("-", 0),
            "plus" to SupportedOperator("+", 1),
            "minus" to SupportedOperator("-", 1),
            "times" to SupportedOperator("*", 1),
            "div" to SupportedOperator("/", 1),
            "rem" to SupportedOperator("%", 1),
        )
    }
}
