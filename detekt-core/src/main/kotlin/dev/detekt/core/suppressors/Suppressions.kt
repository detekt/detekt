package dev.detekt.core.suppressors

import dev.detekt.api.RuleName
import dev.detekt.api.RuleSetId
import dev.detekt.core.extractRuleName
import org.jetbrains.kotlin.psi.KtAnnotated
import org.jetbrains.kotlin.psi.KtAnnotationEntry
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.psiUtil.getStrictParentOfType
import kotlin.text.RegexOption.IGNORE_CASE

internal fun isForbiddenSuppressById(id: String) = extractRuleName(id) == FORBIDDEN_SUPPRESS_NAME
private val FORBIDDEN_SUPPRESS_NAME = RuleName("ForbiddenSuppress")

/**
 * Checks if this psi element is suppressed by @Suppress or @SuppressWarnings annotations.
 * If this element cannot have annotations, the first annotative parent is searched.
 */
fun KtElement.isSuppressedBy(id: String, aliases: Set<String>, ruleSetId: RuleSetId? = null): Boolean =
    findSuppression(id, aliases, ruleSetId) != null

internal fun KtElement.findSuppression(id: String, aliases: Set<String>, ruleSetId: RuleSetId?): KtExpression? {
    if (isForbiddenSuppressById(id)) return null

    val acceptedSuppressionIds = buildSet {
        addRuleIds(id, ruleSetId)
        addAll(listOf("ALL", "all", "All"))
        ruleSetId?.let { add(it.value) }
        addAll(aliases)
    }

    return allAnnotationEntries()
        .filter { it.typeReference?.text in suppressionAnnotations }
        .flatMap { it.valueArguments }
        .mapNotNull { it.getArgumentExpression() }
        .firstOrNull { it.suppressionId() in acceptedSuppressionIds }
}

internal fun MutableSet<String>.addRuleIds(id: String, ruleSetId: RuleSetId?) {
    add(id)
    if (ruleSetId != null) {
        add("$ruleSetId.$id")
        add("$ruleSetId:$id")
    }
}

internal fun KtExpression.suppressionId(): String = text.replace(detektSuppressionPrefixRegex, "").replace(QUOTES, "")

private fun KtElement.allAnnotationEntries(): Sequence<KtAnnotationEntry> {
    val element = this
    return sequence {
        if (element is KtAnnotated) {
            yieldAll(element.annotationEntries)
        }

        element.getStrictParentOfType<KtAnnotated>()?.let { yieldAll(it.allAnnotationEntries()) }
    }
}

private val detektSuppressionPrefixRegex = "detekt[.:]".toRegex(IGNORE_CASE)
private const val QUOTES = "\""
private val suppressionAnnotations = setOf("Suppress", "SuppressWarnings")
