package app.stash.ui.explain

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.stash.data.Capabilities
import app.stash.data.OutboundCounter
import app.stash.domain.CardLive
import app.stash.domain.CardText
import app.stash.domain.Capability
import app.stash.domain.ExplanationTexts
import app.stash.domain.LeavesMyPhone
import app.stash.domain.Outbound
import app.stash.model.hosted.ProviderFacts
import java.time.Instant
import java.time.ZoneId

/*
 * Card 23 item 5: "What leaves my phone". Drawn from the Outbound register only, so it cannot list less than the app
 * can send. STOPGAP (card 02 not built): the card says "behind the app gate"; until card 02 exists the screen is
 * inside MainActivity, which opens only on an unlocked phone and blocks screenshots (FLAG_SECURE), like every reading
 * screen. Card 02 puts it behind the gate.
 */

/** Everything the screen draws. Built by [leavesModel]; drawn by [LeavesMyPhoneContent]. */
data class LeavesModel(
    val header: LeavesMyPhone.Header,
    val rows: List<LeavesMyPhone.Row>,
    /** The card each row opens, by kind. */
    val cards: Map<Outbound, CardText>,
    val readerOn: Boolean,
    val providerLine: String,
    val recheckLine: String?,
)

fun leavesModel(caps: Capabilities, counter: OutboundCounter, provider: ProviderFacts, nowMs: Long, zone: ZoneId, keyAdded: Boolean = true): LeavesModel {
    val rows = LeavesMyPhone.rows({ caps.isOn(it) }, { counter.stats(it) }, provider.name, nowMs, zone, keyAdded)
    val live = CardLive(provider = provider.name, termsLink = provider.termsLink)
    val readerOn = caps.isOn(Capability.PICTURE_TEXT)
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    return LeavesModel(
        header = LeavesMyPhone.header(rows.count { it.on }, readerOn),
        rows = rows,
        cards = Outbound.entries.associateWith { ExplanationTexts.of(it.capability, live) },
        readerOn = readerOn,
        providerLine = provider.line(),
        recheckLine = if (provider.needsRecheck(today)) provider.recheckLine() else null,
    )
}

@Composable
fun LeavesMyPhoneScreen(model: LeavesModel, onTurnEverythingOff: () -> Unit, onClose: () -> Unit) {
    BackHandler { onClose() }
    LeavesMyPhoneContent(model, onTurnEverythingOff, onClose)
}

@Composable
private fun Bolded(h: LeavesMyPhone.Header, modifier: Modifier = Modifier) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(h.bold) }
            append(" ")
            append(h.rest)
        },
        modifier = modifier, style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
fun LeavesMyPhoneContent(model: LeavesModel, onTurnEverythingOff: () -> Unit, onClose: () -> Unit) {
    var open by remember { mutableStateOf<Outbound?>(null) }
    LazyColumn(Modifier.padding(top = 24.dp).testTag("leaves-my-phone"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(LeavesMyPhone.TITLE, style = MaterialTheme.typography.titleLarge) }
        item { TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 56.dp)) { Text("Back to Settings") } }
        item { Bolded(model.header, Modifier.testTag("leaves-header")) }
        items(model.rows, key = { it.kind.name }) { r ->
            Card(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { open = if (open == r.kind) null else r.kind }.testTag("row-" + r.kind.name)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(r.title, style = MaterialTheme.typography.titleSmall)
                    Text("Goes to: ${r.goesTo}", style = MaterialTheme.typography.bodyMedium)
                    Text("Sent: ${r.sent}", style = MaterialTheme.typography.bodyMedium)
                    Text(r.state, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("row-state-" + r.kind.name))
                    if (open == r.kind) model.cards[r.kind]?.let { ExplanationCard(it, state = null) }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(model.providerLine, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("provider-line"))
                model.recheckLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("provider-recheck")) }
            }
        }
        item {
            OutlinedButton(onClick = onTurnEverythingOff, modifier = Modifier.heightIn(min = 56.dp).testTag("turn-everything-off")) {
                Text(LeavesMyPhone.TURN_EVERYTHING_OFF)
            }
        }
        item { Bolded(LeavesMyPhone.NEVER_SENT) }
        item { Text(LeavesMyPhone.EXPORT_NOTE, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("export-note")) }
        item { Text(app.stash.domain.BackupWords.LEAVES_NOTE, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("backup-note")) }
        item { Text(app.stash.domain.BackupWords.LEAVES_EXPORT, style = MaterialTheme.typography.bodySmall) }
        item { Bolded(LeavesMyPhone.NOT_IN_CONTROL) }
        if (model.readerOn) item { Bolded(LeavesMyPhone.READER, Modifier.testTag("reader-paragraph")) }
        item { Bolded(LeavesMyPhone.NO_SERVER) }
    }
}
