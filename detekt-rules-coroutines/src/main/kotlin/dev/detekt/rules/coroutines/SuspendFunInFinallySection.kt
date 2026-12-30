package dev.detekt.rules.coroutines

import com.intellij.psi.PsiElement
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.components.resolveToCall
import org.jetbrains.kotlin.analysis.api.expressions.expressionType
import org.jetbrains.kotlin.analysis.api.resolution.KaFunctionCall
import org.jetbrains.kotlin.analysis.api.resolution.successfulFunctionCallOrNull
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedFunctionSymbol
import org.jetbrains.kotlin.analysis.api.types.expandedSymbol
import org.jetbrains.kotlin.analysis.api.types.isSubtypeOf
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFinallySection
import org.jetbrains.kotlin.psi.KtPsiUtil
import org.jetbrains.kotlin.psi.psiUtil.forEachDescendantOfType

/**
 * Report usage of suspending functions within a `finally` section that are not enclosed in a non-cancellable context.
 * Without a non-cancellable context, these functions will not execute if the parent coroutine is cancelled.
 *
 * <noncompliant>
 * launch {
 *     try {
 *         suspendingWork()
 *     } finally {
 *         suspendingCleanup()
 *     }
 * }
 * </noncompliant>
 *
 * <compliant>
 * launch {
 *     try {
 *         suspendingWork()
 *     } finally {
 *         withContext(NonCancellable) { suspendingCleanup() }
 *     }
 * }
 * </compliant>
 *
 */
class SuspendFunInFinallySection(config: Config) :
    Rule(
        config,
        "Suspend functions should not be called from a 'finally' section without using 'NonCancellable' " +
            "context as they won't execute if parent coroutine scope is cancelled."
    ),
    RequiresAnalysisApi {

    override fun visitFinallySection(finallySection: KtFinallySection) {
        finallySection.forEachDescendantOfType<KtCallExpression> { expression ->
            if (shouldReport(expression, finallySection)) {
                report(Finding(Entity.from(expression.calleeExpression as PsiElement), description))
            }
        }
    }

    private fun shouldReport(expression: KtCallExpression, topParent: KtFinallySection): Boolean =
        analyze(expression) {
            val isSuspend = expression.resolveToCall()
                ?.successfulFunctionCallOrNull()
                ?.isSuspendCall()
                ?: false
            if (!isSuspend) return false

            val effectiveContext = expression.parentCallsUpTo(topParent)
                .filter { isWithContextCall(it) }
                .mapNotNull { it.valueArguments.firstOrNull()?.getArgumentExpression() }
                .map { classifyContext(it) }
                .firstOrNull { it != ContextKind.OTHER }
            effectiveContext != ContextKind.NON_CANCELLABLE
        }

    private fun KaFunctionCall<*>.isSuspendCall() = (symbol as? KaNamedFunctionSymbol)?.isSuspend ?: false

    private fun KtCallExpression.parentCallsUpTo(topParent: PsiElement) =
        generateSequence(this as PsiElement) { it.parent }
            .takeWhile { it != topParent }
            .filterIsInstance<KtCallExpression>()

    context(_: KaSession)
    private fun isWithContextCall(call: KtCallExpression): Boolean =
        call.resolveToCall()
            ?.successfulFunctionCallOrNull()
            ?.symbol
            ?.callableId
            ?.asSingleFqName()
            ?.asString() == WITH_CONTEXT_FQ_NAME

    context(_: KaSession)
    private fun classifyContext(expression: KtExpression): ContextKind {
        val unwrapped = KtPsiUtil.safeDeparenthesize(expression)
        return when {
            unwrapped is KtBinaryExpression && unwrapped.operationToken == KtTokens.PLUS -> {
                val rightKind = unwrapped.right?.let { classifyContext(it) } ?: ContextKind.OTHER
                if (rightKind != ContextKind.OTHER) {
                    rightKind
                } else {
                    unwrapped.left?.let { classifyContext(it) } ?: ContextKind.OTHER
                }
            }

            unwrapped.expressionType?.expandedSymbol?.classId == NON_CANCELLABLE_CLASS_ID ->
                ContextKind.NON_CANCELLABLE

            unwrapped.expressionType?.isSubtypeOf(JOB_CLASS_ID) == true ->
                ContextKind.OVERRIDES_JOB

            else -> ContextKind.OTHER
        }
    }

    private enum class ContextKind {
        NON_CANCELLABLE,
        OVERRIDES_JOB,
        OTHER,
    }

    companion object {
        private const val WITH_CONTEXT_FQ_NAME = "kotlinx.coroutines.withContext"
        private val NON_CANCELLABLE_CLASS_ID = ClassId.topLevel(FqName("kotlinx.coroutines.NonCancellable"))
        private val JOB_CLASS_ID = ClassId.topLevel(FqName("kotlinx.coroutines.Job"))
    }
}
