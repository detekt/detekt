package dev.detekt.test.utils

import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.components.KaDiagnosticCheckerFilter
import org.jetbrains.kotlin.analysis.api.diagnostics.KaSeverity
import org.jetbrains.kotlin.diagnostics.PsiDiagnosticUtils
import org.jetbrains.kotlin.psi.KtFile

/**
 * Throw an exception if the KtFile had any compilation error
 */
internal fun KtFile.checkNoCompilationErrors() {
    val file = this
    val errors = analyze(file) {
        file.collectDiagnostics(KaDiagnosticCheckerFilter.ONLY_COMMON_CHECKERS)
            .filter { it.severity == KaSeverity.ERROR }
            .map {
                val lineAndColumn = PsiDiagnosticUtils.offsetToLineAndColumn(
                    it.psi.containingFile.viewProvider.document,
                    it.psi.textOffset
                )
                "${it.severity.name} ${it.defaultMessage} (${it.psi.containingFile.name}:${lineAndColumn.line}:${lineAndColumn.column})"
            }
    }

    check(errors.isEmpty()) { errors.joinToString("\n") }
}
