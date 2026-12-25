package app.stash.data

import app.stash.domain.FilingWords

/** Card 49 item 5: the notes saved but not yet filed by the model. Read only. */
object FilingWaiting {
    /** [from]: when filing was turned on. Null when nothing is waiting. */
    suspend fun line(db: StashDatabase, from: Long, atLimit: Boolean, online: Boolean): String? {
        val waiting = db.captures().toRead().filter {
            it.extractState == ExtractState.RETRY && !it.sensitive && it.createdAt >= from && it.text.isNotBlank()
        }
        if (waiting.isEmpty()) return null
        val errors = waiting.mapNotNull { c -> db.extractions().forCapture(c.id).lastOrNull { it.status == ExtractionStatus.FAILED }?.error }
        return FilingWords.waiting(waiting.size, FilingWords.why(atLimit, online, errors))
    }
}
