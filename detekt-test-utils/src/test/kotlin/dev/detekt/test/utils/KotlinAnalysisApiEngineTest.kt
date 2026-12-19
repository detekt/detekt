package dev.detekt.test.utils

import dev.detekt.test.junit.KotlinAnalysisApiEngineTest
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.jetbrains.kotlin.config.AnalysisFlag
import org.jetbrains.kotlin.config.ExplicitApiMode
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.junit.jupiter.api.RepeatedTest
import org.junit.jupiter.api.Test
import java.io.File

@KotlinAnalysisApiEngineTest
class KotlinAnalysisApiEngineTest(val analysisApiEngine: KotlinAnalysisApiEngine) {

    @Test
    fun `can compile a valid script`() {
        val code = """
            package foo.a
            
            class A
        """.trimIndent()
        analysisApiEngine.compile(code, allowCompilationErrors = false)
    }

    @Test
    fun `fails compiling an invalid script`() {
        val invalidCode = """
            package foo.b
            
            val unknownType: UnknownType
        """.trimIndent()
        assertThatThrownBy { analysisApiEngine.compile(invalidCode, allowCompilationErrors = false) }
            .isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `fails on missing import if import used in previous script - #5739`() {
        val validCode = """
            import kotlin.random.Random

            fun useRandom() {
                Random.nextBoolean()
            }
        """.trimIndent()

        analysisApiEngine.compile(validCode, allowCompilationErrors = false)

        val codeWithMissingImport = """
            fun useRandom() {
                Random.nextBoolean()
            }
        """.trimIndent()

        assertThatThrownBy { analysisApiEngine.compile(codeWithMissingImport, allowCompilationErrors = false) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("ERROR Unresolved reference 'Random'. (dummy.kt:2:5)")
    }

    @RepeatedTest(10)
    fun `can compile the same script repeatedly`() {
        val code = """
            package foo.c
            
            class A
        """.trimIndent()
        analysisApiEngine.compile(code, allowCompilationErrors = false)
    }

    @RepeatedTest(10)
    fun `fails repeatedly on invalid script`() {
        val invalidCode = """
            package foo.d
            
            val unknownType: UnknownType
        """.trimIndent()
        assertThatThrownBy { analysisApiEngine.compile(invalidCode, allowCompilationErrors = false) }
            .isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `respects custom language version settings`() {
        val code = """
            fun foo() = Unit
        """.trimIndent()

        assertThatThrownBy {
            analysisApiEngine.compile(
                code = code,
                allowCompilationErrors = false,
                languageVersionSettings = explicitApi(ExplicitApiMode.STRICT),
            )
        }.isInstanceOf(IllegalStateException::class.java)

        analysisApiEngine.compile(
            code = code,
            allowCompilationErrors = false,
            languageVersionSettings = explicitApi(ExplicitApiMode.DISABLED),
        )
    }

    private fun explicitApi(mode: ExplicitApiMode) =
        LanguageVersionSettingsImpl(
            languageVersion = LanguageVersionSettingsImpl.DEFAULT.languageVersion,
            apiVersion = LanguageVersionSettingsImpl.DEFAULT.apiVersion,
            analysisFlags = mapOf(explicitApiMode to mode),
            specificFeatures = emptyMap(),
        )

    @Test
    fun `can compile with an external JAR dependency`() {
        val code = """
            package foo.e
            
            import org.junit.jupiter.api.Assertions.assertEquals
            import org.junit.jupiter.api.Test

            class MyTest {
                @Test
                fun testSomething() {
                    assertEquals(1 + 2, 3)
                }
            }
        """.trimIndent()

        val junitApiJar = File(Test::class.java.protectionDomain.codeSource.location.path).toPath()
        analysisApiEngine.compile(code = code, jvmClasspathRoots = listOf(junitApiJar), allowCompilationErrors = false)
    }

    @Test
    fun `fail compilation if the external JAR dependency isn't specified`() {
        val code = """
            package foo.e
            
            import org.junit.jupiter.api.Assertions.assertEquals
            import org.junit.jupiter.api.Test

            class MyTest {
                @Test
                fun testSomething() {
                    assertEquals(1 + 2, 3)
                }
            }
        """.trimIndent()

        assertThatThrownBy { analysisApiEngine.compile(code, allowCompilationErrors = false) }
            .isInstanceOf(IllegalStateException::class.java)
    }
}

// This can be improved when https://youtrack.jetbrains.com/issue/KT-91823 is fixed
private val explicitApiMode by AnalysisFlag.Delegates.ApiModeDisabledByDefault
