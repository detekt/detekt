package dev.detekt.rules.comments

import dev.detekt.api.Config
import dev.detekt.api.Configuration
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.config
import dev.detekt.psi.isProtected
import dev.detekt.psi.isPublicNotOverridden
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtNullableType
import org.jetbrains.kotlin.psi.KtTypeElement
import org.jetbrains.kotlin.psi.KtUserType
import org.jetbrains.kotlin.psi.psiUtil.isObjectLiteral
import org.jetbrains.kotlin.psi.psiUtil.isPublic
import org.jetbrains.kotlin.psi.psiUtil.parents

/**
 * This rule will report any public function which does not have the required documentation.
 * If the codebase should have documentation on all public functions enable this rule to enforce this.
 * Overridden functions are excluded by this rule.
 *
 * When the `requireReturnTag` option is enabled, documented public functions that return a value
 * must also document it with a `@return` tag. Functions explicitly returning non-nullable `Unit` or
 * `Nothing` are exempt. As the rule does not use type resolution, functions without an explicit return
 * type are treated as returning `Unit` when they have a block body and are skipped when they have an
 * expression body.
 *
 * The examples below assume that `requireReturnTag` is enabled. With the default configuration, a
 * documented function missing a `@return` tag is not reported.
 *
 * <noncompliant>
 * /**
 *  * Returns the current count.
 *  */
 * fun count(): Int = 42
 * </noncompliant>
 *
 * <compliant>
 * /**
 *  * Returns the current count.
 *  *
 *  * @return The current count.
 *  */
 * fun count(): Int = 42
 * </compliant>
 */
class UndocumentedPublicFunction(config: Config) : Rule(config, "Public functions require documentation.") {

    @Configuration("if protected functions should be searched")
    private val searchProtectedFunction: Boolean by config(false)

    @Configuration("if documented public functions must include a @return tag")
    private val requireReturnTag: Boolean by config(false)

    override fun visitNamedFunction(function: KtNamedFunction) {
        if (function.funKeyword == null && function.isLocal) return

        if (function.docComment == null) {
            if (function.shouldBeDocumented()) {
                report(
                    Finding(
                        Entity.atName(function),
                        "The function ${function.nameAsSafeName} is missing documentation."
                    )
                )
            }
        } else if (requireReturnTag && function.shouldBeDocumentedForReturnTag() && function.isMissingReturnTag()) {
            report(
                Finding(
                    Entity.atName(function),
                    "The function ${function.nameAsSafeName} is missing a @return tag."
                )
            )
        }
    }

    private fun KtNamedFunction.shouldBeDocumented() =
        if (searchProtectedFunction) {
            parents.filterIsInstance<KtClassOrObject>().all { it.isPublic || it.isProtected() }
        } else {
            parents.filterIsInstance<KtClassOrObject>().all { it.isPublic }
        } &&
            isPublicNotOverridden(searchProtectedFunction)

    private fun KtNamedFunction.shouldBeDocumentedForReturnTag() =
        !isLocal &&
            parents.filterIsInstance<KtClassOrObject>().all { !it.isLocal && !it.isObjectLiteral() } &&
            shouldBeDocumented()

    private fun KtNamedFunction.isMissingReturnTag(): Boolean {
        val returnType = typeReference?.typeElement ?: return false
        return !returnType.isUnitOrNothing() && !hasReturnTag()
    }

    private fun KtTypeElement.isUnitOrNothing(): Boolean =
        when (this) {
            is KtNullableType -> node.findChildByType(KtTokens.QUEST) == null && innerType?.isUnitOrNothing() == true
            is KtUserType -> referencedName in UNIT_OR_NOTHING && qualifier.isKotlinOrAbsent()
            else -> false
        }

    private fun KtUserType?.isKotlinOrAbsent(): Boolean =
        this == null || (referencedName == "kotlin" && qualifier == null)

    private fun KtNamedFunction.hasReturnTag(): Boolean =
        docComment?.getAllSections()?.any { it.findTagsByName("return").isNotEmpty() } == true

    private companion object {
        private val UNIT_OR_NOTHING = setOf("Unit", "Nothing")
    }
}
