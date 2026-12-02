package dev.detekt.gradle.plugin

import dev.detekt.gradle.testkit.DslGradleRunner
import dev.detekt.gradle.testkit.ProjectLayout
import org.assertj.core.api.Assertions.assertThat
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Test

class SpringDependencyManagementWarningSpec {

    @Test
    fun `warns when detekt is applied before spring dependency management plugin`() {
        val gradleRunner = createRunner(
            pluginsBlock = """
                plugins {
                    id("dev.detekt")
                    id("io.spring.dependency-management")
                }
            """.trimIndent(),
        )

        val result = gradleRunner.runDetektTask()

        assertThat(result.task(":detekt")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.output).containsOnlyOnce(EXPECTED_SPRING_ISSUE_URL)
        assertThat(result.output).contains(EXPECTED_DETEKT_DOCS_URL)
        assertThat(result.output).contains("io.spring.dependency-management")
    }

    @Test
    fun `warns when spring dependency management plugin is applied before detekt`() {
        val gradleRunner = createRunner(
            pluginsBlock = """
                plugins {
                    id("io.spring.dependency-management")
                    id("dev.detekt")
                }
            """.trimIndent(),
        )

        val result = gradleRunner.runDetektTask()

        assertThat(result.task(":detekt")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.output).containsOnlyOnce(EXPECTED_SPRING_ISSUE_URL)
        assertThat(result.output).contains(EXPECTED_DETEKT_DOCS_URL)
        assertThat(result.output).contains("io.spring.dependency-management")
    }

    @Test
    fun `warns once when base plugin, detekt plugin, and spring dependency management plugin are all applied`() {
        val gradleRunner = createRunner(
            pluginsBlock = """
                plugins {
                    id("dev.detekt.gradle.base")
                    id("dev.detekt")
                    id("io.spring.dependency-management")
                }
            """.trimIndent(),
        )

        val result = gradleRunner.runDetektTask()

        assertThat(result.task(":detekt")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.output).containsOnlyOnce(EXPECTED_SPRING_ISSUE_URL)
    }

    @Test
    fun `warns when only detekt base plugin is applied alongside spring dependency management plugin`() {
        val gradleRunner = createRunner(
            pluginsBlock = """
                plugins {
                    id("dev.detekt.gradle.base")
                    id("io.spring.dependency-management")
                }
            """.trimIndent(),
        )

        val result = gradleRunner.runTasks("help")

        assertThat(result.task(":help")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.output).containsOnlyOnce(EXPECTED_SPRING_ISSUE_URL)
        assertThat(result.output).contains(EXPECTED_DETEKT_DOCS_URL)
    }

    @Test
    fun `logs the warning at WARN level`() {
        val gradleRunner = createRunner(
            pluginsBlock = """
                plugins {
                    id("dev.detekt")
                    id("io.spring.dependency-management")
                }
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(gradleRunner.rootDir)
            .withPluginClasspath()
            .withArguments(
                "--warn",
                "--configuration-cache",
                "-Dorg.gradle.unsafe.isolated-projects=true",
                "--warning-mode=fail",
                "help",
            )
            .build()

        assertThat(result.output).containsOnlyOnce(EXPECTED_SPRING_ISSUE_URL)
        assertThat(result.output).contains(EXPECTED_DETEKT_DOCS_URL)
    }

    @Test
    fun `does not warn when spring dependency management plugin is not applied`() {
        val gradleRunner = createRunner(
            pluginsBlock = """
                plugins {
                    id("dev.detekt")
                    id("com.example.unrelated")
                }
            """.trimIndent(),
        )

        val result = gradleRunner.runDetektTask()

        assertThat(result.task(":detekt")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
        assertThat(result.output).doesNotContain(EXPECTED_SPRING_ISSUE_URL)
        assertThat(result.output).doesNotContain("io.spring.dependency-management")
    }

    private fun createRunner(pluginsBlock: String): DslGradleRunner =
        DslGradleRunner(
            projectLayout = ProjectLayout(numberOfSourceFilesInRootPerSourceDir = 1),
            buildFileName = "build.gradle.kts",
            settingsContent = """
                pluginManagement {
                    includeBuild("stub-plugins")
                }
            """.trimIndent(),
            mainBuildFileContent = """
                $pluginsBlock

                repositories {
                    mavenLocal()
                    mavenCentral()
                }
            """.trimIndent(),
            dryRun = true,
        ).also { runner ->
            runner.setupProject()
            runner.writeStubPlugins()
        }

    private fun DslGradleRunner.writeStubPlugins() {
        writeProjectFile("stub-plugins/settings.gradle", """rootProject.name = "stub-plugins"""")
        writeProjectFile(
            "stub-plugins/build.gradle",
            """
                plugins {
                    id 'java-gradle-plugin'
                }
                gradlePlugin {
                    plugins {
                        springDependencyManagement {
                            id = 'io.spring.dependency-management'
                            implementationClass = 'SpringDependencyManagementStubPlugin'
                        }
                        unrelated {
                            id = 'com.example.unrelated'
                            implementationClass = 'UnrelatedStubPlugin'
                        }
                    }
                }
            """.trimIndent(),
        )
        writeStubPluginClass("SpringDependencyManagementStubPlugin")
        writeStubPluginClass("UnrelatedStubPlugin")
    }

    private fun DslGradleRunner.writeStubPluginClass(className: String) {
        writeProjectFile(
            "stub-plugins/src/main/java/$className.java",
            """
                import org.gradle.api.Plugin;
                import org.gradle.api.Project;

                public class $className implements Plugin<Project> {
                    @Override
                    public void apply(Project project) {
                    }
                }
            """.trimIndent(),
        )
    }

    companion object {
        private const val EXPECTED_SPRING_ISSUE_URL =
            "https://github.com/spring-gradle-plugins/dependency-management-plugin/issues/369"
        private const val EXPECTED_DETEKT_DOCS_URL =
            "https://detekt.dev/docs/gettingstarted/gradle#dependencies"
    }
}
