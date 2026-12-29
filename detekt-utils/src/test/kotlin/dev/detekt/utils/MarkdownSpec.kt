package dev.detekt.utils

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class MarkdownSpec {

    @Test
    fun `codeBlock uses a three backtick fence for plain code`() {
        val expected = listOf("```kotlin", "val x = 1", "```").joinToString("\n")
        assertThat(MarkdownContent().codeBlock { "val x = 1" }).isEqualTo(expected)
    }

    @Test
    fun `codeBlock lengthens the fence when the code contains backticks`() {
        val code = listOf("```", "val x = 1", "```").joinToString("\n")
        val expected = listOf("````kotlin", "```", "val x = 1", "```", "````").joinToString("\n")
        assertThat(MarkdownContent().codeBlock { code }).isEqualTo(expected)
        val expectedLonger = listOf("`````", "a ```` b", "`````").joinToString("\n")
        assertThat(MarkdownContent().codeBlock("") { "a ```` b" }).isEqualTo(expectedLonger)
    }
}
