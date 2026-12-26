package app.stash.domain

import java.time.Instant
import java.time.ZoneId

/**
 * Card 59: the outing he is on, known from his own notes. Ids and times only, never words or names. [noteId] and [at] are
 * the newest note that says he is out; [placeId] is the place it names, if it names one. [news]: that note started the
 * outing or named a new place, so its Saved screen shows the card. [hidden]: he said "Not now" on this outing.
 */
data class OutingState(val noteId: String, val at: Long, val placeId: String?, val news: Boolean, val hidden: Boolean = false)

/** One item of a sorted note, as [OutingRules.signOf] needs it. */
data class OutingItem(
    val toDo: Boolean,
    val placeId: String?,
    val placeText: String?,
    /** He named the place in this note; it was not worked out from another. */
    val placeSaid: Boolean,
    /** Null when the phone's rules sorted the note. */
    val saidNow: Boolean?,
)

/** When an outing starts, goes on and ends. Pure. */
object OutingRules {
    const val LASTS_MS = 3 * 3_600_000L

    /** What a note says about being out: the place, or none. */
    data class Sign(val placeId: String?)

    private val AT_OR_GOING = Regex(
        "\\b(?:i'm at|i am at|we're at|just got to|pulled in at|heading to|headed to|going to|on my way to|off to|stopping at|stopping by|leaving for)\\b",
    )
    private val OUT = Regex("\\b(?:running errands|heading out|on my way out|out and about)\\b")

    /** "When I'm heading out", "before heading out" speak of another time. */
    private val NOT_YET = Regex(
        "\\b(?:when|whenever|next time|before|after|until|if)\\s+(?:(?:i|we|you)\\s*(?:am|are|'m|'re)?\\s+)?(?:running errands|heading out|on my way out|out and about)\\b",
    )
    private val AT_HOME = setOf("home", "house", "place")

    private fun isHome(place: String?) =
        place != null && place.lowercase().replace(Regex("^(?:at\\s+)?(?:my|our|the)\\s+"), "").trim() in AT_HOME

    /** Null when the note does not say that he is out. The caller has left Private notes out. */
    fun signOf(words: String, items: List<OutingItem>): Sign? {
        // An errand to-do speaks of an outing to come: its phrase is no sign of one now.
        val said = Outing.without(words.replace('\u2019', '\'')).lowercase()
        val places = items.filter { it.placeSaid && it.placeId != null && !Outing.isAny(it.placeText) && !isHome(it.placeText) }
        val here = places.firstOrNull { !it.toDo && (it.saidNow ?: AT_OR_GOING.containsMatchIn(said)) }
        if (here != null) return Sign(here.placeId)
        return if (places.isEmpty() && OUT.containsMatchIn(NOT_YET.replace(said, " "))) Sign(null) else null
    }

    /** Three hours after its newest note, and never past midnight. */
    fun lasts(s: OutingState, now: Long, zone: ZoneId): Boolean {
        fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        return now >= s.at && now < s.at + LASTS_MS && day(now) == day(s.at)
    }

    /** The outing after a note made at [at] was sorted. [sign] is null when the note does not say he is out. */
    fun after(old: OutingState?, noteId: String, at: Long, sign: Sign?, zone: ZoneId): OutingState? = when {
        // The same note sorted again: by the model after the phone's rules, or after a word was corrected.
        old?.noteId == noteId -> sign?.let { old.copy(placeId = it.placeId, news = old.news || newPlace(old, it)) }
        sign == null -> old
        // An older note, sorted late, says nothing about where he is now.
        old != null && at < old.at -> old
        old != null && lasts(old, at, zone) -> OutingState(noteId, at, sign.placeId, news = newPlace(old, sign), hidden = old.hidden)
        else -> OutingState(noteId, at, sign.placeId, news = true)
    }

    private fun newPlace(old: OutingState, sign: Sign) = sign.placeId != null && sign.placeId != old.placeId
}
