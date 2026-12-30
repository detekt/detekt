package dev.detekt.utils

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout

class MarkdownSpec {

    @Test
    fun `separates appended content by a newline and ignores empty content`() {
        val result = markdown {
            emptyLine()
            h1 { "title" }
            emptyLine()
            list {
                item { "a" }
                item { "b" }
            }
            list { }
            paragraph { "end" }
        }

        assertThat(result).isEqualTo(
            """
                # title

                * a

                * b

                end

            """.trimIndent()
        )
    }

    @Test
    @Timeout(10)
    fun `renders a list with many items in reasonable time`() {
        val line = "x".repeat(200)

        val result = markdown {
            list { repeat(100_000) { item { line } } }
        }

        assertThat(result).hasSize(100_000 * "* $line\n\n".length - 1)
    }
}
