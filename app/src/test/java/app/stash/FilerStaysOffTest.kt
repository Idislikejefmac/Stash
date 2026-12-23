package app.stash

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Card 46: the filer is built and left unplugged. The owner's phone has a saved key and the model switch on, so any
 * wiring in the app would start sending notes. Only card 49 may change this test.
 */
class FilerStaysOffTest {
    private val main: List<File> = File("src/main").let { if (it.exists()) it else File("app/src/main") }
        .walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }.toList()

    private fun uses(pattern: Regex) = main.flatMap { f -> pattern.findAll(f.readText()).map { f.name }.toList() }

    @Test fun noExtractorIsEverRegistered() {
        // Any `hostedExtractors = ...`, with or without a type: the declaration is the only one.
        assertEquals(listOf("Container.kt"), uses(Regex("""\bhostedExtractors\s*(?::\s*[\w.]+\s*)?=(?!=)""")))
        assertEquals(1, uses(Regex("""var hostedExtractors: HostedExtractorProvider = NoHostedExtractor\b""")).size)
    }

    @Test fun nothingInTheAppMakesAFiler() {
        // Not constructed, imported or referred to by name anywhere but in its own file.
        assertEquals(listOf("AnthropicFiler.kt"), uses(Regex("""\bAnthropicFiler\b""")).distinct())
        assertEquals(listOf("AnthropicFiler.kt"), uses(Regex("""\bAnthropicFiler\s*\(""")))
        assertEquals(emptyList<String>(), uses(Regex("""::\s*AnthropicFiler\b""")))
    }
}
