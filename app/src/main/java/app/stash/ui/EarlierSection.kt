package app.stash.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.stash.domain.EarlierOffer
import app.stash.domain.EarlierReview
import app.stash.domain.EarlierScreenState
import app.stash.domain.EarlierWords

/** What the buttons of "Sort earlier notes" do. */
class EarlierActions(
    val sortFirst: () -> Unit = {},
    val sortRest: () -> Unit = {},
    val sortAgain: () -> Unit = {},
    val notNowRest: () -> Unit = {},
    val notNowAgain: () -> Unit = {},
    val stop: () -> Unit = {},
    val putBack: (String) -> Unit = {},
    val reviewPhoneNotes: () -> Unit = {},
) {
    /** The same actions with the screen's own way to the phone-number list. */
    fun withPhoneReview(open: () -> Unit) =
        EarlierActions(sortFirst, sortRest, sortAgain, notNowRest, notNowAgain, stop, putBack, open)
}

/** Card 50, under card 49's switch: draws [state], which [EarlierScreenState.of] decided. Nothing is cut at large text. */
@Composable
fun EarlierSection(state: EarlierScreenState, actions: EarlierActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().testTag("earlier"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        Text(EarlierWords.TITLE, style = MaterialTheme.typography.titleSmall)
        state.running?.let {
            Line(it, "earlier-running")
            OutlinedButton(onClick = actions.stop, modifier = Modifier.heightIn(min = 56.dp).testTag("earlier-stop")) { Text(EarlierWords.STOP) }
        }
        state.finished?.let { Line(it, "earlier-finished") }
        state.review.forEach { Reviewed(it, actions.putBack) }
        state.first?.let {
            Line(it.text, "earlier-intro")
            Button(onClick = actions.sortFirst, modifier = Modifier.heightIn(min = 56.dp).testTag("earlier-sort-first")) { Text(it.button) }
        }
        state.rest?.let { Offer(it, EarlierWords.SORT_REST, "rest", actions.sortRest, actions.notNowRest) }
        state.again?.let { Offer(it, EarlierWords.SORT_AGAIN, "again", actions.sortAgain, actions.notNowAgain) }
        state.nothing?.let { Line(it, "earlier-nothing") }
        state.phoneLine?.let {
            TextButton(onClick = actions.reviewPhoneNotes, modifier = Modifier.heightIn(min = 56.dp).testTag("earlier-phone")) { Text(it) }
        }
    }
}

@Composable
private fun Line(text: String, tag: String) = Text(text, Modifier.testTag(tag), style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Reviewed(note: EarlierReview, putBack: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("earlier-note"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(note.words, style = MaterialTheme.typography.titleSmall)
        Text(EarlierWords.HAD + note.had.joinToString("; "), style = MaterialTheme.typography.bodyMedium)
        if (note.has.isNotEmpty()) Text(EarlierWords.HAS + note.has.joinToString("; "), style = MaterialTheme.typography.bodyMedium)
        when {
            note.putBack -> Text(EarlierWords.PUT_BACK, style = MaterialTheme.typography.bodyMedium)
            note.canPutBack -> OutlinedButton(onClick = { putBack(note.captureId) }, modifier = Modifier.heightIn(min = 56.dp).testTag("earlier-put-back")) {
                Text(EarlierWords.PUT_IT_BACK)
            }
            else -> Text(EarlierWords.CHANGED, style = MaterialTheme.typography.bodySmall)
        }
        HorizontalDivider()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Offer(offer: EarlierOffer, button: String, tag: String, onSort: () -> Unit, onNotNow: () -> Unit) {
    Line(offer.text, "earlier-offer-$tag")
    offer.leftOut?.let { Line(it, "earlier-left-out-$tag") }
    offer.overLimit?.let { Line(it, "earlier-over-$tag") }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onSort, modifier = Modifier.heightIn(min = 56.dp).testTag("earlier-sort-$tag")) { Text(button) }
        TextButton(onClick = onNotNow, modifier = Modifier.heightIn(min = 56.dp).testTag("earlier-not-now-$tag")) { Text(EarlierWords.NOT_NOW) }
    }
    offer.under?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}
