package app.stash.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.stash.domain.OutingCardView
import app.stash.domain.OutingLine
import app.stash.domain.OutingWords

/** Card 59: draws [view], which [OutingCardView.of] decided. Nothing is cut at large text. */
@Composable
fun OutingCard(view: OutingCardView, onDone: (OutingLine) -> Unit, onNotNow: () -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth().testTag("outing-card"), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (view) {
                is OutingCardView.Locked -> Text(view.line, style = MaterialTheme.typography.titleMedium)
                is OutingCardView.ToDos -> {
                    view.groups.forEach { g ->
                        Text(g.heading, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        g.lines.forEach { line ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(line.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                // Read aloud with its row: the same word stands on every one.
                                TextButton(
                                    onClick = { onDone(line) },
                                    modifier = Modifier.heightIn(min = 56.dp).testTag("outing-done-${line.recordId}")
                                        .semantics { contentDescription = "${OutingWords.DONE}. ${line.title}" },
                                ) { Text(OutingWords.DONE) }
                            }
                        }
                        g.more?.let { TextButton(onClick = onMore, modifier = Modifier.heightIn(min = 56.dp).testTag("outing-more")) { Text(it) } }
                    }
                    TextButton(onClick = onNotNow, modifier = Modifier.heightIn(min = 56.dp).testTag("outing-not-now")) { Text(OutingWords.NOT_NOW) }
                }
            }
        }
    }
}
