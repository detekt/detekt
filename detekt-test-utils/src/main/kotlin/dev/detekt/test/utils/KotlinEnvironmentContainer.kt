package dev.detekt.test.utils

import java.io.File
import java.nio.file.Path
import kotlin.io.path.Path

class KotlinEnvironmentContainer(val javaSourceRoots: List<Path>, val jvmClasspathRoots: List<Path>)

/**
 * Create a [KotlinEnvironmentContainer] used for test.
 *
 * @param additionalJavaSourceRootPaths the optional Java source roots list.
 */
fun createEnvironment(additionalJavaSourceRootPaths: List<Path> = emptyList()): KotlinEnvironmentContainer {
    val classpath = System.getProperty("java.class.path").split(File.pathSeparatorChar).map { Path(it).toFile() }
    return KotlinEnvironmentContainer(
        javaSourceRoots = additionalJavaSourceRootPaths,
        jvmClasspathRoots = classpath.map { it.toPath() },
    )
}
