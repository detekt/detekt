// Gradle test suite limitations mean we have to reference "functionalTest" in many places.
// https://github.com/gradle/gradle/issues/21285
@file:Suppress("StringLiteralDuplication")

import dev.detekt.buildlogic.osDependent
import dev.detekt.gradle.Detekt
import dev.detekt.gradle.DetektCreateBaselineTask
import org.gradle.plugin.compatibility.compatibility
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import java.net.URLClassLoader

plugins {
    id("module")
    id("public-api")
    id("java-gradle-plugin")
    id("java-test-fixtures")
    id("idea")
    id("com.gradle.plugin-publish") version "2.2.1"
    // We use this published version of the detekt plugin to self analyse this project.
    id("dev.detekt") version "2.0.0-alpha.7"
    id("com.github.gmazzo.buildconfig") version "6.1.2"
}

group = "dev.detekt"
version = Versions.currentOrSnapshot()

val jvmTarget = 8

tapmoc {
    java(jvmTarget)
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions.jvmTarget = JvmTarget.fromTarget("1.8")
}

val cliKotlinLibraries = configurations.dependencyScope("cliKotlinLibraries")
val cliKotlinClasspath = configurations.resolvable("cliKotlinClasspath") {
    extendsFrom(cliKotlinLibraries.get())
}

// The CLI accepts the language versions of `LanguageVersion` that are not unsupported (`supportedLanguageVersions` in
// CliArgs.kt), which run from `FIRST_SUPPORTED` to the last entry. The plugin reads both ends from the same artifact
// that the CLI checks against; the CLI's own spec (`CliArgsSpec`) pins the start of its list.
val supportedLanguageVersions = provider {
    URLClassLoader(cliKotlinClasspath.get().files.map { it.toURI().toURL() }.toTypedArray(), null).use { classLoader ->
        val languageVersion = classLoader.loadClass("org.jetbrains.kotlin.config.LanguageVersion")
        listOf(languageVersion.getField("FIRST_SUPPORTED").get(null), languageVersion.enumConstants.last())
            .map { it.toString() }
    }
}

buildConfig {
    buildConfigField("DETEKT_VERSION", project.version.toString())
    buildConfigField("DETEKT_COMPILER_PLUGIN_VERSION", project.version.toString())
    buildConfigField("KOTLIN_IMPLEMENTATION_VERSION", libs.versions.kotlin.analysisApi.get())
    buildConfigField("FIRST_SUPPORTED_LANGUAGE_VERSION", supportedLanguageVersions.map { it.first() })
    buildConfigField("LAST_SUPPORTED_LANGUAGE_VERSION", supportedLanguageVersions.map { it.last() })
}

detekt {
    source.from("src/functionalTest/kotlin")
    buildUponDefaultConfig = true
    baseline = file("config/gradle-plugin-baseline.xml")
    config.setFrom("config/gradle-plugin-detekt.yml")
}

dokka {
    dokkaSourceSets.configureEach {
        apiVersion = "2.0"

        externalDocumentationLinks {
            create("gradle") {
                url("https://docs.gradle.org/current/javadoc/")
                packageListUrl("https://docs.gradle.org/current/javadoc/element-list")
            }
        }
    }

    dokkaPublications.html {
        suppressInheritedMembers = true
    }
}

testing {
    suites {
        getByName("test", JvmTestSuite::class) {
            dependencies {
                implementation(libs.assertj.core)
                implementation(libs.kotlin.gradle.plugin)
                implementation(libs.kotlin.gradlePluginApi)
                runtimeOnly(gradleKotlinDsl())
            }
        }
        register<JvmTestSuite>("functionalTest") {
            dependencies {
                implementation(libs.assertj.core)
                implementation(project())
                implementation(testFixtures(project()))
            }

            targets {
                all {
                    testTask.configure {
                        osDependent()
                        // If `androidSdkInstalled` is false, skip running DetektAndroidSpec
                        val isAndroidSdkInstalled = providers.environmentVariable("ANDROID_SDK_ROOT").isPresent ||
                            providers.environmentVariable("ANDROID_HOME").isPresent
                        inputs.property("isAndroidSdkInstalled", isAndroidSdkInstalled).optional(true)
                    }
                }
            }
        }
        register<JvmTestSuite>("functionalTestMinSupportedGradle") {
            dependencies {
                implementation(libs.assertj.core)
                implementation(testFixtures(project()))
            }
            targets {
                all {
                    testTask {
                        dependsOn("gradleMinVersionPluginUnderTestMetadata")
                    }
                }
            }
        }
    }
}

kotlin {
    @OptIn(ExperimentalBuildToolsApi::class, ExperimentalKotlinGradlePluginApi::class)
    compilerVersion = "2.4.21"

    compilerOptions {
        apiVersion = KotlinVersion.KOTLIN_2_0
        languageVersion = KotlinVersion.KOTLIN_2_0
        freeCompilerArgs.add("-Xwarning-level=DEPRECATED_LANGUAGE_VERSION:disabled")
    }

    // Some functional tests reference internal functions in the Gradle plugin. This should become unnecessary as further
    // updates are made to the functional test suite.
    target.compilations.getByName("functionalTest") {
        associateWith(target.compilations.getByName("main"))
    }
}

val testKitRuntimeOnly = configurations.register("testKitRuntimeOnly")
val testKitGradleMinVersionRuntimeOnly = configurations.register("testKitGradleMinVersionRuntimeOnly")

val jacocoAgentRuntime = configurations.register("jacocoAgentRuntime")

dependencies {
    // Pretend AGP API & JUnit targets JVM 8. Required while DGP tests use JVM 8 and these dependencies target a newer JVM.
    components {
        setOf(
            "com.android.tools.build:gradle-api",
            "com.android.tools.build:gradle-common-api",
            "org.junit.jupiter:junit-jupiter",
            "org.junit.jupiter:junit-jupiter-api",
            "org.junit.jupiter:junit-jupiter-engine",
            "org.junit.jupiter:junit-jupiter-params",
            "org.junit.platform:junit-platform-commons",
            "org.junit.platform:junit-platform-engine",
            "org.junit.platform:junit-platform-launcher",
        ).forEach {
            withModule(it) {
                allVariants {
                    attributes {
                        attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, jvmTarget)
                    }
                }
            }
        }
    }
    compileOnly(libs.android.gradleApi)
    compileOnly(libs.kotlin.gradlePluginApi)
    cliKotlinLibraries(libs.kotlin.analysisApiSurface)

    // gradle-public-api is consumed compile-only across every source set: production code,
    // tests, fixtures, and functional tests all rely on Gradle types provided by the runtime
    // (the user's Gradle distribution or the embedded TestKit). compileOnly keeps it out of
    // the published POM (compileOnlyApi would re-add it as a compile-scope dep). See #9396.
    listOf(
        "compileOnly",
        "testCompileOnly",
        "testFixturesCompileOnly",
        "functionalTestCompileOnly",
        "functionalTestMinSupportedGradleCompileOnly",
    ).forEach { configurationName ->
        configurationName(libs.gradle.publicApi) {
            capabilities {
                // https://github.com/gradle/gradle/issues/29483#issuecomment-2791668178
                requireCapability("org.gradle.experimental:gradle-public-api-internal")
            }
        }
    }

    implementation(libs.sarif4k)

    testKitRuntimeOnly(libs.kotlin.gradle.plugin)
    testKitRuntimeOnly(libs.android.gradle.plugin)
    testKitRuntimeOnly(libs.android.gradle.builtInKotlin.plugin)
    testKitGradleMinVersionRuntimeOnly(libs.kotlin.gradle.plugin) {
        attributes {
            // Set this value to the minimum Gradle version tested in testKitGradleMinVersionRuntimeOnly source set
            attribute(GradlePluginApiVersion.GRADLE_PLUGIN_API_VERSION_ATTRIBUTE, named("8.14"))
        }
    }
    jacocoAgentRuntime("org.jacoco:org.jacoco.agent:${libs.versions.jacoco.get()}:runtime")

    // We use this published version of the detekt-rules-ktlint-wrapper to self analyse this project.
    detektPlugins("dev.detekt:detekt-rules-ktlint-wrapper:2.0.0-alpha.7")
}

gradlePlugin {
    website = "https://detekt.dev"
    vcsUrl = "https://github.com/detekt/detekt"
    plugins {
        register("dev.detekt.gradle.base") {
            displayName = "Static code analysis for Kotlin - Base Plugin"
            description = "Static code analysis for Kotlin - Base Plugin"
            implementationClass = "dev.detekt.gradle.plugin.DetektBasePlugin"
            compatibility {
                features.configurationCache = true
            }
        }
        register("dev.detekt") {
            displayName = "Static code analysis for Kotlin"
            description = "Static code analysis for Kotlin"
            implementationClass = "dev.detekt.gradle.plugin.DetektPlugin"
            compatibility {
                features.configurationCache = true
            }
        }
        configureEach {
            tags = listOf("kotlin", "detekt", "code-analysis", "linter", "codesmells", "android")
        }
    }
    // Source sets that require the Gradle TestKit dependency
    testSourceSets(
        sourceSets["testFixtures"],
        sourceSets["functionalTest"],
        sourceSets["functionalTestMinSupportedGradle"],
    )
}

tasks {
    /*
     * Ignore metadata version checks for tests. Gradle API is on the classpath which includes stdlib and reflect libs
     * that have Kotlin metadata too new for the Kotlin compiler version used in this build to read. This affects test
     * compilations only. The suppress-gradle-api system property set for this build does not affect test compilations
     * at this stage, so replacing the Gradle API with the separately published Gradle API is not currently possible.
     */
    named<KotlinJvmCompile>("compileFunctionalTestKotlin") {
        compilerOptions {
            freeCompilerArgs.add("-Xskip-metadata-version-check")
        }
    }

    named<KotlinJvmCompile>("compileTestFixturesKotlin") {
        compilerOptions {
            freeCompilerArgs.add("-Xskip-metadata-version-check")
        }
    }

    named<KotlinJvmCompile>("compileFunctionalTestMinSupportedGradleKotlin") {
        compilerOptions {
            freeCompilerArgs.add("-Xskip-metadata-version-check")
        }
    }

    // Manually inject dependency to gradle-testkit since the default injected plugin classpath is from `main.runtime`.
    pluginUnderTestMetadata {
        pluginClasspath.from(testKitRuntimeOnly)
    }

    validatePlugins {
        enableStricterValidation = true
    }

    register<PluginUnderTestMetadata>("gradleMinVersionPluginUnderTestMetadata") {
        pluginClasspath.setFrom(sourceSets.main.get().output, testKitGradleMinVersionRuntimeOnly)
        outputDirectory = layout.buildDirectory.dir(name)
    }

    withType<Detekt>().configureEach {
        exclude("dev/detekt/detekt_gradle_plugin/BuildConfig.kt")
    }
    withType<DetektCreateBaselineTask>().configureEach {
        exclude("dev/detekt/detekt_gradle_plugin/BuildConfig.kt")
    }

    withType<Test>().configureEach {
        develocity {
            testRetry {
                @Suppress("MagicNumber")
                if (providers.environmentVariable("CI").isPresent) {
                    maxRetries = 2
                    maxFailures = 20
                }
            }
        }
    }

    // JaCoCo does not instrument the Gradle JVMs that TestKit spawns to run the build under test, so
    // functional tests would otherwise contribute no coverage of the plugin. Expose the agent jar and
    // a destination directory to the test JVM; DslGradleRunner reads these system properties and
    // injects the agent into the spawned JVMs via -Dorg.gradle.jvmargs.
    //
    // Only the functionalTest suite is instrumented. functionalTestMinSupportedGradle runs against
    // Gradle 8.14, which does not support a Java agent in a TestKit build that uses the configuration
    // cache (the build under test enables isolated projects); its coverage is redundant with
    // functionalTest anyway.
    named<Test>("functionalTest") {
        inputs.files(jacocoAgentRuntime)
        val agentJarPath = jacocoAgentRuntime.map { it.singleFile.absolutePath }
        val outputFile = layout.buildDirectory.file("jacoco/functionalTest.exec").map { it.asFile.absolutePath }

        doFirst {
            systemProperty("jacoco.agent.jar", agentJarPath.get())
            systemProperty("jacoco.agent.destfile", outputFile.get())
        }
    }

    check {
        dependsOn(
            testing.suites.named("functionalTest"),
            testing.suites.named("functionalTestMinSupportedGradle"),
        )
    }
}

// Skip publishing of test fixture API & runtime variants
with(components["java"] as AdhocComponentWithVariants) {
    withVariantsFromConfiguration(configurations["testFixturesApiElements"]) { skip() }
    withVariantsFromConfiguration(configurations["testFixturesRuntimeElements"]) { skip() }
}

dependencyAnalysis {
    issues {
        all {
            onAny {
                severity("fail")
            }
        }
    }
    structure {
        // Could potentially remove in future if DAGP starts handling this natively https://github.com/autonomousapps/dependency-analysis-gradle-plugin/issues/1269
        bundle("junit-jupiter") {
            includeDependency("org.junit.jupiter:junit-jupiter")
            includeDependency("org.junit.jupiter:junit-jupiter-api")
            includeDependency("org.junit.jupiter:junit-jupiter-params")
        }
    }
}
