package dev.detekt.rules.ktlintwrapper

import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Location
import dev.detekt.api.Rule
import dev.detekt.api.SourceLocation
import dev.detekt.api.TextLocation
import dev.detekt.api.modifiedText
import dev.detekt.api.valueOrNull
import dev.detekt.psi.absolutePath
import io.github.ktlint.core.rule.engine.core.api.AutocorrectDecision
import io.github.ktlint.core.rule.engine.core.api.editorconfig.CODE_STYLE_PROPERTY
import io.github.ktlint.core.rule.engine.core.api.editorconfig.EditorConfig
import io.github.ktlint.core.rule.engine.core.api.editorconfig.EditorConfigProperty
import io.github.ktlint.core.rule.engine.core.api.editorconfig.INDENT_STYLE_PROPERTY
import io.github.ktlint.core.rule.engine.core.api.editorconfig.createRuleExecutionEditorConfigProperty
import io.github.ktlint.core.ruleset.standard.StandardRule
import io.github.ktlint.core.ruleset.standard.rules.MAX_LINE_LENGTH_RULE_ID
import org.ec4j.core.model.Property
import org.jetbrains.kotlin.psi.KtAnnotated
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtStringTemplateExpression
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import java.nio.file.Path

/**
 * Rule to detect formatting violations.
 */
internal abstract class KtlintRule(config: Config, description: String) : Rule(config, description) {

    abstract val wrapping: StandardRule

    protected val codeStyle: String
        get() = config.valueOrNull("code_style")
            ?: config.parent?.let { KtlintWrapperProvider.code_style.value(it) }
            ?: KtlintWrapperProvider.code_style.defaultValue

    protected val indentStyle: String
        get() = config.valueOrNull("indentStyle")
            ?: config.parent?.let { KtlintWrapperProvider.indentStyle.value(it) }
            ?: KtlintWrapperProvider.indentStyle.defaultValue

    private lateinit var positionByOffset: (offset: Int) -> Pair<Int, Int>
    private lateinit var root: KtFile
    private lateinit var originalFilePath: Path
    private var nodeBeingVisited: ASTNode? = null

    override fun visit(root: KtFile) {
        val fileCopy = sharedFileCopy(root)

        this.root = fileCopy
        originalFilePath = root.absolutePath()
        positionByOffset = KtLintLineColCalculator.calculateLineColByOffset(fileCopy.text)

        wrapping.startTraversalOfAST { offset, _, errorMessage, canBeAutoCorrected ->
            autocorrectDecision(emitFinding(offset, errorMessage, canBeAutoCorrected))
        }
        wrapping.beforeFirstNode(computeEditorConfigProperties())
        this.root.node.visitASTNodes()
        wrapping.afterLastNode()

        if (this.root.modificationStamp > 0) {
            root.modifiedText = this.root.text
        }
    }

    open fun overrideEditorConfigProperties(): Map<EditorConfigProperty<*>, String>? = null

    private fun computeEditorConfigProperties(): EditorConfig {
        val usesEditorConfigProperties = overrideEditorConfigProperties()?.toMutableMap()
            ?: mutableMapOf()

        /* Notify ktlint that max line length rule is enabled so the max line length configuration for each rule is
           respected: https://github.com/pinterest/ktlint/pull/2783 */
        usesEditorConfigProperties[MAX_LINE_LENGTH_RULE_ID.createRuleExecutionEditorConfigProperty()] = "enabled"

        usesEditorConfigProperties[CODE_STYLE_PROPERTY] = codeStyle

        usesEditorConfigProperties[INDENT_STYLE_PROPERTY] = usesEditorConfigProperties.getOrDefault(
            INDENT_STYLE_PROPERTY,
            indentStyle,
        )

        val properties = buildMap {
            usesEditorConfigProperties.forEach { (editorConfigProperty, defaultValue) ->
                put(
                    key = editorConfigProperty.name,
                    value = Property.builder()
                        .name(editorConfigProperty.type.name)
                        .type(editorConfigProperty.type)
                        .value(defaultValue)
                        .build()
                )
            }
        }

        return EditorConfig(properties)
    }

    /**
     * Reports the finding unless it is suppressed by a ktlint suppression (`@Suppress("ktlint")` or
     * `@Suppress("ktlint:<rule-set-id>:<rule-id>")`). Returns `true` when the finding is suppressed.
     */
    private fun emitFinding(offset: Int, message: String, canBeAutoCorrected: Boolean): Boolean {
        // Always convert KtLint offsets to lines/columns.
        // The node used to report the finding may be not the same used for the offset (e.g. in NoUnusedImports).
        val psiElementAtOffset = checkNotNull(root.findElementAt(offset))
        if (psiElementAtOffset.isSuppressedByKtlint()) return true

        val (line, column) = positionByOffset(offset)
        val location = Location(
            source = SourceLocation(line, column),
            endSource = SourceLocation(line, column),
            // Use offset + 1 since ktlint always reports a single location.
            text = TextLocation(offset, offset + 1),
            path = originalFilePath
        )
        // The signature is part of the baseline ID, so build it from the visited node as detekt 1.x did. The leaf at
        // the offset is often whitespace, which collapses distinct findings to the same `" "` signature (#10017).
        // Findings emitted outside a node visit (e.g. from `afterLastNode`) fall back to the element at the offset.
        val entity = Entity.from(nodeBeingVisited?.psi ?: psiElementAtOffset, location)

        if (canBeAutoCorrected && autoCorrect) {
            report(Finding(entity, message, suppressReasons = listOf("Auto correct")))
        } else {
            report(Finding(entity, message))
        }
        return false
    }

    private fun PsiElement.isSuppressedByKtlint(): Boolean {
        val acceptedSuppressionIds = setOf(
            "ktlint",
            "ktlint:${wrapping.ruleId.ruleSetId.value}",
            "ktlint:${wrapping.ruleId.value}",
        )
        return generateSequence(this) { it.parent }
            .filterIsInstance<KtAnnotated>()
            .flatMap { it.annotationEntries }
            .filter { it.shortName?.asString() in setOf("Suppress", "SuppressWarnings") }
            .flatMap { it.valueArguments }
            .mapNotNull { it.getArgumentExpression() }
            // Check all string literals in each annotation argument for a matching suppression id.
            .flatMap { expression ->
                listOf(expression) + expression.collectDescendantsOfType<KtStringTemplateExpression>()
            }
            .filterIsInstance<KtStringTemplateExpression>()
            .map { it.text.removeSurrounding("\"") }
            .any { it in acceptedSuppressionIds }
    }

    private fun autocorrectDecision(suppressed: Boolean): AutocorrectDecision =
        if (autoCorrect && !suppressed) AutocorrectDecision.ALLOW_AUTOCORRECT else AutocorrectDecision.NO_AUTOCORRECT

    private fun ASTNode.visitASTNodes() {
        if (hasPsi()) {
            visiting(this) { wrapping.beforeVisitChildNodes(this) }
        }
        getChildren(null).forEach {
            it.visitASTNodes()
        }
        if (hasPsi()) {
            visiting(this) { wrapping.afterVisitChildNodes(this) }
        }
    }

    private fun ASTNode.hasPsi() = psi != null

    /**
     * Runs [block] with [node] as the node being visited. ktlint 2 no longer passes the node to the emit callback, but
     * it emits synchronously from [StandardRule.beforeVisitChildNodes] and [StandardRule.afterVisitChildNodes].
     */
    private inline fun visiting(node: ASTNode, block: () -> Unit) {
        nodeBeingVisited = node
        try {
            block()
        } finally {
            nodeBeingVisited = null
        }
    }
}
