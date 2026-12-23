package app.stash.domain

import org.json.JSONArray
import org.json.JSONException

/**
 * What a name is (docs/KINDS_DESIGN.md section 2, card 51). A name holds up to [MAX] of them, the main one first, stored
 * by name as a JSON list in `subject.kinds`. An empty list means "not known": there is no "other". The list can grow
 * without touching a note; never rename or remove a value. `RecordKind` is something else (to-do, idea ...).
 */
enum class NameKind(val of: Of, val parent: NameKind? = null) {
    STORE(Of.PLACE),
    GROCERY_STORE(Of.PLACE, STORE),
    HARDWARE_STORE(Of.PLACE, STORE),
    PHARMACY(Of.PLACE, STORE),
    CLOTHING_STORE(Of.PLACE, STORE),
    ELECTRONICS_STORE(Of.PLACE, STORE),
    /** Department, warehouse and everything shops, online too. */
    GENERAL_STORE(Of.PLACE, STORE),
    PET_STORE(Of.PLACE, STORE),
    /** Cafes, bars and takeaway too. */
    RESTAURANT(Of.PLACE),
    GAS_STATION(Of.PLACE),
    MEDICAL(Of.PLACE),
    /** Bank, post office, garage, gym. */
    SERVICE(Of.PLACE),
    /** Hotel, airport, station. */
    TRAVEL(Of.PLACE),
    OUTDOORS(Of.PLACE),
    TOWN_OR_REGION(Of.PLACE),
    HOME_OR_WORK(Of.PLACE),

    FOOD(Of.THING),
    DRINK(Of.THING),
    MEDICINE(Of.THING),
    HOUSEHOLD(Of.THING),
    TOOL(Of.THING),
    CLOTHING(Of.THING),
    ELECTRONICS(Of.THING),
    DOCUMENT(Of.THING),
    VEHICLE(Of.THING),
    FURNITURE_OR_APPLIANCE(Of.THING),
    PLANT_OR_GARDEN(Of.THING),
    MEDIA(Of.THING),
    ;

    enum class Of { PLACE, THING }

    /** This kind and those under it: a question about a store counts every sort of store. */
    fun withChildren(): Set<NameKind> = entries.filterTo(linkedSetOf(this)) { it.parent == this }

    /** How a reply of the filer writes it (card 52). */
    val replyName: String get() = name.lowercase()

    companion object {
        const val MAX = 3

        /** Kinds as a reply writes them. One this app does not know is left out. */
        fun ofReply(names: List<String>): List<NameKind> =
            names.mapNotNull { n -> entries.firstOrNull { it.replyName.equals(n.trim(), true) } }

        /** The stored form: no repeats, at most [MAX], the order kept. */
        fun toJson(kinds: List<NameKind>): String = JSONArray(kinds.distinct().take(MAX).map { it.name }).toString()

        /** Reads the stored form. A value this app does not know is left out, and text that is not a list is no kinds. */
        fun fromJson(json: String?): List<NameKind> = try {
            val a = JSONArray(json ?: "[]")
            (0 until a.length()).mapNotNull { i -> entries.firstOrNull { it.name == a.opt(i) } }.distinct().take(MAX)
        } catch (e: JSONException) {
            emptyList()
        }
    }
}
