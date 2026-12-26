# 45 · Database version 6: new kinds, topic, other words, links, reminder time

**Status: built 2026-12-23 and tested on the PC; not installed on the phone.** Step 2, slice 2 (see [44](44-filer-reply-shape.md) for the list). Design sections 4.1, 8.2. This is the widened card [32](32-categories-and-new-kinds.md) and replaces it: the `opinion` table, stance, `SubjectType.WORK` and the router shapes of card 32 are **not** built (the assistant answers those questions now; D61: no columns before their use).

| | |
| --- | --- |
| Size | Medium |
| Suggested builder | Opus (a migration over the owner's real notes) |
| Depends on | 44 |
| Needs the phone | For the install only, by the lead: safety copy first (`C:\jeffsource\stash-safety-45`), install over the top, counts before and after |
| Sends anything | No. Nothing fills the new columns yet except tests |

## Goal

The database and the extraction shape can hold what the filer returns. Every existing note reads exactly as before.

## Scope

### A. Kinds and the extraction shape, version 2

1. `RecordKind` gains `MUSING`, `OPINION`, `SOMEDAY` (card 32 called the last one `WISH`). Every `when` over `RecordKind` is updated on purpose, none through an `else`; list each in the hand-back. None of the three is a task: no nudge, digest line, expiry or count (unit test: nothing in `reminders/` or `domain/Nudge*`, `DigestPlanner`, `TaskRules` treats them as one). `toNoteKind()`: all three map as `IDEA` does.
2. `ExtractedRecord` gains `topic: String?`, `otherWords: List<String>`, `remind: Boolean?`, `link: ExtractedLink?` where `ExtractedLink(kind: LinkKind, to: String)` and `to` is a label, `R1` to `R10`. `ExtractionJson` writes and reads keys `topic`, `other_words`, `remind`, `link` (`{kind, to}`); absent means null or empty. `EXTRACTION_SCHEMA_VERSION = 2`. A version 1 object parses exactly as before.
3. `ExtractionChecks`: a topic not in `Topics` is dropped; `remind` on a kind other than `TASK` is dropped; a link whose label is not among the labels offered is dropped (the check takes the offered labels beside `taskLabels`). `BlankedRecords.settle` restores blanked numbers in nothing new: tags and other words never hold one (card 44).

### B. Storage

4. Columns (all on existing tables; no new table, so `Merge` and `BackupTables.BACKED_UP` do not change):

   | Column | Type | Holds |
   | --- | --- | --- |
   | `record.topic` | TEXT, null, indexed | a `Topics` key |
   | `record.other_words` | TEXT NOT NULL DEFAULT `'[]'` | JSON list |
   | `record.link_kind` | TEXT, null | `LinkKind`: `FINISHES`, `CORRECTS`, `ADDS_TO` |
   | `record.link_record_id` | TEXT, null | the earlier record it points at |
   | `record.link_state` | TEXT, null | `LinkState`: `APPLIED`, `ASKED`, `UNDONE`, `DECLINED`, `KEPT` (written by card 47) |
   | `task.remind` | INTEGER NOT NULL DEFAULT 0 | he asked to be reminded |
   | `task.remind_at` | INTEGER, null | the time he said, UTC milliseconds. Nothing schedules from it until step 3 |

   `LinkKind` and `LinkState` go in `Enums.kt` and in `BackupTables.ENUMS` (with the three new kinds, which come from the enum by themselves). `RevisionKind` gains `LINK_APPLIED`, `LINK_UNDONE`, `LINK_ANSWERED`, `LINK_KEPT`.
5. `Migrations.V5_TO_V6`: seven `ALTER TABLE … ADD COLUMN` and one `CREATE INDEX`, copied from the exported `6.json` (a test checks they are identical, as for versions 4 and 5). `MIGRATION_5_6` joins `ALL`; `StashDatabase` version 6. No existing row is rewritten.
6. **Backup (card 10).** `SnapshotUpgrades.STEPS` gains `5 to same`: every new column may be null or has a default, so a version 5 backup needs no rewriting. What then happens, each with a test:
   - A **version 5 backup restored into this build**: read, stepped to 6, checked against the version 6 columns; its records get no topic, `[]`, no link, `remind` 0. Counts match the file. Use the committed `test/resources/backup/v5.stashbak`; do not change the file.
   - A **version 6 backup restored into a version 5 build**: refused as "made by a newer version" (`Why.NEWER_VERSION`), as today. Nothing to build; say so in the hand-back.
   - A new backup holds the new columns (they are read from the table). The JSON export (`ExportModel`) gains `topic` and `other_words` on a record.
7. `Projector`: writes `topic`, `other_words`; `link_kind` and `link_record_id` from `ProjectionContext.related: Map<String, String>` (label to record id; empty for now, so no link is written; a label not in the map writes no link). For a `TASK` with `remind == true` writes `task.remind = 1`, and `remind_at` when the due expression has a `time`: the resolved day at that time in the capture's zone; a time with no day means the capture's day if still ahead of the capture's time, else the next day. `DateResolver` gains only that. `link_state` is left null.
8. `SearchDocs.recordBody` adds the other words and the topic's plain name, so the phone's own search finds "leash" by "dog lead" offline. `RecordRepository.replaceRecordsFor`, purge, `ConsistencyCheck` (a `link_record_id` that points at no record is reported, not fatal) and `tools/peek.py dump` know the new columns.
9. `NoteRow`/`NoteHit` (`ask/Lookups.kt`, `data/AskRepository.kt`) carry `topic`; `AskTools.search` honours its `topic` argument, which card 42 ignored. No new instruction text, no change to what a question sends beyond the topic word on an item (a code word, not the owner's).

## Out of scope

Anything that produces the new fields from a note (46), applies a link (47) or shows a list (48). Exact alarms (step 3).

## Acceptance checks

- **Unit, migration (`MigrationV6Test`, the pattern of `MigrationV5Test`):** a real version 5 file built from `5.json` and seeded as that test seeds it (placements, a reading, a Private pinned task with a nudge, pictures, a recording with two writings-out, a note in the bin, traces) opens at version 6; every pre-existing column of every table is identical cell for cell; the new columns hold null, `[]` and 0; search, pictures and the recording read back; the consistency check is clean; the statements equal `6.json`.
- **Unit:** JSON round trip of each new field; a version 1 `output_json` parses to the same records; each new check both ways; `remind_at` for "Thursday at 3", a time with no day before and after the capture's time, and across a zone.
- **Unit:** a fake extractor returning a musing with topic and other words, and a reminder: rows, index text (the other word finds it), no nudge for the musing, the reminder nudged as a task is today.
- **Unit, backup:** the three cases in item 6; `BackupModelTest`'s "a new version needs a step" passes; a round trip of a version 6 snapshot keeps the new columns.
- **Scorecard:** `:app:understandingGate` passes with no bar lowered.
- **Phone (lead, later, one step at a time):** safety copy; `installDebug` over the top; the app opens; integrity ok; version 6; the same note counts before and after. Log it.

## New wording (OWNER REVIEW)

None. Wherever a kind's name is drawn today, the three new kinds use "Musing", "Opinion", "Someday"; no record has them until card 49 is on.

## Risks

- This is the one card of step 2 that changes the owner's database. `ALTER TABLE … ADD COLUMN` rewrites no row, and a failed migration leaves version 5 untouched (Room runs it in one transaction).
- Room compares the default it reads from the file with the entity's: the two `NOT NULL DEFAULT` columns need `@ColumnInfo(defaultValue = …)` exactly as `transcribe_attempts` has.

## What was built, and what differs

*2026-12-23: card [51](51-kinds-and-events-storage.md) added seven columns, a table and two indexes to version 6 before it was installed, so "no new table" and the counts here describe this card alone.*

Built 2026-12-23. Tests: `MigrationV6Test`, `FiledFieldsTest`, two additions to `BackupModelTest`; the old migration tests now end at version 6 and share one seeded file (`OldDatabase`). No filer output reaches these columns yet.

- **`when` over `RecordKind`:** `RecordKind.toNoteKind()` and the missing-field check in `ExtractionChecks` now list every kind. Three places go by name and gained the new ones: `AskTools.KIND_NAMES`, `AnswerWriter.kindWord` and `BackupTables.ENUMS` (from the enum). Screens that print the kind's own name show "musing", "opinion", "someday" in lower case, like the others.
- **A link whose target goes away** (its note is purged or read again) is cleared by the same transaction, so the app itself leaves no loose link. A restore can still leave one, because `Merge` is unchanged; the consistency check reports it (`LINK_WITHOUT_RECORD`).
- **A record that fails an older check** becomes a plain reference as before, and so loses its topic, other words, reminder and link.
- **`remind_at`:** for a span ("this weekend at 9") it is the first day of the span. A day that cannot be worked out, "soon" and "someday" give null. A time already past today, when he named today, is kept as said.
- **A reminder with a time and no day** ("remind me at 3") gets `remind_at` but no due day, so today's reminders never nudge it. Something must handle that before card 49 is turned on. Handled 2026-12-25 with card 49: it is due on the day that time next comes.
- **`search`'s `topic` argument** works, but the tool description sent to the model does not offer it, nor the three new kinds (card 48 changes that). A note sent with a question names its topics as `topics`, only from the fixed list and only when it has one. `PRIVACY.md` does not list this yet; no note has a topic until card 49.
- **Backup:** a version 6 file is refused by a version 5 app as made by a newer version. Nothing was built for this.
