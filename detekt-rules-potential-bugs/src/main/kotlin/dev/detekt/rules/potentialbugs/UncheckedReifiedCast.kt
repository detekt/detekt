package dev.detekt.rules.potentialbugs

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtBinaryExpressionWithTypeRHS
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtNullableType
import org.jetbrains.kotlin.psi.KtOperationReferenceExpression
import org.jetbrains.kotlin.psi.KtTreeVisitorVoid
import org.jetbrains.kotlin.psi.KtTypeElement
import org.jetbrains.kotlin.psi.KtTypeParameter
import org.jetbrains.kotlin.psi.KtUserType

/**
 * Reports casts to reified type parameters inside inline functions.
 *
 * The Kotlin compiler treats `x as T` and `x as? T` for a reified type parameter `T` as an unchecked
 * cast, but it does not report them as `UNCHECKED_CAST` warnings (see
 * [KT-55290](https://youtrack.jetbrains.com/issue/KT-55290)). At runtime the cast is erased to a cast
 * to the upper bound and can throw a `ClassCastException` that is hard to trace back.
 *
 * <noncompliant>
 * inline fun <reified T : Any> Any?.asListOfType(): List<T> =
 *     (this as List<*>).filterIsInstance<T>() // reported: `filterIsInstance` performs `as T` internally
 *
 * inline fun <reified T> Any?.assumeIs(op: (T) -> Unit) {
 *     op(this as T) // reported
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
            val reifiedTypeParameterNames = function.typeParameterNames(onlyReified = true)
            if (reifiedTypeParameterNames.isNotEmpty()) {
                function.bodyExpression?.accept(ReifiedCastVisitor(reifiedTypeParameterNames))
            }
        }

        super.visitNamedFunction(function)
    }

    // Type parameters redeclared by a nested function, class or object shadow the reified type
    // parameters of the outer function, so casts in that subtree must be ignored here.
    private inner class ReifiedCastVisitor(private val reifiedTypeParameterNames: Set<String>) : KtTreeVisitorVoid() {

        private val shadowedTypeParameterNames = mutableSetOf<String>()

        private fun withShadowed(typeParameters: List<KtTypeParameter>, block: () -> Unit) {
            if (typeParameters.isEmpty()) {
                block()
            } else {
                val previous = shadowedTypeParameterNames.toSet()
                shadowedTypeParameterNames += typeParameterNames(typeParameters, onlyReified = false)
                block()
                shadowedTypeParameterNames.clear()
                shadowedTypeParameterNames += previous
            }
        }

        override fun visitNamedFunction(function: KtNamedFunction) {
            withShadowed(function.typeParameters) {
                super.visitNamedFunction(function)
            }
        }

        override fun visitClassOrObject(classOrObject: KtClassOrObject) {
            withShadowed(classOrObject.typeParameters) {
                super.visitClassOrObject(classOrObject)
            }
        }

        override fun visitBinaryWithTypeRHSExpression(expression: KtBinaryExpressionWithTypeRHS) {
            val operationToken =
                (expression.operationReference as? KtOperationReferenceExpression)?.operationSignTokenType
            if (operationToken == KtTokens.AS_KEYWORD || operationToken == KtTokens.AS_SAFE) {
                val castedTypeName = expression.right?.typeElement?.unwrappedUserTypeName()
                if (castedTypeName in reifiedTypeParameterNames && castedTypeName !in shadowedTypeParameterNames) {
                    report(
                        Finding(
                            Entity.from(expression),
                            "${expression.left.text} cast to ${expression.right?.text} is not checked at " +
                                "runtime because '$castedTypeName' is a reified type parameter."
                        )
                    )
                }
            }

            super.visitBinaryWithTypeRHSExpression(expression)
        }
    }
}

private fun KtNamedFunction.typeParameterNames(onlyReified: Boolean): Set<String> =
    typeParameterNames(typeParameters, onlyReified)

private fun typeParameterNames(typeParameters: List<KtTypeParameter>, onlyReified: Boolean): Set<String> =
    typeParameters
        .filter { !onlyReified || it.modifierList?.hasModifier(KtTokens.REIFIED_KEYWORD) == true }
        .mapTo(mutableSetOf()) { it.nameAsSafeName.identifier }

private fun KtTypeElement?.unwrappedUserTypeName(): String? =
    when (val typeElement = this) {
        is KtUserType -> typeElement.referenceExpression?.getReferencedName()
        is KtNullableType -> typeElement.innerType.unwrappedUserTypeName()
        else -> null
    }
