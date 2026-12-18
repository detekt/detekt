package dev.detekt.rules.style

import dev.detekt.api.Config
import dev.detekt.api.Configuration
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import dev.detekt.api.config
import dev.detekt.api.valuesWithReason
import dev.detekt.psi.isOverride
import dev.detekt.psi.pathGlobToRegex
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.symbol
import org.jetbrains.kotlin.psi.KtCallableDeclaration
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty

/**
 * Reports functions and properties that return a forbidden type.
 *
 * This rule allows forbidding specific return types across functions, properties, and primary constructor
 * properties, for example to discourage returning generic tuple types such as `kotlin.Pair` or `kotlin.Triple`
 * in favor of domain-specific data classes. Because this rule uses type resolution, it also reports inferred
 * return types and typealiases resolving to a forbidden type.
 *
 * Return types are configured as glob patterns and may be exact names such as `kotlin.Pair` or wildcard
 * patterns such as `com.example.internal.*`. Each entry can also include a reason that is shown in the finding.
 * Patterns are matched against the fully qualified name of the return type and follow detekt's
 * [simple glob syntax](https://detekt.dev/docs/introduction/glob-patterns#simple-patterns).
 *
 * ```yaml
 * ForbiddenReturnType:
 *   active: false
 *   returnTypes:
 *     - value: 'kotlin.Pair'
 *       reason: 'Use a dedicated data class instead of Pair.'
 *     - value: 'kotlin.Triple'
 *       reason: 'Use a dedicated data class instead of Triple.'
 * ```
 *
 * <noncompliant>
 * fun query(): Pair<Int, String> = 1 to "value"
 *
 * val cached: Pair<Int, String> = 1 to "value"
 * </noncompliant>
 *
 * <compliant>
 * data class QueryResult(val id: Int, val name: String)
 *
 * fun query(): QueryResult = QueryResult(1, "value")
 *
 * val cached: QueryResult = QueryResult(1, "value")
 * </compliant>
 */
class ForbiddenReturnType(config: Config) :
    Rule(
        config,
        "Mark forbidden return types. Returning a forbidden type could indicate a violation of an " +
            "architecture or API design decision of your project."
    ),
    RequiresAnalysisApi {

    @Configuration(
        "List of return types, specified as glob patterns, that are forbidden. " +
            "A pattern has to match the whole fully qualified name, where `*` matches zero or more " +
            "characters including `.` and `?` matches exactly one character. " +
            "Entries may either be plain strings or value/reason pairs, allowing you to specify the reason why each " +
            "individual return type is forbidden."
    )
    private val returnTypes: List<ForbiddenType> by config(valuesWithReason()) { list ->
        list.map { ForbiddenType(it.value, it.value.pathGlobToRegex(), it.reason) }
    }

    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)
        checkDeclaration(function)
    }

    override fun visitProperty(property: KtProperty) {
        super.visitProperty(property)
        if (!property.isLocal) {
            checkDeclaration(property)
        }
    }

    override fun visitParameter(parameter: KtParameter) {
        super.visitParameter(parameter)
        if (parameter.hasValOrVar()) {
            checkDeclaration(parameter)
        }
    }

    private fun checkDeclaration(declaration: KtCallableDeclaration) {
        if (returnTypes.isEmpty() || declaration.isOverride()) return

        analyze(declaration) {
            val forbiddenType = declaration.returnType.forbiddenType() ?: return@analyze
            val message = forbiddenType.reason?.let {
                "The return type `${forbiddenType.original}` has been forbidden: $it"
            } ?: "The return type `${forbiddenType.original}` has been forbidden in the detekt config."

            report(Finding(Entity.atName(declaration), message))
        }
    }

    private fun KaType.forbiddenType(): ForbiddenType? {
        val fqName = symbol?.classId?.asFqNameString()
        val aliasFqName = abbreviation?.symbol?.classId?.asFqNameString()
        return returnTypes.firstOrNull { forbidden ->
            (fqName != null && forbidden.matches(fqName)) ||
                (aliasFqName != null && aliasFqName != fqName && forbidden.matches(aliasFqName))
        }
    }

    private data class ForbiddenType(val original: String, val value: Regex, val reason: String?) {

        fun matches(fqName: String): Boolean = value.matches(fqName)
    }
}
