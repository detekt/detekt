package dev.detekt.gradle

import dev.detekt.gradle.testkit.DslTestBuilder
import dev.detekt.gradle.testkit.ProjectLayout
import org.assertj.core.api.Assertions.assertThat
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Test

class CreateBaselineTaskDslSpec {
    @Test
    fun `detektBaseline task can be executed when baseline file is specified`() {
        val baselineFilename = "baseline.xml"

        val detektConfig = """
            detekt {
                baseline = file("$baselineFilename")
            }
        """.trimIndent()
        val gradleRunner = DslTestBuilder.kotlin()
            .withProjectLayout(
                ProjectLayout(
                    numberOfSourceFilesInRootPerSourceDir = 1,
                    numberOfFindingsInRootPerSourceDir = 1,
                )
            )
            .withDetektConfig(detektConfig)
            .withConfigFile("config/detekt/detekt.yml")
            .build()

        gradleRunner.runTasksAndCheckResult("detektBaseline") { result ->
            assertThat(result.task(":detektBaseline")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(projectFile(baselineFilename)).exists()
            assertThat(projectFile(DEFAULT_BASELINE_FILENAME)).doesNotExist()
        }
    }

    @Test
    fun `detektBaseline task can be executed when baseline file is not specified`() {
        val detektConfig = """
            detekt {
            }
        """.trimIndent()
        val gradleRunner = DslTestBuilder.kotlin()
            .withProjectLayout(
                ProjectLayout(
                    numberOfSourceFilesInRootPerSourceDir = 1,
                    numberOfFindingsInRootPerSourceDir = 1,
                )
            )
            .withDetektConfig(detektConfig)
            .withConfigFile("config/detekt/detekt.yml")
            .build()

        gradleRunner.runTasksAndCheckResult("detektBaseline") { result ->
            assertThat(result.task(":detektBaseline")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(projectFile(DEFAULT_BASELINE_FILENAME)).exists()
        }
    }

    @Test
    fun `detektBaseline task starts the worker process with the task's max heap size`() {
        val detektConfig = """
            detekt {
                maxHeapSize = "640m"
            }

            tasks.withType<dev.detekt.gradle.DetektCreateBaselineTask>().configureEach {
                maxHeapSize = "832m"
            }
        """.trimIndent()
        val gradleRunner = DslTestBuilder.kotlin()
            .withProjectLayout(
                ProjectLayout(
                    numberOfSourceFilesInRootPerSourceDir = 1,
                    numberOfFindingsInRootPerSourceDir = 1,
                )
            )
            .withDetektConfig(detektConfig)
            .withConfigFile("config/detekt/detekt.yml")
            .build()

        gradleRunner.runTasksAndCheckResult("detektBaseline", "-Pdetekt.use.worker.api=true") { result ->
            assertThat(result.task(":detektBaseline")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(projectFile(DEFAULT_BASELINE_FILENAME)).exists()
            assertThat(result.output)
                .containsPattern("""Starting process 'Gradle Worker Daemon \d+'.*-Xmx832m""")
                .doesNotContain("-Xmx640m")
        }
    }
}

private const val DEFAULT_BASELINE_FILENAME = "detekt-baseline.xml"
