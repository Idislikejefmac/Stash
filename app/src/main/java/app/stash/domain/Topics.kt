package app.stash.domain

/** A topic a filed item may carry: [id] is what is sent and stored, [plainName] is for the screen (card 48). */
data class Topic(val id: String, val plainName: String)

/** The fixed list of topics (cards 32 and 44). Pure. */
object Topics {
    val ALL: List<Topic> = listOf(
        Topic("movie", "Movies"),
        Topic("tv", "TV"),
        Topic("book", "Books"),
        Topic("music", "Music"),
        Topic("podcast", "Podcasts"),
        Topic("game", "Games"),
        Topic("food_drink", "Food and drink"),
        Topic("place", "Places"),
        Topic("product", "Products"),
        Topic("shopping", "Shopping"),
        Topic("home", "Home"),
        Topic("car", "Car"),
        Topic("health", "Health"),
        Topic("weather", "Weather"),
        Topic("person", "People"),
        Topic("gift", "Gifts"),
        Topic("money", "Money"),
        Topic("work", "Work"),
        Topic("schedule", "Schedule"),
        Topic("pet", "Pets"),
        Topic("other", "Other"),
    )

    private val IDS = ALL.map { it.id }.toSet()

    /** What the screen calls the topic [id]; null when it is not one of [ALL]. */
    fun plainName(id: String?): String? = ALL.firstOrNull { it.id == id }?.plainName

    /**
     * What the search index calls the topic [id]. Nothing for "other": it is no topic of his, and the word would match
     * every question with "other" in it.
     */
    fun indexName(id: String?): String? = plainName(id).takeUnless { id == "other" }

    /** The topic's id, or null when [s] is not one of [ALL]. */
    fun orNull(s: String?): String? = s?.trim()?.lowercase()?.takeIf { it in IDS }
}
