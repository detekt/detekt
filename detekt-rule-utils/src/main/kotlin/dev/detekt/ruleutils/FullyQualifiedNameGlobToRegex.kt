package dev.detekt.ruleutils

/**
 * Convert a fully qualified name glob pattern to a regex.
 *
 * `*` matches within a single qualified name segment; `**` can span segments.
 */
fun String.fullyQualifiedNameGlobToRegex(): Regex =
    this
        .replace(".", "\\.")
        .replace("**", "//")
        .replace("*", "[^.]*")
        .replace("?", "[^.] ".trim())
        .replace("//", ".*(?=\\.)")
        .toRegex()
