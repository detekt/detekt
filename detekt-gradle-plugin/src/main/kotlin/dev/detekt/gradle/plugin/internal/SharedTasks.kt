package dev.detekt.gradle.plugin.internal

import dev.detekt.detekt_gradle_plugin.BuildConfig
import dev.detekt.gradle.Detekt
import dev.detekt.gradle.DetektCreateBaselineTask
import dev.detekt.gradle.extensions.DetektExtension
import dev.detekt.gradle.internal.addVariantName
import dev.detekt.gradle.internal.existingVariantOrBaseFile
import dev.detekt.gradle.plugin.DetektPlugin
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode
import org.jetbrains.kotlin.gradle.dsl.KotlinBaseExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import kotlin.KotlinVersion as StdlibKotlinVersion

internal fun Project.registerJvmCompilationDetektTask(
    extension: DetektExtension,
    compilation: KotlinCompilation<*>,
    target: KotlinTarget? = null,
    source: ConfigurableFileCollection = sourceProvider(compilation),
    classes: FileCollection = compilation.output.classesDirs,
): TaskProvider<Detekt> {
    val taskSuffix =
        if (target != null) compilation.name + target.name.replaceFirstChar { it.uppercase() } else compilation.name
    return tasks.register(
        DetektPlugin.DETEKT_TASK_NAME + taskSuffix.replaceFirstChar { it.uppercase() },
        Detekt::class.java
    ) { detektTask ->
        val siblingTask = compilation.compileTaskProvider.map { it as KotlinJvmCompile }

        detektTask.source(source)
        detektTask.libraries.convention(
            classes,
            siblingTask.flatMap { it.libraries.elements }
        )
        detektTask.friendPaths.convention(
            classes,
            siblingTask.flatMap { it.friendPaths.elements }
        )
        siblingTask.setKotlinVersionConventions(
            detektTask.languageVersion,
            detektTask.apiVersion,
            detektTask.freeCompilerArgs,
            extension.toolVersion,
        )
        /* Note: jvmTarget convention is also set in setDetektTaskDefaults. There may be a race between setting it here
           as well, but they should both set the same value. This should possibly be revisited in the future. */
        detektTask.jvmTarget.convention(
            siblingTask.flatMap { it.compilerOptions.jvmTarget }.map { it.target }
        )
        detektTask.freeCompilerArgs.convention(siblingTask.flatMap { it.compilerOptions.freeCompilerArgs })
        detektTask.optIn.convention(siblingTask.flatMap { it.compilerOptions.optIn })
        detektTask.noJdk.convention(siblingTask.flatMap { it.compilerOptions.noJdk })
        detektTask.multiPlatformEnabled.convention(siblingTask.flatMap { it.multiPlatformEnabled })
        if (compilation.name == "main") {
            detektTask.explicitApi.convention(mapExplicitArgMode())
        }

        detektTask.baseline.convention(
            project.layout.file(
                extension.baseline.flatMap {
                    providers.provider { it.asFile.existingVariantOrBaseFile(compilation.name) }
                }
            )
        )
        detektTask.description = if (target != null) {
            "Run detekt analysis for compilation ${compilation.name} on target " +
                "${compilation.target.name} with type resolution"
        } else {
            "Run detekt analysis for ${compilation.name} classes with type resolution"
        }
    }
}

internal fun Project.registerJvmCompilationCreateBaselineTask(
    extension: DetektExtension,
    compilation: KotlinCompilation<*>,
    target: KotlinTarget? = null,
    source: ConfigurableFileCollection = sourceProvider(compilation),
    classes: FileCollection = compilation.output.classesDirs,
): TaskProvider<DetektCreateBaselineTask> {
    val taskSuffix =
        if (target != null) compilation.name + target.name.replaceFirstChar { it.uppercase() } else compilation.name
    return tasks.register(
        DetektPlugin.BASELINE_TASK_NAME + taskSuffix.replaceFirstChar { it.uppercase() },
        DetektCreateBaselineTask::class.java,
    ) { createBaselineTask ->
        val siblingTask = compilation.compileTaskProvider.map { it as KotlinJvmCompile }

        createBaselineTask.source(source)
        createBaselineTask.classpath.convention(
            classes,
            siblingTask.flatMap { it.libraries.elements }
        )
        createBaselineTask.friendPaths.convention(
            classes,
            siblingTask.flatMap { it.friendPaths.elements }
        )
        siblingTask.setKotlinVersionConventions(
            createBaselineTask.languageVersion,
            createBaselineTask.apiVersion,
            createBaselineTask.freeCompilerArgs,
            extension.toolVersion,
        )
        /* Note: jvmTarget convention is also set in setCreateBaselineTaskDefaults. There may be a race between setting
           it here as well, but they should both set the same value. This should possibly be revisited in the future. */
        createBaselineTask.jvmTarget.convention(
            siblingTask.flatMap { it.compilerOptions.jvmTarget }.map { it.target }
        )
        createBaselineTask.freeCompilerArgs.convention(siblingTask.flatMap { it.compilerOptions.freeCompilerArgs })
        createBaselineTask.optIn.convention(siblingTask.flatMap { it.compilerOptions.optIn })
        createBaselineTask.noJdk.convention(siblingTask.flatMap { it.compilerOptions.noJdk })
        createBaselineTask.multiPlatformEnabled.convention(siblingTask.flatMap { it.multiPlatformEnabled })
        if (compilation.name == "main") {
            createBaselineTask.explicitApi.convention(mapExplicitArgMode())
        }

        createBaselineTask.baseline.convention(
            project.layout.file(
                extension.baseline.map {
                    it.asFile.addVariantName(compilation.name)
                }
            )
        )
        createBaselineTask.description = if (target != null) {
            "Creates detekt baseline for compilation ${compilation.name} on target " +
                "${compilation.target.name} with type resolution"
        } else {
            "Creates detekt baseline for ${compilation.name} classes with type resolution"
        }
    }
}

/**
 * The language versions that the detekt CLI of this release accepts, from the first supported version to the last entry
 * of `LanguageVersion` in the Kotlin compiler it is built on. Both ends are read when this plugin is built. The CLI
 * checks each entry, and this range assumes that there is no gap between them.
 */
internal val cliLanguageVersions: ClosedRange<StdlibKotlinVersion> = run {
    val first = BuildConfig.FIRST_SUPPORTED_LANGUAGE_VERSION.toStdlibKotlinVersion()
    val last = BuildConfig.LAST_SUPPORTED_LANGUAGE_VERSION.toStdlibKotlinVersion()
    first..last
}

/**
 * Sets the language and the API version conventions of a detekt task from its Kotlin compile task, whose own version
 * passes unchanged. When the compile task sets none, the language version falls back to the default of the Kotlin
 * Gradle plugin, and the API version falls back to the language version of the detekt task, as the compiler defaults
 * it. A fallback is passed only if all of these hold:
 * - [toolVersion] is the version of this plugin, the CLI that the plugin itself brings and whose accepted versions it
 *   knows.
 * - [supported] holds the version.
 * - [freeCompilerArgs], those of the detekt task, carry no language or API version, which would be the build's own
 *   choice that a default must not contradict.
 *
 * A version set on the detekt task itself wins over its convention. When the compile task sets no API version, the API
 * version follows a language version that is set there.
 *
 * Outside this promise are a build that replaces the CLI through the `detekt` configuration or `detektClasspath`, which
 * chose its own tool, a `kotlin.compilerVersion` that makes the compiler differ from the default of the Kotlin Gradle
 * plugin, and a build that sets only the API version on the detekt task itself, above the default of the Kotlin Gradle
 * plugin, which chose its versions: the same API version on the compile task would fail `compileKotlin`.
 */
internal fun Provider<KotlinJvmCompile>.setKotlinVersionConventions(
    languageVersion: Property<String>,
    apiVersion: Property<String>,
    freeCompilerArgs: ListProperty<String>,
    toolVersion: Provider<String>,
    supported: ClosedRange<StdlibKotlinVersion> = cliLanguageVersions,
) {
    val compileLanguageVersion = flatMap { it.compilerOptions.languageVersion }.map { it.version }
    val compileApiVersion = flatMap { it.compilerOptions.apiVersion }.map { it.version }

    fun passable(version: String, freeArgs: List<String>): String? =
        version.takeIf {
            toolVersion.get() == BuildConfig.DETEKT_VERSION &&
                it.toStdlibKotlinVersion() in supported &&
                freeArgs.none { arg -> arg.isVersionOption() }
        }

    languageVersion.convention(
        compileLanguageVersion.orElse(freeCompilerArgs.map<String?> { passable(KotlinVersion.DEFAULT.version, it) })
    )
    apiVersion.convention(
        compileApiVersion.orElse(
            freeCompilerArgs.map<String?> { freeArgs -> languageVersion.orNull?.let { passable(it, freeArgs) } }
        )
    )
}

private val versionOptions = setOf("-language-version", "-api-version")

private fun String.isVersionOption(): Boolean = substringBefore('=') in versionOptions

private fun String.toStdlibKotlinVersion(): StdlibKotlinVersion =
    split(".").let { (major, minor) -> StdlibKotlinVersion(major.toInt(), minor.toInt()) }

internal fun Project.mapExplicitArgMode(): Provider<String> =
    provider {
        val kotlinExtension = extensions.getByType(KotlinBaseExtension::class.java)
        when (kotlinExtension.explicitApi) {
            ExplicitApiMode.Strict -> "strict"
            ExplicitApiMode.Warning -> "warning"
            else -> null
        }
    }

private fun Project.sourceProvider(compilation: KotlinCompilation<*>): ConfigurableFileCollection =
    objects.fileCollection().from(
        provider {
            compilation.allKotlinSourceSets.map { it.kotlin.sourceDirectories }
        }
    )
