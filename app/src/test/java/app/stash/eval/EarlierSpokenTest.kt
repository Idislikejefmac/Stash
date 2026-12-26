package app.stash.eval

import app.stash.FakeClock
import app.stash.TestSupport
import app.stash.data.EarlierNotes
import app.stash.data.MemoryCaptureIdList
import app.stash.data.PlaceFrom
import app.stash.data.Store
import app.stash.domain.CloseSetting
import app.stash.model.hosted.anthropic.AnthropicApi
import app.stash.model.rules.RulesExtractor
import app.stash.pipeline.ExtractionPipeline
import app.stash.pipeline.FilingHook
import app.stash.pipeline.ReadingHook
import app.stash.pipeline.TaskHook
import app.stash.capture.DirectSink
import app.stash.capture.Inbound
import app.stash.capture.InboundSink
import app.stash.data.CaptureSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneOffset

/** Card 50 on card 58's notes: all saved with filing off, then the switch on and every eligible note queued. */
@RunWith(RobolectricTestRunner::class)
class EarlierSpokenTest {
    @Test fun theSpokenNotesSortedAfterwardsKeepTheirTripsTogether() {
        val db = TestSupport.memoryDb()
        try {
            runBlocking {
                val notes = SpokenSet.notes().sortedByDescending { it.daysAgo }
                val service = SpokenSet.Service(notes, SpokenSet.filed())
                val filing = Filing(service.poster)
                val clock = FakeClock()
                val repo = TestSupport.repo(db, clock)
                var from: Long? = null
                val earlier = EarlierNotes(db, repo.captures, MemoryCaptureIdList(), MemoryCaptureIdList(), MemoryCaptureIdList(), AnthropicApi.PRICES, { from }, clock::now, { ZoneOffset.UTC })
                val store = { Store.Ready(db) }
                val pipeline = ExtractionPipeline(
                    store = store, rules = RulesExtractor(), hostedExtractor = { filing.filer }, hostedOn = { from != null }, hasKey = { true },
                    networkAvailable = { true }, clock = clock, zone = { ZoneOffset.UTC }, sendFrom = { from }, earlier = earlier,
                    hooks = {
                        listOf(
                            TaskHook(store, { CloseSetting.parse(null) }, clock, zone = { ZoneOffset.UTC }),
                            FilingHook(store, clock, zone = { ZoneOffset.UTC }), ReadingHook(store, clock),
                        )
                    },
                )
                val captureOf = linkedMapOf<String, String>()
                for (n in notes) {
                    clock.t = UnderstandingScorecard.NOW - Math.round(n.daysAgo * 86_400_000.0)
                    val saved = DirectSink(repo.captures, { emptyList() })
                        .accept(Inbound.Capture.now(n.text, repo.correct(n.text).trim(), CaptureSource.VOICE, false, "test", clock, "UTC"))
                    captureOf[n.id] = (saved as InboundSink.Result.Saved).capture.id
                    pipeline.runPass()
                }
                clock.t = UnderstandingScorecard.NOW
                suspend fun toDos() = captureOf.values.flatMap { id -> db.records().forCapture(id) }.mapNotNull { db.tasks().get(it.id) }
                val before = toDos().associate { it.recordId to it.state }
                assertTrue(service.requests.isEmpty())

                from = clock.now()
                val queued = earlier.queueRest()
                do { val more = pipeline.runPass().moreWaiting } while (more)

                assertEquals(emptyList<String>(), service.faults)
                val noteOf = captureOf.entries.associate { it.value to it.key }
                assertEquals("oldest first, each once", queued.map { noteOf.getValue(it) }.associateWith { 1 }.toList(), service.requests.toList())
                for (id in listOf("s20", "s38")) {
                    assertEquals(id, listOf<PlaceFrom?>(PlaceFrom.EARLIER_NOTE), db.records().forCapture(captureOf.getValue(id)).map { it.placeFrom })
                }
                val after = toDos().associateBy { it.recordId }
                for ((id, was) in before) after[id]?.let { assertEquals(was, it.state) }
                assertTrue("nothing is finished by an earlier note", after.filterKeys { it !in before }.values.none { it.closedByRecordId != null })
                assertTrue(repo.consistency.run().isEmpty())
            }
        } finally {
            db.close()
        }
    }
}
