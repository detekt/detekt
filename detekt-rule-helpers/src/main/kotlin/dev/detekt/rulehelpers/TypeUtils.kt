package dev.detekt.rulehelpers

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.diagnostics.KaDiagnosticCheckerKind
import org.jetbrains.kotlin.analysis.api.diagnostics.diagnostics
import org.jetbrains.kotlin.analysis.api.expressions.expressionType
import org.jetbrains.kotlin.analysis.api.fir.diagnostics.KaFirDiagnostic
import org.jetbrains.kotlin.analysis.api.fir.diagnostics.KaUnstableDiagnosticApi
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.types.hasFlexibleNullability
import org.jetbrains.kotlin.analysis.api.types.isNullable
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtSafeQualifiedExpression

/**
 * Return if overall expression is nullable or not nullable
 *
 * ```kotlin
 * var a: Int? = null
 * val b = a // RHS expression will be nullable
 * val c = a!! // RHS expression will be not nullable
 * val d = (a ?: error("null assertion message")) // RHS expression will be not nullable
 * val c = 1?.and(2) // RHS expression will be not nullable
 * ```
 * [shouldConsiderPlatformTypeAsNullable] determines the behaviour of platform type. Passing true considers
 * the platform type as nullable otherwise it is not considered nullable in case of false
 */
@OptIn(KaExperimentalApi::class)
fun KtExpression.isNullable(shouldConsiderPlatformTypeAsNullable: Boolean): Boolean {
    if (this is KtSafeQualifiedExpression) {
        analyze(this) {
            return diagnostics().directOnly(true).withCheckers(KaDiagnosticCheckerKind.COMMON)
                .none {
                    @OptIn(KaUnstableDiagnosticApi::class)
                    it is KaFirDiagnostic.UnnecessarySafeCall
                }
        }
    }
    analyze(this) {
        return if (expressionType?.hasFlexibleNullability == true && !shouldConsiderPlatformTypeAsNullable) {
            false
        } else {
            expressionType?.isNullable == true
        }
    }
}
