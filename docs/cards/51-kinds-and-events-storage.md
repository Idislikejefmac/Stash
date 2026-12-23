# 51 · Kinds and events: the lists and the storage

**Status: built 2026-12-23, audited and corrected the same day (last section); tested on the PC only; not installed.** First card of [KINDS_DESIGN.md](../KINDS_DESIGN.md) (accepted, D103). The order of cards 51 to 54b, with the measurement and the install between them, is its section 13.

| | |
| --- | --- |
| Size | Medium |
| Suggested builder | Opus (a migration over the owner's real notes); audited as card 45 was |
| Depends on | 45, 47 |
| Needs the phone | No. The install comes later (design section 13, step 5) |
| Sends anything | No. Nothing fills the new columns yet except tests |

## Goal

The database can hold what a name is, what was done, on which day, and every thing an item names. Every existing note reads exactly as before.

## Scope

1. **Lists** (design section 2): `NameKind` (28, with the one parent `STORE`) and `Act` (5). Stored by name.
2. **Storage** (design section 3): seven columns (the seventh, `record.said_now`, after the audit), the table `record_thing`, two indexes, **put into version 6 in place**. Version 6 has never been installed; once it is on any phone or emulator it is frozen.
3. **Filing, filing again, the bin, the purge**: a record's thing rows are written, replaced and deleted with it, in the same transaction. A purge also removes a name that only those rows used.
4. **Backup**: `record_thing` in `BACKED_UP` and in `Merge`; the new enum columns in `ENUMS`; the step from 5 stays `same`.
5. **Consistency check** reports a thing row with no record. `tools/peek.py` prints the new record columns.

## Out of scope

Filling anything (52); reading any of it for an answer or a screen (53); taking a fresh position (54a).

## Acceptance checks

- Migration from a real version 5 file: every old cell identical; the new columns null or `[]`; the statements equal `6.json`.
- The committed version 5 backup restores; a round trip keeps every new column and thing row; restoring twice changes nothing.
- Merge: things come from the side whose record is newer; none left behind after a re-read; a purged note's things and names stay gone; two ids for one name.
- All existing tests.

## New wording (OWNER REVIEW)

None.

## What was built, and what differs

Built 2026-12-23. 1337 unit tests, 0 failed, 2 skipped. The scorecard gate was not run: no search or understanding code changed.

| Part | Where |
| --- | --- |
| Lists | `domain/NameKind.kt`; `Act`, `PlaceFrom`, `KindsBy` in `data/Enums.kt` |
| Tables, migration | `data/Entities.kt`, `data/Migrations.kt` (`V5_TO_V6`, 18 statements), `6.json` |
| Things of a record | `RecordBundle.things` (subject ids, in the order said), `RecordThingDao`, `data/Repositories.kt` |
| Backup | `data/BackupTables.kt`, `backup/Merge.kt` |

Tests added: `KindsStorageTest` (8); six in `BackupModelTest`. Changed for the new columns: `MigrationV6Test`, `MigrationTest`, `MigrationV4Test`, `OldDatabase`, and `Phone.fill` with two tests in `BackupModelTest`. Removed: none.

- **A key of two columns.** Every backed-up table had one key column. `BackupTables.keyOf` and `whereKey` now also handle two; nothing changes for the others.
- **`record_thing` has no `updated_at`.** On a restore a record's things all come from the side its row came from. So **anything that changes a record's things must stamp the record as well** (cards 52 and 53: the correction rule and its undo, and a correction by the owner).
- **Two ids for one name on a restore** (not in the design): what the owner set goes before what the model set, and that before nothing. "No kinds" set by the owner counts as set.
- **Forgiving read:** a kind this app does not know, or text that is not a list, is read as no kind. An unknown `act`, `place_from` or `kinds_by` in a backup is refused, as for every enum.
- **Not yet covered:** the rule that hides a note naming a Private subject (`AskRepository.rows`, `tasks`) does not look at thing rows. Card 52 must add that before it writes any.

## After the audit (2026-12-23)

Version 6 was changed in place again; it has still never been installed. 1342 unit tests, 0 failed, 2 skipped. Each fault had a failing test first.

- **A purge left names behind** (older than this card). It looked only at a record's subject, its place and its things. Now also at the item and person of a placement or loan, the place of a to-do and the name on a reading. A name used anywhere else stays, and so does one that another name was merged into.
- **A thing row whose name does not exist** is reported (`THING_WITHOUT_NAME`, by record id), and a restore leaves such a row out.
- **Kinds on a restore:** the owner-first rule now also covers a name with the same id on both sides, whichever row is newer. The rest of the row still comes from the newer side.
- **`record.said_now`** (INTEGER, null, no index): the filer's `now`. Null means not filed with instruction `f2`; else 0 or 1. Card 52 writes it, so that card 54b can guess places for notes filed before it. Nothing writes it yet.
- **Test added, no fault found:** a version 5 backup restored over notes that already have things leaves them as they were.
- **Not done: a one-time removal of names already left behind on a version 5 phone.** It cannot be made certain. A name nothing uses looks the same whether a purge left it or it was kept on purpose (`Merge.dropUnusedNames` keeps such names for that reason), and the code before the first commit cannot be checked for other ways of making names. It would also change behaviour: an unused Private name still keeps its word from being sent (`privateNames`), and new notes are still matched to unused names. So a name left by an earlier purge stays until a later note uses it and is itself purged.
