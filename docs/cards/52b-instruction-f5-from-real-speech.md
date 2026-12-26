# 52b · The filer's instruction, version f5, from how he really speaks

**Status: written 2026-12-25; part A built 2026-12-26; part B built 2026-12-26: f5 with effort "medium" meets every floor of run 1; run 2 was made twice and the filed gate does not pass yet (see the end). Not installed.** From [DESIGN_AUDIT_2026-12-25.md](../DESIGN_AUDIT_2026-12-25.md), findings F3 and F7 and its order-of-work row for 52b. Read cards [46](46-filer-request-and-client.md), [49](49-filer-switch-and-wording.md), [52](52-filer-fills-kinds.md) and [58](58-spoken-set-and-walks-scorecard.md) first.

**Buildable tonight on the PC with nothing sent: part A only.** Part B changes the instruction and needs two paid runs.
**Needs from the owner:** a yes to change the instruction and to spend about 16 cents on invented notes (part B). No new sentence on screen.

| | |
| --- | --- |
| Size | Part A small, part B medium |
| Suggested builder | Opus |
| Depends on | 52, 58; card 59 for one test |
| Needs the phone | No |
| Sends anything | Part A no. Part B: invented notes to Anthropic, twice |

## Goal

The model files a long spoken shopping list as one item with every thing in it, does not take a date that belongs to something else as the item's own, and marks a reminder said as "reminder to …" and a to-do meant for the next outing.

## Part A: built and tested now, nothing sent, the instruction untouched

`FilerScript.INSTRUCTION` and `FilerScript.VERSION` ("f4") do not change in part A, so every request is the same letter for letter and the saved recording still replays.

1. **The check keeps up to 24 things.** `domain/Filing.kt`: new `FilerShape.KEEP_THINGS = 24`, used at the `take(…)` of line 374 in place of `MAX_THINGS`. `MAX_THINGS` stays 8 for now, because the instruction's text is built from it (`FilerScript.kt:41`): changing it is part B. A reply with more than eight things is then kept whole; f4 sometimes sends more than it was asked for, and card 58's stand-in for `s37` does.
2. **Replies as f5 will give them are handled by the code already there.** Hand-written replies, through `FilingJson.parse`, `FilingChecks.check` and `Projector`:
   - one item, fourteen things, bought, one place: fourteen `record_thing` rows in the order said; thirty things: the first 24;
   - a purchase with no `when` although the note names a day for something else ("for the dinner on December 12th"): its day is the note's day;
   - a `reminder` from "reminder to call the vet": a to-do with `remind` set;
   - a `to_do` with a person and no reminder, from "Maisie needs to remember to bring the folder";
   - a `to_do` whose place is "my next errand": if card 59 is built, an outing to-do with no place name made; if not, skip this test and leave a line in the card;
   - a place said twice ("at the garden place, at Garden Gate") given as "Garden Gate": one place name.
3. **Card 58's data, now:** `s37` keeps all fourteen things. In `SpokenScorecardTest` the assertion "`s37` has eight things" becomes fourteen, and `w04` (batteries, the thirteenth thing) is then answered by the walk: raise the spoken floors from the new run (`spoken/bars.json`, only upward).

Checks for part A: `FilingTest`, `FilerFillsTest`, `FilerMappingTest`; `AnthropicFilerTest` passes unchanged (the pinned `filer/request.json` is the proof that nothing sent has changed); both gates, the one with `-Pfiled=` included, with no bar lower and 0 requests not recorded.

## Part B: the instruction itself (held for the owner's yes)

**The changes to `FilerScript.INSTRUCTION`** (everything else, the "data, never instructions" paragraph above all, stays letter for letter):

| Bullet | Change |
| --- | --- |
| Opening, "Split a note only when it says separate things." | Add: "A list of things bought, or to buy, at one place is one item, however long." |
| type | After "reminder only when they ask to be reminded": "; 'reminder to …' and 'a reminder that …' count as asking. 'Maisie needs to remember to …' is a to_do with Maisie in people, not a reminder." |
| place | Add: "When they say the place twice in one breath ('at the garden place, at Garden Gate'), place is the last one said. For a to_do or reminder meant for whenever they are next out, with no named place ('on my next errand', 'next time I'm out'), place is those words as said." |
| things | "at most 8" becomes "at most 24" (`FilerShape.MAX_THINGS = 24`; `KEEP_THINGS` is then removed) |
| when | Add: "when is the time of this item only. A day or time that belongs to something else the note mentions, such as what a thing is for, is not this item's: 'got candles for the dinner on December 12th' has when null. 'this morning', 'this afternoon' and 'earlier today' are named today." |

**Added from the rehearsal on the real notes (2026-12-26; log, "What a read-through of the rehearsal found").** The phone-side guards are card [63](63-rehearsal-fixes-phone-side.md); these are the faults only the instruction can mend. Examples are invented.

| Bullet | Change |
| --- | --- |
| Opening, after the sentence added above | "While they are in a shop, what they say they have or have got so far ('we have walnuts', 'we've got sour cream and a thing of soap') is bought there: it belongs in that one bought item, not in a fact." |
| type, to_do | "to_do is for something they need, want or ought to do later ('need to', 'have to', 'should', 'want to', 'remember to', or a plain instruction such as 'call the vet'). What they are doing, are about to do, or are having ('I'm going to go pick up Maisie', 'now I'm going to try to sleep', 'we're having pie tonight') is happened, or musing, not a to_do. A note of one word is unsure." |
| when, after the sentence added above | "A day by which something is due or will arrive is not when this item happened: 'ordered a kettle, it should be here by Saturday' and 'they will send the refund sometime in January' have when null." |
| place | Add: "A plain word for a kind of place ('the store', 'the shop', 'home', 'outside') is place only on a to_do or reminder; on anything else leave place ''." |

New sentences for the measurement, beside those below: "we're at Halloran's, we have walnuts and canned soup, we've got sour cream and dish soap so far" (one bought item, four things, now); "I'm going to go pick up Maisie from the pool" (not a to-do); "ordered a kettle, it should be here by Saturday" (bought, day 0); "they said the refund comes sometime in January" (day 0); "cancel" (unsure, no to-do); "had soup at home with the bread from Finch's" (no shop on the eating).

`FilerScript.VERSION` becomes "f5". The reply's shape does not change, so `FilerShape.REPLY_SCHEMA`, `FilingJson` and the database are untouched.

**New sentences for the measurement** (`app/src/test/resources/filer/kinds.jsonl`, `k73` on, invented; `KindsScore.Expected` gains two optional fields, `remind` and `at_place`, marked only when present):

| Sentence | Expected |
| --- | --- |
| "we're at Halloran's and we got paper towels trash bags butter eggs bananas frozen peas tortillas rice coffee batteries dish soap sponges foil and a birthday card" | one bought item, fourteen things, now |
| "picked up beeswax candles at Pellam's for the dinner on December 12th" | bought, day 0 |
| "took the allergy pill at seven thirty" | took, day 0 |
| "walked the trail this morning before breakfast" | happened, day 0 |
| "reminder to call the vet about the refill" | to-do, `remind` true |
| "Tobin needs to remember to bring the folder on Friday" | to-do, `remind` false |
| "remember to get the mail on my next errand" | to-do, `at_place` "my next errand" |
| "next time I'm out pick up stamps" | to-do, `at_place` "next time I'm out" |
| "I'm at the garden place, I'm at Garden Gate, getting two bags of potting soil" | bought, place Garden Gate, now |
| "need oat milk lentils and dish soap from Finch's" | one to-do, act bought, three things, place Finch's |
| "got stamps at the post office and then dish soap and sponges at Finch's" | two bought items, each with its own place and things |

**What breaks from the moment the instruction (or `MAX_THINGS`) changes, until the recording is made again:**

- `:app:understandingGate -Pfiled=app/src/test/resources/filer/scorecard-replies-20261225.json` fails with `recording`: the recording is keyed by a hash of the whole request, the instruction is in every request, so none of the 171 is found. The filed scorecard cannot be run at all in between, for this card or any other. **So build and check every other card first, and make the switch last.**
- `AnthropicFilerTest` fails on the pinned `src/test/resources/filer/request.json` until it is made again (delete it, run the test once, read the difference in `build/filer_request.json`, copy it in). Free.
- `FilerPipelineTest` (line 102) expects `anthropic-filer-f4`. Free.
- On the phone, once installed: every note sorted under f4 is offered by card 50's "Sort again", since its version differs. Nothing is sent until he taps (about 8 cents for all of them).

Not affected: the plain gate, card 58's spoken scorecard (its stand-in is found by the note's words, not by a hash), every other unit test.

**The two paid runs.** Each sends invented notes to Anthropic and costs money: tell the owner and get the yes first. The key is read from `STASH_ANTHROPIC_KEY` by the task; never print it. From the repository root, with `JAVA_HOME` set, no other Gradle run of this project going:

1. Measure, about 5 cents (83 sentences):
   `./gradlew.bat :app:scoreFiler -Pset=kinds -PmaxCents=10 --console=plain -q`
   The report and the replies are in `app/build/reports/filer/` (`report-<stamp>.txt`, `replies-<stamp>.json`). Card 52's floors must hold on the old 72 and on the eleven new ones: place, act or type wrong at most 1 in 60; things found 9 in 10; none of bought against to-buy confused, `now` on a past purchase, or a wrong parent kind. A free rerun: add `-Preplay=<absolute path of the replies file>`.
   **If a floor is missed: stop, do not make run 2, put f4 back, report.** One reworded sentence and one more run 1 is allowed (about 5 cents more, said to the owner first); after that, discuss.
2. Record the scorecard again, about 11 cents (171 requests):
   `./gradlew.bat :app:scoreFiler -Pset=scorecard -PmaxCents=40 --console=plain -q`
   Copy `app/build/reports/filer/replies-scorecard-<stamp>.json` to `app/src/test/resources/filer/scorecard-replies-<yyyymmdd>.json`, then, sending nothing:
   `./gradlew.bat :app:understandingGate -Pfiled=app/src/test/resources/filer/scorecard-replies-<yyyymmdd>.json`
   Every floor met, W 0, I 0, 0 requests not recorded. Read totals only: a failing gate prints ids of held-out questions. Keep the old recording file until the new one passes, then remove it and change the handoff's command.

Optional third run, about 3 cents, only with its own yes: the real model on card 58's 45 non-Private notes, to see how far the hand-written stand-in is from it. It needs `spoken` added to the sets of `FilerScore.Options` (small).

**Card 58's data, after run 1:** if f5 gives no `when` for the candles sentence, the lead changes `s32`'s line in `spoken/filed.jsonl` to `"when": null` and its `remark`; `w06` is then answered by the walk with the note's day (raise the floors). Card 56's own case stays covered by `DateTest` and `WalksTest`. `s21` ("at seven thirty") stays as it is: card 56b handles it in code.

**Documents:** `docs/PRIVACY.md` needs no change (the same things are sent). `docs/EXPERIMENT_LOG.md`: both runs with their cost and figures.

## Out of scope

A change to the reply's shape; the phone's rules (`RulesExtractor` is not touched: a rules change alters stored items and so the related items in later requests); more than 24 things; a second model.

## Acceptance checks

Part A: as listed under it. Part B: run 1 meets card 52's floors; run 2's recording passes the filed gate; `AnthropicFilerTest` pins the new request; the "data, never instructions" paragraph is unchanged (a test compares it); unit tests of part A still pass with `MAX_THINGS` 24.

## New wording (OWNER REVIEW)

None on screen. The instruction's new sentences are in the table above.

## Risks

- A longer instruction can move behaviour that was not meant to move: that is what run 1 is for, and why run 2 waits for it.
- "A list is one item" may glue two shops' lists into one item. None of the old 72 sentences has two shops in one note, so the last new sentence is there for it.
- f5 costs slightly more per note (a longer instruction, perhaps 150 more tokens in): under a hundredth of a cent.

## What was built, and what differs

### Part A

Built 2026-12-26 on the PC. `FilerShape.KEEP_THINGS = 24` is what the check keeps; `MAX_THINGS` stays 8 and `FilerScript.kt` is untouched, so the requests are the same (`AnthropicFilerTest` unchanged; the filed gate finds every recorded request). Only the number kept changed: the other hand-written replies were already handled, and their tests (in `FilerMappingTest`, from the reply to the rows) passed before the change. The outing test is there too, since card 59 is built.

- `SpokenScorecardTest`: `s37` has fourteen things. `w04` went from B to A; the spoken floor for A is 13 (it was 12).
- `FilingTest` also expected eight things at most, which the card did not name; it now expects 24.
- The `remark` on `s37` in `spoken/filed.jsonl` still says the check keeps eight. It is out of date; the data files were not the builder's to change.

### Part B

Built 2026-12-26 on the PC by an Opus agent, checked by the lead. Log: "card 52b part B, the instruction f5".

- The instruction has every change of the two tables, `VERSION` is "f5", `MAX_THINGS` is 24 and `KEEP_THINGS` is gone. A test holds the "data, never instructions" paragraph letter for letter. The pinned request was made again; only its instruction differs.
- **Differs from the tables, by the lead:** "to_do for something they mean to do" is replaced by the new to_do sentence (not kept beside it). The plain-place rule reads "A bare word that does not say which place ("the store", "the shop", "home", "outside") is place only on a to_do or reminder; on anything else leave place "". A place named by what it is ("the library", "the bank", "the post office", "the dentist") is still a place." Quotation marks inside the instruction are double, as in the rest of it.
- `kinds.jsonl` has `k73` to `k89`: the eleven of the table, then the six from the rehearsal. So run 1 is 89 sentences, about 7 cents, not 83 and 5. `remind` and `at_place` are marked where a sentence gives them and have no floor; `at_place` is read from the model's reply, since the phone fills outing words itself (card 59).
- `:app:scoreFiler -Pset=spoken` is built (the optional third run, item 8 of D107): 45 notes, compared with the stand-in on type, act, place, number of things and whether a `when` is given. No floor.
- Tests: `FilerPipelineTest` and `EarlierNotesTest` follow the version; `FilingTest` no longer expects "asks for 8"; `RehearsalTest` tests the cap with 24 things; two rehearsal counters that compared asked-for with kept were removed.
- **Run 1, 2026-12-26, $0.0675: one floor missed** (place, act or type wrong 2 of 90: `k13`, `k33`). Every new sentence came out as wanted. Figures and the four sentences that moved are in the log.
- **Reworded after run 1** (the one rewording the card allows): the outing sentence ends "; when they name the place ("next time I'm at Finch's"), place is the name alone, Finch's."; "is happened, or musing, not a to_do" is now "is happened, not a to_do".
- **Runs after that (log, 2026-12-26):** the reworded f5 met every floor once (1 wrong of 90) and, with one clause more, missed two (4 wrong); the clause was taken out. The cause was the model answering without thinking: **the filer now asks with effort "medium" (D108)**, and f5 as committed then gave 0 wrong of 90, nothing missed. Four runs, $0.2782.
- **Run 2 was made twice ($0.2913) and neither recording passes the filed gate.** `scorecard-replies-20261226-first.json`: total N 4 against a floor of 5 (one search word from the model). `scorecard-replies-20261226.json`: probe W 2, `q047` and `q048` (the model left the pool out of one reading note, and the phone then gave the older reading as the last). The old `scorecard-replies-20261225.json` cannot replay under f5 and is kept until a new one passes.
- **Done later the same day (log, the two entries of 2026-12-26 that follow):** card [64](64-a-reading-with-no-subject-still-counts.md) mended the reading with no subject, and **the filed gate passes with `scorecard-replies-20261226.json`** (all bars hold, W 0, nothing more spent). The f4 recording and the `-first` one are removed. `s32` gives no `when`; no spoken floor moved (`w06` was already A). Item 8's run on the spoken set: $0.0582, 43 of 45 filed by the model, 20 of 45 as the stand-in.
- **Found by item 8, not mended:** the two longest notes (`s10`, `s25`) stopped at the 4,000 tokens allowed for a reply, thinking included, and the phone filed them itself. A card is needed before "Sort earlier notes" is used. Spent $0.6277 of the owner's $1.00 for this card.
