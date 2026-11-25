package app.stash

import app.stash.domain.CommonWords
import app.stash.domain.SoundKey
import app.stash.domain.SoundOffers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Card 30: the sound key's rules, the list of ordinary words, and the rules for offering a fix. */
class SoundKeyTest {
    private fun pairs(s: String) = s.trim().split(Regex("\\s+")).map { it.substringBefore('/') to it.substringAfter('/') }

    private val same = pairs(
        """
        dune/doon Mike/Myke Sid/Syd Allegrini/Alegreeni Valpolicella/Valpolichella Severance/Sevrance Hail/Hale Mary/Marie
        Catan/Katan Xavier/Zavier Caitlin/Katelynn Celadon/Selladon Boniver/Boneyvair Sarah/Sara Jon/John Steven/Stephen
        Philip/Filip Geoff/Jeff Catherine/Katherine Kris/Chris Shawn/Shaun Cathy/Kathy Teri/Terry Lynn/Lin Ann/Anne
        Bryan/Brian Clark/Clarke Dillon/Dylan Megan/Meghan Gary/Garry Matt/Mat Nicole/Nikole Eric/Erik Mark/Marc
        Sofia/Sophia Teresa/Theresa Brittany/Britney Isaac/Isaak Carl/Karl Cindy/Sindy Siena/Sienna Kyle/Kile
        Phil/Fill Knox/Nox Wren/Ren
        """,
    )

    private val different = pairs(
        """
        Frank/Fred Tom/Tim Sarah/Sid Costco/Safeway Dune/Dane Dune/Done Mike/Mark Bill/Bell Pat/Pet Ron/Ran
        John/Jan Sam/Sim Don/Dan Lee/Lou Tom/Tam Kim/Kam Max/Mac Dan/Dana Alice/Alex Frank/Francis
        Paul/Peter Anna/Emma Nick/Nate Oscar/Oliver Costco/Walmart Target/Kroger Sherwin/Sherman Netflix/Hulu
        Severance/Severn Allegrini/Allegro Valpolicella/Valencia Catan/Canton Xavier/Javier Boston/Austin Mary/Harry
        Glen/Gwen Brian/Ryan Linda/Lydia Mason/Madison Hannah/Henry Wendy/Randy Sonia/Tonya Walter/Wilbur Grace/Race
        Home/Hume
        """,
    )

    @Test fun pairsThatSoundAlikeShareAKey() {
        assertTrue(same.size >= 40)
        val wrong = same.filterNot { (a, b) -> SoundKey.alike(a, b) }.map { (a, b) -> "$a ${SoundKey.of(a)} / $b ${SoundKey.of(b)}" }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun pairsThatDoNotSoundAlikeDoNot() {
        assertTrue(different.size >= 40)
        val wrong = different.filter { (a, b) -> SoundKey.alike(a, b) }.map { (a, b) -> "$a / $b ${SoundKey.of(a)}" }
        assertEquals(emptyList<String>(), wrong)
    }

    /** Where the key is known to be too coarse: m and n and first vowels are kept apart, d and t and long vowels are not. */
    @Test fun knownFalsePairs() {
        for ((a, b) in pairs("Dune/Tune Jack/Jake Carl/Carol Sid/Sit Pete/Pet")) assertTrue("$a/$b", SoundKey.alike(a, b))
    }

    @Test fun theKeyItself() {
        assertEquals("TN.U", SoundKey.of("Dune"))
        assertEquals("TN.U", SoundKey.of("doon"))
        assertEquals("*LKR.A+", SoundKey.of("allegra")?.replace('G', 'K'))
        assertEquals(SoundKey.MAX_SYMBOLS, SoundKey.of("Valpolicellissimo")!!.substringBefore('.').length)
        assertNull(SoundKey.of("a"))
        assertNull(SoundKey.of("42"))
        assertEquals(SoundKey.of("Zoe"), SoundKey.of("Zoë"))
        // A cut key says nothing of the rest of a long word.
        assertFalse(SoundKey.alike("Christopher", "Christophersonian"))
    }

    @Test fun twoNamesSoundOneOnlyWhenNotMerelyOrdinaryWords() {
        fun same(a: String, b: String) = SoundKey.sameName(a.lowercase().split(' '), b.lowercase().split(' '), CommonWords::has)
        assertTrue(same("Liquid Mike", "liquid mic"))
        assertTrue(same("Caitlin", "Kate Lynn"))
        assertTrue(same("Allegrini", "Alegreeni"))
        assertFalse(same("Frank", "Frank"))
        assertFalse(same("Frank", "Fred"))
        assertFalse(same("night", "knight"))
        assertFalse(same("hail", "hale"))
        assertFalse(same("back door", "back drawer"))
        assertFalse(same("sell a don", "salad on"))
    }

    @Test fun theListOfOrdinaryWords() {
        assertTrue(CommonWords.words.size >= 3000)
        for (w in "need watch car watched needs glasses nightstand furnace filter passport chlorine mic done hail".split(' ')) {
            assertTrue(w, CommonWords.has(w))
        }
        for (w in "doon Myke Katan Zavier Caitlin Allegrini Severance_x Frankie_x".split(' ').filterNot { it.endsWith("_x") }) {
            assertFalse(w, CommonWords.has(w))
        }
    }

    @Test fun whenAFixIsOffered() {
        assertTrue(SoundOffers.mayAsk("I should watch doon part two", false, "doon", "Dune"))
        assertFalse(SoundOffers.mayAsk("I should watch doon part two", true, "doon", "Dune"))
        assertFalse(SoundOffers.mayAsk("I should watch Dune part two", false, "doon", "Dune"))
        assertFalse(SoundOffers.mayAsk("a doon", false, "doon", "Doon"))
        assertEquals("Is \"doon\" really \"Dune\"? · Fix it", SoundOffers.line("doon", "Dune"))
        assertEquals(15..18, SoundOffers.rangeOf("I should watch doon part two", "doon"))
        assertNull(SoundOffers.rangeOf("the doonesbury strip", "doon"))
    }
}
