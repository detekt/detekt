package dev.detekt.rules.style

import dev.detekt.api.Config
import dev.detekt.test.junit.KotlinCoreEnvironmentTest
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.KotlinEnvironmentContainer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class ExplicitCollectionElementAccessMethodSpec {
    val subject = ExplicitCollectionElementAccessMethod(Config.empty)

    @Nested
    @KotlinCoreEnvironmentTest
    inner class WithDefaultSources(val env: KotlinEnvironmentContainer) {
        @Nested
        inner class `Kotlin map` {

            @Test
            fun `reports map element access with get method`() {
                val code = """
                    fun f() {
                        val map = mapOf<String, String>()
                        val value = map.get("key")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `does not report safe map element access`() {
                val code = """
                    fun f() {
                        val map = mapOf<String, String>()
                        val value = map?.get("key")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `reports map set method usage with unused return value`() {
                val code = """
                    fun f() {
                        val map = mutableMapOf<String, String>()
                        map.set("key", "value")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `reports map put method usage with unused return value`() {
                val code = """
                    fun f() {
                        val map = mutableMapOf<String, String>()
                        map.put("key", "val")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `does not report map put method usage with variable assignment`() {
                val code = """
                    fun f() {
                        val map = mutableMapOf<String, String>()
                        val oldValue = map.put("key", "val")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `does not report map put method usage with three arguments`() {
                val code = """
                    class MyMap : java.util.HashMap<String, Int>() {
                        fun put(key: String, key2: String, value: Int): Int {
                            return value
                        }
                    }
                    fun main() {
                        val map = MyMap()
                        map.put("a", "b", 1)
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `does not report map put method with used return value`() {
                val code = """
                    fun f(): Boolean {
                        val map = mutableMapOf<String, String>()
                        return map.put("key", "val") == null
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `reports map element access with get method of non-abstract map`() {
                val code = """
                    fun f() {
                        val map = hashMapOf<String, String>()
                        val value = map.get("key")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `reports map element insert with put method of non-abstract map`() {
                val code = """
                    fun f() {
                        val map = hashMapOf<String, String>()
                        map.put("key", "value")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            @DisplayName("does not report map access with []")
            fun noReportMapAccessWithBrackets() {
                val code = """
                    fun f() {
                        val map = mapOf<String, String>()
                        val value = map["key"]
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            @DisplayName("does not report map insert with []")
            fun noReportMapInsertWithBrackets() {
                val code = """
                    fun f() {
                        val map = mutableMapOf<String, String>()
                        map["key"] = "value"
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `reports map element access with get method inherited from HashMap`() {
                val code = """
                    fun f() {
                        val map = java.util.LinkedHashMap<String, String>()
                        val value = map.get("key")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `reports map element access with get method from map in a chain`() {
                val code = """
                    fun f() {
                        val map = mapOf<String, String>()
                        val value = listOf("1", "2").associateBy { it }.get("1")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `reports map element access with get method from non-abstract map`() {
                val code = """
                    fun f() {
                        val map = linkedMapOf<String, String>()
                        val value = map.get("key")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `does not report calls on implicit receiver`() {
                val code = """
                    fun f() {
                        val map = mapOf<String, Int>()
                        with(map) { get("a") }
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `does not report when put return value is implicitly used`() {
                val code = $$"""
                    fun handlePutResultFromLambda(result: () -> String?) {
                        println("Result = ${result()}")
                    }

                    fun handlePutResultDirectly(result: String?) {
                        println("Result = $result")
                    }

                    fun main() {
                        val map = mutableMapOf<Int, String>()
                        handlePutResultFromLambda { map.put(123, "abc") }
                        handlePutResultDirectly(map.put(123, "abc"))
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `reports when put is last statement in Unit-returning lambda`() {
                val code = """
                    fun doSomething(action: () -> Unit) {
                        action()
                    }

                    fun main() {
                        val map = mutableMapOf<Int, String>()
                        doSomething { map.put(123, "abc") }
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `reports when put is called multiple times in Unit-returning lambda`() {
                val code = """
                    fun doSomething(action: () -> Unit) {
                        action()
                    }

                    fun main() {
                        val map = mutableMapOf<Int, String>()
                        doSomething { 
                            map.put(123, "abc") 
                            map.put(456, "def") 
                            map.put(789, "ghi") 
                        }
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(3)
            }

            @Test
            fun `does not report for a custom map type`() {
                val code = $$"""
                    interface PersistentMap<K, V> : Map<K, V> {
                        fun put(key: K, value: V): PersistentMap<K, V>
                    }

                    fun handlePutResultFromLambda(result: () -> PersistentMap<Int, String>) {
                        println("Result = ${result()}")
                    }

                    fun handlePutResultDirectly(result: PersistentMap<Int, String>) {
                        println("Result = $result")
                    }

                    fun main(map: PersistentMap<Int, String>) {
                        handlePutResultFromLambda { map.put(123, "abc") }
                        handlePutResultDirectly(map.put(456, "xyz"))
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }
        }

        @Nested
        inner class `Kotlin list` {
            @Test
            fun `reports list element access with get method`() {
                val code = """
                    fun f() {
                        val list = listOf<String>()
                        val value = list.get(0)
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `reports mutable list element access with get method`() {
                val code = """
                    fun f() {
                        val list = mutableListOf<String>()
                        val value = list.get(0)
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            @DisplayName("does not report element access with []")
            fun noReportElementAccessWithBrackets() {
                val code = """
                    fun f() {
                        val list = listOf<String>()
                        val value = list[0]
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `reports element access with get method of non-abstract list`() {
                val code = """
                    fun f() {
                        val list = arrayListOf<String>()
                        val value = list.get(0)
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `does not report calls on implicit receiver`() {
                val code = """
                    fun f() {
                        val list = listOf<String>()
                        val value = with(list) { get(0) }
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }
        }

        @Nested
        inner class `Java map` {

            @Test
            fun `reports map element access with get method`() {
                val code = """
                    fun f() {
                        val map = java.util.HashMap<String, String>()
                        val value = map.get("key")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `reports map set method usage with unused return value`() {
                val code = """
                    fun f() {
                        val map = java.util.HashMap<String, String>()
                        map.set("key", "val")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `reports map put method usage with unused return value`() {
                val code = """
                    fun f() {
                        val map = java.util.HashMap<String, String>()
                        map.put("key", "val")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            @DisplayName("does not report map access with []")
            fun noReportMapAccessWithBrackets() {
                val code = """
                    fun f() {
                        val map = java.util.HashMap<String, String>()
                        val value = map["key"]
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            @DisplayName("does not report map insert with []")
            fun noReportMapInsertWithBrackets() {
                val code = """
                    fun f() {
                        val map = java.util.HashMap<String, String>()
                        map["key"] = "value"
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `reports map element access with get method from map in a chain`() {
                val code = """
                    fun f() {
                        val map = java.util.HashMap<String, String>()
                        val value = listOf("1", "2").associateBy { it }.get("1")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }
        }

        @Nested
        inner class `Java non-collection types` {
            @Test
            fun `does not report ByteBuffer get`() {
                val code = """
                    fun f(buffer: java.nio.ByteBuffer) {
                        buffer.get(byteArrayOf(0x42))
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `does not report get inherited from a generic Java interface`() {
                val code = """
                    import java.util.concurrent.ScheduledFuture
                    import java.util.concurrent.TimeUnit

                    fun f(future: ScheduledFuture<String>): String = future.get(1, TimeUnit.SECONDS)
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `does not report Field get`() {
                val code = """
                    fun f(field: java.lang.reflect.Field) {
                        val value = field.get(null) // access static field
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }
        }

        @Nested
        inner class `custom operators` {

            @Test
            fun `reports custom get operator`() {
                val code = """
                    class Custom { operator fun get(i: Int) = 42 }
                    fun f() {
                        val custom = Custom()
                        val value = custom.get(0)
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `reports get operator inherited from a generic Kotlin interface`() {
                val code = """
                    interface Repo<T> { operator fun get(key: String): T }
                    abstract class StringRepo : Repo<String>
                    fun f(repo: StringRepo) {
                        val value = repo.get("key")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `does not report non-operator get method`() {
                val code = """
                    class Custom { fun get(i: Int) = 42 }
                    fun f() {
                        val custom = Custom()
                        val value = custom.get(0)
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `reports custom set operator with unused return value`() {
                val code = """
                    class Custom { operator fun set(key: String, value: String) {} }
                    fun f() {
                        val custom = Custom()
                        custom.set("key", "value")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `does not report non-operator set method`() {
                val code = """
                    class Custom { fun set(key: String, value: String) {} }
                    fun f() {
                        val custom = Custom()
                        custom.set("key", "value")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `does not report custom get operator with type parameters`() {
                val code = """
                    class C {
                        operator fun <T> get(key: String): List<T>? = null
                    }
                    fun test(c: C) {
                        c.get<Int>("key")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Nested
            inner class `with vararg parameter` {
                @Test
                fun `does not report with spread operator to spread the vararg`() {
                    val code = """
                        class C {
                            operator fun get(key: String, vararg objects: Int): String = ""
                        }
                        fun test(c: C) {
                            val objects = listOf(0, 1).toIntArray()
                            c.get("key", *objects)
                        }
                    """.trimIndent()
                    assertThat(subject.lintWithContext(env, code)).isEmpty()
                }

                @Test
                fun `does not report with spread operator to spread the vararg and normal parameter`() {
                    val code = """
                        class C {
                            operator fun get(key: String, vararg objects: Int): String = ""
                        }
                        fun test(c: C) {
                            val objects = listOf(0, 1).toIntArray()
                            c.get("key", 1, *objects)
                        }
                    """.trimIndent()
                    assertThat(subject.lintWithContext(env, code)).isEmpty()
                }

                @Test
                fun `does not report with spread operator to spread the vararg as key`() {
                    val code = """
                        class C {
                            operator fun get(vararg objects: Int): String = objects.toString()
                        }
                        fun test(c: C) {
                            val objects = listOf(0, 1).toIntArray()
                            c.get(*objects)
                        }
                    """.trimIndent()
                    assertThat(subject.lintWithContext(env, code)).isEmpty()
                }

                @Test
                fun `does not report with normal parameter and spread operator to spread the vararg`() {
                    val code = """
                        class C {
                            operator fun get(key: String, vararg objects: Int): String = ""
                        }
                        fun test(c: C) {
                            val objects = listOf(0, 1).toIntArray()
                            c.get("key", *objects, 1)
                        }
                    """.trimIndent()
                    assertThat(subject.lintWithContext(env, code)).isEmpty()
                }

                @Test
                fun `does report with no value is passed for vararg parameter`() {
                    val code = """
                        class C {
                            operator fun get(key: String, vararg objects: Int): String = ""
                        }
                        fun test(c: C) {
                            c.get("key")
                        }
                    """.trimIndent()
                    assertThat(subject.lintWithContext(env, code)).hasSize(1)
                }

                @Test
                fun `does report with 1 value is passed for vararg parameter`() {
                    val code = """
                        class C {
                            operator fun get(key: String, vararg objects: Int): String = ""
                        }
                        fun test(c: C) {
                            c.get("key", 1)
                        }
                    """.trimIndent()
                    assertThat(subject.lintWithContext(env, code)).hasSize(1)
                }

                @Test
                fun `does report with 1 value is passed for vararg parameter as key`() {
                    val code = """
                        class C {
                            operator fun get(vararg objects: Int): String = objects.toString()
                        }
                        fun test(c: C) {
                            c.get(0)
                        }
                    """.trimIndent()
                    assertThat(subject.lintWithContext(env, code)).hasSize(1)
                }
            }
        }

        @Nested
        inner class `Java list` {

            @Test
            fun `reports list element access with get method`() {
                val code = """
                    fun f() {
                        val list = java.util.ArrayList<String>()
                        val value = list.get(0)
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            @DisplayName("does not report element access with []")
            fun noReportElementAccessWithBrackets() {
                val code = """
                    fun f() {
                        val list = java.util.ArrayList<String>()
                        val value = list[0]
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }
        }

        @Nested
        inner class `edge cases` {

            @Test
            fun `does not crash for getter`() {
                val code = """
                    class A {
                        val i: Int get() = 1 + 2
                        val c: Char? get() = "".first() ?: throw IllegalArgumentException("getter")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `does not crash for fluent api`() {
                val code = """
                    val string = ""
                        .toString()
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }

            @Test
            fun `does not report put on unresolvable code`() {
                val code = """
                    fun f() {
                       val unknownType = UnknownType()
                       val value = unknownType.put("answer", 42)
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code, allowCompilationErrors = true)).isEmpty()
            }

            @Test
            fun `does not report set on unresolvable type`() {
                val code = """
                    fun f() {
                        val property = UnknownProperty()
                        property.set("value")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code, allowCompilationErrors = true)).isEmpty()
            }

            @Test
            fun `does not report get on unresolvable type`() {
                val code = """
                    fun f(): String {
                        val provider = UnknownProvider()
                        return provider.get()
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code, allowCompilationErrors = true)).isEmpty()
            }

            @Test
            fun `reports get operator with default parameter called without that argument`() {
                val code = """
                    class Custom {
                        operator fun get(key: String, default: String = ""): String = default
                    }
                    fun f() {
                        val custom = Custom()
                        val value = custom.get("key")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `reports get operator with default parameter called with all arguments`() {
                val code = """
                    class Custom {
                        operator fun get(key: String, default: String = ""): String = default
                    }
                    fun f() {
                        val custom = Custom()
                        val value = custom.get("key", "fallback")
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).hasSize(1)
            }

            @Test
            fun `does not report for put functions without caller`() {
                val code = """
                    fun put() { }
                    fun f() {
                        put()
                    }
                """.trimIndent()
                assertThat(subject.lintWithContext(env, code)).isEmpty()
            }
        }
    }

    @Nested
    @KotlinCoreEnvironmentTest(additionalJavaSourcePaths = ["java"])
    inner class WithAdditionalJavaSources(val env: KotlinEnvironmentContainer) {
        @Test
        fun `does not report setters defined in java which are unlikely to be collection accessors`() {
            val code = """
                import com.example.fromjava.Rect
                
                fun foo() {
                    val rect = Rect()
                    rect.set(0, 1)
                    rect.set(0, 1, 2)
                }
            """.trimIndent()
            assertThat(subject.lintWithContext(env, code)).isEmpty()
        }
    }
}
