package dev.detekt.rules.potentialbugs

import com.intellij.openapi.project.Project
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.tree.TokenSet
import dev.detekt.api.ActiveByDefault
import dev.detekt.api.Config
import dev.detekt.api.Configuration
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import dev.detekt.api.config
import dev.detekt.psi.FunctionMatcher
import dev.detekt.psi.isCalling
import dev.detekt.psi.pathGlobToRegex
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.components.resolveToCall
import org.jetbrains.kotlin.analysis.api.expressions.isUsedAsExpression
import org.jetbrains.kotlin.analysis.api.resolution.resolveSuccessfulSymbol
import org.jetbrains.kotlin.analysis.api.resolution.singleFunctionCallOrNull
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaClassSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaFunctionSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedFunctionSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin
import org.jetbrains.kotlin.analysis.api.symbols.containingDeclaration
import org.jetbrains.kotlin.analysis.api.symbols.symbol
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.KaFunctionType
import org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.classId
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.load.java.createJavaClassFinder
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.psi.KtArrayAccessExpression
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtExperimentalApi
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtExpressionWithLabel
import org.jetbrains.kotlin.psi.KtFunctionLiteral
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtPsiUtil
import org.jetbrains.kotlin.psi.KtReturnExpression
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.kotlin.psi.psiUtil.getQualifiedExpressionForSelectorOrThis
import org.jetbrains.kotlin.psi.psiUtil.getStrictParentOfType
import org.jetbrains.kotlin.util.OperatorNameConventions

/**
 * This rule warns on instances where a function, annotated with either `@CheckReturnValue` or `@CheckResult`,
 * returns a value but that value is not used in any way. The Kotlin compiler gives no warning for this scenario
 * normally so that's the rationale behind this rule.
 *
 * Some functions and operators are only called for their result, so ignoring it is always a mistake.
 * These are reported regardless of the configuration:
 * `toString()`, `hashCode()`, `equals()` and the operator functions `compareTo`, `contains`, `get`, `plus`,
 * `minus`, `times`, `div` and `rem`, as well as the operators `==`, `!=`, `===`, `!==`, `<`, `>`, `<=`, `>=`,
 * `+`, `-`, `*`, `/`, `%`, `&&`, `||`, `in`, `!in` and `[]`.
 *
 * fun returnsValue() = 42
 * fun returnsNoValue() {}
 *
 * <noncompliant>
 * returnsValue()
 * foo != bar // probably meant `foo = !bar`
 * </noncompliant>
 *
 * <compliant>
 * if (42 == returnsValue()) {}
 * val x = returnsValue()
 * foo = !bar
 * </compliant>
 */
@ActiveByDefault(since = "1.21.0")
class IgnoredReturnValue(config: Config) :
    Rule(
        config,
        "This call returns a value which is ignored"
    ),
    RequiresAnalysisApi {

    @Configuration("If the rule should check only methods matching to configuration, or all methods")
    private val restrictToConfig: Boolean by config(defaultValue = true)

    @Configuration(
        "List of simple glob patterns for annotation names that require return values to be used. " +
            "See the [simple glob syntax](https://detekt.dev/docs/next/introduction/glob-patterns#simple-patterns)."
    )
    private val returnValueAnnotations: List<Regex> by config(
        listOf(
            "CheckResult",
            "*.CheckResult",
            "CheckReturnValue",
            "*.CheckReturnValue"
        )
    ) {
        it.map(String::pathGlobToRegex)
    }

    @Configuration(
        "List of simple glob patterns for annotation names that skip this inspection. " +
            "See the [simple glob syntax](https://detekt.dev/docs/next/introduction/glob-patterns#simple-patterns)."
    )
    private val ignoreReturnValueAnnotations: List<Regex> by config(
        listOf(
            "CanIgnoreReturnValue",
            "*.CanIgnoreReturnValue"
        )
    ) {
        it.map(String::pathGlobToRegex)
    }

    @Configuration(
        "List of simple glob patterns for return type names that should not be ignored. " +
            "See the [simple glob syntax](https://detekt.dev/docs/next/introduction/glob-patterns#simple-patterns)."
    )
    private val returnValueTypes: List<Regex> by config(
        listOf(
            "kotlin.Function*",
            "kotlin.sequences.Sequence",
            "kotlinx.coroutines.flow.*Flow",
            "java.util.stream.*Stream",
        ),
    ) { it.map(String::pathGlobToRegex) }

    @Configuration(
        "List of function signatures which should be ignored by this rule. " +
            "Specifying fully-qualified function signature with name only (i.e. `java.time.LocalDate.now`) will " +
            "ignore all function calls matching the name. Specifying fully-qualified function signature with " +
            "parameters (i.e. `java.time.LocalDate.now(java.time.Clock)`) will ignore only function calls matching " +
            "the name and parameters exactly."
    )
    private val ignoreFunctionCall: List<FunctionMatcher> by config(emptyList<String>()) {
        it.map(FunctionMatcher::fromFunctionSignature)
    }

    @Suppress("ComplexCondition", "ReturnCount")
    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)

        analyze(expression) {
            val functionCall = expression.resolveToCall()?.singleFunctionCallOrNull() ?: return
            val symbol = functionCall.symbol
            val returnType = functionCall.signature.returnType
            if (returnType.isUnitOrNothing()) return

            if (ignoreFunctionCall.any { it.match(symbol) }) return

            if (isUsedAsExpression(expression, returnType)) return

            val annotations = symbol.annotationsWithContainers(expression)

            if (annotations.any { it in ignoreReturnValueAnnotations }) return

            if (restrictToConfig &&
                returnType !in returnValueTypes &&
                annotations.none { it in returnValueAnnotations } &&
                !symbol.isAlwaysChecked()
            ) {
                return
            }

            val messageText = expression.calleeExpression?.text ?: expression.text
            report(
                Finding(
                    Entity.from(expression),
                    message = "The call $messageText is returning a value that is ignored."
                )
            )
        }
    }

    override fun visitBinaryExpression(expression: KtBinaryExpression) {
        super.visitBinaryExpression(expression)

        if (expression.operationToken in alwaysCheckedOperators) {
            reportIfOperatorResultIgnored(expression, expression.operationReference.text)
        }
    }

    override fun visitArrayAccessExpression(expression: KtArrayAccessExpression) {
        super.visitArrayAccessExpression(expression)

        reportIfOperatorResultIgnored(expression, "[]")
    }

    @Suppress("ReturnCount")
    private fun reportIfOperatorResultIgnored(expression: KtExpression, operator: String) {
        analyze(expression) {
            val functionCall = expression.resolveToCall()?.singleFunctionCallOrNull()
            if (expression is KtArrayAccessExpression) {
                // `list[0] = 1` resolves to `set`
                val name = (functionCall?.symbol as? KaNamedFunctionSymbol)?.name
                if (name != OperatorNameConventions.GET) return
            }
            if (functionCall != null) {
                val symbol = functionCall.symbol
                if (functionCall.signature.returnType.isUnitOrNothing()) return
                if (ignoreFunctionCall.any { it.match(symbol) }) return
                if (symbol.annotationsWithContainers(expression).any { it in ignoreReturnValueAnnotations }) return
            }
            if (isUsedAsExpression(expression, functionCall?.signature?.returnType)) return

            report(
                Finding(
                    Entity.from(expression),
                    message = "The operator $operator is returning a value that is ignored."
                )
            )
        }
    }

    context(_: KaSession)
    private fun KaFunctionSymbol.annotationsWithContainers(expression: KtExpression): List<ClassId> {
        val containingDeclaration = containingDeclaration
        return buildList {
            addAll(annotations())
            addAll(containingDeclaration.annotations())
            addAll(containingDeclaration.javaPackageAnnotations(expression.resolveScope, expression.project))
        }
    }

    private fun KaDeclarationSymbol?.annotations(): List<ClassId> =
        this?.annotations?.mapNotNull { it.classId }.orEmpty()

    @Suppress("ReturnCount")
    private fun KaDeclarationSymbol?.javaPackageAnnotations(scope: GlobalSearchScope, project: Project): List<ClassId> {
        val origin = (this as? KaClassSymbol)?.origin
        if (origin != KaSymbolOrigin.JAVA_SOURCE && origin != KaSymbolOrigin.JAVA_LIBRARY) return emptyList()
        val packageFqName = this.classId?.packageFqName ?: return emptyList()
        val javaClassFinder = project.createJavaClassFinder(scope, null)
        return javaClassFinder.findPackage(packageFqName)?.annotations?.mapNotNull { it.classId }.orEmpty()
    }

    context(_: KaSession)
    private fun isUsedAsExpression(expression: KtExpression, returnType: KaType?): Boolean {
        if (returnType is KaFunctionType &&
            expression.getStrictParentOfType<KtCallExpression>()?.calleeExpression ==
            KtPsiUtil.safeDeparenthesize(expression)
        ) {
            return true
        }

        if (!expression.isUsedAsExpression) return false

        val lambda = expression.getStrictParentOfType<KtFunctionLiteral>()?.parent as? KtLambdaExpression
        if (lambda != null && expression.isLambdaResult(lambda)) {
            val parentCall = (lambda.parent as? KtValueArgument)?.getStrictParentOfType<KtCallExpression>()
            val isLambdaResultScopeFunction = parentCall?.isCalling(lambdaResultScopeFunctions) == true
            val isUsedAsExpression = parentCall?.isUsedAsExpression == true
            if (isLambdaResultScopeFunction && !isUsedAsExpression) return false
        }

        return true
    }

    context(_: KaSession)
    private fun KtExpression.isLambdaResult(lambda: KtLambdaExpression): Boolean {
        val statement = getQualifiedExpressionForSelectorOrThis().let {
            it.getStrictParentOfType<KtReturnExpression>() ?: it
        }
        return when (statement) {
            is KtReturnExpression -> {
                val symbol = lambda.functionLiteral.symbol
                val label = (statement as? KtExpressionWithLabel)?.getTargetLabel()
                @OptIn(KaExperimentalApi::class, KtExperimentalApi::class)
                label?.resolveSuccessfulSymbol() == symbol
            }

            else -> {
                val lastStatement = lambda.functionLiteral.bodyBlockExpression?.children?.lastOrNull()
                statement == lastStatement
            }
        }
    }

    private operator fun List<Regex>.contains(type: KaType?) = contains((type as? KaClassType)?.classId)

    private operator fun List<Regex>.contains(classId: ClassId?): Boolean {
        val name = classId?.asSingleFqName()?.asString() ?: return false
        return any { it.matches(name) }
    }

    companion object {
        private val lambdaResultScopeFunctions = listOf("with", "run", "let").map {
            CallableId(StandardClassIds.BASE_KOTLIN_PACKAGE, Name.identifier(it))
        }
    }
}

private val alwaysCheckedOperatorFunctions = setOf(
    OperatorNameConventions.COMPARE_TO,
    OperatorNameConventions.CONTAINS,
    OperatorNameConventions.GET,
    OperatorNameConventions.PLUS,
    OperatorNameConventions.MINUS,
    OperatorNameConventions.TIMES,
    OperatorNameConventions.DIV,
    OperatorNameConventions.REM,
)

private val alwaysCheckedOperators = TokenSet.create(
    KtTokens.EQEQ,
    KtTokens.EXCLEQ,
    KtTokens.EQEQEQ,
    KtTokens.EXCLEQEQEQ,
    KtTokens.LT,
    KtTokens.GT,
    KtTokens.LTEQ,
    KtTokens.GTEQ,
    KtTokens.PLUS,
    KtTokens.MINUS,
    KtTokens.MUL,
    KtTokens.DIV,
    KtTokens.PERC,
    KtTokens.ANDAND,
    KtTokens.OROR,
    KtTokens.IN_KEYWORD,
    KtTokens.NOT_IN,
)

context(_: KaSession)
private fun KaType.isUnitOrNothing(): Boolean =
    classId in setOf(KaStandardTypeClassIds.UNIT, KaStandardTypeClassIds.NOTHING)

private fun KaFunctionSymbol.isAlwaysChecked(): Boolean {
    val function = this as? KaNamedFunctionSymbol ?: return false
    val parameterCount = function.valueParameters.size
    // Java methods with an operator-like signature, e.g. `Future.get(long, TimeUnit)`, also count as operators
    val isKotlinOperator = function.isOperator &&
        function.origin != KaSymbolOrigin.JAVA_SOURCE &&
        function.origin != KaSymbolOrigin.JAVA_LIBRARY
    return when (function.name) {
        OperatorNameConventions.TO_STRING, OperatorNameConventions.HASH_CODE -> parameterCount == 0
        OperatorNameConventions.EQUALS -> parameterCount == 1
        else -> isKotlinOperator && function.name in alwaysCheckedOperatorFunctions
    }
}
