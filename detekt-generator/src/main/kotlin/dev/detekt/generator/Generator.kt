package dev.detekt.generator

import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.psi.PsiManager
import dev.detekt.generator.collection.DetektCollector
import io.github.barteo.kc.aa.KcModuleConfig
import io.github.barteo.kc.aa.KcStandalone
import org.jetbrains.kotlin.psi.KtFile
import java.io.PrintStream
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.time.measureTime

class Generator(
    private val inputPaths: List<Path>,
    documentationPath: Path?,
    configPath: Path?,
    private val outPrinter: PrintStream,
) {
    private val collector = DetektCollector()
    private val printer = DetektPrinter(documentationPath, configPath, outPrinter)

    fun execute() {
        val time = measureTime {
            // The collector reads the rules' PSI only, without types: the files' PSI in the project of a kc
            // session without sources, which checks nothing.
            val disposable = Disposer.newDisposable()
            try {
                val session = KcStandalone.open(
                    disposable,
                    KcModuleConfig(moduleName = "source", sourceRoots = emptyList())
                )
                val psiManager = PsiManager.getInstance(session.project)
                val fileManager = VirtualFileManager.getInstance()
                inputPaths.asSequence()
                    .flatMap { root -> root.toFile().walkTopDown().filter { it.isFile }.map { it.toPath() } }
                    .filter { it.extension == "kt" }
                    .map { it.toAbsolutePath().normalize() }
                    .distinct()
                    .sorted()
                    .mapNotNull { fileManager.findFileByNioPath(it)?.let(psiManager::findFile) as? KtFile }
                    .forEach(collector::visit)
            } finally {
                Disposer.dispose(disposable)
            }

            printer.print(collector.items)
        }

        outPrinter.println("\nGenerated all detekt documentation in $time.")
    }
}
