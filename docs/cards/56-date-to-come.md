# 56 · A date still to come is not last year

**Status: written and built on the PC 2026-12-25 (see the end), not installed.** From [DESIGN_AUDIT_2026-12-25.md](../DESIGN_AUDIT_2026-12-25.md), finding F3. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

| | |
| --- | --- |
| Size | Small |
| Suggested builder | Sonnet |
| Depends on | Nothing |
| Needs the phone | No |
| Sends anything | No |

## Goal

When a note names a month and day with no year, and the coming such date is nearer than the past one, the note gets no day. Today "got flowers for March the 9th", said on 20 February, is stored as 9 March of the year before.

## The fault

`DateResolver.resolveHappened` (`domain/DateResolver.kt`) answers a month and day with `dayOfYear(..., future = false)`: the latest such date not after today. `Projector.project` stores that as `record.happened_on` (line 109), and `resolveDay` passes it on as `record.day` (line 158), which orders the walks of card 53.

## Scope

1. **A second resolver for notes**, beside `resolveHappened` (name it as you see fit, for example `resolveHappenedInNote(expr, today)`). It is `resolveHappened` except for a month and day:
   - No year said: `past` is the latest such date on or before `today`, `next` the earliest after it. If `next` is nearer to `today` than `past` is, the result is null. Otherwise `past`. Equal distances give `past`.
   - A year said: that date, or null when it is after `today`.
2. **`Projector.project` uses it** for `happened` (line 109), so for the phone's rules and the model's items alike. `resolveDay` uses it in place of `resolveHappened`. Nothing else in `resolveDay` or `looseDay` changes.
3. **`resolveHappened` itself does not change.** `QuestionDates.parse` (`ask/Router.kt`) uses it for questions, where "on November 13" asked on 11 November does mean last year's.
4. **What follows, and is wanted:** `happened_on` and `day` are null; `happened_text` still holds his words; a reading in such a note is timed by the note (`measuredAt` falls back to `capture.createdAt`); the walks call the item "This note gives no clear day:". No stored row is rewritten: a row already on the phone keeps its date until its note is filed again.

| Note made on | He said | Questions (`resolveHappened`, unchanged) | Notes: `happened_on` | Notes: `day` (`resolveDay`) |
| --- | --- | --- | --- | --- |
| Wed 2026-11-11 | November 9 | 2026-11-09 | 2026-11-09 | 2026-11-09 |
| 2026-11-11 | November 11 | 2026-11-11 | 2026-11-11 | 2026-11-11 |
| 2026-11-11 | November 13 | 2025-11-13 | null | null |
| 2026-11-11 | January 5 (310 days back, 55 ahead) | 2026-01-05 | null | null |
| 2026-11-11 | June 1 (163 back, 202 ahead) | 2026-06-01 | 2026-06-01 | 2026-06-01 |
| 2026-12-28 | January 3 | 2026-01-03 | null | null |
| 2027-01-03 | December 28 | 2026-12-28 | 2026-12-28 | 2026-12-28 |
| 2027-01-01 | December 31 | 2026-12-31 | 2026-12-31 | 2026-12-31 |
| 2026-06-15 | December 14 (183 back, 182 ahead) | 2025-12-14 | null | null |
| 2026-06-15 | December 16 (181 back, 184 ahead) | 2025-12-16 | 2025-12-16 | 2025-12-16 |
| 2026-11-11 | June 1 2020 | 2020-06-01 | 2020-06-01 | 2020-06-01 |
| 2026-11-11 | 5 May 2030 | 2030-05-05 | null (was 2030-05-05) | null (as now) |
| 2026-11-11 | February 29 (2024 is 986 back, 2028 is 475 ahead) | 2024-02-29 | null | null |
| 2026-11-11 | February 30 | null | null | null |

## Out of scope

A bare weekday ("Friday"), a bare day of the month ("the 17th"), a month alone ("in December"): each can also point at a coming day, but the error is days or weeks, or is already told in his words, and "I saw her Friday" is usually the past one. The filer's instruction (a time that belongs to something else in the sentence) is card 52b. `resolveDue`, `remindAt`. Rewriting stored rows.

## Acceptance checks

- `DateTest` (class `DateResolverTest`): a new test with every row of the table for the notes resolver. `happenedOnAMonthAndDayIsTheMostRecentPastOne` stays as it is and passes (the questions column). `theDayOfAPastThingIsTheFirstOfALooseSpanAndNeverToCome` gains the `day` column's month-and-day rows; its existing rows do not change.
- `ProjectorTest.loanFillsWhereaboutsAndTheSaidDate` ("... on January fifth", today 2026-11-11) **changes**: `happenedOn` is now null, because January 5 is 55 days ahead and 310 back; `saidDateText` is still "January fifth". Add its twin with "on November fifth", giving 2026-11-05. Check `ExtractionLogicTest` (it builds a `DateExpr("Jan 5")`) and say in the card whether anything there changed.
- `ProjectorTest`, new: an item from the model (`now = false`) with a month and day two days ahead has `day` and `happenedOn` null and `happenedText` kept; the same with a date two days back has both set.
- `AskRouterTest`, new or existing: "what did I say on November 13", asked on 2026-11-11, is still 13 November 2025.
- All unit tests; `:app:understandingGate`, totals not lower, W and I at 0.
- **The saved filing recording must still replay:** `:app:understandingGate -Pfiled=app/src/test/resources/filer/scorecard-replies-20261225.json` with no `recording` line among the failures (171 of 171 requests found) and totals not lower. A filing request carries the day each related note was made, not `happened_on`, so it should not move; but related notes are picked by the phone's search, which reads `happenedOn` for a date said in a note. **If any request no longer replays, stop and report. Do not change search, `Lookups.matching` or the recording to make it pass.** A failing gate prints question ids, held-out ones included: read the totals only.

## New wording (OWNER REVIEW)

None.

## Risks

- A past thing told with a month and day more than half a year back and no year ("I lent it on January fifth", said in November) loses its date. His words are kept and shown. The alternative, a fixed window ahead (say 60 days), would lose the same example; a year off was judged worse than no date.
- A coming date more than half a year ahead is still put in the past. Rare, and no worse than today.

## What was built, and what differs

Built 2026-12-25. `DateResolver.resolveHappenedInNote` (`domain/DateResolver.kt`), used by `Projector.project` for `happened` and by `resolveDay`. `resolveHappened` and `QuestionDates.parse` are as before. Nothing differs from the card.

Tests: `DateTest` has a new test with every row of the table, and the `resolveDay` test checks the same rows; `AskRouterTest` has the November 13 question; `ProjectorTest` has the two new tests, and `loanFillsWhereaboutsAndTheSaidDate` now expects no day. `ExtractionLogicTest` needed no change: its `DateExpr("Jan 5")` only goes to JSON and back.

1481 unit tests, 0 failed, 2 skipped. Gate, whole corpus: A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0. With the saved filing recording: A 44, B 39, C 6, N 5, P 7, M 11, W 0, I 0, 0 requests not recorded. Both as before.

**Changed by card [63](63-rehearsal-fixes-phone-side.md), 2026-12-26:** an item filed by the model whose month and day are still to come is now put on the note's day (`day`), not left with none; `happened_on` is still empty.
