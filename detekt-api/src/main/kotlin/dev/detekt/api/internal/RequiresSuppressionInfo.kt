package dev.detekt.api.internal

import org.jetbrains.kotlin.psi.KtStringTemplateExpression

/**
 * Marks a rule that runs after the other rules have checked the current file.
 */
interface RequiresSuppressionInfo {
    /**
     * Returns true only for an argument targeting a rule that ran but did not use this suppression.
     */
    var isUnusedSuppression: (KtStringTemplateExpression) -> Boolean
}
