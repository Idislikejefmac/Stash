# 52 · The filer fills kinds, acts, days and things

**Status: written 2026-12-23, not built.** [KINDS_DESIGN.md](../KINDS_DESIGN.md) sections 5, 9 and 12.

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
