package dev.detekt.rules.potentialbugs

import dev.detekt.api.Config
import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class EqualsWithHashCodeUseSameFieldsSpec {
    private val subject = EqualsWithHashCodeUseSameFields(Config.empty)

    @Nested
    inner class `classes with matching equals and hashCode fields` {

        @Test
        fun `does not report when equals and hashCode use the same fields`() {
            val code = """
                class Person(val name: String, val age: Int) {
                    override fun equals(other: Any?): Boolean {
                        if (this === other) return true
                        if (other !is Person) return false
                        return name == other.name && age == other.age
                    }

                    override fun hashCode(): Int = name.hashCode() * 31 + age.hashCode()
                }
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }

        @Test
        fun `does not report data class`() {
            val code = """
                data class Person(val name: String, val age: Int)
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }

        @Test
        fun `does not report when class does not override equals and hashCode`() {
            val code = """
                class Person(val name: String, val age: Int)
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }
    }

    @Nested
    inner class `classes with mismatched equals and hashCode fields` {

        @Test
        fun `reports when field is used in equals but missing in hashCode`() {
            val code = """
                class Person(val name: String, val age: Int) {
                    override fun equals(other: Any?): Boolean {
                        if (this === other) return true
                        if (other !is Person) return false
                        return name == other.name && age == other.age
                    }

                    override fun hashCode(): Int = name.hashCode()
                }
            """.trimIndent()
            val findings = subject.lint(code)
            assertThat(findings).hasSize(1)
            assertThat(findings[0].message).contains("age")
        }

        @Test
        fun `reports when field is used in hashCode but missing in equals`() {
            val code = """
                class Person(val name: String, val age: Int) {
                    override fun equals(other: Any?): Boolean {
                        if (this === other) return true
                        if (other !is Person) return false
                        return name == other.name
                    }

                    override fun hashCode(): Int = name.hashCode() * 31 + age.hashCode()
                }
            """.trimIndent()
            val findings = subject.lint(code)
            assertThat(findings).hasSize(1)
            assertThat(findings[0].message).contains("age")
        }

        @Test
        fun `does not report subset when allowHashCodeSubset is enabled`() {
            val configSubject = EqualsWithHashCodeUseSameFields(TestConfig("allowHashCodeSubset" to true))
            val code = """
                class Person(val name: String, val age: Int) {
                    override fun equals(other: Any?): Boolean {
                        if (this === other) return true
                        if (other !is Person) return false
                        return name == other.name && age == other.age
                    }

                    override fun hashCode(): Int = name.hashCode()
                }
            """.trimIndent()
            assertThat(configSubject.lint(code)).isEmpty()
        }

        @Test
        fun `reports when allowHashCodeSubset is enabled but hashCode uses extra field`() {
            val configSubject = EqualsWithHashCodeUseSameFields(TestConfig("allowHashCodeSubset" to true))
            val code = """
                class Person(val name: String, val age: Int) {
                    override fun equals(other: Any?): Boolean {
                        if (this === other) return true
                        if (other !is Person) return false
                        return name == other.name
                    }

                    override fun hashCode(): Int = name.hashCode() * 31 + age.hashCode()
                }
            """.trimIndent()
            val findings = configSubject.lint(code)
            assertThat(findings).hasSize(1)
            assertThat(findings[0].message).contains("age")
        }
    }

    @Nested
    inner class `delegation to another function` {

        @Test
        fun `does not report when equals delegates to a function receiving this`() {
            val code = """
                class Key(val id: Int) {
                    override fun equals(other: Any?) = other is Key && sameKey(this, other)

                    override fun hashCode() = id.hashCode()
                }

                private fun sameKey(a: Key, b: Key) = a.id == b.id
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }

        @Test
        fun `does not report when hashCode delegates to a function receiving this`() {
            val code = """
                class Key(val id: Int) {
                    override fun equals(other: Any?) = other is Key && id == other.id

                    override fun hashCode() = computeHash(this)
                }

                private fun computeHash(key: Key) = key.id.hashCode()
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }

        @Test
        fun `still reports a mismatch when this is only used in an identity check`() {
            val code = """
                class Key(val id: Int, val name: String) {
                    override fun equals(other: Any?): Boolean {
                        if (this === other) return true
                        return other is Key && id == other.id && name == other.name
                    }

                    override fun hashCode() = id.hashCode()
                }
            """.trimIndent()
            assertThat(subject.lint(code)).hasSize(1)
        }
    }

    @Nested
    inner class `incomplete or abstract overrides` {

        @Test
        fun `does not report when only equals is overridden`() {
            val code = """
                class Key(val id: Int) {
                    override fun equals(other: Any?) = other is Key && id == other.id
                }
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }

        @Test
        fun `does not report abstract equals and hashCode without a body`() {
            val code = """
                abstract class Key(val id: Int) {
                    abstract override fun equals(other: Any?): Boolean

                    abstract override fun hashCode(): Int
                }
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }
    }

    @Nested
    inner class `other mismatch cases` {

        @Test
        fun `reports when each method uses a field that the other one ignores`() {
            val code = """
                class Person(val name: String, val age: Int) {
                    override fun equals(other: Any?): Boolean {
                        if (this === other) return true
                        return other is Person && name == other.name
                    }

                    override fun hashCode(): Int = age.hashCode()
                }
            """.trimIndent()
            val findings = subject.lint(code)
            assertThat(findings).hasSize(1)
            assertThat(findings[0].message).contains("do not match")
        }

        @Test
        fun `does not report a class without properties`() {
            val code = """
                class Empty {
                    override fun equals(other: Any?) = other is Empty

                    override fun hashCode() = 0
                }
            """.trimIndent()
            assertThat(subject.lint(code)).isEmpty()
        }
    }
}
