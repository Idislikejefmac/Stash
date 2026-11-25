package app.stash.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.stash.domain.PhoneNumberReview

/** One note on the list: its id and its words (shown, never logged). */
data class PhoneReviewNote(val id: String, val text: String, val age: String)

/** The quiet line on the Notes tab while the one-time list is waiting (card 31 item 5). */
@Composable
fun PhoneReviewBanner(count: Int, onReview: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth().testTag("phoneReviewBanner")) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(PhoneNumberReview.banner(count), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onReview, modifier = Modifier.heightIn(min = 56.dp).testTag("phoneReviewOpen")) {
                Text(PhoneNumberReview.REVIEW)
            }
        }
    }
}

/**
 * The one screen of card 31 item 5. Every tick starts off: nothing changes unless he ticks a note and taps. Either
 * button answers the list for good; going back leaves it for next time.
 */
@Composable
fun PhoneReviewScreen(notes: List<PhoneReviewNote>, onAnswer: (Set<String>) -> Unit, onNotNow: () -> Unit, modifier: Modifier = Modifier) {
    androidx.activity.compose.BackHandler(onBack = onNotNow)
    var ticked by remember(notes) { mutableStateOf(setOf<String>()) }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(PhoneNumberReview.heading(notes.size), style = MaterialTheme.typography.titleMedium)
        Text(PhoneNumberReview.EXPLAIN, style = MaterialTheme.typography.bodyMedium)
        for (n in notes) {
            val on = n.id in ticked
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("phoneReview-${n.id}")
                    .toggleable(value = on, role = Role.Checkbox, onValueChange = { ticked = if (it) ticked + n.id else ticked - n.id }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = on, onCheckedChange = null)
                Column(Modifier.padding(start = 8.dp).weight(1f)) {
                    Text(n.text, style = MaterialTheme.typography.bodyLarge)
                    Text(n.age, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Button(
            onClick = { onAnswer(ticked) }, enabled = ticked.isNotEmpty(),
            modifier = Modifier.heightIn(min = 56.dp).testTag("phoneReviewMake"),
        ) { Text(PhoneNumberReview.MAKE_ORDINARY) }
        OutlinedButton(onClick = { onAnswer(emptySet()) }, modifier = Modifier.heightIn(min = 56.dp).testTag("phoneReviewKeep")) {
            Text(PhoneNumberReview.KEEP_ALL)
        }
        TextButton(onClick = onNotNow, modifier = Modifier.heightIn(min = 56.dp).testTag("phoneReviewLater")) {
            Text(PhoneNumberReview.NOT_NOW)
        }
    }
}
