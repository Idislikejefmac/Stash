package app.stash.domain

/** Every sentence of card 53c's Names screen. */
object NamesWords {
    // OWNER REVIEW (card 53c)
    const val TITLE = "Names"
    // OWNER REVIEW (card 53c)
    const val PLACES = "Places"
    // OWNER REVIEW (card 53c)
    const val THINGS = "Things"
    // OWNER REVIEW (card 53c)
    const val NO_KIND = "No kind yet"
    // OWNER REVIEW (card 53c)
    const val BY_MODEL = "set by the model"
    // OWNER REVIEW (card 53c)
    const val BY_OWNER = "set by you"
    // OWNER REVIEW (card 53c)
    const val SAME_AS = "Same as\u2026"
    // OWNER REVIEW (card 53c)
    const val WHICH = "Which name is this the same as?"
    // OWNER REVIEW (card 53c)
    const val YES = "Yes, the same"
    // OWNER REVIEW (card 53c)
    const val CANCEL = "Cancel"
    // OWNER REVIEW (card 53c)
    const val UNDO = "Undo"
    // OWNER REVIEW (card 53c)
    const val SEPARATE = "Separate"
    // OWNER REVIEW (card 53c)
    const val SEPARATED = "Separated."
    // OWNER REVIEW (card 53c)
    const val SAME = "Same"
    // OWNER REVIEW (card 53c)
    const val DIFFERENT = "Different"
    // OWNER REVIEW (card 53c)
    const val CHANGE = "Change"

    // OWNER REVIEW (card 53c), added wording
    const val BACK = "Back"
    // OWNER REVIEW (card 53c), added wording
    const val NONE_YET = "No names yet."
    // OWNER REVIEW (card 53c), added wording
    const val NO_OTHER = "No other names."

    // OWNER REVIEW (card 53c)
    fun question(name: String) = "What is $name? Tick up to three."

    // OWNER REVIEW (card 53c); "thing" for a thing is added wording
    fun same(name: String, kept: String, place: Boolean) =
        "Count \"$name\" and \"$kept\" as the same ${if (place) "place" else "thing"}? Your notes keep the words you said."

    // OWNER REVIEW (card 53c)
    fun joined(kept: String) = "Joined with $kept."

    // OWNER REVIEW (card 53c)
    fun alsoSaid(name: String) = "Also said as: $name"

    // OWNER REVIEW (card 53c)
    fun lookAlikes(names: Int) = "$names names look alike. Check"

    // OWNER REVIEW (card 53c)
    fun pair(a: String, b: String) = "\"$a\" and \"$b\""

    // OWNER REVIEW (card 53c)
    fun kind(k: NameKind): String = when (k) {
        NameKind.STORE -> "Store"
        NameKind.GROCERY_STORE -> "Grocery store"
        NameKind.HARDWARE_STORE -> "Hardware store"
        NameKind.PHARMACY -> "Pharmacy"
        NameKind.CLOTHING_STORE -> "Clothing store"
        NameKind.ELECTRONICS_STORE -> "Electronics store"
        NameKind.GENERAL_STORE -> "General store"
        NameKind.PET_STORE -> "Pet store"
        NameKind.RESTAURANT -> "Restaurant or cafe"
        NameKind.GAS_STATION -> "Gas station"
        NameKind.MEDICAL -> "Doctor or clinic"
        NameKind.SERVICE -> "Service (bank, post office, garage, gym)"
        NameKind.TRAVEL -> "Travel (hotel, airport, station)"
        NameKind.OUTDOORS -> "Outdoors"
        NameKind.TOWN_OR_REGION -> "Town or region"
        NameKind.HOME_OR_WORK -> "Home or work"
        NameKind.FOOD -> "Food"
        NameKind.DRINK -> "Drink"
        NameKind.MEDICINE -> "Medicine"
        NameKind.HOUSEHOLD -> "Household"
        NameKind.TOOL -> "Tool"
        NameKind.CLOTHING -> "Clothing"
        NameKind.ELECTRONICS -> "Electronics"
        NameKind.DOCUMENT -> "Document"
        NameKind.VEHICLE -> "Vehicle"
        NameKind.FURNITURE_OR_APPLIANCE -> "Furniture or appliance"
        NameKind.PLANT_OR_GARDEN -> "Plant or garden"
        NameKind.MEDIA -> "Book, film or music"
    }
}
