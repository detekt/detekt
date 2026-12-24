package dev.detekt.rules.comments

import dev.detekt.api.Config
import dev.detekt.test.TestConfig
import dev.detekt.test.assertj.assertThat
import dev.detekt.test.lint
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

private const val SEARCH_PROTECTED_FUN = "searchProtectedFunction"
private const val REQUIRE_RETURN_TAG = "requireReturnTag"

class UndocumentedPublicFunctionSpec {
    val subject = UndocumentedPublicFunction(Config.empty)

    @Test
    fun `reports undocumented public functions`() {
        val code = """
            fun noComment1() {}
        """.trimIndent()
        assertThat(subject.lint(code)).hasSize(1)
    }

    @Test
    fun `reports undocumented public function in object`() {
        val code = """
            object Test {
                fun noComment1() {}
            }
        """.trimIndent()
        assertThat(subject.lint(code)).hasSize(1)
    }

    @Test
    fun `reports undocumented public function in nested object`() {
        val code = """
            class Test {
                object Test2 {
                    fun noComment1() {}
                }
            }
        """.trimIndent()
        assertThat(subject.lint(code)).hasSize(1)
    }

    @Test
    fun `reports undocumented public functions in companion object`() {
        val code = """
            class Test {
                companion object {
                    fun noComment1() {}
                    public fun noComment2() {}
                }
            }
        """.trimIndent()
        assertThat(subject.lint(code)).hasSize(2)
    }

    @Test
    fun `reports undocumented public function in an interface`() {
        val code = """
            interface Test {
                fun noComment1()
            }
        """.trimIndent()
        assertThat(subject.lint(code)).hasSize(1)
    }

    @Test
    fun `does not report documented public function`() {
        val code = """
            /**
             * Comment
             */
            fun commented1() {}
        """.trimIndent()
        assertThat(subject.lint(code)).isEmpty()
    }

    @Test
    fun `does not report documented public function in class`() {
        val code = """
            class Test {
                /**
                 *
                 */
                fun commented() {}
            }
        """.trimIndent()
        assertThat(subject.lint(code)).isEmpty()
    }

    @Test
    fun `does not report undocumented internal and private function`() {
        val code = """
            class Test {
                internal fun no1(){}
                private fun no2(){}
            }
        """.trimIndent()
        assertThat(subject.lint(code)).isEmpty()
    }

    @Test
    fun `does not report undocumented nested function`() {
        val code = """
            /**
             * Comment
             */
            fun commented() {
                fun iDontNeedDoc() {}
            }
        """.trimIndent()
        assertThat(subject.lint(code)).isEmpty()
    }

    @Test
    fun `does not report public functions in internal class`() {
        val code = """
            internal class NoComments {
                fun nope1() {}
                public fun nope2() {}
            }
        """.trimIndent()
        assertThat(subject.lint(code)).isEmpty()
    }

    @Test
    fun `does not report public functions in private class`() {
        val code = """
            private class NoComments {
                fun nope1() {}
                public fun nope2() {}
            }
        """.trimIndent()
        assertThat(subject.lint(code)).isEmpty()
    }

    @Test
    fun `does not report public functions in private object`() {
        val code = """
            private object Test {
                fun noComment1() {}
            }
        """.trimIndent()
        assertThat(subject.lint(code)).isEmpty()
    }

    @Test
    fun `does not report protected functions by default`() {
        val code = """
            open class Test {
                protected fun noComment1() {}
            }
        """.trimIndent()
        assertThat(subject.lint(code)).isEmpty()
    }

    @Test
    fun `reports protected functions if configured`() {
        val code = """
            open class Test {
                protected fun noComment1() {}
            }
        """.trimIndent()
        val subject = UndocumentedPublicFunction(TestConfig(SEARCH_PROTECTED_FUN to true))
        assertThat(subject.lint(code)).hasSize(1)
    }

    @Nested
    inner class `nested class` {
        @Test
        fun `does not report public functions in internal interface`() {
            val code = """
                internal interface Foo {
                    interface Bar {
                        fun f() {
                        }
                    }
                }
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }

        @Test
        fun `does not report public functions in private class`() {
            val code = """
                class Foo {
                    private class Bar {
                        class Baz {
                            fun f() {
                            }
                        }
                    }
                }
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }

        @Test
        fun `does not report public functions in private object`() {
            val code = """
                private object Foo {
                    class Bar {
                        fun f() {
                        }
                    }
                }
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }
    }

    @Nested
    inner class `require return tag` {
        private val subjectRequiringReturnTag = UndocumentedPublicFunction(TestConfig(REQUIRE_RETURN_TAG to true))

        @Test
        fun `does not report missing return tag by default`() {
            val code = """
                /**
                 * Returns a number.
                 */
                fun count(): Int = 42
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }

        @Test
        fun `reports missing return tag when configured`() {
            val code = """
                /**
                 * Returns a number.
                 */
                fun count(): Int = 42
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).singleElement()
                .hasMessage("The function count is missing a @return tag.")
        }

        @Test
        fun `does not report function with return tag`() {
            val code = """
                /**
                 * Returns a number.
                 *
                 * @return The number.
                 */
                fun count(): Int = 42
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `does not report function with return tag in another documentation section`() {
            val code = """
                /**
                 * Returns a number.
                 *
                 * @param factor The factor to multiply by.
                 * @return The number.
                 */
                fun count(factor: Int): Int = 42 * factor
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `does not report function with block body and without declared return type`() {
            val code = """
                /**
                 * Prints a message.
                 */
                fun printMessage() {
                    println("message")
                }
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `does not report function returning Unit`() {
            val code = """
                /**
                 * Prints a message.
                 */
                fun printMessage(): Unit = println("message")
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `does not report function returning Nothing`() {
            val code = """
                /**
                 * Always fails.
                 */
                fun fail(): Nothing = throw IllegalStateException()
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `does not report function returning qualified Unit`() {
            val code = """
                /**
                 * Prints a message.
                 */
                fun printMessage(): kotlin.Unit = println("message")
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `does not report function returning qualified Nothing`() {
            val code = """
                /**
                 * Always fails.
                 */
                fun fail(): kotlin.Nothing = throw IllegalStateException()
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `does not report function returning parenthesized Unit`() {
            val code = """
                /**
                 * Prints a message.
                 */
                fun printMessage(): (Unit) = println("message")
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `does not report function returning annotated Unit`() {
            val code = """
                @Target(AnnotationTarget.TYPE)
                annotation class Ann

                /**
                 * Prints a message.
                 */
                fun printMessage(): @Ann Unit = println("message")
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `reports function returning a function type`() {
            val code = """
                /**
                 * Returns a mapper.
                 */
                fun mapper(): (Int) -> String = { it.toString() }
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).hasSize(1)
        }

        @Test
        fun `reports function returning a definitely non-nullable type`() {
            val code = """
                /**
                 * Returns a non-null value.
                 */
                fun <T> value(t: T): T & Any = t!!
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).hasSize(1)
        }

        @Test
        fun `reports function returning nullable parenthesized Unit`() {
            val code = """
                /**
                 * Returns nothing or Unit.
                 */
                fun maybePrint(): (Unit)? = null
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).hasSize(1)
        }

        @Test
        fun `reports function returning Unit from another package`() {
            val code = """
                class foo {
                    class Unit
                }

                /**
                 * Returns a unit from another package.
                 */
                fun count(): foo.Unit = foo.Unit()
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).hasSize(1)
        }

        @Test
        fun `reports function returning Unit nested under a kotlin type name`() {
            val code = """
                class foo {
                    class kotlin {
                        class Unit
                    }
                }

                /**
                 * Returns a unit from a nested kotlin type.
                 */
                fun count(): foo.kotlin.Unit = foo.kotlin.Unit()
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).hasSize(1)
        }

        @Test
        fun `reports function returning nullable Unit`() {
            val code = """
                /**
                 * Returns nothing or Unit.
                 */
                fun maybePrint(): Unit? = null
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).hasSize(1)
        }

        @Test
        fun `reports function returning nullable Nothing`() {
            val code = """
                /**
                 * Returns nothing or Nothing.
                 */
                fun maybeFail(): Nothing? = null
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).hasSize(1)
        }

        @Test
        fun `reports function returning qualified nullable Unit`() {
            val code = """
                /**
                 * Returns nothing or Unit.
                 */
                fun maybePrint(): kotlin.Unit? = null
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).hasSize(1)
        }

        @Test
        fun `reports function returning qualified nullable Nothing`() {
            val code = """
                /**
                 * Returns nothing or Nothing.
                 */
                fun maybeFail(): kotlin.Nothing? = null
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).hasSize(1)
        }

        @Test
        fun `does not report expression body function without declared return type`() {
            val code = """
                /**
                 * Returns a number.
                 */
                fun count() = 42
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `does not report undocumented function for a missing return tag`() {
            val code = """
                fun count(): Int = 42
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).singleElement()
                .hasMessage("The function count is missing documentation.")
        }

        @Test
        fun `does not report private and internal functions`() {
            val code = """
                /**
                 * Returns a number.
                 */
                private fun privateCount(): Int = 42

                /**
                 * Returns a number.
                 */
                internal fun internalCount(): Int = 42
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `does not report public function in internal class`() {
            val code = """
                internal class Counter {
                    /**
                     * Returns a number.
                     */
                    fun count(): Int = 42
                }
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `does not report overridden functions`() {
            val code = """
                interface Counter {
                    /**
                     * Returns a number.
                     *
                     * @return The number.
                     */
                    fun count(): Int
                }

                class DefaultCounter : Counter {
                    /**
                     * Returns a number.
                     */
                    override fun count(): Int = 42
                }
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `does not report local functions`() {
            val code = """
                private fun outer() {
                    /**
                     * Returns a number.
                     */
                    fun inner(): Int = 42
                }
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `does not report functions in local classes`() {
            val code = """
                private fun outer() {
                    class LocalCounter {
                        /**
                         * Returns a number.
                         */
                        fun count(): Int = 42
                    }
                }
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `does not report functions in anonymous objects`() {
            val code = """
                private val counter = object {
                    /**
                     * Returns a number.
                     */
                    fun count(): Int = 42
                }
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `reports public function in public class`() {
            val code = """
                class Counter {
                    /**
                     * Returns a number.
                     */
                    fun count(): Int = 42
                }
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).hasSize(1)
        }

        @Test
        fun `does not report protected functions by default`() {
            val code = """
                open class Counter {
                    /**
                     * Returns a number.
                     */
                    protected fun count(): Int = 42
                }
            """.trimIndent()
            assertThat(subjectRequiringReturnTag.lint(code)).isEmpty()
        }

        @Test
        fun `reports protected functions if configured`() {
            val code = """
                open class Counter {
                    /**
                     * Returns a number.
                     */
                    protected fun count(): Int = 42
                }
            """.trimIndent()
            val subject = UndocumentedPublicFunction(
                TestConfig(REQUIRE_RETURN_TAG to true, SEARCH_PROTECTED_FUN to true)
            )
            assertThat(subject.lint(code)).hasSize(1)
        }
    }
}
