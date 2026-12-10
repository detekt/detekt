package dev.detekt.gradle.plugin.internal

import dev.detekt.gradle.Detekt
import dev.detekt.gradle.DetektCreateBaselineTask
import dev.detekt.gradle.extensions.DetektExtension
import dev.detekt.gradle.internal.addVariantName
import dev.detekt.gradle.internal.existingVariantOrBaseFile
import dev.detekt.gradle.invoke.SourceFragment
import dev.detekt.gradle.plugin.DetektPlugin
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode
import org.jetbrains.kotlin.gradle.dsl.KotlinBaseExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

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
        detektTask.apiVersion.convention(
            siblingTask.flatMap { it.compilerOptions.apiVersion }.map { it.version }
        )
        detektTask.languageVersion.convention(
            siblingTask.flatMap { it.compilerOptions.languageVersion }.map { it.version }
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
        if (target != null) {
            detektTask.sourceFragments.convention(sourceFragmentsProvider(compilation))
        }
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
        createBaselineTask.apiVersion.convention(
            siblingTask.flatMap { it.compilerOptions.apiVersion }.map { it.version }
        )
        createBaselineTask.languageVersion.convention(
            siblingTask.flatMap { it.compilerOptions.languageVersion }.map { it.version }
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
        if (target != null) {
            createBaselineTask.sourceFragments.convention(sourceFragmentsProvider(compilation))
        }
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

private fun Project.sourceFragmentsProvider(compilation: KotlinCompilation<*>): Provider<List<SourceFragment>> =
    provider {
        val projectDir = layout.projectDirectory.asFile
        compilation.allKotlinSourceSets.map { sourceSet ->
            SourceFragment(
                name = sourceSet.name,
                sources = sourceSet.kotlin.srcDirs.map { it.relativeToOrSelf(projectDir).invariantSeparatorsPath },
                refines = sourceSet.dependsOn.map { it.name },
            )
        }
    }
