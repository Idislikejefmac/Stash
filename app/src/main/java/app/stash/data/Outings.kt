package app.stash.data

import android.content.Context
import app.stash.ask.Lookups
import app.stash.domain.Dbg
import app.stash.domain.DbgCode
import app.stash.domain.DbgComponent
import app.stash.domain.OutingRules
import app.stash.domain.OutingState
import app.stash.domain.OutingToDos
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.ZoneId

/** Where the outing he is on is kept (card 59). */
interface OutingStore {
    val state: StateFlow<OutingState?>

    /** One change at a time: a note may be sorted while he taps "Not now". */
    fun update(change: (OutingState?) -> OutingState?)
}

open class MemoryOutingStore(first: OutingState? = null) : OutingStore {
    private val now = MutableStateFlow(first)
    override val state: StateFlow<OutingState?> = now.asStateFlow()

    @Synchronized override fun update(change: (OutingState?) -> OutingState?) {
        val next = change(now.value)
        if (next == now.value) return
        save(next)
        now.value = next
    }

    protected open fun save(s: OutingState?) = Unit
}

/** The preferences file `outing`: two ids, a time and two marks. No words and no names; not in a backup. */
class PrefsOutingStore private constructor(private val prefs: android.content.SharedPreferences) : MemoryOutingStore(read(prefs)) {
    constructor(context: Context) : this(context.getSharedPreferences(NAME, Context.MODE_PRIVATE))

    override fun save(s: OutingState?) {
        val e = prefs.edit().clear()
        if (s != null) e.putString("note", s.noteId).putLong("at", s.at).putString("place", s.placeId).putBoolean("news", s.news).putBoolean("hidden", s.hidden)
        e.apply()
    }

    companion object {
        const val NAME = "outing"

        private fun read(p: android.content.SharedPreferences): OutingState? =
            p.getString("note", null)?.let { OutingState(it, p.getLong("at", 0), p.getString("place", null), p.getBoolean("news", false), p.getBoolean("hidden", false)) }
    }
}

/**
 * Card 59: what the card has to show now. It only reads: being shown changes no to-do. Private notes, and notes about
 * anything Private, are neither listed nor counted; an outing known from a note that was since made Private, or deleted,
 * is over.
 */
class Outings(
    private val db: () -> StashDatabase,
    private val lookups: () -> Lookups,
    private val store: OutingStore,
    private val on: () -> Boolean,
    private val clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    /** Changes when an outing starts, goes on, is put away or is forgotten. */
    val state: StateFlow<OutingState?> get() = store.state

    /** For the main screen, while the outing lasts. */
    suspend fun now(): OutingToDos? = current()?.let { lookups().outingToDos(it.placeId, includeSensitive = false) }

    /** For the Saved screen of [captureId]: only the note that started the outing or named a new place shows the card. */
    suspend fun forSaved(captureId: String): OutingToDos? =
        current()?.takeIf { it.news && it.noteId == captureId }?.let { lookups().outingToDos(it.placeId, includeSensitive = false) }

    private suspend fun current(): OutingState? {
        val s = store.state.value?.takeIf { on() && !it.hidden && OutingRules.lasts(it, clock.now(), zone()) } ?: return null
        return s.takeIf { mayTell(db(), it.noteId) }
    }

    /** "Not now": nothing more on this outing. */
    fun notNow() {
        store.update { it?.copy(hidden = true) }
        Dbg.event(DbgComponent.OUTING, DbgCode.DISMISSED)
    }

    /** After a restore, and with "Delete everything" when that is built. */
    fun forget() = store.update { null }

    companion object {
        /** The note is there, is not Private and names nothing Private. */
        internal suspend fun mayTell(db: StashDatabase, captureId: String): Boolean {
            val c = db.captures().get(captureId)?.takeIf { it.deletedAt == null && !it.sensitive } ?: return false
            val rule = PrivateRule.load(db)
            return db.records().forCapture(c.id).none { r ->
                r.deletedAt == null && rule.names(r, db.tasks().get(r.id), db.whereabouts().get(r.id))
            }
        }
    }
}
