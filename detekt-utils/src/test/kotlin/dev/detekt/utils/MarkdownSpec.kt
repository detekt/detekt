package dev.detekt.utils

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class MarkdownSpec {

    @Test
    fun `codeBlock uses a three backtick fence for plain code`() {
        assertThat(MarkdownContent().codeBlock { "val x = 1" })
            .isEqualTo(
                """
                ```kotlin
                val x = 1
                ```
                """.trimIndent(),
            )
    }

    @Test
    fun `codeBlock lengthens the fence when the code contains backticks`() {
        val code = """
            ```
            val x = 1
            ```
            """.trimIndent()
        val expected = """
            ````kotlin
            ```
            val x = 1
            ```
            ````
            """.trimIndent()
        assertThat(MarkdownContent().codeBlock { code }).isEqualTo(expected)
        assertThat(MarkdownContent().codeBlock("") { "a ```` b" })
            .isEqualTo(
                """
                `````
                a ```` b
                `````
                """.trimIndent(),
            )
    }
}
