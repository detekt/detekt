package dev.detekt.core.suppressors

import dev.detekt.api.RuleName
import dev.detekt.api.RuleSetId
import dev.detekt.core.extractRuleName
import org.jetbrains.kotlin.psi.KtAnnotated
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.psiUtil.getStrictParentOfType
import java.util.concurrent.ConcurrentHashMap
import kotlin.text.RegexOption.IGNORE_CASE

internal fun isForbiddenSuppressById(id: String) = extractRuleName(id) == FORBIDDEN_SUPPRESS_NAME
private val FORBIDDEN_SUPPRESS_NAME = RuleName("ForbiddenSuppress")

/**
 * Checks if this psi element is suppressed by @Suppress or @SuppressWarnings annotations.
 * If this element cannot have annotations, the first annotative parent is searched.
 */
fun KtElement.isSuppressedBy(id: String, aliases: Set<String>, ruleSetId: RuleSetId? = null): Boolean =
    isSuppressedBy(id, aliases, ruleSetId, ::readSuppressions)

/**
 * Answers [isSuppressedBy] reading each annotated element's suppressions once, as every rule asks about
 * every file and each of its findings' elements.
 *
 * It holds the elements it has read, so it must not outlive the analysis of their file: the analyzer makes
 * one for each file. It is thread-safe. [clear] it after the PSI changes, e.g. after autocorrect.
 */
internal class SuppressionCache {
    private val ids = ConcurrentHashMap<KtAnnotated, List<String>>()

    fun isSuppressed(element: KtElement, id: String, aliases: Set<String>, ruleSetId: RuleSetId?): Boolean =
        element.isSuppressedBy(id, aliases, ruleSetId) { ids.getOrPut(it) { readSuppressions(it) } }

    fun clear() {
        ids.clear()
    }
}

private fun KtElement.isSuppressedBy(
    id: String,
    aliases: Set<String>,
    ruleSetId: RuleSetId?,
    suppressions: (KtAnnotated) -> List<String>,
): Boolean {
    if (isForbiddenSuppressById(id)) return false

    return generateSequence(this) { it.getStrictParentOfType<KtAnnotated>() }
        .filterIsInstance<KtAnnotated>()
        .flatMap(suppressions)
        .any { s ->
            s == id || s in allSuppressions || s in aliases || (ruleSetId != null && s.isSuppressionOf(ruleSetId, id))
        }
}

private fun String.isSuppressionOf(ruleSetId: RuleSetId, id: String): Boolean =
    this == ruleSetId.value || this == "$ruleSetId.$id" || this == "$ruleSetId:$id"

private val allSuppressions = setOf("ALL", "all", "All")

/** The ids [element]'s @Suppress and @SuppressWarnings annotations name, without detekt's prefix and quotes. */
private fun readSuppressions(element: KtAnnotated): List<String> =
    element.annotationEntries
        .filter { it.typeReference?.text in suppressionAnnotations }
        .flatMap { it.valueArguments }
        .mapNotNull { it.getArgumentExpression()?.text }
        .map { it.replace(detektSuppressionPrefixRegex, "") }
        .map { it.replace(QUOTES, "") }

private val detektSuppressionPrefixRegex = "detekt[.:]".toRegex(IGNORE_CASE)
private const val QUOTES = "\""
private val suppressionAnnotations = setOf("Suppress", "SuppressWarnings")
