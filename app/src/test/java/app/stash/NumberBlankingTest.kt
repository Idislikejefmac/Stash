package app.stash

import app.stash.data.CaptureEntity
import app.stash.data.Confidence
import app.stash.domain.Attention
import app.stash.domain.BlankedRecords
import app.stash.domain.ExtractedReading
import app.stash.domain.ExtractedRecord
import app.stash.domain.NumberBlanking
import app.stash.domain.RecordKind
import app.stash.domain.SensitiveReason
import app.stash.domain.Sensitivity
import app.stash.model.ExtractContext
import app.stash.model.KnownSubject
import app.stash.model.OpenTaskRef
import app.stash.model.hosted.GatedPoster
import app.stash.model.hosted.HttpPoster
import app.stash.model.hosted.HttpReply
import app.stash.model.hosted.OutBody
import app.stash.domain.Outbound
import app.stash.domain.OutboundGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

/** Card 31: phone numbers are not secrets by themselves; every long number is blanked before anything is sent. */
class NumberBlankingTest {
    private fun reason(s: String, extra: List<String> = emptyList()) = Sensitivity.check(s, extra)

    private fun capture(text: String, sensitive: Boolean = false, raw: String = text) =
        CaptureEntity(id = "c", createdAt = 1, updatedAt = 1, rawText = raw, text = text, sensitive = sensitive)

    /** No digit run of six or more, in any form [NumberBlanking] reads, and no six digits in a row of any script. */
    private fun assertClean(s: String) {
        assertFalse("long number left in a blanked text", NumberBlanking.holdsLongNumber(s))
        assertFalse("six digits in a row left in a blanked text", Regex("\\p{Nd}{6}").containsMatchIn(s))
    }

    // ------------------------------------------------------------------ item 1: what counts as secret

    @Test fun phoneNumbersWithAPhoneWordAreOrdinaryNotes() {
        val ordinary = listOf(
            "The plumber's name is Rick and his number is 555 0142",
            "Call Rick at 555-0142",
            "Dentist phone 503 555 0199",
            "Sarah's cell is 503-555-0199",
            "Text Mike at 5035550199",
            "You can reach the vet at 1 503 555 0199",
            "Contact the landlord on 1-503-555-0199",
            "My mobile is 15035550199",
            "The pizza place number is 5550142",
            "Mom's new phone number: 503 555 0199",
            "Call Rick at 555 0142 or text Sarah on 555 0199",
        )
        for (s in ordinary) assertNull(s, reason(s))
    }

    @Test fun theSameDigitsBesideACodeAnAccountOrAPinStayPrivate() {
        val private = mapOf(
            "his account number is 555 0142" to SensitiveReason.PERSONAL_CODE,
            "the door code number is 555 0142" to SensitiveReason.PERSONAL_CODE,
            "Rick's number is 555 0142, that is the PIN" to SensitiveReason.AUTO_SECRET,
            "the gate code is 555 0142" to SensitiveReason.PERSONAL_CODE,
            "the code is 555 0142" to SensitiveReason.AUTO_SECRET,
            "my PIN number is 503 555 0199" to SensitiveReason.AUTO_SECRET,
            "card number 4111 1111 1111 1111" to SensitiveReason.PERSONAL_CODE,
            "call the bank about 503 555 0199" to SensitiveReason.PERSONAL_CODE,
            "phone the office, the alarm is 555 0142" to SensitiveReason.PERSONAL_CODE,
            "the wifi number is 5550142" to SensitiveReason.PERSONAL_CODE,
            "policy number for the car is 5035550199" to SensitiveReason.PERSONAL_CODE,
            "call me, my password is 5550142" to SensitiveReason.AUTO_SECRET,
            "private note his number is 555 0142" to SensitiveReason.SAID,
        )
        for ((s, r) in private) assertEquals(s, r, reason(s))
        // His own always-private word wins too.
        assertEquals(SensitiveReason.AUTO_SECRET, reason("Rick's number is 555 0142", listOf("Rick")))
    }

    @Test fun aLongRunThatIsNotAPhoneNumberWithACueStaysPrivate() {
        val private = listOf(
            "5035550199", // bare, no phone word
            "Rick 503 555 0199", // no phone word
            "call 4111 1111 1111 1111", // card length
            "the locker is 482913",
            "his number is 555 01423", // eight digits
            "my number is 25035550199", // eleven digits not starting with 1
            "number is 12-34-56", // six digits
            "number for the shop on the corner by the old mill is 5550142", // the phone word is too far back
            "call him at 5550 142", // not grouped 3-4
            "it is 123-456-789",
            "Rick's number is 555 0142 and the other one is 482913", // one of two runs is not a phone number
        )
        for (s in private) assertEquals(s, SensitiveReason.PERSONAL_CODE, reason(s))
    }

    @Test fun pricesAndMeasurementsAreNotPrivate() {
        for (s in listOf("Olive oil is \$12.99 at Costco", "The furnace filter is 16 by 25 by 1", "The Tide is on sale for \$24.99",
            "Pool test: pH 7.4, free chlorine 2.5, alkalinity 90", "The house sold for \$1,250,000")) {
            assertNull(s, reason(s))
        }
    }

    @Test fun pricesAndMeasurementsUnderSixDigitsAreNotBlanked() {
        for (s in listOf("Olive oil is \$12.99 at Costco", "The furnace filter is 16 by 25 by 1", "The Tide is on sale for \$24.99",
            "Pool test: pH 7.4, free chlorine 2.5, alkalinity 90", "The car mileage is 48200", "My license plate is 7ABC123",
            "Our flight leaves at six fifty on Saturday", "the warranty runs until June 2027", "two thousand twenty six",
            "nineteen ninety nine", "Tire pressure front left 34, front right 35", "I gave Tom twenty dollars")) {
            val b = Sensitivity.blank(s)
            assertEquals(s, s, b.text)
            assertEquals(0, b.count)
        }
    }

    // ------------------------------------------------------------------ item 2: blanking and putting back

    @Test fun twoLongNumbersBecomeNumberOneAndNumberTwoAndComeBack() {
        val c = capture("Rick is 555 0142 and Sarah is on 503-555-0199")
        val s = Sensitivity.sendable(c)!!
        assertEquals("Rick is [number 1] and Sarah is on [number 2]", s.value)
        assertEquals(2, s.numbersBlanked)
        assertEquals("Sarah: 503-555-0199", s.restore("Sarah: [number 2]"))
        assertEquals("Rick 555 0142", s.restore("Rick [Number 1]"))
        assertEquals(c.text, s.restore(s.value))
        // A placeholder it never made is left alone.
        assertEquals("see [number 3]", s.restore("see [number 3]"))
        assertNull(Sensitivity.sendable(capture("Rick is 555 0142", sensitive = true)))
    }

    @Test fun everyWayOfWritingALongNumberIsBlanked() {
        val forms = listOf(
            "+1 (503) 555-0199", "503.555.0199", "(503) 555 0199", "1,250,000", "\$1,250,000", "4111 1111 1111 1111",
            "4111-1111-1111-1111", "123456", "12 34 56", "1 2 3 4 5 6", "12.34.56", "12/34/56", "[555] 0142",
            "555 - 0142", "555\n0142", "555 – 0142",
            "five five five, zero one four two", "five five five oh one four two", "double five five zero one four two",
            "Five Five Five Zero One Four Two", "fifty five fifty five oh one", "three hundred thousand", "a hundred thousand",
            "two million", "555 one four two", "five five five 0142", "one two three four five six",
            "５５５０１４２", // full-width digits
            "٥٥٥٠١٤٢", // Arabic-Indic digits
            "250 thousand", "3.14159", "555 | 0142", "555:0142", "555-O142", "555 • 0142", "{555} 0142",
        )
        for (f in forms) {
            val text = "Rick said $f yesterday"
            val b = Sensitivity.blank(text)
            assertEquals(f, 1, b.count)
            assertTrue(f, b.text.startsWith("Rick said ") && b.text.endsWith("[number 1] yesterday"))
            assertClean(b.text)
            assertEquals(text, b.restore(b.text))
        }
    }

    @Test fun blankedTextNeverHoldsSixDigitsProperty() {
        val rnd = Random(31)
        val seps = listOf("", " ", "-", ".", " - ", "(", ") ", ", ", "/", "\n", "  ", "+", " (", "_", ":", " | ", "–", "\r\n")
        val words = listOf("call", "Rick", "at", "the", "number", "is", "and", "then", "x", "pH", "7.4", "\$24.99", "by", "16")
        val spoken = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "oh")
        repeat(3000) { i ->
            val parts = mutableListOf<String>()
            repeat(rnd.nextInt(1, 4)) {
                parts += words.shuffled(rnd).take(rnd.nextInt(0, 4))
                val n = rnd.nextInt(6, 19)
                val sb = StringBuilder()
                if (rnd.nextInt(5) == 0) {
                    repeat(n) { k -> if (k > 0) sb.append(listOf(" ", ", ", "-", " ").random(rnd)); sb.append(spoken.random(rnd)) }
                } else {
                    if (rnd.nextInt(4) == 0) sb.append("+")
                    var left = n
                    while (left > 0) {
                        val g = minOf(left, rnd.nextInt(1, 6))
                        repeat(g) { sb.append(rnd.nextInt(10)) }
                        left -= g
                        if (left > 0) sb.append(seps.random(rnd))
                    }
                }
                parts += sb.toString()
            }
            val text = parts.joinToString(" ")
            val b = Sensitivity.blank(text)
            assertClean(b.text)
            assertTrue("case $i", b.count >= 1)
            assertEquals("case $i", text, b.restore(b.text))
        }
    }

    @Test fun theContextIsBlankedWithTheNoteAndShareItsNumbering() {
        val ctx = ExtractContext(
            words = listOf("Rick 5550142", "Valpolicella"),
            subjects = listOf(KnownSubject("Unit 482913", listOf("reading 1234567"))),
            openTasks = listOf(OpenTaskRef("T1", "Call 503 555 0199")),
        )
        val s = Sensitivity.sendable(capture("his number is 555 0142"), ctx)!!
        assertEquals("his number is [number 1]", s.value)
        assertEquals(listOf("Rick [number 2]", "Valpolicella"), s.context.words)
        assertEquals("Unit [number 3]", s.context.subjects.single().name)
        assertEquals(listOf("reading [number 4]"), s.context.subjects.single().metrics)
        assertEquals("Call [number 5]", s.context.openTasks.single().title)
        assertEquals("T1", s.context.openTasks.single().label)
        val all = listOf(s.value) + s.context.words + s.context.subjects.flatMap { listOf(it.name) + it.metrics } + s.context.openTasks.map { it.title }
        all.forEach(::assertClean)
        assertEquals("Call 503 555 0199", s.restore(s.context.openTasks.single().title))
        assertEquals(5, s.numbersBlanked)
    }

    @Test fun aNumberSplitAcrossTwoFieldsIsBlankedInBoth() {
        val ctx = ExtractContext(words = listOf("0142 is the rest"), openTasks = listOf(OpenTaskRef("T1", "ring 555"), OpenTaskRef("T2", "0199 later")))
        val s = Sensitivity.sendable(capture("call him on 555"), ctx)!!
        assertEquals("call him on [number 1]", s.value)
        assertEquals("[number 2] is the rest", s.context.words.single())
        assertEquals(listOf("ring [number 3]", "[number 4] later"), s.context.openTasks.map { it.title })
        // However a provider joins them, the request holds no long number.
        val request = (listOf(s.value) + s.context.words + s.context.openTasks.map { it.title }).joinToString(" ")
        assertClean(request)
        assertEquals("555", s.restore("[number 1]"))
        assertEquals("0142", s.restore("[number 2]"))
    }

    @Test fun shortNumbersAcrossFieldsStayWhenTheyDoNotTouch() {
        val s = Sensitivity.sendable(capture("filter 16 by 25 by 1"), ExtractContext(words = listOf("Sid")))!!
        assertEquals("filter 16 by 25 by 1", s.value)
        assertEquals(0, s.numbersBlanked)
    }

    // ------------------------------------------------------------------ item 4: what comes back

    @Test fun aQuoteIsCheckedAgainstTheBlankedWordsAndRestoredBeforeItIsStored() {
        val text = "The plumber's name is Rick and his number is 555 0142"
        val s = Sensitivity.sendable(capture(text))!!
        val hosted = listOf(ExtractedRecord(RecordKind.REFERENCE, "Rick the plumber, [number 1]", s.value, person = "Rick"))
        // Against the words as saved, the model's quote would be a bad quote.
        assertFalse(app.stash.domain.ExtractionChecks.quoteInText(s.value, text))
        val out = BlankedRecords.settle(hosted, s, rules = emptyList(), text = text)
        val r = out.single()
        assertNull(r.attention)
        assertEquals(text, r.record.quote)
        assertEquals("Rick the plumber, 555 0142", r.record.title)
        assertEquals(RecordKind.REFERENCE, r.record.kind)
    }

    @Test fun aBadQuoteFallsBackToTheWholeTextWithItsNumbersBack() {
        val text = "his number is 555 0142"
        val s = Sensitivity.sendable(capture(text))!!
        val out = BlankedRecords.settle(listOf(ExtractedRecord(RecordKind.REFERENCE, "t", "words he never said")), s, emptyList(), text)
        assertEquals(Attention.BAD_QUOTE, out.single().attention)
        assertEquals(text, out.single().record.quote)
    }

    @Test fun aReadingThatNeededABlankedNumberKeepsThePhonesOwnReading() {
        val text = "The house sold for \$1,250,000 and I bought milk"
        val s = Sensitivity.sendable(capture(text))!!
        assertEquals("The house sold for \$[number 1] and I bought milk", s.value)
        val hosted = listOf(
            ExtractedRecord(RecordKind.READING, "House price", "The house sold for \$[number 1]", subject = "house",
                readings = listOf(ExtractedReading("price", "\$[number 1]", null))),
            ExtractedRecord(RecordKind.EVENT, "Bought milk", "I bought milk"),
        )
        val rules = listOf(
            ExtractedRecord(RecordKind.READING, "house price", "The house sold for \$1,250,000", subject = "house",
                readings = listOf(ExtractedReading("price", "\$1,250,000", 1_250_000.0)), sure = Confidence.LOW),
        )
        val out = BlankedRecords.settle(hosted, s, rules, text)
        assertEquals(2, out.size)
        assertEquals(Attention.NUMBER_BLANKED, out[0].attention)
        assertEquals(1_250_000.0, out[0].record.readings.single().number!!, 0.0)
        assertEquals(Confidence.LOW, out[0].record.sure) // the rules' record itself
        assertNull(out[1].attention)
        assertEquals("I bought milk", out[1].record.quote)
    }

    @Test fun withNoRulesRecordForThoseWordsTheModelsRecordIsRestoredAndMarked() {
        val text = "odometer reads 148200 miles today"
        val s = Sensitivity.sendable(capture(text))!!
        val hosted = listOf(ExtractedRecord(RecordKind.READING, "Odometer", "odometer reads [number 1] miles", subject = "car",
            readings = listOf(ExtractedReading("odometer", "[number 1]", null, "miles"))))
        val r = BlankedRecords.settle(hosted, s, emptyList(), text).single()
        assertEquals(Attention.NUMBER_BLANKED, r.attention)
        assertEquals("148200", r.record.readings.single().value)
        assertEquals(148_200.0, r.record.readings.single().number!!, 0.0)
        assertEquals("odometer reads 148200 miles", r.record.quote)
    }

    @Test fun nothingBlankedMeansTheChecksAreExactlyAsBefore() {
        val text = "I changed the furnace filter today"
        val s = Sensitivity.sendable(capture(text))!!
        val hosted = listOf(ExtractedRecord(RecordKind.EVENT, "Changed the furnace filter", "I changed the furnace filter today"))
        assertEquals(app.stash.domain.ExtractionChecks.check(hosted, text), BlankedRecords.settle(hosted, s, emptyList(), text))
    }

    // ------------------------------------------------------------------ the last door

    /** Card 42: a piece of text with a long number in it cannot be made, so a request cannot be built from one. */
    @Test fun textForTheModelIsBlankedOrNotMade() {
        for (said in listOf("his number is 555 0142", "call 555\n0142", "five five five zero one four two", "5550142")) {
            val texts = app.stash.domain.OutTexts()
            val out = texts.words(said)
            assertFalse(said, NumberBlanking.holdsLongNumber(out.value))
            assertTrue(out.value, out.value.contains("[number 1]"))
            assertEquals(said, texts.restore(out.value))
            try {
                app.stash.domain.OutText.mint(said)
                fail("made: $said")
            } catch (e: app.stash.domain.UncheckedText) {
                assertFalse(e.message!!.contains("555"))
            }
        }
    }

    @Test fun oneExchangeNumbersItsLongNumbersOnceAndTheSameOneKeepsItsName() {
        val texts = app.stash.domain.OutTexts()
        assertEquals("Rick is [number 1]", texts.words("Rick is 555 0142").value)
        assertEquals("Ann is [number 2]", texts.words("Ann is 555 0143").value)
        assertEquals("[number 1] again", texts.words("555 0142 again").value)
        assertEquals(2, texts.blanked)
        assertEquals("555 0143", texts.restore("[number 2]"))
        // Cut after blanking, and never through a placeholder.
        assertEquals("Rick is", texts.words("Rick is 555 0142", max = 12).value)
    }

    /** What made the old check of the whole body refuse an honest request: a date, a run of note numbers, a signature. */
    @Test fun theGateChecksEachTextAndLetsDatesNumbersAndIdsPass() {
        var permitted = 0
        var sent = 0
        val poster = GatedPoster(OutboundGate { permitted++ }, HttpPoster { sent++; HttpReply(200, "ok") })
        val value = app.stash.domain.OutFields(
            "date" to app.stash.domain.OutDay(java.time.LocalDate.of(2026, 12, 3)),
            "notes" to app.stash.domain.OutList((1..9).map { app.stash.domain.OutNumber(it) }),
            "text" to app.stash.domain.OutTexts().words("his number is 555 0142"),
        )
        val body = OutBody("""{"signature":"EqQB0123456789","text":"..."}""", listOf(value))
        assertEquals("ok", poster.post(Outbound.ANSWER_QUESTION, "https://example.invalid", emptyMap(), body).body)
        assertEquals(1, permitted); assertEquals(1, sent)
    }

    @Test fun onlyTheBlankingCodeMakesTextForTheModelAndOnlyTheAdapterMakesABody() {
        val main = java.io.File("src/main/java").walkTopDown().filter { it.extension == "kt" }.toList()
        assertEquals(listOf("OutText.kt"), main.filter { it.readText().contains("OutText.mint(") }.map { it.name })
        assertEquals(listOf("FilerRequest.kt", "Http.kt", "Messages.kt"), main.filter { Regex("\\bOutBody( internal constructor)?\\(").containsMatchIn(it.readText()) }.map { it.name }.sorted())
    }
}
