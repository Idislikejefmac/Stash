package app.stash.domain

/**
 * Card 23 item 4: the explanation card is shown at the point of use the first time a capability matters, with
 * "Turn on" and "Not now". "Turn on" is remembered for good; "Not now" for a month. Pure Kotlin.
 */
object FirstUse {
    const val TURN_ON = "Turn on"
    const val NOT_NOW = "Not now"

    /** "A month", as 30 days. */
    const val NOT_NOW_MS = 30L * 24 * 60 * 60 * 1000

    fun shouldShow(turnedOnAt: Long?, notNowAt: Long?, nowMs: Long): Boolean =
        turnedOnAt == null && (notNowAt == null || nowMs - notNowAt >= NOT_NOW_MS || nowMs < notNowAt)
}
