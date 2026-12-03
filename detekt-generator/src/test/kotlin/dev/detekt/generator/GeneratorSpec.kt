package dev.detekt.generator

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readText
import kotlin.io.path.writeText

class GeneratorSpec {

    private val ruleSet1 = Path("src/test/resources/ruleset1")
    private val ruleSet2 = Path("src/test/resources/ruleset2")

    @Test
    fun `generates the documentation and the config of the rule sets found in the input paths`(
        @TempDir documentation: Path,
        @TempDir config: Path,
    ) {
        val out = ByteArrayOutputStream()

        Generator(listOf(ruleSet1, ruleSet2), documentation, config, PrintStream(out)).execute()

        assertThat(documentation.resolve("complexity.mdx").readText())
            .contains("title: Complexity Rule Set")
            .contains("CognitiveComplexMethod")
        assertThat(documentation.resolve("coroutines.mdx").readText())
            .contains("title: Coroutines Rule Set")
            .contains("GlobalCoroutineUsage")
        assertThat(config.resolve("config.yml").readText())
            .contains("complexity:")
            .contains("CognitiveComplexMethod:")
            .contains("allowedComplexity: 15")
            .contains("coroutines:")
            .contains("GlobalCoroutineUsage:")
        assertThat(config.resolve("deprecation.properties")).exists()
        assertThat(out.toString()).contains("Generated all detekt documentation in")
    }

    @Test
    fun `reads only the Kotlin files of the input paths, once each`(@TempDir input: Path, @TempDir config: Path) {
        input.resolve("notes.txt").writeText("class NotKotlin")
        val out = ByteArrayOutputStream()

        Generator(listOf(ruleSet1, ruleSet1, input), null, config, PrintStream(out)).execute()

        val generated = config.resolve("config.yml").readText()
        assertThat(generated).contains("complexity:")
        assertThat(Regex("CognitiveComplexMethod:").findAll(generated).count()).isEqualTo(1)
        assertThat(generated).doesNotContain("coroutines:")
    }
}
