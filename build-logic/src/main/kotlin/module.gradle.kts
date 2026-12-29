import com.gradle.develocity.agent.gradle.test.DevelocityTestConfiguration
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    id("packaging")
    kotlin("jvm")
    id("jacoco")
    id("com.gradleup.tapmoc")
}

val versionCatalog = versionCatalogs.named("libs")

jacoco.toolVersion = versionCatalog.findVersion("jacoco").get().requiredVersion

tasks.withType<Test>().configureEach {
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
    systemProperty("junit.jupiter.testinstance.lifecycle.default", "per_class")
    systemProperty("junit.platform.discovery.issue.severity.critical", "INFO")
    val compileTestSnippets = providers.gradleProperty("compile-test-snippets").orNull.toBoolean()
    systemProperty("compile-test-snippets", compileTestSnippets)

    maxHeapSize = "3g"

    testLogging {
        // set options for log level LIFECYCLE
        events = setOf(
            TestLogEvent.FAILED,
            TestLogEvent.STANDARD_ERROR,
            TestLogEvent.STANDARD_OUT,
            TestLogEvent.SKIPPED
        )
        exceptionFormat = TestExceptionFormat.FULL
        showExceptions = true
        showCauses = true
        showStackTraces = true
    }

    configure<JacocoTaskExtension> {
        excludes = listOf("org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors")
    }

    configure<DevelocityTestConfiguration> {
        testRetry {
            @Suppress("MagicNumber")
            if (providers.environmentVariable("CI").isPresent) {
                maxRetries = 3
                maxFailures = 20
            }
        }
        predictiveTestSelection {
            enabled = providers.gradleProperty("enablePTS").map(String::toBooleanStrict)
        }
    }
}

kotlin {
    compilerOptions {
        extraWarnings = true
        allWarningsAsErrors = if (providers.environmentVariable("CI").isPresent) {
            true
        } else {
            providers.gradleProperty("warningsAsErrors").orNull.toBoolean()
        }

        jvmDefault = JvmDefaultMode.NO_COMPATIBILITY
        freeCompilerArgs.add("-Xreturn-value-checker=check")

        if (project.name != "detekt-gradle-plugin") {
            // Only enable progressive mode in non-DGP modules. DGP doesn't compile with latest language version so
            // progressive mode is not appropriate.
            progressiveMode = true

            freeCompilerArgs.add("-Xstrict-equality-for-structural-classes")
        }
    }
}

testing {
    suites {
        withType<JvmTestSuite> {
            useJUnitJupiter(versionCatalog.findVersion("junit").get().requiredVersion)
        }
    }
}

val jvmForCompilation = 27
val jvmTarget = 17

tapmoc {
    java(jvmTarget)
}

tasks.withType<JavaCompile>().configureEach {
    javaCompiler = javaToolchains.compilerFor {
        languageVersion = JavaLanguageVersion.of(jvmForCompilation)
    }
}

tasks.withType<KotlinJvmCompile>().configureEach {
    kotlinJavaToolchain.toolchain.use(
        javaToolchains.launcherFor {
            languageVersion = JavaLanguageVersion.of(jvmForCompilation)
        }
    )
    compilerOptions.jvmTarget = JvmTarget.fromTarget(jvmTarget.toString())
}

java {
    withSourcesJar()
    if (project.name !in setOf("detekt-gradle-plugin", "detekt-test-junit")) {
        // DGP uses different versions of kotlin-gradle-api in test runtime and compile time
        consistentResolution {
            useCompileClasspathVersions()
        }
    }
}

// These projects are still allowed to have kotlin-analysis-api-implementation on their compile classpath, until this is fixed: https://github.com/detekt/detekt/issues/9978
val permittedProjectsForAaImplementation = setOf(
    "detekt-cli",
    "detekt-core",
    "detekt-metrics",
    "detekt-rules-style",
)

// These are runtime Analysis API dependencies that must not be used on the compile classpath (see https://youtrack.jetbrains.com/issue/KT-61404/Analysis-API-implement-proper-library-publishing-structure and https://youtrack.jetbrains.com/issue/KT-85528/Move-diagnostic-classes-out-of-analysis-api-fir)
val runtimeOnlyAaDependencies = setOf(
    "kotlin-analysis-api-implementation",
    "kotlin-analysis-api-intellij-implementation-components",
    "kotlin-analysis-api-standalone-implementation",
)

configurations.named("compileClasspath") {
    resolutionStrategy.eachDependency {
        if (
            requested.group == "org.jetbrains.kotlin" &&
            requested.name in runtimeOnlyAaDependencies &&
            project.name !in permittedProjectsForAaImplementation
        ) {
            error("Usage of ${requested.group}:${requested.name} is forbidden in compileClasspath configuration.")
        }
    }
}
