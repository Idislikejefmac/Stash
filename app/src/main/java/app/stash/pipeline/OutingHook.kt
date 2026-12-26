package app.stash.pipeline

import app.stash.data.OutingStore
import app.stash.data.Outings
import app.stash.data.Store
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.OutingItem
import app.stash.domain.OutingRules
import app.stash.domain.RecordKind
import java.time.ZoneId

/**
 * Card 59: after a note is sorted, whether it says he is out ([OutingRules]). Registered after [FilingHook], which may
 * give a record a place he did not say here. Nothing is sent, and no to-do is touched.
 */
class OutingHook(
    private val store: () -> Store,
    private val outing: OutingStore,
    private val on: () -> Boolean,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) : AfterProjection {
    override suspend fun afterProjection(captureId: String, recordIds: List<String>) {
        if (!on()) return
        val db = (store() as? Store.Ready)?.db ?: return
        val c = db.captures().get(captureId) ?: return
        val sign = if (!Outings.mayTell(db, captureId)) null else OutingRules.signOf(
            c.text,
            db.records().forCapture(captureId).filter { it.deletedAt == null }.map { r ->
                val t = db.tasks().get(r.id)
                OutingItem(
                    toDo = r.kind == RecordKind.TASK, placeId = r.placeSubjectId ?: t?.atPlaceSubjectId, placeText = r.placeText ?: t?.atPlaceText,
                    placeSaid = r.placeFrom == null, saidNow = r.saidNow,
                )
            },
        )
        outing.update { OutingRules.after(it, captureId, c.createdAt, sign, zone()) }
        if (sign != null) Dbg.event(DbgComponent.OUTING, DbgCode.STARTED, n1 = if (sign.placeId != null) 1 else 0, refId = captureId)
    }

    /** What an earlier note says about being out is long over (card 50). */
    override suspend fun afterEarlier(captureId: String, recordIds: List<String>) = Unit
}
