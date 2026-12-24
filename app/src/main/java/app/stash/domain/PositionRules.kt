package app.stash.domain

import kotlin.math.abs

/**
 * Card 54a: a note carries where the phone was when it was made, or nothing. A position is [kept] if it was measured
 * close enough in time, however rough (owner, 2026-12-24); only a [usable] one, exact too, may ever be used to learn or
 * guess a place. Positions saved before the card have no `loc_at` and pass neither.
 */
object PositionRules {
    /** Measured no longer than this before or after the note. */
    const val MAX_AGE_MS = 120_000L

    /** Android's reported accuracy, in metres. Approximate location reports far more than this. */
    const val MAX_ACCURACY_M = 50.0

    /** How long one request for a fresh position may take. */
    const val WAIT_MS = 10_000L

    fun kept(locAt: Long?, noteAt: Long): Boolean = locAt != null && abs(noteAt - locAt) <= MAX_AGE_MS

    fun usable(locAt: Long?, accuracyM: Double?, noteAt: Long): Boolean =
        kept(locAt, noteAt) && accuracyM != null && accuracyM >= 0.0 && accuracyM <= MAX_ACCURACY_M

    /** Whether to show the explanation card and then ask Android for the precise position. Once only. */
    fun askForPrecise(switchOn: Boolean, fineGranted: Boolean, askedBefore: Boolean): Boolean =
        switchOn && !fineGranted && !askedBefore
}
