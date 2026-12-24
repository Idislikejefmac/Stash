package app.stash.ui.explain

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.stash.domain.CardText
import app.stash.domain.FirstUse

/*
 * Card 23 item 1: one capability's card. Five parts, always in the same order: the title with its switch (and the
 * state line under it), then "What you get", "What it sends", "If it's off", "What it costs". Every line is drawn in
 * full; nothing is cut at 200% font size (the text wraps; nothing has a fixed height).
 */

/** The card's live state. [stateLine] is from `CardState.line`; [showAllow] adds a button that asks for the permission. */
data class CardStateView(val switchOn: Boolean, val stateLine: String, val showAllow: Boolean = false)

@Composable
fun ExplanationCard(
    text: CardText,
    state: CardStateView?,
    modifier: Modifier = Modifier,
    onSwitch: ((Boolean) -> Unit)? = null,
    onAllow: (() -> Unit)? = null,
    extra: @Composable () -> Unit = {},
) {
    Card(modifier.fillMaxWidth().testTag("card-" + text.title)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(text.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                if (state != null && onSwitch != null) Switch(checked = state.switchOn, onCheckedChange = onSwitch)
            }
            if (state != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(state.stateLine, Modifier.weight(1f).testTag("state-" + text.title), style = MaterialTheme.typography.bodyMedium)
                    if (state.showAllow && onAllow != null) {
                        TextButton(onClick = onAllow, modifier = Modifier.heightIn(min = 56.dp)) { Text("Allow") }
                    }
                }
            }
            CardLines(text)
            extra()
        }
    }
}

/** The four labelled lines. */
@Composable
fun CardLines(text: CardText) {
    text.lines.forEach { (label, line) ->
        Column {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text(line, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * The same card at the point of use (item 4) or before Android's permission dialog (item 3): **Turn on** / **Not now**.
 * Scrolls, so it is whole at 200% font size.
 */
@Composable
fun ExplanationDialog(text: CardText, onTurnOn: () -> Unit, onNotNow: () -> Unit, lead: String? = null) {
    AlertDialog(
        onDismissRequest = onNotNow,
        title = { Text(text.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("explanation-dialog"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (lead != null) Text(lead, style = MaterialTheme.typography.bodyLarge)
                CardLines(text)
            }
        },
        confirmButton = { TextButton(onClick = onTurnOn, modifier = Modifier.heightIn(min = 56.dp)) { Text(FirstUse.TURN_ON) } },
        dismissButton = { TextButton(onClick = onNotNow, modifier = Modifier.heightIn(min = 56.dp)) { Text(FirstUse.NOT_NOW) } },
    )
}
