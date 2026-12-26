package dev.detekt.rules.style

import dev.detekt.api.Config
import dev.detekt.api.Configuration
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import dev.detekt.api.config
import dev.detekt.api.valuesWithReason
import dev.detekt.psi.FunctionMatcher.Companion.fromFunctionSignature
import dev.detekt.rules.style.ForbiddenMethodCall.ForbiddenMethod
import org.jetbrains.kotlin.analysis.api.components.resolveToCall
import org.jetbrains.kotlin.analysis.api.resolution.singleFunctionCallOrNull
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.symbols.allOverriddenSymbols
import org.jetbrains.kotlin.psi.KtCallExpression

/**
 * Reports all usages of method, or constructor calls for which using named parameters are forbidden.
 * This rule can be useful for some method/constructor where using the parameter
 * name doesn't give add any value to it and only makes the code more verbose
 *
 * This rule allows to set a list of forbidden [methods] or constructors. These can be used to
 * discourage the use named parameters.
 *
 * <noncompliant>
 * fun foo() {
 *     // `id =` here adds no value
 *     painterResource(id = R.drawable.ic_close)
 * }
 * </noncompliant>
 *
 * <compliant>
 * fun foo() {
 *     painterResource(R.drawable.ic_close)
 * }
 * </compliant>
 */
class ForbiddenNamedParam(config: Config) :
    Rule(
        config,
        "Mark the methods/constructors where using named param is forbidden."
    ),
    RequiresAnalysisApi {

    @Configuration(
        "List of fully qualified method signatures for which are named param is forbidden. " +
            "See the [function signature syntax](https://detekt.dev/docs/next/introduction/function-signatures)."
    )
    private val methods: List<ForbiddenMethod> by config(
        valuesWithReason()
    ) { list ->
        list.map { ForbiddenMethod(fromFunctionSignature(it.value), it.reason) }
    }

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        check(expression)
    }

    private fun check(expression: KtCallExpression) {
        if (expression.valueArguments.none { it.isNamed() }) return
        analyze(expression) {
            expression.resolveToCall()?.singleFunctionCallOrNull()?.let {
                sequence {
                    yield(it.symbol)
                    yieldAll(it.symbol.allOverriddenSymbols)
                }
            }?.forEach { symbol ->
                methods.find { it.value.match(symbol) }?.let { matchingMethod ->
                    val message = if (matchingMethod.reason != null) {
                        "The method `${matchingMethod.value}` has been forbidden from using named " +
                            "param: ${matchingMethod.reason}"
                    } else {
                        "The method `${matchingMethod.value}` has been forbidden from using named " +
                            "param in the detekt config."
                    }
                    report(Finding(Entity.from(expression), message))
                }
            }
        }
    }
}
