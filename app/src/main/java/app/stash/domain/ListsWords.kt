package app.stash.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Every word of the Lists screen (docs/cards/48, all OWNER REVIEW). Pure. */
object ListsWords {
    const val TITLE = "Lists"
    const val TO_DO = "To do"
    const val REMINDERS = "Reminders"
    const val IDEAS = "Ideas"
    const val MUSINGS = "Musings"
    const val SOMEDAY = "Someday"
    const val EMPTY = "Nothing here yet. Lists fill themselves from what you say."
    const val APPROXIMATE = "For now a reminder comes at about the right time, not to the minute."
    const val BACK = "Back"
    const val CLOSE = "Close"

    fun row(name: String, count: Int) = "$name ($count)"

    private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)
    private val DAY_AND_YEAR = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.US)
    private val TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    private fun day(d: LocalDate, today: LocalDate) = d.format(if (d.year == today.year) DAY else DAY_AND_YEAR)

    /** "3 days ago, Sun 8 Nov". */
    fun said(at: Long, now: Long, zone: ZoneId): String {
        val d = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        return "${Age.describe(at, now)}, ${day(d, Instant.ofEpochMilli(now).atZone(zone).toLocalDate())}"
    }

    /** "Sat 14 Nov at 3:00 PM"; null when no day was worked out. */
    fun comes(from: LocalDate?, until: LocalDate?, time: LocalTime?, now: Long, zone: ZoneId): String? {
        if (from == null) return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val days = day(from, today) + (until?.let { " to " + day(it, today) } ?: "")
        return days + (time?.let { " at " + it.format(TIME) } ?: "")
    }
}
