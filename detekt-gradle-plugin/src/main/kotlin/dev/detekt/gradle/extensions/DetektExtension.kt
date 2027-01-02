package dev.detekt.gradle.extensions

import org.gradle.api.Action
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Nested

@Suppress("ComplexInterface")
interface DetektExtension {

    val toolVersion: Property<String>

    val ignoreFailures: Property<Boolean>

    val failOnSeverity: Property<FailOnSeverity>

    val reportsDir: DirectoryProperty

    val source: ConfigurableFileCollection

    val baseline: RegularFileProperty

    val basePath: DirectoryProperty

    val config: ConfigurableFileCollection

    val debug: Property<Boolean>

    val parallel: Property<Boolean>

    val allRules: Property<Boolean>

    val buildUponDefaultConfig: Property<Boolean>

    val disableDefaultRuleSets: Property<Boolean>

    val autoCorrect: Property<Boolean>

    /**
     * Maximum heap size requested for the worker processes that run analysis and baseline creation,
     * such as `512m` or `2g`.
     *
     * Only applies when the Worker API is enabled with the `detekt.use.worker.api` Gradle property.
     * When unset, those worker processes use Gradle's default heap size for worker processes.
     */
    val maxHeapSize: Property<String>

    /**
     * List of Android build variants for which no detekt task should be created.
     *
     * This is a combination of build types and flavors, such as fooDebug or barRelease.
     */
    val ignoredVariants: ListProperty<String>

    /**
     * List of Android build types for which no detekt task should be created.
     */
    val ignoredBuildTypes: ListProperty<String>

    /**
     * List of Android build flavors for which no detekt task should be created
     */
    val ignoredFlavors: ListProperty<String>

    @get:Nested
    val dependencies: DetektDependencies

    fun dependencies(action: Action<in DetektDependencies>) {
        action.execute(dependencies)
    }
}
