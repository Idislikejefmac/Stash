package app.stash.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.stash.ask.AnswerWriter
import app.stash.ask.AskResult
import app.stash.ask.SourceNote
import app.stash.data.WrittenBy
import app.stash.domain.NamesWords

/** Card 08 item 15: the line under an answer when Private notes also match. A count only; they are not shown here. */
fun privateLine(n: Int): String? = when {
    n <= 0 -> null
    n == 1 -> "1 private note also matches. Private notes are not shown here yet."
    else -> "$n private notes also match. Private notes are not shown here yet."
}

/** Card 42 item 9: what the screen says while the model is being asked. */
const val ASKING_MODEL = "Asking the model. This can take up to half a minute."

/** The line under the question while it is being answered, with **Cancel**; or a message by itself. */
@Composable
fun AskProgress(message: String?, working: Boolean, onCancel: () -> Unit) {
    if (message == null && !working) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("askMessage")) }
        if (working) OutlinedButton(onClick = onCancel, modifier = Modifier.heightIn(min = 56.dp).testTag("askCancel")) { Text("Cancel") }
    }
}

/**
 * The answer to one question (docs/cards/08 F17, card 29): a headline, any lines about newer notes, then one line for
 * each note it came from (what he said, how long ago and on which day; a tap opens the note), the model mark when the
 * model wrote it, the private count, **Why this answer?** and **That's not it**. Stateless, so a test can draw it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskAnswer(
    result: AskResult,
    why: List<String>?,
    wrongList: List<SourceNote>?,
    onOpenNote: (String) -> Unit,
    onWhy: () -> Unit,
    onWrong: () -> Unit,
    onChange: () -> Unit = {},
) {
    Card(Modifier.fillMaxWidth().testTag("askAnswer"), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (result.kind) {
                AskResult.Kind.LIST -> Text(result.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("askHeading"))
                AskResult.Kind.QUOTE -> Text("\"${result.text}\"", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("askText"))
                else -> Text(result.text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("askText"))
            }
            // Card 53c: under "Counted as ...", the way to say what a place is.
            if (result.counted) TextButton(onClick = onChange, modifier = Modifier.heightIn(min = 56.dp).testTag("askChange")) { Text(NamesWords.CHANGE) }
            if (result.writtenBy == WrittenBy.MODEL) Text("Written by the model", style = MaterialTheme.typography.labelMedium)
            result.extras.forEach { e -> NoteLine(e.source, e.text, onOpenNote) }
            result.sources.forEachIndexed { i, s ->
                val line = when {
                    result.kind != AskResult.Kind.QUOTE -> AnswerWriter.line(s)
                    // The headline already holds the first note's words.
                    i == 0 -> "You said this \u00b7 ${AnswerWriter.said(s)}"
                    else -> AnswerWriter.line(s, "Also: ")
                }
                NoteLine(s, line, onOpenNote)
            }
            result.model?.let { Text(it.line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("askModelNote")) }
            privateLine(result.privateCount)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("askPrivate")) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onWhy, modifier = Modifier.heightIn(min = 56.dp).testTag("askWhy")) { Text(if (why == null) "Why this answer?" else "Hide why") }
                if (wrongList == null && result.kind != AskResult.Kind.NOTHING) {
                    OutlinedButton(onClick = onWrong, modifier = Modifier.heightIn(min = 56.dp).testTag("askWrong")) { Text("That's not it") }
                }
            }
            why?.let { lines ->
                Column(Modifier.testTag("askWhyText"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            wrongList?.let { list ->
                Text("Thanks, I'll remember that one was wrong.", style = MaterialTheme.typography.bodyMedium)
                if (list.isEmpty()) Text(AnswerWriter.NOTHING, style = MaterialTheme.typography.bodyMedium)
                else {
                    Text(AnswerWriter.LIST_MARKED_WRONG, style = MaterialTheme.typography.labelLarge)
                    list.forEach { NoteLine(it, AnswerWriter.line(it), onOpenNote) }
                }
            }
        }
    }
}

@Composable
private fun NoteLine(s: SourceNote, line: String, onOpenNote: (String) -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onOpenNote(s.captureId) }.padding(vertical = 4.dp).testTag("source-${s.id}"),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(line, style = MaterialTheme.typography.bodyMedium)
    }
}
