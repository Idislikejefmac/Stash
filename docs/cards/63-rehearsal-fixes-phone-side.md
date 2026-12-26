# 63 · What the rehearsal asked for, the phone's side

**Status: written and built on the PC 2026-12-26 (see the end), not installed.** From the rehearsal on a copy of the real notes ([EXPERIMENT_LOG.md](../EXPERIMENT_LOG.md), 2026-12-26, "What a read-through of the rehearsal found"). The instruction's side of the same faults is card [52b](52b-instruction-f5-from-real-speech.md) part B.

**Needs from the owner:** nothing (no new sentence on screen, nothing sent). The instruction is untouched, so the saved recording still replays.

| | |
| --- | --- |
| Size | Medium |
| Builder | Sonnet, to the lead's design |
| Depends on | 50, 52, 56, 56b |
| Needs the phone | No |
| Sends anything | No |

## The faults, and the guard for each

The model proposes, code decides. Each guard is in the checks or the projector, so it holds whatever instruction the model was given.

### Days: a time still to come is not the day a thing happened

The model gave an item that happened the date of something else in the sentence: the day a parcel was due ("by Saturday") became the Saturday before, and a refund expected "sometime in January", said in December, became 1 January of the same year, eleven months back.

- `DateResolver.toCome(expr, today)`: what he said points at a time to come when it is said with "by", "before", "until", "within" or "next"; is tomorrow, next week, next weekend, the end of the month, soon or someday; is "in N days"; is this weekend said on a weekday; is a month and day whose coming date is nearer than its past one (card 56's rule); or is a month alone that starts within 45 days when the same month last ended more than 180 days ago. A bare weekday is still taken as the past one (card 56).
- `resolveHappenedInNote` and `resolveDay` give no day for such a time. In `Projector`, a filed item whose time is to come is put on **the note's day** (it was said that day), where card 56 left the day empty; `happened_on` stays empty and his words are kept.
- `sameDay` (card 56b) also takes "five minutes ago", "in a few minutes" and "an hour ago" as of the note's day. Those had no day at all.

Not caught: a weekday said of the present ("here on Sunday", said on a Saturday) is still read as the Sunday before. Nothing in the words tells the two apart.

### To-dos

- **A note of one word gives no to-do** (`FilingChecks`, code `ONE_WORD`): the item is kept as unsure.
- **A to-do first found in an old note whose life is already over is stopped at once** (`ExtractionRunner.firstFound`), by the rule the daily upkeep uses (`TaskRules.expiresOn`: 14 days after its date, 90 days with no date, 45 at a place). Before, it was stored open and quiet and waited for the next upkeep; an answer in between counted it. It can be brought back like any stopped to-do.

Left for the instruction (52b part B): what he was about to do ("I'm going to go pick up ...") filed as a to-do with no date lives its 90 days.

### Purchases: the note's shop on every purchase

When the items of a note that happened name exactly one place, a bought item with no place takes it, with its kinds (`FilingChecks`). "We are at ..." followed by three separate purchases gave three purchases at no shop.

Left for the instruction: one item for a shop visit, more than eight things, and "we have ..." said in a shop filed as a fact.

### The rehearsal's report

Each item shows the model's `now` mark; a to-do shows open or stopped. New totals: items with no day, items whose title is the note cut short, items with exactly eight things, purchases with no shop, and to-dos open, stopped at once and reminding.

## Out of scope

The instruction, the reply's shape, search, the phone's own rules, rows already stored.

## New wording (OWNER REVIEW)

None.

## What was built, and what differs

Built 2026-12-26 on the PC by a Sonnet agent to the lead's design; the lead read the diff, ran every test and both gates, built the debug app and replayed the rehearsal. Not installed. Nothing sent or spent.

- `DateResolver.toCome`, used by `resolveHappenedInNote`, `resolveDay` and `Projector`; `sameDay` takes minutes and an hour or so; `FilingChecks` has `ONE_WORD` and carries the note's one shop; `ExtractionRunner.firstFound` stops a to-do whose life is over (a new `lifetimes` parameter, passed from the settings through `ExtractionPipeline` and `EarlierSorting`).
- **Differs from card 56:** an item with a month and day still to come is now on the note's day, where card 56 left it with no day ("This note gives no clear day:"). `happened_on` is still empty and his words are kept.
- **Tests changed:** `ProjectorTest` (the month and day two days ahead: the note's day); `DateTest` ("this weekend" said on a Wednesday and "in December" said on 11 November are no day now; the December row moved to a June day); `EarlierSortingTest` (a 200-day-old to-do put back comes back stopped, not open). Added: a `toCome` table, the `sameDay` rows, the projector's cases, one-word notes, the shop carried (checks and rows), five ages of a first-found to-do, the report's lines.
- **Results:** 1677 tests, 0 failed, 2 skipped. Old corpus and model-filed scorecards unchanged (A 39 and A 44, W 0, I 0); the recording replays. Spoken group A 15, B 0, C 0, P 1, M 1 (`w06`, the candles for a dinner to come, went from B to A); floor A raised to 15.
- **On the real notes** (replay of `run1`, free): days other than the note's 4 to 2 (one right, one the weekday case above); items with no day 0; to-dos 32 to 31, of which 23 open and 7 stopped at once; the three purchases said after "We are at ..." have the shop.
- **The rehearsal's replay** now finds a reply by the note's words and day when the request differs (9 of 111 did, because a related item's kind or open mark changed); the report counts them. A link in such a reply to a number not offered is dropped by the checks.

Known limits:
- "Put it back" goes the same way, so an old to-do the phone's rules find again comes back under "Stopped asking" when its life is over.
- A stopped to-do is not folded into an open one that repeats it (`TaskHook` folds open ones only): it shows on its own under "Stopped asking".
- A month alone said within 45 days before it starts ("in December", said in November) is taken as to come even when he meant last year's.
