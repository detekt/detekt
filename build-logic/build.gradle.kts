plugins {
    `kotlin-dsl`
    id("com.gradleup.tapmoc") version "0.5.0"
}

dependencies {
    implementation(libs.develocity.plugin)
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.vanniktech.mavenPublish.plugin)
    implementation(libs.semver4j)
    implementation(libs.github.api)
    implementation(platform(libs.jackson.bom))
    implementation(libs.dokka.plugin)
    implementation(libs.tapmoc.plugin)
}

kotlin {
    compilerOptions {
        allWarningsAsErrors = if (providers.environmentVariable("CI").isPresent) {
            true
        } else {
            providers.gradleProperty("warningsAsErrors").orNull.toBoolean()
        }
    }
}

tapmoc {
    gradle(gradle.gradleVersion)
}
