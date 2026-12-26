package app.stash.domain

import app.stash.data.TaskItem

/** What is on his list for an outing: for the place he is at, by its name, and for any outing. Each in the order it is shown. */
data class OutingToDos(val place: String?, val atPlace: List<TaskItem>, val anyOuting: List<TaskItem>)

/** One to-do on the card. */
data class OutingLine(val recordId: String, val title: String)

/** [more] is "and 3 more", when there are more lines than are shown. */
data class OutingGroup(val heading: String, val lines: List<OutingLine>, val more: String?)

/** What the card of card 59 shows. */
sealed interface OutingCardView {
    data class ToDos(val groups: List<OutingGroup>) : OutingCardView

    /** A locked phone: a count and no title. */
    data class Locked(val line: String) : OutingCardView

    companion object {
        const val LINES = 5

        /** Null when there is nothing to list: no card. */
        fun of(toDos: OutingToDos?, locked: Boolean): OutingCardView? {
            if (toDos == null) return null
            val count = toDos.atPlace.size + toDos.anyOuting.size
            if (count == 0) return null
            if (locked) return Locked(OutingWords.locked(count))
            return ToDos(
                listOfNotNull(
                    toDos.place?.let { group(OutingWords.headingAt(it), toDos.atPlace) { i -> i.record.title } },
                    group(OutingWords.HEADING, toDos.anyOuting) { Outing.shown(it.record.title) },
                ),
            )
        }

        private fun group(heading: String, items: List<TaskItem>, title: (TaskItem) -> String): OutingGroup? {
            if (items.isEmpty()) return null
            val more = items.size - LINES
            return OutingGroup(heading, items.take(LINES).map { OutingLine(it.record.id, title(it)) }, if (more > 0) OutingWords.more(more) else null)
        }
    }
}
