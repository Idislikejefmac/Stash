package app.stash

import app.stash.pipeline.ExtractionScheduler
import app.stash.pipeline.PassResult
import app.stash.pipeline.after
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the worker asks WorkManager for when a pass has ended. WorkManager itself is not run here. */
class ExtractionSchedulerTest {
    private fun asked(pass: PassResult): List<String> {
        val out = mutableListOf<String>()
        object : ExtractionScheduler {
            override fun enqueueNow() { out += "now" }
            override fun enqueueLater(delayMs: Long, needsNetwork: Boolean) { out += "later $delayMs $needsNetwork" }
        }.after(pass)
        return out
    }

    @Test fun thePassThatLeftEarlierNotesOverRunsAgainAtOnce() {
        assertEquals(emptyList<String>(), asked(PassResult()))
        assertEquals(listOf("now"), asked(PassResult(moreWaiting = true)))
        assertEquals("a note that failed still has its own time", listOf("now", "later 60000 false"), asked(PassResult(moreWaiting = true, nextDelayMs = 60_000)))
        assertEquals(listOf("later 0 true"), asked(PassResult(needsNetwork = true, nextDelayMs = 60_000)))
    }
}
