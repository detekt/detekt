package dev.detekt.rules.ktlintwrapper

import org.junit.jupiter.api.extension.Extension

/**
 * Creates the provider before any test starts an analysis session, in the same order as detekt does.
 */
class LoadProviderFirst : Extension {
    init {
        KtlintWrapperProvider()
    }
}
