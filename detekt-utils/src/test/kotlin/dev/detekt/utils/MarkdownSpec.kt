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
}
