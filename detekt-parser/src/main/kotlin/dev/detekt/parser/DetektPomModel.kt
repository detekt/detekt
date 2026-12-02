package dev.detekt.parser

import com.intellij.core.CoreApplicationEnvironment
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.UserDataHolderBase
import com.intellij.pom.PomModel
import com.intellij.pom.PomModelAspect
import com.intellij.pom.PomTransaction
import com.intellij.pom.impl.PomTransactionBase
import com.intellij.pom.tree.TreeAspect
import com.intellij.psi.impl.source.tree.TreeCopyHandler

/**
 * Adapted from https://github.com/pinterest/ktlint/blob/0.50.0/ktlint-rule-engine/src/main/kotlin/com/pinterest/ktlint/rule/engine/internal/KotlinPsiFileFactory.kt
 * Licenced under the MIT licence - https://github.com/pinterest/ktlint/blob/master/LICENSE
 */
class DetektPomModel(project: Project) :
    UserDataHolderBase(),
    PomModel {

    val treeAspect: TreeAspect = project.getService(TreeAspect::class.java)

    init {
        // A PSI change that copies elements (autocorrect) asks this extension point for handlers. The application
        // of a plain KotlinCoreEnvironment, as kc's Analysis API session builds one, doesn't declare it.
        synchronized(DetektPomModel::class.java) {
            if (!ApplicationManager.getApplication().extensionArea.hasExtensionPoint(TreeCopyHandler.EP_NAME)) {
                CoreApplicationEnvironment.registerApplicationExtensionPoint(
                    TreeCopyHandler.EP_NAME,
                    TreeCopyHandler::class.java,
                )
            }
        }
    }

    override fun runTransaction(transaction: PomTransaction) {
        require(transaction is PomTransactionBase) {
            "${PomTransactionBase::class.simpleName} type expected, actual is ${transaction.javaClass.simpleName}"
        }

        transaction.run()
    }

    override fun <T : PomModelAspect> getModelAspect(aspect: Class<T>): T {
        check(aspect == treeAspect::class.java) { "The only PomModelAspect type supported is TreeAspect" }
        @Suppress("UNCHECKED_CAST")
        return treeAspect as T
    }
}
