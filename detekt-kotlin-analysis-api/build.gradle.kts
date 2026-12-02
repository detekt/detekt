import java.util.Locale

// kc's Analysis API (https://github.com/barteo/kotlin-compiler-go): kc-aa, which brings the Analysis API it implements
// (kc-aa-api) and kotlin-compiler, and libkc, the JNI library that answers it.
//
// kc-aa-api's Gradle module metadata declares the capabilities of JetBrains' analysis-api-for-ide and
// analysis-api-platform-interface-for-ide, so a class path that gets those too fails to resolve.

plugins {
    id("packaging")
}

/**
 * The platforms whose libkc this module brings at runtime, as libkc's classifiers name them (`<os>-<arch>`):
 * `-Pkc.natives=linux-x86_64,macos-aarch64,...`, by default the host's.
 */
val kcNatives: List<String> = providers.gradleProperty("kc.natives").orNull
    ?.split(',')
    ?.map(String::trim)
    ?.filter(String::isNotEmpty)
    ?: listOf(hostPlatform())

fun hostPlatform(): String {
    val os = System.getProperty("os.name").lowercase(Locale.ROOT).let {
        when {
            it.startsWith("linux") -> "linux"
            it.startsWith("mac") -> "macos"
            it.startsWith("windows") -> "windows"
            else -> error("kc has no libkc for OS $it")
        }
    }
    val arch = when (val a = System.getProperty("os.arch").lowercase(Locale.ROOT)) {
        "amd64", "x86_64" -> "x86_64"
        "aarch64", "arm64" -> "aarch64"
        else -> error("kc has no libkc for architecture $a")
    }
    return "$os-$arch"
}

dependencies {
    api(libs.kc.aa)
    kcNatives.forEach { platform ->
        runtimeOnly(variantOf(libs.kc.libkc) { classifier("natives-$platform") })
    }
}

java {
    targetCompatibility = JavaVersion.VERSION_17
}
