# 32 · Topics, opinions and wishes: the record shape, version 2, and the migration

**Status: accepted 2026-11-24, not built. The owner said yes (2026-11-24) to decision 5 in [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) (D85).** Design sections 2 and 4. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

| | |
| --- | --- |
| Size | Medium (two days) |
| Suggested builder | Opus (a migration over the owner's real notes) |
| Depends on | 27; 01, 03 (built) |
| Needs the phone | Yes: his notes must survive the migration (safety copy first; install over the top; never uninstall) |
| Needs an API key | No |

## Goal

The data can hold what the owner now says: what he thinks of something, what he wants to watch or read someday, and a topic on every record. Nothing fills these yet (cards 33 and 39 do); this card makes the shape, the storage, the checks and the look-ups, with every existing note unchanged.

## Scope

### A. The extraction shape, version 2 (`domain/Extraction.kt`)

1. `RecordKind` gains `OPINION` and `WISH`. Every `when` over `RecordKind` is updated deliberately; none may fall into an `else` by accident (list each in the hand-back).
2. `ExtractedRecord` gains `category: String?`, `stance: Stance?` (`LIKED`, `DISLIKED`, `MIXED`, `WANT`, `RECOMMENDED`), `sourcePerson: String?`, `reason: String?`, `corrects: Boolean?`.
3. `domain/Categories.kt`: the fixed list (`movie`, `tv`, `book`, `music`, `podcast`, `game`, `food_drink`, `place`, `product`, `shopping`, `home`, `car`, `health`, `weather`, `person`, `gift`, `money`, `work`, `schedule`, `pet`, `other`), each with its plain name for the screen. An unknown value read from JSON becomes null, never an error.
4. `ExtractionJson`: writes the new keys; reads them when present. A version 1 object parses exactly as before. `EXTRACTION_SCHEMA_VERSION = 2`.
5. `ExtractionChecks`: `opinion` or `wish` without a subject or a stance → downgraded to `reference`, `MISSING_FIELD`; a stance on any other kind is dropped; `reason` not found in the note's text is dropped (same test as the quote); `wish` with a due date becomes `task` (a date means he meant it).

### B. Storage, version 6 (`data/`)

6. `record.category` TEXT nullable, with an index. New table `opinion` (`record_id` primary key, `stance`, `source_person_text`, `source_person_subject_id`, `reason_text`, `done_at`, `done_how`, `done_by_record_id`, `created_at`, `updated_at`). `SubjectType.WORK`. `RevisionKind.CATEGORY_CHANGED`, `STANCE_CHANGED`, `WISH_DONE`, `WISH_REOPENED`.
7. `MIGRATION_5_6`: the `ALTER TABLE`, the `CREATE TABLE`, the index; statements copied from the committed `6.json` (a test checks they are identical, as for version 5). No existing row is rewritten.
8. `Projector`: writes `category`; for `OPINION` and `WISH` writes the `opinion` row and links the subject (type `WORK` for the media topics, `PLACE` for `place` and `food_drink` when the subject names a venue, otherwise `THING`) and the source person. `RecordWithParts` gains the `opinion` relation.
9. `SearchDocs.recordBody` adds the topic's plain name and the stance word ("liked", "want to") to the indexed text, so plain search already benefits.
10. Purge, export dump (`peek.py dump`) and the consistency check know the new table.

### C. Look-ups (`ask/Lookups.kt`, `data/AskRepository.kt`)

11. `NoteRow` and `NoteHit` carry `category`, `stance`, `sourcePerson`, `reason`, `done`.
12. `searchNotes` takes `category` and `stance` filters. New: `opinions(about?, category?, stance?)` and `wishes(category?, includeDone = false)`, each with `includeSensitive` and no default.
13. Router shapes, each to a typed look-up with a coded, quoted answer: "what did I think of X / did I like X / is X any good"; "what (shows|movies|books|music|podcasts|restaurants) do I like / don't I like"; "what do I want to (watch|read|listen to|try)"; "what should I watch (on P)"; "what was that (movie|book|show|band|podcast) I (said I should watch|wanted to…|was told about)"; "who recommended X", "what did P recommend". Empty result → the fallback (card 29's rule), never an assertion.
14. `AnswerWriter`: "**I Can See Everything.** You said: …"; for a recommendation, "Frank recommended it."; for a reason, the reason is part of the quote line, not restated.

## Out of scope

Filling the new fields from speech (cards 33, 39). Lists and the re-file sheet (cards 34, 35). Meaning vectors (card 37).

## Acceptance checks

- **Unit:** JSON round trip of every new field; a stored version 1 `output_json` from `5.json`-era data still parses to the same records.
- **Unit:** each new check, both ways.
- **Unit, migration:** a real version 5 file built from `5.json` (the pattern of `MigrationV5Test`: placements, a reading, a Private pinned task with a nudge, pictures, a recording with two writings-out, a note in the bin, traces): opened at version 6, all nineteen existing tables are identical cell for cell; `opinion` exists and is empty; search, pictures and the recording read back; the consistency check is clean.
- **Unit:** a fake extractor returning one `opinion` and one `wish`: rows, subject links, index text; the look-ups and the six new question shapes answer with quotes; Private ones are only counted.
- **Scorecard:** no bar falls (nothing fills the fields yet, so little rises).
- **Real phone:** safety copy; install over the top; `peek.py notes` before and after show the same notes and words; `peek.py dump` shows version 6 and an empty `opinion`. One step at a time; log it.

## Notes and risks

- This is the only card in the block before 37 that touches the owner's database. Take the copy first (`C:\jeffsource\stash-safety-32\`).
- Do not pre-create columns for later cards (D61).
