# 56b · "At seven thirty" with no day means the day of the note

**Status: written 2026-12-25, built on the PC 2026-12-26 (see the end), not installed.** A fix beside card [56](56-date-to-come.md) (the lead's question (b), 2026-12-25). Seen while writing card 58's data (`s21`, question `w17`).

**Buildable tonight on the PC with nothing sent: yes.** **Needs from the owner:** nothing (no new sentence).

| | |
| --- | --- |
| Size | Small |
| Suggested builder | Sonnet |
| Depends on | 52, 56 |
| Needs the phone | No |
| Sends anything | No |

## The fault (certain from the code; card 58's first run agrees: `w17` went to search)

A filed item that happened, whose `when` holds a time of day and nothing else (`said` "at seven thirty", `time` "07:30"; no named day, weekday, count, month or year):

- `DateResolver.looseDay` gives null and `resolveHappened` gives null, so `resolveDay` gives null.
- `Projector` (`domain/Projector.kt`, lines 109, 146 and 158) therefore stores `happened_on` null and `day` null. Line 158 uses the note's day only when `when` is absent altogether.
- `Walks.firm` needs a day, so the item never heads an answer. "How long ago did I take the allergy pill?" gets an older note, or the pill note only as "This note gives no clear day:".

The same happens when the model gives "this morning" as `said` with no `named`.

## Scope

`domain/DateResolver.kt` and `domain/Projector.kt`.

1. New `DateResolver.sameDay(expr, noteAt, zone): Boolean`. True when all of these hold:
   - no day part: `named`, `weekday`, `which`, `n`, `unit`, `month`, `day` and `year` are all absent;
   - `said` holds none of: last, yesterday, ago, before, earlier this week, a weekday name, a month name, week, month, year (so "at eleven last night" stays without a day);
   - either `time` is set and is not later than the note's own time of day, or `time` is absent and `said` is one of: this morning, this afternoon, this evening, earlier today, today, earlier, just now.
2. `Projector`: for an item that is not a to-do, when `sameDay` is true, the happened day is the note's day: `happened_on` and `day` both. A measurement's `measured_at` follows as it does for any happened day. Nothing else changes: "ages ago" still has no day, and a to-do's `when` is its due date as before.
3. `said_now` is untouched (false, since he said when).

## Out of scope

Telling the model that "this morning" is `named` today (card 52b, with the instruction). The time itself is not stored on the record (no column; not needed for "when did I last").

## Acceptance checks

The failing test, to be written first and seen to fail: `FilerFillsTest`, new `aTimeWithNoDayIsTheNotesDay`:

- a note saved on Wednesday 11 November 2026 at 09:00, "Took the allergy pill at seven thirty", one happened item, act `took`, thing "allergy pill", `when` = `DateExpr("at seven thirty", time = "07:30")`, `now` false. Today: `record.day` is null. Wanted: `record.day` and `happened_on` are 11 November.
- the same note saved at 06:00: no day (the time is later than the note).
- `DateExpr("at eleven last night", time = "23:00")`: no day.
- `DateExpr("this morning")`: the note's day. `DateExpr("ages ago")`: no day.

`DateTest`: `sameDay` for each row above and each word of the lists.

`WalksTest`: with the first note filed, "How long ago did I take the allergy pill?" is answered with that note and "Wednesday 11 November", with no "you said" part and no doubt line.

Card 58: `w17` is then answered by the walk; raise its floor if the first run was made before this fix.

Both gates: no bar moves. The saved filing recording replays (no request changes); marks under it may rise, never fall.

## Risks

- A twelve-hour time the model wrote in the wrong half of the day ("19:30" for a morning pill said at 09:00) is later than the note and gets no day: the old behaviour, a doubt line rather than a wrong day.

## What was built, and what differs

Built 2026-12-26, as scoped: `DateResolver.sameDay` and three lines in `Projector`. PC only, nothing sent.

- The listed words are matched as whole words, with their plurals; "weekend" counts as "week". "May" and "March" count as month names, so "this may be seven" gets no day. A `time` not written as `HH:MM` gives no day.
- The `WalksTest` case stores the record as the projector now leaves it (it passes without the fix too); the same question is also asked end to end in `FilerFillsTest.aTimeWithNoDayIsTheNotesDay`, which failed first.
- Results: unit 1530 run, 0 failed, 2 skipped; both gates unchanged; filed replay "0 requests not recorded". Spoken group: `w17` B to A (A 11 to 12, B 3 to 2); floor A raised 11 to 12.
