package app.stash.ask

import app.stash.data.TaskItem
import app.stash.data.TaskState
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** The lists of card 48, in the order they are drawn. A list is a query ([Lookups.listOf]); there is no list table. */
enum class ListKind { TO_DO, REMINDERS, IDEAS, MUSINGS, SOMEDAY }

/** One row of a list. [task] is set for to-dos and reminders only: it is what card 05's actions work on. */
data class ListItem(
    val recordId: String,
    val captureId: String,
    val title: String,
    val quote: String,
    val capturedAt: Long,
    /** The time zone the note was made in, when it was kept. */
    val zone: String?,
    /** A `Topics` key. */
    val topic: String?,
    val task: TaskItem? = null,
) {
    fun zoneOr(fallback: ZoneId): ZoneId = zone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: fallback
}

/** When a reminder comes: the day it resolved to (the last one of a span, when it has one), and the time he said. */
data class ReminderWhen(val day: LocalDate?, val until: LocalDate?, val time: LocalTime?) {
    companion object {
        private fun date(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

        /**
         * [zone] is where the note was made. A time with no day now has its day as the due day too; an older row may have
         * it in `remind_at` alone, hence the fallback.
         */
        fun of(item: TaskItem, zone: ZoneId): ReminderWhen {
            val t = item.task
            val at = t.remindAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
            val from = date(t.dueFrom)
            val to = date(t.dueTo)
            val day = from ?: to ?: at?.toLocalDate()
            return ReminderWhen(day, to?.takeIf { it != day }, at?.toLocalTime())
        }
    }
}

/** Soonest first, no date last. A reminder put off counts from the day it comes back. */
object ReminderOrder {
    fun comparator(fallback: ZoneId): Comparator<ListItem> {
        fun whenOf(i: ListItem) = ReminderWhen.of(i.task!!, i.zoneOr(fallback))
        fun day(i: ListItem): String? {
            val t = i.task!!.task
            return t.snoozedUntil.takeIf { t.state == TaskState.SNOOZED } ?: whenOf(i).day?.toString()
        }
        return compareBy<ListItem, String?>(nullsLast(naturalOrder())) { day(it) }
            .thenBy(nullsLast(naturalOrder())) { whenOf(it).time }
            .thenByDescending { it.capturedAt }
    }
}
