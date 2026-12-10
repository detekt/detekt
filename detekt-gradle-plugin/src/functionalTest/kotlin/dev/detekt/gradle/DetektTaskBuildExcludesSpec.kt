package dev.detekt.gradle

import dev.detekt.gradle.testkit.DslTestBuilder
import dev.detekt.gradle.testkit.ProjectLayout
import org.assertj.core.api.Assertions.assertThat
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Test

class DetektTaskBuildExcludesSpec {

    private val violatingFileContent =
        """
            package generated.ksp

            internal class ViolatingGenerated {
                val smellyConstant: Int = 11
            }
        """.trimIndent()

    private val sourceProjectDirConfig =
        """
            detekt {
                source.setFrom(files(projectDir))
            }
        """.trimIndent()

    @Test
    fun `does not report findings in subdirectories of the default build directory`() {
        val gradleRunner = DslTestBuilder.kotlin()
            .withProjectLayout(ProjectLayout(numberOfSourceFilesInRootPerSourceDir = 1))
            .withDetektConfig(sourceProjectDirConfig)
            .withConfigFile("config/detekt/detekt.yml")
            .build()

        gradleRunner.writeProjectFile("build/generated/ksp/ViolatingGenerated.kt", violatingFileContent)

        gradleRunner.runDetektTaskAndCheckResult { result ->
            assertThat(result.task(":detekt")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(result.output).doesNotContain("ViolatingGenerated")
        }
    }

    @Test
    fun `does not report findings in subdirectories of a custom build directory`() {
        val customBuildDirConfig =
            """
                layout.buildDirectory.set(layout.projectDirectory.dir("custom-build"))

                detekt {
                    source.setFrom(files(projectDir))
                }
            """.trimIndent()

        val gradleRunner = DslTestBuilder.kotlin()
            .withProjectLayout(ProjectLayout(numberOfSourceFilesInRootPerSourceDir = 1))
            .withDetektConfig(customBuildDirConfig)
            .withConfigFile("config/detekt/detekt.yml")
            .build()

        gradleRunner.writeProjectFile("custom-build/generated/ksp/ViolatingGenerated.kt", violatingFileContent)

        gradleRunner.runDetektTaskAndCheckResult { result ->
            assertThat(result.task(":detekt")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
            assertThat(result.output).doesNotContain("ViolatingGenerated")
        }
    }

    @Test
    fun `still reports findings in regular sources outside the build directory`() {
        val gradleRunner = DslTestBuilder.kotlin()
            .withProjectLayout(ProjectLayout(numberOfSourceFilesInRootPerSourceDir = 1))
            .withDetektConfig(sourceProjectDirConfig)
            .withConfigFile("config/detekt/detekt.yml")
            .build()

        gradleRunner.writeProjectFile("build/generated/ksp/ViolatingGenerated.kt", violatingFileContent)
        gradleRunner.writeProjectFile(
            "src/main/kotlin/ViolatingSource.kt",
            violatingFileContent.replace("ViolatingGenerated", "ViolatingSource"),
        )

        gradleRunner.runDetektTaskAndExpectFailure { result ->
            assertThat(result.output).contains("ViolatingSource")
            assertThat(result.output).doesNotContain("ViolatingGenerated")
        }
    }
}
