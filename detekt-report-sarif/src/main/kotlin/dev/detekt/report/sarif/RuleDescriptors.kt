package dev.detekt.report.sarif

import dev.detekt.api.RuleInstance
import io.github.detekt.sarif4k.MultiformatMessageString
import io.github.detekt.sarif4k.ReportingConfiguration
import io.github.detekt.sarif4k.ReportingDescriptor

internal fun RuleInstance.toDescriptor() =
    ReportingDescriptor(
        id = "detekt.$ruleSetId.$id",
        name = id,
        shortDescription = MultiformatMessageString(text = description),
        help = toHelp(),
        helpURI = url?.toString(),
        defaultConfiguration = ReportingConfiguration(
            enabled = active,
            level = severity.toResultLevel(),
        )
    )

private fun RuleInstance.toHelp(): MultiformatMessageString {
    val ruleUrl = url
    return if (ruleUrl != null) {
        MultiformatMessageString(
            text = "$description\n\nDocumentation: $ruleUrl",
            markdown = "$description\n\n[Documentation]($ruleUrl)",
        )
    } else {
        MultiformatMessageString(text = description)
    }
}
