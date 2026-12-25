package app.stash.eval

import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Card 49: `gradlew :app:understandingGate -Pfiled=<recording>`. The same floors as the ordinary gate, with the notes
 * filed from the recording. Nothing is sent. Only that command runs this class (build.gradle.kts).
 */
@RunWith(RobolectricTestRunner::class)
class FiledScorecardRun {
    @Test fun everyBarHoldsWithTheNotesFiled() {
        val path = System.getProperty(PROPERTY)
        assumeTrue(path != null)
        val replay = FiledScorecard.Replay(File(path!!).readText())
        val filing = Filing(replay.poster)
        val card = Scorecard.of(filing)
        val failures = Bars.check(card.sets, JSONObject(File(EvalCorpus.DIR, "bars.json").readText())).toMutableList()
        if (replay.missing > 0) failures += "recording: ${replay.missing} requests are not in it (stale or incomplete); record again"
        val how = "Notes filed from a recording: ${filing.filed} filed by the model over both runs; " +
            "${replay.missing} requests not recorded; ${replay.unused} recorded replies not asked for."
        ScorecardReport.write(card, failures, name = "scorecard-filed", preface = how)
        println(how)
        assertTrue("see app/build/reports/understanding/scorecard-filed.md\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    companion object {
        const val PROPERTY = "stash.filed"
    }
}
