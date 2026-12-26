package dev.detekt.rules.style

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.internal.RequiresSuppressionInfo
import dev.detekt.api.internal.isSuppression
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtLiteralStringTemplateEntry
import org.jetbrains.kotlin.psi.KtStringTemplateExpression

/**
 * Reports unused arguments of `@Suppress` and `@SuppressWarnings` on declarations.
 * Removing stale suppressions allows detekt to report new violations in the same scope.
 *
 * Only explicit rule IDs for rules run on the same file are checked. The rule ignores file-level
 * suppressions, aliases, rule set IDs and `all`. Enable it alongside the rules you want to check.
 *
 * <noncompliant>
 * @@Suppress("EmptyFunctionBlock")
 * fun greet() {
 *     println("Hello")
 * }
 * </noncompliant>
 *
 * <compliant>
 * fun greet() {
 *     println("Hello")
 * }
 * </compliant>
 */
class UnnecessarySuppress(config: Config) :
    Rule(config, "An unnecessary suppression can hide future violations."),
    RequiresSuppressionInfo {

    override var isUnusedSuppression: (KtStringTemplateExpression) -> Boolean = { false }

    override fun visitDeclaration(declaration: KtDeclaration) {
        super.visitDeclaration(declaration)

        if (declaration.annotationEntries.isEmpty()) return
        declaration.annotationEntries.asSequence()
            .filter { it.isSuppression() && it.useSiteTarget == null }
            .flatMap { it.valueArguments }
            .mapNotNull { it.getArgumentExpression() as? KtStringTemplateExpression }
            .filter { it.entries.singleOrNull() is KtLiteralStringTemplateEntry }
            .filter(isUnusedSuppression)
            .forEach { argument ->
                val entity = Entity.from(argument, declaration)
                report(Finding(entity, "The suppression of `${argument.text}` is unnecessary."))
            }
    }
}
