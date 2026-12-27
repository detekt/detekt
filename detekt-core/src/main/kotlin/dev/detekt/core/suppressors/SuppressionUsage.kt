package dev.detekt.core.suppressors

import dev.detekt.api.Finding
import dev.detekt.api.RuleInstance
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtStringTemplateExpression

internal class SuppressionUsage(private val file: KtFile) {
    private val checkedIds = mutableSetOf<String>()
    private val usedArguments = mutableSetOf<KtExpression>()

    fun recordRule(rule: RuleInstance, findings: List<Finding>) {
        // Ktlint can consume suppressions before reporting to detekt.
        if (rule.ruleSetId.value == "ktlint" || isForbiddenSuppressById(rule.id)) return
        // A suppression on a PSI copy cannot be matched to an argument on the original file by identity.
        if (findings.any { it.entity.ktElement.containingKtFile != file }) return

        checkedIds.addRuleIds(rule.id, rule.ruleSetId)
    }

    fun recordSuppression(argument: KtExpression) {
        usedArguments.add(argument)
    }

    fun isUnused(argument: KtStringTemplateExpression): Boolean =
        argument.suppressionId() in checkedIds && argument !in usedArguments
}
