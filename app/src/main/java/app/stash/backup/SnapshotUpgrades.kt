package app.stash.backup

import app.stash.data.Row

/** The tables of a backup as they stand in the file, before they are checked: table name to rows. */
typealias RawTables = Map<String, List<Row>>

/**
 * Brings the tables of an older backup up to this database version (docs/cards/10 B6), one step per version, like the
 * migrations. **Every new database version adds its step here** (a test fails without it): `5 to { tables -> ... }`
 * turns version-5 rows into version-6 rows: rename or remove columns and tables, translate changed enum names, fill in
 * a new column that has no default. Values are String, Long, Double or null. What comes out is checked in full by
 * [SnapshotReader], so a step need not check anything. A column that has a default or may be null, and a new table,
 * need no work, only `same`.
 */
object SnapshotUpgrades {
    /** The oldest version with the present tables. No backup was ever made before version 5. */
    const val FIRST = 2

    private val same: (RawTables) -> RawTables = { it }

    /** From version N (the key) to N + 1. */
    val STEPS: Map<Int, (RawTables) -> RawTables> = mapOf(
        2 to same, // attachment came
        3 to same, // transcription and two capture columns came
        4 to same, // answer_trace came; it is not backed up
        5 to same, // columns on record, task, subject and capture came, each null or with a default; so did record_thing
    )

    fun run(tables: RawTables, from: Int, to: Int, steps: Map<Int, (RawTables) -> RawTables>): RawTables =
        (from until to).fold(tables) { t, v -> steps.getValue(v)(t) }
}
