package dev.detekt.core.suppressors

import dev.detekt.api.RuleSetId
import dev.detekt.test.utils.compileContentForTest
import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.kotlin.psi.KtAnnotationEntry
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.psi.psiUtil.findDescendantOfType
import org.junit.jupiter.api.Test
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier

class SuppressionCacheSpec {

    private val ruleSetId = RuleSetId("RuleSetId")

    @Test
    fun `suppressions keep no state of their own once the analysis is done`() {
        val suppressionsFile = Class.forName("dev.detekt.core.suppressors.SuppressionsKt")
        val staticMaps = suppressionsFile.declaredFields.filter {
            Modifier.isStatic(it.modifiers) && Map::class.java.isAssignableFrom(it.type)
        }
        assertThat(staticMaps).isEmpty()
    }

    @Test
    @Suppress("ExplicitGarbageCollectionCall") // The test is whether the file can be collected.
    fun `an analyzed file can be collected after its cache is dropped`() {
        val file = analyzeAndForget()
        var attempts = 0
        while (file.get() != null && attempts++ < GC_ATTEMPTS) {
            System.gc()
            Thread.sleep(GC_PAUSE_MILLIS)
        }
        assertThat(file.get()).isNull()
    }

    /** Asks about a file through both the public function and a cache, and returns a weak reference to it. */
    private fun analyzeAndForget(): WeakReference<Any> {
        val file = compileContentForTest(
            """
                @Suppress("RuleName")
                class OneClass {
                    @Suppress("Other")
                    fun function(parameter: String) = Unit
                }
            """.trimIndent()
        )
        val function = file.findDescendantOfType<KtNamedFunction>()!!
        assertThat(function.isSuppressedBy("RuleName", emptySet(), ruleSetId)).isTrue()
        assertThat(SuppressionCache().isSuppressed(function, "RuleName", emptySet(), ruleSetId)).isTrue()
        return WeakReference(file)
    }

    @Test
    fun `suppressions are read again after the PSI changes and the cache is cleared`() {
        val file = compileContentForTest(
            """
                class OneClass {
                    @Suppress("Other")
                    fun function() = Unit
                }
            """.trimIndent()
        )
        val function = file.findDescendantOfType<KtNamedFunction>()!!
        val cache = SuppressionCache()
        assertThat(cache.isSuppressed(function, "RuleName", emptySet(), ruleSetId)).isFalse()

        val annotation = KtPsiFactory(file.project).createAnnotationEntry("""@Suppress("RuleName")""")
        function.findDescendantOfType<KtAnnotationEntry>()!!.replace(annotation)

        assertThat(function.isSuppressedBy("RuleName", emptySet(), ruleSetId)).isTrue()
        assertThat(cache.isSuppressed(function, "RuleName", emptySet(), ruleSetId)).isFalse()
        cache.clear()
        assertThat(cache.isSuppressed(function, "RuleName", emptySet(), ruleSetId)).isTrue()
        assertThat(cache.isSuppressed(function, "Other", emptySet(), ruleSetId)).isFalse()
    }
}

private const val GC_ATTEMPTS = 20
private const val GC_PAUSE_MILLIS = 50L
