# 52 · The filer fills kinds, acts, days and things

**Status: built 2026-12-23, tested on the PC only; not installed, not measured, nothing sent.** [KINDS_DESIGN.md](../KINDS_DESIGN.md) sections 5, 9 and 12.

| | |
| --- | --- |
| Size | Medium |
| Suggested builder | Opus |
| Depends on | 51, 46, 47 |
| Needs the phone | No |
| Needs an API key | No. **The builder sends nothing**; every reply in the tests is hand-written |

## Goal

A filed note stores what was done, the day, every thing it names and the kinds of its names. The filer stays unplugged (`FilerStaysOffTest` unchanged).

## Scope

1. **Reply shape** (`domain/Filing.kt`): `act`, `things` (`name`, `kinds`), `place_kinds`, `now`, as lists, fixed values and a yes/no, so card 46's limit of 16 two-type fields is untouched. On the wire a kind or act is its enum name in lower case. Instruction `f2`; the stored request file is renewed.
2. **Checks**: the table in section 5, each both ways. `ExtractedRecord` and `ExtractionJson` gain the same fields; older JSON reads as before.
3. **Storing** (`Projector`): `act`; `day` from `DateResolver` (what he said, else the note's day in its own zone; the first day of a loose span); things through `SubjectResolver` into `RecordBundle.things`; kinds by the rules under the table in section 5 (first given is kept, the owner's never changed, nothing from `sure: low`). A name that already exists needs an update path: the projector only creates names today.
4. **Private first.** Before any thing row is written, the rule that hides a note naming a Private subject covers thing rows, in `AskRepository`, `ChangesRepository` and what may be sent (card 51's last point).
5. **Related notes**: `RelatedPicker` gives up to three of its ten places to items of the last three hours. No more than ten are sent.
6. **Place from an earlier note**: an `adds_to` link and no place of its own copies the earlier place, `EARLIER_NOTE`; undone with the link.
7. **Correction rule**: an applied `corrects` link copies things and act when the new item names none, `CORRECTED`; undo puts both back. Stamp the record whenever its things change.
8. **`scoreFiler`** gets the invented sentences and the measures of section 10. **Written, not run.**

### Required by the audit of card 51 (2026-12-23)

9. **Private, test first.** Thing subjects join the Private test in `AskRepository.rows()` and `AskRepository.tasks()`. Write the failing tests before the code, and both before anything writes a thing row (item 4).
10. **Things named in a Private note** are created Private, as `Projector`'s `link` does for the other names (`subjects.resolve(name, type, capture.sensitive)`).
11. **`ReminderEngine.review`** leaves out a note marked Private but does not look at the names in it. A note that names a Private subject, things included, must be left out there too.
12. **One writer.** One repository function replaces a record's things and stamps the record, in one transaction. It is the only caller of `RecordThingDao.insert`: filing (`replaceRecordsFor`), the correction rule and its undo all go through it.
13. **Store `said_now`** on every record filed with `f2`: 1 when `now` is true and passes its check, else 0. Records from any other extractor keep null.

## Then, before any install: the measurement (lead)

Section 10, after telling the owner (a few cents). Its floors decide whether the shape stands. If it must change, it changes in version 6, before the install.

## Out of scope

Using `said_now` (54b is the first to). Answers and screens (53). The switch (49).

## Acceptance checks

- Unit: section 11's first bullet, without the walks: every check and storing rule both ways, said day against recorded day and across a zone, the carried-over place and its undo, the correction and its undo.
- Unit: hostile note text changes nothing outside its own note and never a kind the owner set; a note with a Private thing is neither shown nor sent; the request against its stored file.
- All existing tests; the scorecard gate.

## New wording (OWNER REVIEW)

None on screen. Instruction `f2` goes in the hand-back.

## Risks

- The service may refuse the larger shape; only a real request shows it. Fallback in section 12: plain strings, checked by code.
- Settled 2026-12-23: `now` has a column, `record.said_now` (card 51), so card 54b can guess for notes filed before it.

## What was built, and what differs

Built 2026-12-23. 1381 unit tests, 0 failed, 2 skipped; the scorecard gate passes with the same totals. The database is unchanged (version 6 as card 51 left it). `FilerStaysOffTest` is unchanged.

| Part | Where |
| --- | --- |
| Reply shape, checks | `domain/Filing.kt`, `domain/Extraction.kt`, `model/FilerScript.kt` (`f2`), `filer/request.json` |
| Storing | `domain/Projector.kt`, `SubjectResolver.giveKinds`, `DateResolver.resolveDay` |
| One writer of things | `RecordThings` in `data/Repositories.kt` |
| Carried place, correction, undo | `RecordLinks` (`carryPlace`, `takeUnsaid`, `putBack`) in `data/ChangesRepository.kt`, called by `FilingHook` |
| Private rule | `PrivateRule` in `data/AskRepository.kt`, also used by `ReminderEngine.review` |
| Measurement, not run | `eval/KindsScore.kt`, `filer/kinds.jsonl` (60 sentences), `:app:scoreFiler -Pset=kinds` |

Tests added: `PrivateThingsTest` (7, written first; all seen to fail), `FilerFillsTest`, and more in `FilingTest`, `FilerMappingTest`, `DateTest`, `FilerScoreTest`.

**Decided here, beyond the card**

- **No act is the fixed value `none`** in a reply, not a null, so the number of two-type fields stays 9 of 16.
- **The day is left empty when he said a time that is no past day** ("ages ago"). The note's own day would put an old purchase first in a "last bought" answer. A to-do's day is the day it was noted.
- **A correction also takes the earlier day** when it says no time: "No, that was Sprouts", said two days later, is not a purchase of that day. An act is taken only from an item of the same kind. What was taken is written as a revision (`LINK_COPIED`, a new value, no change to the tables), so that undo removes exactly that. Purging the corrected note removes it too.
- **A place is carried** only within three hours (D103), only from a place he said (never one that was itself carried), and neither to nor from a to-do.
- **A carried place is not shown, searched or offered as a place he said** (`NoteRow.place`, a reading's place) until card 53 can label it.
- **Readings** now follow the Private rule for things, and for the note's place, which was an older gap.
- **Things do not raise the "same as?" mark**: a shopping note names many.
- A filed item that fails a later check and becomes a plain fact keeps its time and `said_now` 0. A part of a filed note that the phone's own rules had to supply (a blanked number) has neither `day` nor `said_now`, since the model did not file it.

**Limits and open points**

- **A correction that names no place does not take the earlier one** ("No, it was turkey"), because "it wasn't Costco" would then keep Costco. That purchase is then under no shop. To settle before card 53.
- If the note a place was carried from is itself corrected, the carried place stays as it was (still marked as not said).
- **Not covered: the daily and due-today reminders** and the To handle list look only at whether the note is Private, not at the names in it (item 11 covers the review). Changing the reminders would stop some without the owner being told, so it is left to the lead.
- `scoreFiler` cannot count things the model named that were not said: the check removes them before anything is stored.
- Whether the service accepts the larger reply shape is known only from a real request. Its documentation (read 2026-12-23) allows everything used here.

**Measured 2026-12-24:** one floor missed (place, act or type wrong: 5 of 60, at most 1), and carried places mostly not made (4 of 6). Figures in `EXPERIMENT_LOG.md`. Card 49 stays off until it is met.

**Met 2026-12-25** (instruction f4, 72 sentences): every floor. Card 49 still waits on its wording and the scorecard with topics and kinds filled.
