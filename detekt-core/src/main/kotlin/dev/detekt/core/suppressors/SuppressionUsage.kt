package dev.detekt.core.suppressors

import dev.detekt.api.RuleInstance
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtStringTemplateExpression

internal class SuppressionUsage {
    private val checkedIds = mutableSetOf<String>()
    private val usedArguments = mutableSetOf<KtExpression>()

    fun recordRule(rule: RuleInstance) {
        // Ktlint handles suppressions itself and may report on a copy of the file.
        if (rule.ruleSetId.value != "ktlint" && !isForbiddenSuppressById(rule.id)) {
            checkedIds.addRuleIds(rule.id, rule.ruleSetId)
        }
    }

    fun recordSuppression(argument: KtExpression) {
        usedArguments.add(argument)
    }

    fun isUnused(argument: KtStringTemplateExpression): Boolean =
        argument.suppressionId() in checkedIds && argument !in usedArguments
}
