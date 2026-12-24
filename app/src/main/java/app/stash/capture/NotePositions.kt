package app.stash.capture

import app.stash.data.CaptureEntity
import app.stash.data.Clock
import app.stash.data.LocationFix
import app.stash.data.LocationSource
import app.stash.data.NoLocation
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.PositionRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** One request for where the phone is, started when a note was. */
class PositionRequest(val askedAt: Long, val fixes: Deferred<List<LocationFix>>)

/** Card 54a: the position of a note. Asked for when the note is started, attached after it is saved. */
interface Positions {
    /** Starts asking and returns at once; null when the position is switched off. */
    fun ask(): PositionRequest?

    /** Attaches the position to [saved] when it arrives. Returns at once and never fails the note. */
    fun attach(saved: CaptureEntity, request: PositionRequest?)
}

object NoPositions : Positions {
    override fun ask(): PositionRequest? = null
    override fun attach(saved: CaptureEntity, request: PositionRequest?) = Unit
}

class NotePositions(
    /** Chosen at the moment of asking, so the switch is obeyed. */
    private val source: () -> LocationSource,
    private val scope: CoroutineScope,
    /** Writes the position columns of a live note only. True if a row changed. */
    private val write: suspend (captureId: String, fix: LocationFix) -> Boolean,
    private val clock: Clock = Clock.System,
    private val waitMs: Long = PositionRules.WAIT_MS,
) : Positions {
    override fun ask(): PositionRequest? {
        val s = runCatching { source() }.getOrNull() ?: return null
        if (s === NoLocation) return null
        val askedAt = clock.now()
        return PositionRequest(askedAt, scope.async {
            val fresh = try {
                withTimeoutOrNull(waitMs) { s.current() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            // A last known position is a second choice; it has to be as recent (card 54a item 3).
            val last = runCatching { s.lastKnown() }.getOrDefault(emptyList()).sortedByDescending { it.at ?: 0L }
            listOfNotNull(fresh) + last
        })
    }

    override fun attach(saved: CaptureEntity, request: PositionRequest?) {
        // A long recording: what was measured when it started is too old for the note, so ask once more.
        val r = if (request == null || saved.createdAt - request.askedAt > PositionRules.MAX_AGE_MS) ask() else request
        if (r == null) return
        scope.launch {
            try {
                // An exact one if there is one, else the least rough of the recent ones.
                val kept = r.fixes.await().filter { PositionRules.kept(it.at, saved.createdAt) }
                val exact = kept.firstOrNull { PositionRules.usable(it.at, it.accuracyM, saved.createdAt) }
                val fix = exact ?: kept.minByOrNull { it.accuracyM ?: Double.MAX_VALUE }
                val written = fix != null && write(saved.id, fix)
                // The week's count (card 54a item 6): 1 the note got a usable position, 0 it did not. No coordinates.
                Dbg.event(DbgComponent.CAPTURE, DbgCode.POSITION, n1 = if (written && exact != null) 1 else 0, refId = saved.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The note is already saved; it just has no position.
                Dbg.event(DbgComponent.CAPTURE, DbgCode.POSITION, n1 = 0, refId = saved.id)
            }
        }
    }
}
