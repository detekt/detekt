package dev.detekt.rules.potentialbugs

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtBinaryExpressionWithTypeRHS
import org.jetbrains.kotlin.psi.KtIntersectionType
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtNullableType
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtTreeVisitorVoid
import org.jetbrains.kotlin.psi.KtTypeElement
import org.jetbrains.kotlin.psi.KtTypeParameterListOwner
import org.jetbrains.kotlin.psi.KtUserType

/**
 * Reports casts to reified type parameters inside inline functions and properties.
 *
 * The Kotlin compiler treats `x as T` and `x as? T` for a reified type parameter `T` as an unchecked
 * cast, but it does not report them as `UNCHECKED_CAST` warnings (see
 * [KT-55290](https://youtrack.jetbrains.com/issue/KT-55290)). At runtime the cast is erased to a cast
 * to the upper bound and can throw a `ClassCastException` that is hard to trace back.
 *
 * <noncompliant>
 * inline fun <reified T> Any?.assumeIs(op: (T) -> Unit) {
 *     op(this as T)
 * }
 *
 * inline fun <reified T> Any?.assumeIsOrNull(op: (T?) -> Unit) {
 *     op(this as? T)
 * }
 * </noncompliant>
 *
 * <compliant>
 * inline fun <reified T : Any> Any?.filterIsInstanceOf(): List<T> =
 *     when (this) {
 *         is List<*> -> filterIsInstance<T>()
 *         else -> emptyList()
 *     }
 * </compliant>
 */
class UncheckedReifiedCast(config: Config) :
    Rule(
        config,
        "Casting to a reified type parameter is not checked at runtime and can throw a " +
            "ClassCastException even though the compiler does not report an UNCHECKED_CAST warning."
    ) {

    override fun visitNamedFunction(function: KtNamedFunction) {
        if (function.hasModifier(KtTokens.INLINE_KEYWORD)) {
            val reifiedTypeParameterNames = function.reifiedTypeParameterNames()
            if (reifiedTypeParameterNames.isNotEmpty()) {
                function.bodyExpression?.accept(ReifiedCastVisitor(reifiedTypeParameterNames))
            }
        }

        super.visitNamedFunction(function)
    }

    override fun visitProperty(property: KtProperty) {
        val reifiedTypeParameterNames = property.reifiedTypeParameterNames()
        if (reifiedTypeParameterNames.isNotEmpty()) {
            val isInlineProperty = property.hasModifier(KtTokens.INLINE_KEYWORD)
            val visitor = ReifiedCastVisitor(reifiedTypeParameterNames)
            property.accessors
                .filter { isInlineProperty || it.hasModifier(KtTokens.INLINE_KEYWORD) }
                .forEach { it.bodyExpression?.accept(visitor) }
        }

        super.visitProperty(property)
    }

    private inner class ReifiedCastVisitor(private val reifiedTypeParameterNames: Set<String>) : KtTreeVisitorVoid() {

        override fun visitBinaryWithTypeRHSExpression(expression: KtBinaryExpressionWithTypeRHS) {
            super.visitBinaryWithTypeRHSExpression(expression)

            val operationToken = expression.operationReference.getReferencedNameElementType()
            if (operationToken != KtTokens.AS_KEYWORD && operationToken != KtTokens.AS_SAFE) return

            val right = expression.right ?: return
            val castedTypeName = right.typeElement.unwrappedUserTypeName()
            if (castedTypeName in reifiedTypeParameterNames) {
                report(
                    Finding(
                        Entity.from(expression),
                        "${expression.left.text} cast to ${right.text} is not checked at " +
                            "runtime because '$castedTypeName' is a reified type parameter."
                    )
                )
            }
        }
    }
}

private fun KtTypeParameterListOwner.reifiedTypeParameterNames(): Set<String> =
    typeParameters
        .filter { it.hasModifier(KtTokens.REIFIED_KEYWORD) }
        .mapTo(mutableSetOf()) { it.nameAsSafeName.identifier }

private fun KtTypeElement?.unwrappedUserTypeName(): String? =
    when (this) {
        is KtUserType -> referencedName.takeIf { qualifier == null && typeArgumentList == null }
        is KtNullableType -> innerType.unwrappedUserTypeName()
        is KtIntersectionType -> getLeftTypeRef()?.typeElement.unwrappedUserTypeName()
        else -> null
    }
