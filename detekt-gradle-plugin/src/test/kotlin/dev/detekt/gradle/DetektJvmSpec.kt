package dev.detekt.gradle

import dev.detekt.detekt_gradle_plugin.BuildConfig
import dev.detekt.gradle.extensions.DetektExtension
import dev.detekt.gradle.plugin.DetektPlugin
import dev.detekt.gradle.plugin.getSupportedKotlinVersion
import dev.detekt.gradle.plugin.internal.cliLanguageVersions
import dev.detekt.gradle.plugin.internal.setKotlinVersionConventions
import dev.detekt.gradle.testkit.DslGradleRunner
import dev.detekt.gradle.testkit.ProjectLayout
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.SoftAssertions
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.repositories
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.plugin.KotlinPluginWrapper
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import kotlin.KotlinVersion as StdlibKotlinVersion

class DetektJvmSpec {

    val gradleRunner = DslGradleRunner(
        projectLayout = ProjectLayout(numberOfSourceFilesInRootPerSourceDir = 1),
        buildFileName = "build.gradle.kts",
        baselineFiles = listOf("detekt-baseline.xml", "detekt-baseline-main.xml", "detekt-baseline-test.xml"),
        projectScript = {
            apply<KotlinPluginWrapper>()
            apply<DetektPlugin>()
            repositories {
                mavenCentral()
            }
            tasks.withType(Detekt::class.java).configureEach {
                it.reports { reports ->
                    reports.markdown.required.set(false)
                }
            }
            tasks.named("detektTest", Detekt::class.java) {
                it.jvmTarget.set("1.8")
                it.languageVersion.set("1.6")
                it.apiVersion.set("1.5")
            }
        },
    ).also(DslGradleRunner::setupProject)

    @Test
    fun `configures detekt type resolution task main`() {
        val project = gradleRunner.buildProject()

        val detektTask = project.tasks.getByPath("detektMain") as Detekt
        val argumentString = detektTask.arguments.joinToString(" ")

        assertThat(argumentString).containsPattern("""--baseline \S*[/\\]detekt-baseline-main.xml """)
        assertThat(argumentString).contains("--report checkstyle:")
        assertThat(argumentString).contains("--report sarif:")
        assertThat(argumentString).doesNotContain("--report md:")
        assertThat(argumentString).contains("--classpath")
        assertThat(argumentString).contains("--analysis-mode full")
        assertThat(argumentString).contains("--api-version ${project.kotlinMajorMinor()}")
        assertThat(argumentString).contains("--language-version ${project.kotlinMajorMinor()}")
        assertThat(argumentString).contains("--fail-on-severity error")
    }

    @Test
    fun `configures detekt type resolution task test`() {
        val project = gradleRunner.buildProject()

        val detektTask = project.tasks.getByPath("detektTest") as Detekt
        val argumentString = detektTask.arguments.joinToString(" ")

        assertThat(argumentString).containsPattern("""--baseline \S*[/\\]detekt-baseline-test.xml """)
        assertThat(argumentString).contains("--report checkstyle:")
        assertThat(argumentString).contains("--report sarif:")
        assertThat(argumentString).doesNotContain("--report md:")
        assertThat(argumentString).contains("--classpath")
        assertThat(argumentString).contains("--analysis-mode full")
        assertThat(argumentString).contains("--jvm-target 1.8")
        assertThat(argumentString).contains("--api-version 1.5")
        assertThat(argumentString).contains("--language-version 1.6")
        assertThat(argumentString).contains("--fail-on-severity error")
    }

    @Nested
    inner class `When nothing sets the Kotlin versions` {
        val gradleRunner = jvmRunner()

        @Test
        fun `detekt create baseline task gets the default versions`() {
            val project = gradleRunner.buildProject()

            val argumentString = project.baselineArguments("detektBaselineMain")

            assertThat(argumentString).contains("--language-version ${project.kotlinMajorMinor()}")
            assertThat(argumentString).contains("--api-version ${project.kotlinMajorMinor()}")
        }

        @Test
        fun `the test compilation gets the default versions`() {
            val project = gradleRunner.buildProject()

            val argumentString = project.detektArguments("detektTest")

            assertThat(argumentString).contains("--language-version ${project.kotlinMajorMinor()}")
            assertThat(argumentString).contains("--api-version ${project.kotlinMajorMinor()}")
        }
    }

    @Nested
    inner class `When the Kotlin compile task sets only the language version` {
        val project = jvmRunner { it.languageVersion.set(KotlinVersion.KOTLIN_2_2) }.buildProject()

        @Test
        fun `the language version passes unchanged`() {
            assertThat(project.taskVersions(anyVersion).language).isEqualTo("2.2")
        }

        @Test
        fun `the API version follows the language version`() {
            assertThat(project.taskVersions(anyVersion).api).isEqualTo("2.2")
        }
    }

    @Nested
    inner class `When the Kotlin compile task sets only the API version` {
        val project = jvmRunner { it.apiVersion.set(KotlinVersion.KOTLIN_2_3) }.buildProject()

        @Test
        fun `the API version passes unchanged`() {
            assertThat(project.taskVersions(anyVersion).api).isEqualTo("2.3")
        }

        @Test
        fun `the language version is the default`() {
            assertThat(project.taskVersions(anyVersion).language).isEqualTo(project.kotlinMajorMinor())
        }
    }

    @Nested
    inner class `When the Kotlin compile task sets the language and the API version` {
        val gradleRunner = jvmRunner {
            it.languageVersion.set(KotlinVersion.KOTLIN_2_3)
            it.apiVersion.set(KotlinVersion.KOTLIN_2_2)
        }

        @Test
        fun `detekt type resolution task passes both versions unchanged`() {
            val project = gradleRunner.buildProject()

            val argumentString = project.detektArguments("detektMain")

            assertThat(argumentString).contains("--language-version 2.3")
            assertThat(argumentString).contains("--api-version 2.2")
        }

        @Test
        fun `detekt create baseline task passes both versions unchanged`() {
            val project = gradleRunner.buildProject()

            val argumentString = project.baselineArguments("detektBaselineMain")

            assertThat(argumentString).contains("--language-version 2.3")
            assertThat(argumentString).contains("--api-version 2.2")
        }
    }

    @Nested
    inner class `When the free compiler arguments of the Kotlin compile task carry a version` {
        @Test
        fun `a language version there leaves out both default versions`() {
            val project = jvmRunner { it.freeCompilerArgs.addAll("-language-version", "2.3") }.buildProject()

            project.assertGeneratedVersions()
            project.assertRawArguments("-language-version", "2.3")
        }

        @Test
        fun `an API version there leaves out both default versions`() {
            val project = jvmRunner { it.freeCompilerArgs.addAll("-api-version", "2.3") }.buildProject()

            project.assertGeneratedVersions()
            project.assertRawArguments("-api-version", "2.3")
        }

        @Test
        fun `a version in the form with an equals sign is recognised as well`() {
            val project = jvmRunner { it.freeCompilerArgs.add("-language-version=2.3") }.buildProject()

            project.assertGeneratedVersions()
            project.assertRawArguments("-language-version=2.3")
        }

        @Test
        fun `an API version in the form with an equals sign is recognised as well`() {
            val project = jvmRunner { it.freeCompilerArgs.add("-api-version=2.3") }.buildProject()

            project.assertGeneratedVersions()
            project.assertRawArguments("-api-version=2.3")
        }

        @Test
        fun `an argument that only starts like a version option is not a version`() {
            val project = jvmRunner { it.freeCompilerArgs.add("-language-version-info") }.buildProject()

            project.assertGeneratedVersions(
                "--api-version ${project.kotlinMajorMinor()}",
                "--language-version ${project.kotlinMajorMinor()}",
            )
            project.assertRawArguments("-language-version-info")
        }

        @Test
        fun `a language version set on the compile task is still passed unchanged`() {
            val project = jvmRunner {
                it.languageVersion.set(KotlinVersion.KOTLIN_2_3)
                it.freeCompilerArgs.addAll("-api-version", "2.2")
            }.buildProject()

            project.assertGeneratedVersions("--language-version 2.3")
            project.assertRawArguments("-api-version", "2.2")
        }
    }

    @Nested
    inner class `When a version is set on the detekt task itself` {
        @Test
        fun `it wins over the Kotlin compile task for the type resolution task`() {
            val project = jvmRunner(
                projectConfig = {
                    tasks.named("detektMain", Detekt::class.java) {
                        it.languageVersion.set("2.2")
                        it.apiVersion.set("2.2")
                    }
                },
            ) { it.languageVersion.set(KotlinVersion.KOTLIN_2_3) }.buildProject()

            val argumentString = project.detektArguments("detektMain")

            assertThat(argumentString).contains("--language-version 2.2")
            assertThat(argumentString).contains("--api-version 2.2")
        }

        @Test
        fun `it wins over the default for the create baseline task`() {
            val project = jvmRunner(
                projectConfig = {
                    tasks.named("detektBaselineMain", DetektCreateBaselineTask::class.java) {
                        it.languageVersion.set("2.2")
                        it.apiVersion.set("2.2")
                    }
                },
            ).buildProject()

            val argumentString = project.baselineArguments("detektBaselineMain")

            assertThat(argumentString).contains("--language-version 2.2")
            assertThat(argumentString).contains("--api-version 2.2")
        }
    }

    @Nested
    inner class `When only one version is set on the detekt task` {
        @Test
        fun `a language version makes the API version follow it, not the compile task`() {
            val project = jvmRunner(projectConfig = { onBothDetektTasks(language = "2.2") }) {
                it.languageVersion.set(KotlinVersion.KOTLIN_2_3)
            }.buildProject()

            project.assertGeneratedVersions("--api-version 2.2", "--language-version 2.2")
        }

        @Test
        fun `a language version makes the API version follow it, not the default`() {
            val project = jvmRunner(projectConfig = { onBothDetektTasks(language = "2.2") }).buildProject()

            project.assertGeneratedVersions("--api-version 2.2", "--language-version 2.2")
        }

        @Test
        fun `an API version passes unchanged beside the default language version`() {
            val project = jvmRunner(projectConfig = { onBothDetektTasks(api = "2.2") }).buildProject()

            project.assertGeneratedVersions("--api-version 2.2", "--language-version ${project.kotlinMajorMinor()}")
        }
    }

    @Nested
    inner class `When the free compiler arguments of the detekt task carry a version` {
        @Test
        fun `a language version there leaves out both default versions`() {
            val project = jvmRunner(
                projectConfig = { onBothDetektTasks(freeCompilerArgs = listOf("-language-version", "2.3")) },
            ).buildProject()

            project.assertGeneratedVersions()
            project.assertRawArguments("-language-version", "2.3")
        }

        @Test
        fun `an API version in the form with an equals sign leaves out both default versions`() {
            val project = jvmRunner(
                projectConfig = { onBothDetektTasks(freeCompilerArgs = listOf("-api-version=2.3")) },
            ).buildProject()

            project.assertGeneratedVersions()
            project.assertRawArguments("-api-version=2.3")
        }

        @Test
        fun `an argument that only starts like a version option is not a version`() {
            val project = jvmRunner(
                projectConfig = { onBothDetektTasks(freeCompilerArgs = listOf("-language-version-info")) },
            ).buildProject()

            project.assertGeneratedVersions(
                "--api-version ${project.kotlinMajorMinor()}",
                "--language-version ${project.kotlinMajorMinor()}",
            )
            project.assertRawArguments("-language-version-info")
        }
    }

    @Nested
    inner class `When the detekt tool version is not the one of this plugin` {
        val project = jvmRunner(
            projectConfig = { extensions.getByType(DetektExtension::class.java).toolVersion.set("2.0.0-alpha.7") },
        ).buildProject()

        @Test
        fun `no default version is passed`() {
            assertThat(project.detektArguments("detektMain")).doesNotContain("--language-version", "--api-version")
            assertThat(project.baselineArguments("detektBaselineMain"))
                .doesNotContain("--language-version", "--api-version")
        }

        @Test
        fun `no default version is passed for a range that holds every version`() {
            assertThat(project.taskVersions(anyVersion).language).isNull()
            assertThat(project.taskVersions(anyVersion).api).isNull()
        }

        @Test
        fun `a version set on the compile task is still passed`() {
            val project = jvmRunner(
                projectConfig = { extensions.getByType(DetektExtension::class.java).toolVersion.set("2.0.0-alpha.7") },
            ) { it.languageVersion.set(KotlinVersion.KOTLIN_2_3) }.buildProject()

            val argumentString = project.detektArguments("detektMain")

            assertThat(argumentString).contains("--language-version 2.3")
            assertThat(argumentString).doesNotContain("--api-version")
        }
    }

    @Nested
    inner class `When the detekt tool version is set to the one of this plugin` {
        @Test
        fun `the default versions are passed`() {
            val project = jvmRunner(
                projectConfig = {
                    extensions.getByType(DetektExtension::class.java).toolVersion.set(BuildConfig.DETEKT_VERSION)
                },
            ).buildProject()

            val argumentString = project.detektArguments("detektMain")

            assertThat(argumentString).contains("--language-version ${project.kotlinMajorMinor()}")
            assertThat(argumentString).contains("--api-version ${project.kotlinMajorMinor()}")
        }
    }

    @Nested
    inner class `When the default version is checked against the versions the CLI accepts` {
        val project = jvmRunner().buildProject()
        val default = project.kotlinMajorMinor().toStdlibKotlinVersion()

        @Test
        fun `the accepted versions include the Kotlin that detekt is built on`() {
            val builtOn = getSupportedKotlinVersion().toStdlibKotlinVersion()

            assertThat(builtOn in cliLanguageVersions).isTrue()
        }

        @Test
        fun `the lowest accepted version is passed`() {
            val accepted = default..anyVersion.endInclusive

            assertThat(project.taskVersions(accepted).language).isEqualTo(project.kotlinMajorMinor())
            assertThat(project.taskVersions(accepted).api).isEqualTo(project.kotlinMajorMinor())
        }

        @Test
        fun `the highest accepted version is passed`() {
            val accepted = anyVersion.start..default

            assertThat(project.taskVersions(accepted).language).isEqualTo(project.kotlinMajorMinor())
            assertThat(project.taskVersions(accepted).api).isEqualTo(project.kotlinMajorMinor())
        }

        @Test
        fun `a default below the accepted versions is left out`() {
            val accepted = StdlibKotlinVersion(default.major, default.minor + 1)..anyVersion.endInclusive

            assertThat(project.taskVersions(accepted).language).isNull()
            assertThat(project.taskVersions(accepted).api).isNull()
        }

        @Test
        fun `a default above the accepted versions is left out`() {
            val accepted = anyVersion.start..default.previousMinor()

            assertThat(project.taskVersions(accepted).language).isNull()
            assertThat(project.taskVersions(accepted).api).isNull()
        }

        @Test
        fun `a language version of the compile task outside the accepted versions is still passed`() {
            val project = jvmRunner { it.languageVersion.set(KotlinVersion.KOTLIN_2_2) }.buildProject()
            val accepted = StdlibKotlinVersion(3, 0)..anyVersion.endInclusive

            assertThat(project.taskVersions(accepted).language).isEqualTo("2.2")
            assertThat(project.taskVersions(accepted).api).isNull()
        }
    }

    private fun jvmRunner(
        projectConfig: Project.() -> Unit = {},
        compilerOptions: (KotlinJvmCompilerOptions) -> Unit = {},
    ): DslGradleRunner =
        DslGradleRunner(
            projectLayout = ProjectLayout(numberOfSourceFilesInRootPerSourceDir = 1),
            buildFileName = "build.gradle.kts",
            projectScript = {
                apply<KotlinPluginWrapper>()
                apply<DetektPlugin>()
                repositories {
                    mavenCentral()
                }
                tasks.named("compileKotlin", KotlinJvmCompile::class.java) {
                    compilerOptions(it.compilerOptions)
                }
                projectConfig()
            },
        ).also(DslGradleRunner::setupProject)

    private fun Project.detektArguments(taskName: String): String =
        (tasks.getByPath(taskName) as Detekt).arguments.joinToString(" ")

    private fun Project.baselineArguments(taskName: String): String =
        (tasks.getByPath(taskName) as DetektCreateBaselineTask).arguments.joinToString(" ")

    /**
     * The Kotlin version that the compiler uses by default is the major and minor version of the Kotlin Gradle plugin,
     * so the expected value is read from the plugin's version, not from the plugin's own default.
     */
    private fun Project.kotlinMajorMinor(): String = getKotlinPluginVersion().split(".").take(2).joinToString(".")

    private fun Project.compileTask(): Provider<KotlinJvmCompile> =
        tasks.named("compileKotlin", KotlinJvmCompile::class.java)

    /** The arguments of the detekt task and of the create baseline task of the main compilation, by task name. */
    private fun Project.argumentsByTask(): Map<String, List<String>> =
        mapOf(
            "detektMain" to (tasks.getByPath("detektMain") as Detekt).arguments,
            "detektBaselineMain" to (tasks.getByPath("detektBaselineMain") as DetektCreateBaselineTask).arguments,
        )

    /**
     * Asserts the exact version options that the plugin generated for both tasks, as `flag value` strings in the order
     * of the command line. Raw compiler arguments are single-hyphen tokens, so they are not counted.
     */
    private fun Project.assertGeneratedVersions(vararg expected: String) {
        SoftAssertions.assertSoftly { softly ->
            argumentsByTask().forEach { (task, arguments) ->
                val generated = arguments.windowed(2)
                    .filter { (flag, _) -> flag == "--api-version" || flag == "--language-version" }
                    .map { (flag, value) -> "$flag $value" }
                softly.assertThat(generated).describedAs(task).containsExactly(*expected)
            }
        }
    }

    /** Asserts that both tasks still hand the given raw compiler tokens on, in this order. */
    private fun Project.assertRawArguments(vararg tokens: String) {
        SoftAssertions.assertSoftly { softly ->
            argumentsByTask().forEach { (task, arguments) ->
                softly.assertThat(arguments).describedAs(task).containsSequence(*tokens)
            }
        }
    }

    private fun Project.onBothDetektTasks(
        language: String? = null,
        api: String? = null,
        freeCompilerArgs: List<String> = emptyList(),
    ) {
        tasks.named("detektMain", Detekt::class.java) {
            if (language != null) it.languageVersion.set(language)
            if (api != null) it.apiVersion.set(api)
            it.freeCompilerArgs.addAll(freeCompilerArgs)
        }
        tasks.named("detektBaselineMain", DetektCreateBaselineTask::class.java) {
            if (language != null) it.languageVersion.set(language)
            if (api != null) it.apiVersion.set(api)
            it.freeCompilerArgs.addAll(freeCompilerArgs)
        }
    }

    /**
     * The language and API version that the conventions of a detekt task's properties give when the accepted versions
     * are [supported]. Plain properties stand in for the task's, so the range can be chosen.
     */
    private fun Project.taskVersions(supported: ClosedRange<StdlibKotlinVersion>): Versions {
        val languageVersion = objects.property(String::class.java)
        val apiVersion = objects.property(String::class.java)
        val freeCompilerArgs = objects.listProperty(String::class.java)
            .convention(compileTask().flatMap { it.compilerOptions.freeCompilerArgs })
        compileTask()
            .setKotlinVersionConventions(languageVersion, apiVersion, freeCompilerArgs, toolVersion(), supported)
        return Versions(languageVersion.orNull, apiVersion.orNull)
    }

    private fun Project.toolVersion(): Provider<String> = extensions.getByType(DetektExtension::class.java).toolVersion

    private fun StdlibKotlinVersion.previousMinor(): StdlibKotlinVersion =
        if (minor > 0) {
            StdlibKotlinVersion(major, minor - 1)
        } else {
            StdlibKotlinVersion(major - 1, StdlibKotlinVersion.MAX_COMPONENT_VALUE)
        }

    private fun String.toStdlibKotlinVersion(): StdlibKotlinVersion =
        split(".").let { (major, minor) -> StdlibKotlinVersion(major.toInt(), minor.toInt()) }

    /** The language and the API version that a detekt task passes, or null for a version that it leaves out. */
    private data class Versions(val language: String?, val api: String?)

    private companion object {
        /** A range of language versions that holds every version that a test uses. */
        val anyVersion: ClosedRange<StdlibKotlinVersion> = StdlibKotlinVersion(0, 0)..StdlibKotlinVersion(99, 0)
    }
}
