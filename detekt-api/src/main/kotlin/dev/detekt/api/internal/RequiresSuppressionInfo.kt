package dev.detekt.api.internal

import org.jetbrains.kotlin.psi.KtAnnotationEntry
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

/** Whether this annotation is recognized by detekt when filtering findings. */
fun KtAnnotationEntry.isSuppression(): Boolean = typeReference?.text in suppressionAnnotations

private val suppressionAnnotations = setOf("Suppress", "SuppressWarnings")
