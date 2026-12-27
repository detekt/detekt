package dev.detekt.rules.style

import dev.detekt.api.Config
import dev.detekt.test.assertj.assertThat
import dev.detekt.test.lint
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class UnnecessarySuppressSpec {
    @ParameterizedTest
    @ValueSource(strings = ["Suppress", "SuppressWarnings"])
    fun `reports only the unused argument of a declaration suppression`(annotation: String) {
        val subject = UnnecessarySuppress(Config.empty)
        subject.isUnusedSuppression = { it.text == "\"EmptyFunctionBlock\"" }
        val code = """
            @$annotation("UNUSED_PARAMETER", "EmptyFunctionBlock")
            fun greet(name: String) = Unit
        """.trimIndent()

        assertThat(subject.lint(code)).singleElement()
            .hasTextLocation("\"EmptyFunctionBlock\"")
            .hasMessage("The suppression of `\"EmptyFunctionBlock\"` is unnecessary.")
    }

    @Test
    fun `ignores file and expression suppressions and non-literal arguments`() {
        val subject = UnnecessarySuppress(Config.empty)
        subject.isUnusedSuppression = { true }
        val code = """
            @file:Suppress("EmptyFunctionBlock")

            const val RULE = "EmptyFunctionBlock"

            @Suppress(RULE)
            fun greet() {
                @Suppress("EmptyFunctionBlock")
                println("Hello")
            }
        """.trimIndent()

        assertThat(subject.lint(code)).isEmpty()
    }

    @Test
    fun `does not guess when run in isolation`() {
        val subject = UnnecessarySuppress(Config.empty)
        val code = """
            @Suppress("EmptyFunctionBlock")
            fun greet() = Unit
        """.trimIndent()

        assertThat(subject.lint(code)).isEmpty()
    }
}
