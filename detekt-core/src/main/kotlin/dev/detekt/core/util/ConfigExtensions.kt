package dev.detekt.core.util

import dev.detekt.api.Config
import dev.detekt.api.valueOrDefault
import dev.detekt.core.absolutePath
import dev.detekt.utils.PathFilters
import org.jetbrains.kotlin.psi.KtFile
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.relativeTo

internal fun Config.isActiveOrDefault(default: Boolean): Boolean = valueOrDefault(Config.ACTIVE_KEY, default)

internal fun Config.shouldAnalyzeFile(file: KtFile, basePath: Path): Boolean {
    val filters = createPathFilters()
    return filters == null || !filters.isIgnored(file, basePath)
}

/**
 * [shouldAnalyzeFile] for the file at [relativePath] (see [analyzedPath]), with this config's [filters].
 * The path is computed only for a config with filters, as [shouldAnalyzeFile] computes it: on Windows,
 * a file whose path has another root than the base path has none.
 */
internal fun shouldAnalyzeFile(filters: PathFilters?, relativePath: Lazy<Path>): Boolean =
    filters == null || !filters.isIgnored(relativePath.value)

/** The path of [ktFile] that a config's path filters match. */
internal fun analyzedPath(ktFile: KtFile, basePath: Path): Path =
    Path(".", ktFile.absolutePath().relativeTo(basePath).toString())

internal fun Config.createPathFilters(): PathFilters? {
    val includes = valueOrDefault(Config.INCLUDES_KEY, emptyList<String>())
    val excludes = valueOrDefault(Config.EXCLUDES_KEY, emptyList<String>())
    return PathFilters.of(includes, excludes)
}

/**
 * Runs [isIgnored] against a [KtFile] based on its relative path.
 */
private fun PathFilters.isIgnored(ktFile: KtFile, basePath: Path): Boolean =
    isIgnored(Path(".", ktFile.absolutePath().relativeTo(basePath).toString()))

internal fun String.indentCompat(indent: Int): String {
    val spaces = " ".repeat(indent)
    return this.lines().joinToString("\n") { spaces + it }
}
