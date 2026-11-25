package app.stash

import app.stash.domain.Porter
import app.stash.domain.Searcher
import app.stash.domain.TaskText
import app.stash.domain.itemKey
import org.junit.Assert.assertEquals
import org.junit.Test

/** Card 28: the stemmer against the example words of Porter's 1980 paper, each carried through every step. */
class PorterTest {
    private val pairs = """
        caresses:caress ponies:poni ties:ti caress:caress cats:cat feed:feed agreed:agre plastered:plaster bled:bled
        motoring:motor sing:sing conflated:conflat troubled:troubl sized:size hopping:hop tanned:tan falling:fall
        hissing:hiss fizzed:fizz failing:fail filing:file happy:happi sky:sky relational:relat conditional:condit
        rational:ration valenci:valenc hesitanci:hesit digitizer:digit conformabli:conform radicalli:radic
        differentli:differ vileli:vile analogousli:analog vietnamization:vietnam predication:predic operator:oper
        feudalism:feudal decisiveness:decis hopefulness:hope callousness:callous formaliti:formal
        sensitiviti:sensit sensibiliti:sensibl triplicate:triplic formative:form formalize:formal
        electriciti:electr electrical:electr hopeful:hope goodness:good revival:reviv allowance:allow
        inference:infer airliner:airlin gyroscopic:gyroscop adjustable:adjust defensible:defens irritant:irrit
        replacement:replac adjustment:adjust dependent:depend adoption:adopt homologou:homolog communism:commun
        activate:activ angulariti:angular homologous:homolog effective:effect bowdlerize:bowdler probate:probat
        rate:rate cease:ceas controll:control roll:roll generalizations:gener oscillators:oscil
    """.trim().split(Regex("\\s+")).map { it.substringBefore(':') to it.substringAfter(':') }

    @Test fun theReferencePairs() {
        assertEquals(pairs, pairs.map { it.first to Porter.stem(it.first) })
    }

    @Test fun theFormsOfAWordMeet() {
        for ((a, b) in listOf("recommended" to "recommend", "sleeping" to "sleep", "filters" to "filter", "keys" to "key")) {
            assertEquals(a, Searcher.stem(b), Searcher.stem(a))
        }
    }

    @Test fun shortWordsNumbersAndOtherLettersAreLeftAlone() {
        for (w in listOf("is", "ph", "2026", "3rd", "café", "mp3s")) assertEquals(w, Porter.stem(w))
    }

    @Test fun namesAndTaskFoldingStillUseOnlyThePluralRule() {
        assertEquals("recommended sleeping filter", itemKey("Recommended sleeping filters"))
        assertEquals("happy", Searcher.pluralStem("happy"))
        // Porter would make one word of these two; task folding must not.
        assertEquals(Searcher.stem("organize"), Searcher.stem("organ"))
        assertEquals(setOf("organiz", "organ"), TaskText.stems("organize organ"))
    }
}
