package dev.detekt.gradle

import dev.detekt.gradle.plugin.DetektPlugin
import dev.detekt.gradle.testkit.DslGradleRunner
import dev.detekt.gradle.testkit.ProjectLayout
import org.assertj.core.api.Assertions.assertThat
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.repositories
import org.jetbrains.kotlin.gradle.plugin.KotlinPluginWrapper
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@Suppress("DEPRECATION")
class DeprecatedClasspathSpec {

    private val gradleRunner = DslGradleRunner(
        projectLayout = ProjectLayout(numberOfSourceFilesInRootPerSourceDir = 1),
        buildFileName = "build.gradle.kts",
        projectScript = {
            apply<KotlinPluginWrapper>()
            apply<DetektPlugin>()
            repositories {
                mavenCentral()
            }
            tasks.register("customDetekt", Detekt::class.java) {
                it.source("src/main/kotlin")
            }
            tasks.register("customBaseline", DetektCreateBaselineTask::class.java) {
                it.source("src/main/kotlin")
                it.baseline.set(file("baseline.xml"))
            }
        },
    ).also {
        it.setupProject()
        it.writeProjectFile("old.jar", "")
        it.writeProjectFile("new.jar", "")
    }

    private val oldJar = gradleRunner.projectFile("old.jar")
    private val newJar = gradleRunner.projectFile("new.jar")

    @ParameterizedTest
    @ValueSource(strings = ["customDetekt", "detektMain"])
    fun `detekt task uses classpath when libraries is not set`(taskName: String) {
        val project = gradleRunner.buildProject()
        val task = project.tasks.getByName(taskName) as Detekt
        task.classpath.setFrom(oldJar)

        assertThat(task.arguments).containsSequence("--classpath", oldJar.path, "--analysis-mode", "full")
    }

    @ParameterizedTest
    @ValueSource(strings = ["customDetekt", "detektMain"])
    fun `detekt task prefers libraries over classpath`(taskName: String) {
        val project = gradleRunner.buildProject()
        val task = project.tasks.getByName(taskName) as Detekt
        task.classpath.setFrom(oldJar)
        task.libraries.setFrom(newJar)

        assertThat(task.arguments).containsSequence("--classpath", newJar.path, "--analysis-mode", "full")
    }

    @ParameterizedTest
    @ValueSource(strings = ["customBaseline", "detektBaselineMain"])
    fun `baseline task uses classpath when libraries is not set`(taskName: String) {
        val project = gradleRunner.buildProject()
        val task = project.tasks.getByName(taskName) as DetektCreateBaselineTask
        task.classpath.setFrom(oldJar)

        assertThat(task.arguments).containsSequence("--classpath", oldJar.path, "--analysis-mode", "full")
    }

    @ParameterizedTest
    @ValueSource(strings = ["customBaseline", "detektBaselineMain"])
    fun `baseline task prefers libraries over classpath`(taskName: String) {
        val project = gradleRunner.buildProject()
        val task = project.tasks.getByName(taskName) as DetektCreateBaselineTask
        task.classpath.setFrom(oldJar)
        task.libraries.setFrom(newJar)

        assertThat(task.arguments).containsSequence("--classpath", newJar.path, "--analysis-mode", "full")
    }

    @Test
    fun `custom tasks use light analysis when neither property is set`() {
        val project = gradleRunner.buildProject()
        val detekt = project.tasks.getByName("customDetekt") as Detekt
        val baseline = project.tasks.getByName("customBaseline") as DetektCreateBaselineTask

        assertThat(detekt.arguments).containsSequence("--analysis-mode", "light")
        assertThat(baseline.arguments).containsSequence("--analysis-mode", "light")
    }
}
