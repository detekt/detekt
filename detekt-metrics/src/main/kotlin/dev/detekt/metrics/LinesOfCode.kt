package dev.detekt.metrics

import com.intellij.psi.PsiComment
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiRecursiveElementWalkingVisitor
import com.intellij.psi.PsiWhiteSpace
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtFile

fun KtElement.linesOfCode(inFile: KtFile = this.containingKtFile): Int {
    val document = inFile.viewProvider.document ?: return 0
    val codeLines = mutableSetOf<Int>()

    accept(object : PsiRecursiveElementWalkingVisitor() {
        override fun visitElement(element: PsiElement) {
            if (element is PsiComment) {
                // Skip comments entirely (covers //, /* */, and KDoc)
                return
            }
            if (element !is PsiWhiteSpace && element.firstChild == null && element.textLength > 0) {
                // Leaf token that is actual code (keywords, identifiers, literals, punctuation)
                val startLine = document.getLineNumber(element.textRange.startOffset)
                val endLine = document.getLineNumber(element.textRange.endOffset)
                for (line in startLine..endLine) {
                    codeLines.add(line)
                }
            }
            super.visitElement(element)
        }
    })

    return codeLines.size
}
