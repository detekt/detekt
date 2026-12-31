package dev.detekt.core.rules

import dev.detekt.api.RuleSetProvider
import dev.detekt.api.internal.DefaultRuleSetProvider
import dev.detekt.core.ProcessingSettings
import dev.detekt.core.extensions.LIST_ITEM_SPACING
import dev.detekt.core.extractRuleName
import dev.detekt.tooling.api.spec.RulesSpec
import java.util.ServiceLoader

internal fun ClassLoader.loadRuleSetProviders(): List<RuleSetProvider> =
    ServiceLoader.load(RuleSetProvider::class.java, this).toList()

fun ProcessingSettings.createRuleProviders(): List<RuleSetProvider> {
    val ruleSetProviders = pluginLoader.loadRuleSetProviders()
        .filterNot { it.ruleSetId.value in spec.extensionsSpec.disabledExtensions }

    return when (val runPolicy = spec.rulesSpec.runPolicy) {
        RulesSpec.RunPolicy.NoRestrictions -> ruleSetProviders

        RulesSpec.RunPolicy.DisableDefaultRuleSets ->
            ruleSetProviders
                .filterNot { it is DefaultRuleSetProvider }

        is RulesSpec.RunPolicy.RestrictToSingleRule -> {
            val ruleSetId = runPolicy.ruleSetId
            val ruleId = runPolicy.ruleId
            val realProvider = requireNotNull(ruleSetProviders.find { it.ruleSetId == ruleSetId }) {
                "There was no rule set with id '$ruleSetId'."
            }
            val ruleName = requireNotNull(extractRuleName(ruleId)) {
                "There was not rule '$ruleId' in rule set '$ruleSetId'."
            }
            listOf(SingleRuleProvider(ruleName, realProvider))
        }
    }
        .also {
            debug {
                "Registered rule sets: $LIST_ITEM_SPACING" +
                    it.joinToString(LIST_ITEM_SPACING) { it.javaClass.canonicalName }
            }
        }
}
