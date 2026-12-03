package dev.detekt.core.settings

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import com.intellij.pom.PomModel
import com.intellij.pom.tree.TreeAspect
import dev.detekt.core.parser.SOURCE_FRAGMENTS
import dev.detekt.core.parser.SourceFragment
import dev.detekt.core.parser.createCompilerConfiguration
import dev.detekt.parser.DetektPomModel
import dev.detekt.tooling.api.spec.CompilerSpec
import dev.detekt.tooling.api.spec.LoggingSpec
import dev.detekt.tooling.api.spec.ProjectSpec
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.standalone.buildStandaloneAnalysisAPISession
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtLibraryModule
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtSdkModule
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtSourceModule
import org.jetbrains.kotlin.cli.common.config.kotlinSourceRoots
import org.jetbrains.kotlin.cli.jvm.config.jvmClasspathRoots
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.JvmTarget
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.config.friendPaths
import org.jetbrains.kotlin.config.jdkHome
import org.jetbrains.kotlin.config.jvmTarget
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.psi.KtFile
import java.io.OutputStream
import java.io.PrintStream
import java.nio.file.Path
import kotlin.io.path.Path

interface EnvironmentAware {
    val languageVersionSettings: LanguageVersionSettings
    val ktFiles: List<KtFile>
}

internal class EnvironmentFacade(projectSpec: ProjectSpec, compilerSpec: CompilerSpec, loggingSpec: LoggingSpec) :
    AutoCloseable,
    EnvironmentAware {

    private val printStream = if (loggingSpec.debug) loggingSpec.errorChannel.asPrintStream() else NullPrintStream

    // This lateinit var can be changed to val if https://github.com/JetBrains/kotlin/pull/5703 is merged
    private lateinit var sourceModules: List<KaSourceModule>

    private val configuration: CompilerConfiguration = createCompilerConfiguration(
        projectSpec.inputPaths.toList(),
        compilerSpec.classpath,
        compilerSpec.apiVersion,
        compilerSpec.languageVersion,
        compilerSpec.jvmTarget,
        compilerSpec.jdkHome,
        compilerSpec.freeCompilerArgs,
        printStream,
    )

    private val disposable: Disposable = Disposer.newDisposable()

    override val languageVersionSettings: LanguageVersionSettings
        get() = configuration.languageVersionSettings

    @OptIn(KaExperimentalApi::class)
    override val ktFiles: List<KtFile>
        get() = sourceModules.flatMap { it.psiRoots }.filterIsInstance<KtFile>()

    init {
        buildStandaloneAnalysisAPISession(disposable) {
            // Required for autocorrect support
            registerProjectService(TreeAspect::class.java)
            registerProjectService(PomModel::class.java, DetektPomModel(project))

            buildKtModuleProvider {
                val targetPlatform =
                    JvmPlatforms.jvmPlatformByTargetVersion(configuration.jvmTarget ?: JvmTarget.DEFAULT)
                platform = targetPlatform

                val jdk = configuration.jdkHome?.let { jdkHome ->
                    buildKtSdkModule {
                        addBinaryRootsFromJdkHome(jdkHome.toPath(), isJre = false)
                        platform = targetPlatform
                        libraryName = "jdk"
                    }
                }

                val friends = configuration.friendPaths.takeIf { it.isNotEmpty() }
                    ?.let { paths ->
                        buildKtLibraryModule {
                            platform = targetPlatform
                            paths.forEach { addBinaryRoot(Path(it)) }
                            libraryName = "friendDependencies"
                        }
                    }

                val dependencies = buildKtLibraryModule {
                    platform = targetPlatform
                    addBinaryRoots(configuration.jvmClasspathRoots.map { it.toPath() })
                    libraryName = "regularDependencies"
                }

                val sourceRoots = configuration.kotlinSourceRoots.map { Path(it.path) }
                // Friend dependencies must also be declared as regular dependencies - https://github.com/JetBrains/kotlin/commit/69cfa0498a76f0c3eec39eb06b5de70a0d06e41a
                val moduleDependencies = listOfNotNull(jdk, friends, dependencies)

                fun buildSourceModule(name: String, roots: List<Path>, dependsOn: List<KaModule>) =
                    buildKtSourceModule {
                        addSourceRoots(roots)
                        platform = targetPlatform
                        moduleName = name

                        moduleDependencies.forEach { addRegularDependency(it) }
                        friends?.let { addFriendDependency(it) }
                        dependsOn.forEach { addDependsOnDependency(it) }

                        languageVersionSettings = configuration.languageVersionSettings
                    }

                val fragments = configuration[SOURCE_FRAGMENTS]

                sourceModules = if (fragments == null) {
                    listOf(buildSourceModule("source", sourceRoots, emptyList()))
                } else {
                    buildFragmentModules(fragments, sourceRoots, ::buildSourceModule)
                }

                sourceModules.forEach(::addModule)
            }
        }
    }

    override fun close() {
        Disposer.dispose(disposable)
    }
}

/**
 * Builds one source module per multiplatform fragment so that `expect` and `actual` declarations end up in different
 * modules linked by `dependsOn`, as they are when the Kotlin Gradle plugin compiles them.
 *
 * Every source file is assigned to the fragment with the most specific matching source path. Files that match no
 * fragment go into an extra module that depends on all fragments which are not refined by another fragment.
 */
private fun buildFragmentModules(
    fragments: List<SourceFragment>,
    sourceRoots: List<Path>,
    buildModule: (name: String, roots: List<Path>, dependsOn: List<KaModule>) -> KaSourceModule,
): List<KaSourceModule> {
    val fragmentBySource = fragments.flatMap { (val name, val sources) ->
        sources.map { it.toAbsolutePath().normalize() to name }
    }.toMap()

    val rootsByFragment = sourceRoots.groupBy { root ->
        val normalized = root.toAbsolutePath().normalize()
        fragmentBySource.keys
            .filter { normalized.startsWith(it) }
            .maxByOrNull { it.nameCount }
            ?.let(fragmentBySource::getValue)
    }

    val fragmentsByName = fragments.associateBy { it.name }
    val modules = mutableMapOf<String, KaSourceModule>()

    fun moduleOf(fragment: SourceFragment, path: List<String>): KaSourceModule {
        check(fragment.name !in path) { "Cyclic -Xfragment-refines: ${(path + fragment.name).joinToString(" -> ")}" }

        return modules.getOrPut(fragment.name) {
            val dependsOn = fragment.refines.map { moduleOf(fragmentsByName.getValue(it), path + fragment.name) }
            buildModule(fragment.name, rootsByFragment[fragment.name].orEmpty(), dependsOn)
        }
    }

    fragments.forEach { moduleOf(it, emptyList()) }

    val unassigned = rootsByFragment[null].orEmpty()

    val extra = if (unassigned.isNotEmpty()) {
        val refined = fragments.flatMap { it.refines }.toSet()
        val leaves = fragments.filter { it.name !in refined }.map { modules.getValue(it.name) }
        listOf(buildModule("source", unassigned, leaves))
    } else {
        emptyList()
    }

    return modules.values.toList() + extra
}

private object NullPrintStream : PrintStream(
    object : OutputStream() {
        override fun write(b: Int) {
            // no-op
        }
    }
)

private fun Appendable.asPrintStream(): PrintStream {
    val appendable = this
    return if (appendable is PrintStream) {
        appendable
    } else {
        PrintStream(
            object : OutputStream() {
                override fun write(b: Int) {
                    appendable.append(b.toChar())
                }
            }
        )
    }
}
