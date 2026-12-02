package dev.detekt.test.utils

import com.intellij.openapi.util.Disposer
import io.github.barteo.kc.aa.KcModuleConfig
import io.github.barteo.kc.aa.KcStandalone
import org.intellij.lang.annotations.Language
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.jetbrains.kotlin.psi.KtFile
import java.io.File
import java.lang.AutoCloseable
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText

private val shouldCompileTestSnippets by lazy(LazyThreadSafetyMode.NONE) {
    System.getProperty("compile-test-snippets", "false")!!.toBoolean()
}

/**
 * The object to use the Kotlin Analysis API for code compilation.
 *
 * It analyzes code on kc's Analysis API session ([KcStandalone]), which reads the sources from disk: each [compile]
 * writes its code to a directory of its own, which [close] deletes.
 */
class KotlinAnalysisApiEngine : AutoCloseable {
    private val disposable = Disposer.newDisposable()
    private val sourceDirectories = mutableListOf<File>()

    /**
     * Compiles a given code string using Kotlin's Analysis API.
     *
     * @throws IllegalStateException if the given code snippet does not compile
     */
    @Suppress("LongParameterList")
    fun compile(
        @Language("kotlin") code: String,
        dependencyCodes: List<String> = emptyList(),
        javaSourceRoots: List<Path> = emptyList(),
        jvmClasspathRoots: List<Path> =
            listOf(File(CharRange::class.java.protectionDomain.codeSource.location.path).toPath()),
        allowCompilationErrors: Boolean = shouldCompileTestSnippets,
        languageVersionSettings: LanguageVersionSettings = LanguageVersionSettingsImpl.DEFAULT,
    ): KtFile {
        val directory = createTempDirectory("detekt-test").toFile().canonicalFile
        sourceDirectories += directory
        directory.toPath().resolve(FILE_NAME).writeText(code)
        dependencyCodes.forEachIndexed { index, dependencyCode ->
            directory.toPath().resolve("dependency_${index + 1}.kt").writeText(dependencyCode)
        }

        val session = KcStandalone.open(
            disposable,
            KcModuleConfig(
                moduleName = "source",
                sourceRoots = listOf(directory),
                javaSourceRoots = javaSourceRoots.map(Path::toFile),
                libraries = jvmClasspathRoots.distinct().map(Path::toFile),
                jdkHome = File(System.getProperty("java.home")),
                languageVersionSettings = languageVersionSettings,
            ),
        )

        return session.ktFiles.single { it.name == FILE_NAME }.also {
            if (!allowCompilationErrors) it.checkNoCompilationErrors()
        }
    }

    override fun close() {
        try {
            Disposer.dispose(disposable)
        } finally {
            sourceDirectories.forEach(File::deleteRecursively)
        }
    }

    private companion object {
        const val FILE_NAME = "dummy.kt"
    }
}
