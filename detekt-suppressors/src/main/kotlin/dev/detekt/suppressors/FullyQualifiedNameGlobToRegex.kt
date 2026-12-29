package dev.detekt.suppressors

/**
 * Convert a fully qualified name glob pattern to a regex for annotation suppression.
 *
 * `*` matches within a single qualified name segment; `**` can span segments.
 */
internal fun String.fullyQualifiedNameGlobToRegex(): Regex =
    this
        .replace(".", "\\.")
        .replace("**", "//")
        .replace("*", "[^.]*")
        .replace("?", "[^.]")
        .replace("//", ".*(?=\\.)")
        .toRegex()
