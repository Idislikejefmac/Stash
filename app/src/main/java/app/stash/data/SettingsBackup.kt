package app.stash.data

import android.content.SharedPreferences
import app.stash.domain.Capability

/**
 * Which of the owner's choices go into a backup (docs/cards/10 A1). A test fails if [Settings] writes a name that is on
 * neither list. The API key and the backup key are not here: they are in another file (`secrets`) that is never read for a backup.
 */
object SettingsBackup {
    enum class Kind { BOOLEAN, INT, LONG, TEXT }

    const val PRIVATE_WORDS = "always_private_words"
    private const val HOSTED = "hosted_enabled"

    /** Card 49: when filing was turned on, on this phone. */
    const val FILING_FROM = "model_filing_from"

    val BACKED_UP: Map<String, Kind> = buildMap {
        put(HOSTED, Kind.BOOLEAN)
        put("notification_enabled", Kind.BOOLEAN)
        put(PRIVATE_WORDS, Kind.TEXT)
        for (n in listOf("picture_size", "end_pause", "recording_quality", "locked_choice", "close_setting")) put(n, Kind.TEXT)
        for (n in listOf("recording_notice_shown", "phone_review_done")) put(n, Kind.BOOLEAN)
        for (n in listOf("life_undated", "life_place", "life_perishable", "life_dated")) put(n, Kind.INT)
        for (n in listOf("nudge_daily_on", "nudge_daily_paused", "nudge_weekly_on", "nudge_lock_first")) put(n, Kind.BOOLEAN)
        put("nudge_daily_resumed_at", Kind.LONG)
        for (n in listOf("nudge_daily_time", "nudge_afternoon_time", "nudge_weekly_day", "nudge_weekly_time", "nudge_quiet_start", "nudge_quiet_end")) put(n, Kind.INT)
        for (c in Capability.entries) if (c != Capability.HOSTED_MODEL && c != Capability.CAPTURE_NOTIFICATION) put("cap_" + c.name, Kind.BOOLEAN)
    }

    /** About this phone or this moment. */
    val NOT_BACKED_UP = setOf("seeded", "locked_mic_blocked", "nudge_paused_notice", "precise_location_asked", FILING_FROM)

    /** Only what the owner has changed is stored, so only that is here. */
    fun read(prefs: SharedPreferences): Map<String, Any> = prefs.all.mapNotNull { (k, v) ->
        when (BACKED_UP[k]) {
            Kind.BOOLEAN -> (v as? Boolean)?.let { k to it }
            Kind.INT -> (v as? Int)?.let { k to it.toLong() }
            Kind.LONG -> (v as? Long)?.let { k to it }
            Kind.TEXT -> (v as? String)?.let { k to it }
            null -> null
        }
    }.toMap()

    /**
     * Private words are always added to the ones here. The rest is taken only when [all] (a phone with no notes yet), and
     * even then the hosted model is never switched on: at most it is switched off. A name or a type that is not known is left out.
     */
    fun write(prefs: SharedPreferences, values: Map<String, Any>, all: Boolean) {
        val e = prefs.edit()
        (values[PRIVATE_WORDS] as? String)?.let { theirs ->
            val both = (prefs.getString(PRIVATE_WORDS, "").orEmpty().split('\n') + theirs.split('\n')).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            e.putString(PRIVATE_WORDS, both.joinToString("\n"))
        }
        if (all) for ((k, v) in values) {
            if (k == PRIVATE_WORDS || k == HOSTED && v != false) continue
            when (BACKED_UP[k]) {
                Kind.BOOLEAN -> if (v is Boolean) e.putBoolean(k, v)
                Kind.INT -> if (v is Long && v in Int.MIN_VALUE..Int.MAX_VALUE) e.putInt(k, v.toInt())
                Kind.LONG -> if (v is Long) e.putLong(k, v)
                Kind.TEXT -> if (v is String) e.putString(k, v)
                null -> Unit
            }
        }
        e.commit()
    }
}
