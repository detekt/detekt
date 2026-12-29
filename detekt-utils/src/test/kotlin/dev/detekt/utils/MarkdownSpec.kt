package dev.detekt.utils

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class MarkdownSpec {

    @Test
    fun `codeBlock uses a three backtick fence for plain code`() {
        assertThat(MarkdownContent().codeBlock { "val x = 1" })
            .isEqualTo("```kotlin\nval x = 1\n```")
    }

    @Test
    fun `codeBlock lengthens the fence when the code contains backticks`() {
        assertThat(MarkdownContent().codeBlock { "```\nval x = 1\n```" })
            .isEqualTo("````kotlin\n```\nval x = 1\n```\n````")
        assertThat(MarkdownContent().codeBlock("") { "a ```` b" })
            .isEqualTo("`````\na ```` b\n`````")
    }
}
