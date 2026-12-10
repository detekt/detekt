package dev.detekt.rules.standardlibrary

import dev.detekt.api.ActiveByDefault
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.resolution.singleFunctionCallOrNull
import org.jetbrains.kotlin.analysis.api.types.symbol
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.name.StandardClassIds.BASE_KOTLIN_PACKAGE
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableDeclaration
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtTypeReference
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import org.jetbrains.kotlin.utils.exceptions.KotlinIllegalArgumentExceptionWithAttachments
import org.jetbrains.kotlin.utils.exceptions.KotlinIllegalStateExceptionWithAttachments

/**
 * Using `Array<Primitive>` leads to implicit boxing and performance hit. Prefer using Kotlin specialized Array
 * Instances.
 *
 * As stated in the Kotlin [documentation](https://kotlinlang.org/docs/arrays.html#primitive-type-arrays) Kotlin has
 * specialized arrays to represent primitive types without boxing overhead, such as `IntArray`, `ByteArray` and so on.
 *
 * <noncompliant>
 * fun function(array: Array<Int>) { }
 *
 * fun returningFunction(): Array<Double> { }
 * </noncompliant>
 *
 * <compliant>
 * fun function(array: IntArray) { }
 *
 * fun returningFunction(): DoubleArray { }
 * </compliant>
 */
@ActiveByDefault(since = "1.2.0")
class ArrayPrimitive(config: Config) :
    Rule(config, "Using `Array<Primitive>` leads to implicit boxing and a performance hit."),
    RequiresAnalysisApi {

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        if (expression.calleeExpression?.text !in factoryMethodNames) return

        if (expression.returnsArrayPrimitive()) {
            report(Finding(Entity.from(expression), description))
        }
    }

    private fun KtCallExpression.returnsArrayPrimitive(): Boolean =
        try {
            analyze(this) {
                val functionCall = resolveToCall()?.singleFunctionCallOrNull() ?: return false
                val returnType = functionCall.signature.returnType
                return returnType.arrayElementType?.isPrimitive == true
            }
        } catch (e: KotlinIllegalArgumentExceptionWithAttachments) {
            // #9362: see isSkippableFirException.
            if (e.isSkippableFirException()) false else throw e
        } catch (e: KotlinIllegalStateExceptionWithAttachments) {
            // Kotlin 2.4.10: same missing-FIR-element situation surfaces as
            // "Modules are inconsistent" from low-level FIR building instead
            // of InvalidFirElementTypeException. Skip like unresolved types.
            if (e.message?.contains("Modules are inconsistent") == true) false else throw e
        }

    override fun visitNamedDeclaration(declaration: KtNamedDeclaration) {
        super.visitNamedDeclaration(declaration)
        if (declaration is KtCallableDeclaration) {
            declaration.typeReference?.let(this::reportArrayPrimitives)
            declaration.receiverTypeReference?.let(this::reportArrayPrimitives)
        }
    }

    private fun reportArrayPrimitives(typeReference: KtTypeReference) {
        typeReference.collectDescendantsOfType<KtTypeReference> { it.isArrayPrimitive() }
            .forEach { report(Finding(Entity.from(it), description)) }
    }

    private fun KtTypeReference.isArrayPrimitive(): Boolean =
        try {
            analyze(this) {
                type.symbol?.classId == StandardClassIds.Array && type.arrayElementType?.isPrimitive == true
            }
        } catch (e: KotlinIllegalArgumentExceptionWithAttachments) {
            // #9362: see isSkippableFirException.
            if (e.isSkippableFirException()) false else throw e
        } catch (e: KotlinIllegalStateExceptionWithAttachments) {
            if (e.message?.contains("Modules are inconsistent") == true) false else throw e
        }

    // #9362: InvalidFirElementTypeException signals a PSI element with no FIR
    // representation (e.g. unresolved types from generated code missing on the
    // analysis classpath) and is skipped like unresolved types. It extends
    // KotlinIllegalArgumentExceptionWithAttachments but lives in the low-level
    // FIR API shadow jar, which is not on the rules classpath, so it is matched
    // by class name instead of being caught directly: a direct catch makes class
    // verification of this rule fail with NoClassDefFoundError wherever the
    // low-level API is absent (detekt#9969). Kotlin 2.4.10 surfaces the same
    // situation as "findFirCompiledSymbol only works on compiled declarations".
    private fun KotlinIllegalArgumentExceptionWithAttachments.isSkippableFirException(): Boolean =
        javaClass.name == INVALID_FIR_EXCEPTION_NAME ||
            message?.contains("findFirCompiledSymbol") == true

    companion object {
        private const val INVALID_FIR_EXCEPTION_NAME =
            "org.jetbrains.kotlin.analysis.low.level.api.fir.api.InvalidFirElementTypeException"
        private val factoryMethodFqNames = listOf(
            CallableId(BASE_KOTLIN_PACKAGE, Name.identifier("arrayOf")),
            CallableId(BASE_KOTLIN_PACKAGE, Name.identifier("emptyArray"))
        )
        private val factoryMethodNames = factoryMethodFqNames.map { it.callableName.asString() }
    }
}
