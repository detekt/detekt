package dev.detekt.test.utils

import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.text.StringUtil
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.pom.PomModel
import com.intellij.pom.tree.TreeAspect
import com.intellij.psi.util.PsiUtilCore
import dev.detekt.parser.DetektPomModel
import io.github.barteo.kc.aa.KcModuleConfig
import io.github.barteo.kc.aa.KcStandalone
import org.intellij.lang.annotations.Language
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtPsiFactory
import java.nio.file.Path
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/**
 * Test compiler extends kt compiler and adds ability to compile from text content.
 *
 * The files it makes have no types: a rule that needs them is tested with [KotlinAnalysisApiEngine].
 */
internal object KtTestCompiler {
    val project: Project = createProject()
    private val psiFileFactory = KtPsiFactory(project, markGenerated = false)

    fun createKtFile(@Language("kotlin") content: String, path: Path): KtFile =
        psiFileFactory.createPhysicalFile(path.name, StringUtil.convertLineSeparators(content))

    fun compile(path: Path): KtFile {
        require(path.isRegularFile()) { "Given path '$path' should be a regular file!" }

        val virtualFile = requireNotNull(VirtualFileManager.getInstance().findFileByNioPath(path)) {
            "$path cannot be retrieved as a VirtualFile"
        }

        return requireNotNull(PsiUtilCore.getPsiFile(project, virtualFile) as? KtFile) {
            "$path is not a Kotlin file"
        }
    }
}

/** An IntelliJ project for PSI: that of a kc session without sources, which lasts as long as the JVM. */
private fun createProject(): Project {
    val session = KcStandalone.open(
        Disposer.newDisposable(),
        KcModuleConfig(moduleName = "test", sourceRoots = emptyList())
    )
    // Required for autocorrect support
    session.registerProjectService(TreeAspect::class.java)
    session.registerProjectService(PomModel::class.java, DetektPomModel(session.project))
    return session.project
}
