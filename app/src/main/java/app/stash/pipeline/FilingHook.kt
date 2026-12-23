package app.stash.pipeline

import app.stash.data.ChangesRepository
import app.stash.data.Clock
import app.stash.data.LinkKind
import app.stash.data.Store
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.LinkDecision
import app.stash.domain.LinkRules
import app.stash.domain.TaskLifetimes
import java.time.ZoneId

/**
 * Card 47: what a new record's link to an earlier one does ([LinkRules]). Registered after [TaskHook], which decides
 * whether a to-do was finished; this lists what it did, or asks. A failure is an event and leaves the records as they are.
 */
class FilingHook(
    private val store: () -> Store,
    private val clock: Clock = Clock.System,
    private val lifetimes: () -> TaskLifetimes = { TaskLifetimes() },
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val changed: () -> Unit = {},
) : AfterProjection {
    override suspend fun afterProjection(captureId: String, recordIds: List<String>) {
        val db = (store() as? Store.Ready)?.db ?: return
        val changes = ChangesRepository(db, clock, lifetimes, zone, changed)
        for (id in recordIds) {
            val r = db.records().get(id) ?: continue
            val kind = r.linkKind ?: continue
            if (r.linkState != null) continue
            val target = changes.target(r) ?: continue
            val code = when (LinkRules.decide(kind, r.id, r.confidence, r.supersedesRecordId, target)) {
                LinkDecision.APPLY -> { changes.apply(id); DbgCode.APPLIED }
                LinkDecision.ASK -> { changes.ask(id); DbgCode.ASKED }
                LinkDecision.CLEAR -> { changes.unlink(id); DbgCode.UNLINKED }
                LinkDecision.STORE -> {
                    if (kind == LinkKind.ADDS_TO) changes.carryPlace(id)
                    continue
                }
            }
            Dbg.event(DbgComponent.LINK, code, n1 = kind.ordinal, refId = id)
        }
    }
}
