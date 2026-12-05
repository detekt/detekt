package dev.detekt.core.parser

import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.parseCommandLineArguments
import org.jetbrains.kotlin.cli.common.arguments.validateArguments
import org.jetbrains.kotlin.cli.common.config.addKotlinSourceRoots
import org.jetbrains.kotlin.cli.common.messages.MessageRenderer
import org.jetbrains.kotlin.cli.common.messages.PrintingMessageCollector
import org.jetbrains.kotlin.cli.common.setupLanguageVersionSettings
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.cli.jvm.config.addJavaSourceRoots
import org.jetbrains.kotlin.cli.jvm.config.addJvmClasspathRoots
import org.jetbrains.kotlin.cli.jvm.config.configureJdkClasspathRoots
import org.jetbrains.kotlin.cli.jvm.configureAdvancedJvmOptions
import org.jetbrains.kotlin.cli.jvm.setupJvmSpecificArguments
import org.jetbrains.kotlin.config.CommonConfigurationKeys
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.CompilerConfigurationKey
import org.jetbrains.kotlin.config.JVMConfigurationKeys
import java.io.File
import java.io.PrintStream
import java.nio.file.Path
import kotlin.io.path.Path

/**
 * Creates a compiler configuration for the kotlin compiler with all known sources and classpath jars.
 * Be aware that if any path of [pathsToAnalyze] is a directory it is scanned for java and kotlin files.
 */
@Suppress("LongParameterList")
fun createCompilerConfiguration(
    pathsToAnalyze: List<Path>,
    classpath: List<Path>,
    apiVersion: String?,
    languageVersion: String?,
    jvmTarget: String,
    jdkHome: Path?,
    freeCompilerArgs: List<String>,
    printStream: PrintStream,
): CompilerConfiguration {
    val javaFiles = pathsToAnalyze.flatMap { path ->
        path.toFile().walk()
            .filter { it.isFile && it.extension.equals("java", true) }
            .toList()
    }
    val kotlinFiles = pathsToAnalyze.flatMap { path ->
        path.toFile().walk()
            .filter { it.isFile }
            .filter { it.extension.equals("kt", true) || it.extension.equals("kts", true) }
            .map { it.absolutePath }
            .toList()
    }

    val classpathFiles = classpath.map(Path::toFile)

    val jvmCompilerArguments = K2JVMCompilerArguments()

    val args = buildList {
        if (apiVersion != null) {
            add("-api-version")
            add(apiVersion)
        }
        if (languageVersion != null) {
            add("-language-version")
            add(languageVersion)
        }
        add("-jvm-target")
        add(jvmTarget)
        addAll(freeCompilerArgs)
    }

    parseCommandLineArguments(args, jvmCompilerArguments)

    validateArguments(jvmCompilerArguments.errors)?.let { throw IllegalStateException(it) }

    return CompilerConfiguration.create().apply {
        addJavaSourceRoots(javaFiles)
        addKotlinSourceRoots(kotlinFiles)
        addJvmClasspathRoots(classpathFiles)
        put(
            CommonConfigurationKeys.MESSAGE_COLLECTOR_KEY,
            PrintingMessageCollector(printStream, MessageRenderer.PLAIN_FULL_PATHS, false)
        )
        setupLanguageVersionSettings(jvmCompilerArguments)
        setupJvmSpecificArguments(jvmCompilerArguments)
        configureAdvancedJvmOptions(jvmCompilerArguments)

        if (jdkHome != null) {
            put(JVMConfigurationKeys.JDK_HOME, jdkHome.toFile())
        } else {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
        }

        configureJdkClasspathRoots()

        parseSourceFragments(jvmCompilerArguments)?.let { put(SOURCE_FRAGMENTS, it) }
    }
}

/**
 * A multiplatform source set (fragment) as passed to the compiler with `-Xfragments`, `-Xfragment-sources` and
 * `-Xfragment-refines`.
 *
 * @property sources files or directories that belong to this fragment
 * @property refines names of the fragments this fragment depends on via `dependsOn`
 */
data class SourceFragment(val name: String, val sources: List<Path>, val refines: List<String>)

/**
 * The fragments of a multiplatform compilation, in the order they were declared. Absent if no fragments were passed.
 */
val SOURCE_FRAGMENTS: CompilerConfigurationKey<List<SourceFragment>> =
    CompilerConfigurationKey.create("detekt multiplatform source fragments")

private fun parseSourceFragments(arguments: K2JVMCompilerArguments): List<SourceFragment>? {
    val names = arguments.fragments.toList().ifEmpty { return null }

    val sources = arguments.fragmentSources.map { it.splitFragmentArgument("-Xfragment-sources") }
    val refines = arguments.fragmentRefines.map { it.splitFragmentArgument("-Xfragment-refines") }

    (sources.map { it.first } + refines.flatMap { it.toList() })
        .filterNot { it in names }
        .forEach { error("Fragment `$it` is not declared in -Xfragments") }

    return names.map { name ->
        SourceFragment(
            name = name,
            sources = sources.filter { it.first == name }.map { Path(it.second) },
            refines = refines.filter { it.first == name }.map { it.second },
        )
    }
}

private fun String.splitFragmentArgument(argumentName: String): Pair<String, String> {
    val parts = split(":", limit = 2)
    require(parts.size == 2 && parts.all { it.isNotEmpty() }) {
        "Incorrect syntax for $argumentName argument. `<fragment name>:<value>` expected but got `$this`"
    }
    return parts[0] to parts[1]
}
