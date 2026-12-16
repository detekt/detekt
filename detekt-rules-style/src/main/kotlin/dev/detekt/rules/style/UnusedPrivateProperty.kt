package dev.detekt.rules.style

import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import dev.detekt.api.ActiveByDefault
import dev.detekt.api.Alias
import dev.detekt.api.Config
import dev.detekt.api.Configuration
import dev.detekt.api.DetektVisitor
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import dev.detekt.api.config
import dev.detekt.rulehelpers.isActual
import dev.detekt.rulehelpers.isExpect
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.expressions.expressionType
import org.jetbrains.kotlin.analysis.api.resolution.resolveSuccessfulSymbol
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaConstructorSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaPropertySymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolVisibility
import org.jetbrains.kotlin.analysis.api.symbols.KaValueParameterSymbol
import org.jetbrains.kotlin.analysis.api.symbols.containingDeclaration
import org.jetbrains.kotlin.analysis.api.types.symbol
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableReferenceExpression
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtConstructor
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtPrimaryConstructor
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtReferenceExpression
import org.jetbrains.kotlin.psi.KtValueArgumentList
import org.jetbrains.kotlin.psi.psiUtil.containingClassOrObject
import org.jetbrains.kotlin.psi.psiUtil.getChildrenOfType
import org.jetbrains.kotlin.psi.psiUtil.getStrictParentOfType
import org.jetbrains.kotlin.psi.psiUtil.isPrivate
import org.jetbrains.kotlin.psi.psiUtil.isPropertyParameter

/**
 * An unused private property can be removed to simplify the source file.
 *
 * This rule also detects unused constructor properties, which are the parameters declared with `val` or `var`.
 * Constructor parameters that are not properties are reported by `UnusedParameter`.
 *
 * <noncompliant>
 * class Foo {
 *     private val unused = "unused"
 * }
 * </noncompliant>
 *
 * <compliant>
 * class Foo {
 *     private val used = "used"
 *
 *     fun greet() {
 *         println(used)
 *     }
 * }
 * </compliant>
 */
@ActiveByDefault(since = "1.23.0")
@Alias("unused")
class UnusedPrivateProperty(config: Config) :
    Rule(
        config,
        "Property is unused and should be removed."
    ),
    RequiresAnalysisApi {

    @Configuration("unused property names matching this regex are ignored")
    private val allowedNames: Regex by config(
        "ignored|expected|serialVersionUID",
        String::toRegex
    )

    override fun visit(root: KtFile) {
        super.visit(root)
        val visitor = UnusedPrivatePropertyVisitor(allowedNames)
        root.accept(visitor)
        visitor.getUnusedReports().forEach { report(it) }
    }
}

@Suppress("unused")
private class UnusedPrivatePropertyVisitor(private val allowedNames: Regex) : DetektVisitor() {

    private val topLevelProperties = hashSetOf<KtNamedDeclaration>()
    private val usedTopLevelProperties = hashSetOf<PsiElement>()

    private val classProperties = hashSetOf<KtNamedDeclaration>()
    private val usedClassProperties = hashSetOf<PsiElement>()

    private val usedConstructorParameters = hashSetOf<PsiElement>()

    fun getUnusedReports(): List<Finding> {
        val propertiesReport = classProperties
            .filter { it.psiOrParent !in usedClassProperties }
            .filter { !allowedNames.matches(it.nameAsSafeName.identifier) }
            .map {
                if (it.psiOrParent in usedConstructorParameters) {
                    it as KtParameter
                    Finding(
                        entity = Entity.from(checkNotNull(it.valOrVarKeyword)),
                        message = "Private property `${it.nameAsSafeName.identifier}` is only used as constructor " +
                            "parameter."
                    )
                } else {
                    Finding(
                        entity = Entity.atName(it),
                        message = "Private property `${it.nameAsSafeName.identifier}` is unused."
                    )
                }
            }

        val topLevelPropertyReport = topLevelProperties
            .filter { it.psiOrParent !in usedTopLevelProperties }
            .filter { !allowedNames.matches(it.nameAsSafeName.identifier) }
            .map {
                Finding(
                    entity = Entity.atName(it),
                    message = "Private top level property `${it.nameAsSafeName.identifier}` is unused.",
                )
            }

        return propertiesReport + topLevelPropertyReport
    }

    override fun visitPrimaryConstructor(constructor: KtPrimaryConstructor) {
        super.visitPrimaryConstructor(constructor)

        constructor.valueParameters
            .filter {
                it.isPropertyParameter() &&
                    it.isPrivate() &&
                    !constructor.isExpectClassConstructor() &&
                    !constructor.isDataOrValueClassConstructor()
            }
            .forEach { classProperties.add(it) }
    }

    override fun visitProperty(property: KtProperty) {
        super.visitProperty(property)

        if (!property.isPrivate()) {
            return
        }

        if (property.isTopLevel) {
            topLevelProperties.add(property)
        } else {
            classProperties.add(property)
        }
    }

    override fun visitReferenceExpression(expression: KtReferenceExpression) {
        super.visitReferenceExpression(expression)

        analyze(expression) {
            @OptIn(KaExperimentalApi::class)
            val references = when (expression) {
                is KtNameReferenceExpression -> listOfNotNull(expression.resolveSuccessfulSymbol())

                is KtCallExpression -> expression.getChildrenOfType<KtValueArgumentList>()
                    .flatMap { it.arguments }
                    .mapNotNull { it.getArgumentExpression()?.expressionType?.symbol }

                else -> return
            }

            // The analysis API sometimes fails to resolve a reference to a private property declared in an
            // `actual` class that has a same-named `expect` declaration in the same file (KMP). In that case
            // `resolveSymbol()` returns null and the property would be wrongly reported as unused, so fall back
            // to resolving by name against the declarations in the enclosing classes.
            val fallback = if (references.isEmpty() && expression is KtNameReferenceExpression) {
                expression.resolveToPropertyByName()
            } else {
                emptyList()
            }

            val usedElements = references
                .filter { it.isPrivateProperty() || it.isConstructorParameter() }
                .mapNotNull { it.psi } + fallback

            usedElements.forEach { psi ->
                when {
                    psi is KtProperty && psi.isTopLevel -> usedTopLevelProperties.add(psi)

                    psi is KtProperty -> usedClassProperties.add(psi)

                    psi is KtParameter && psi.hasValOrVar() -> {
                        if (!expression.isInPropertyInitializer(psi)) {
                            usedClassProperties.add(psi)
                        } else {
                            usedConstructorParameters.add(psi)
                        }
                    }
                }
            }
        }
    }

    /**
     * Fallback used when the analysis API cannot resolve a name reference (e.g. a private property of an
     * `actual` class shadowed by a same-named `expect` declaration). Returns the private property or
     * constructor property parameter declared in one of the enclosing classes whose name matches.
     */
    private fun KtNameReferenceExpression.resolveToPropertyByName(): List<PsiElement> {
        val name = getReferencedName()
        if (name.isEmpty()) return emptyList()

        val result = mutableListOf<PsiElement>()
        var klass: KtClassOrObject? = getStrictParentOfType<KtClassOrObject>()
        while (klass != null) {
            if (klass.isActual()) {
                val declarations: List<KtNamedDeclaration> =
                    klass.body?.properties.orEmpty() + klass.primaryConstructor?.valueParameters.orEmpty()
                declarations
                    .filter { it.isPrivate() && it.nameAsSafeName.identifier == name }
                    .forEach { result.add(it) }
            }
            klass = klass.getStrictParentOfType<KtClassOrObject>()
        }
        return result
    }

    private fun KtReferenceExpression.isInPropertyInitializer(parameter: KtParameter): Boolean {
        if (isExplicitPropertyReference()) return false

        // Local or nested-class properties can themselves be inside the containing class's property initializer.
        var property = getStrictParentOfType<KtProperty>()
        while (property != null) {
            if (!property.isLocal && property.containingClassOrObject == parameter.containingClassOrObject) {
                val initializer = property.initializer
                if (initializer != null && PsiTreeUtil.isAncestor(initializer, this, false)) return true
            }
            property = property.getStrictParentOfType<KtProperty>()
        }
        return false
    }

    private fun KtReferenceExpression.isExplicitPropertyReference(): Boolean =
        when (val parent = parent) {
            is KtCallableReferenceExpression -> parent.callableReference == this
            is KtQualifiedExpression -> parent.selectorExpression == this
            else -> false
        }

    private fun KtConstructor<*>.isExpectClassConstructor() = containingClassOrObject?.isExpect() == true

    private fun KtConstructor<*>.isDataOrValueClassConstructor(): Boolean {
        val parent = parent as? KtClass ?: return false
        return parent.isData() || parent.isValue() || parent.isInline()
    }

    fun KaSymbol.isPrivateProperty() = this is KaPropertySymbol && this.visibility == KaSymbolVisibility.PRIVATE

    context(_: KaSession)
    fun KaSymbol.isConstructorParameter(): Boolean =
        this is KaValueParameterSymbol && containingDeclaration is KaConstructorSymbol
}
