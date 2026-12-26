# 58 · Real-shaped test notes and the walks' scorecard group

**Status: written and built on the PC 2026-12-25 (see the end), not installed (test code and data only).**

| | |
| --- | --- |
| Size | Small to medium (test code only) |
| Suggested builder | Sonnet |
| Depends on | 55, 56 and 57 built: the first run, which sets the floors, comes after them |
| Needs the phone | No |
| Sends anything | No. A pretend service gives hand-written replies |

## Goal

Questions about the last purchase or visit are measured on notes that look like real speech: long, run together, said twice, misheard, with a shop named in one note and the shopping in the next. A confidently wrong answer on them fails the build.

## The data (written; a builder does not change it)

In `app/src/test/resources/spoken/`. Every word is invented. The shapes come from the audit's counts of the real notes; no name, product, place, number or sentence does.

| File | Holds |
| --- | --- |
| `notes.jsonl` | 46 notes over 38 days, in the keys of `eval/notes.jsonl` (`expect` is empty and not marked). Words: median 20, a quarter over 37, nine over 45, four over 70, longest 183 (real notes: median 22, a quarter over 45, longest 186) |
| `filed.jsonl` | For 44 of them, what a correct filing would be: `items` in the reply's own shape (`FilingJson`), except that a link names its note (`{"kind": "adds_to", "note": "s37"}`). `remark`, on three lines, is a comment |
| `questions.jsonl` | 17 questions in the keys of `eval/questions.jsonl`, each under a line that says what a right answer is |

Two notes have no line in `filed.jsonl`: `s41` is Private and is never sent; `s45` gets no reply (the service did not answer), so it stays as the phone's rules filed it.

Shapes, and where they are: a run-on list of fourteen things (`s37`); "we" for "I" (seven of the shop notes, `s01`, `s36` to `s39`, `s42` among them); a place said twice in one breath (`s04`); a follow-on note minutes later with no shop (`s20`, `s38`); a follow-on that names the shop again and repeats a thing (`s39`); a purchase mentioned later in passing (`s31`); a planned dish with a bought thing's name in it (`s35`); a to-do inside a long account (`s03`, `s10`, `s25`, `s36`); the same note said twice (`s12`, `s13`); a shop heard as an ordinary plural word, with and without a capital (`s42`, `s33`); a two-word shop with its second word heard as a number word (`s30`); a person's name heard as ordinary words and spelled three ways (`s10`, `s23`, `s31`, `s33`); garbled product names (`s23`, `s40`); a title heard two ways (`s10`, `s43`); an online order with no shop (`s15`); a purchase for a date still to come (`s32`); "reminder to buy", "needs to remember to", "next time we're at", "should buy it again when we go" (`s33`, `s10`, `s29`, `s31`); two requests for a hobby app in one note (`s05`, `s40`); test fragments (`s08`, `s44`); a price said about a shop (`s24`, `s28`); a regret that is not a to-do (`s34`); "yesterday" inside a long account (`s36`); a time of day with no day (`s21`).

Three replies need a word (their `remark`):

- `s23` is written as a model errs, on purpose: its first item's quote spells two misheard words correctly, so `FilingChecks` drops the item (`QUOTE_NOT_FOUND`). The purchase is then in words no stored item quotes: card 55's case.
- `s32` gives as `when` the day that was said, which is the dinner's and still to come: card 56's case.
- `s37` names all fourteen things; `FilerShape.MAX_THINGS` keeps eight until card 52b.

## Scope: the wiring

Test code only, in `app/src/test/java/app/stash/eval/`. No app code changes.

1. **`EvalCorpus`**: `notes()` and `questions()` take the file as a parameter, with today's files as the default.
2. **`SpokenSet.kt`**: loads the three files from `src/test/resources/spoken`, and holds the pretend service, an `HttpPoster` built as `FilerScoreTest.marks` builds its own:
   - Read the request's `note` and `related` as that test does. Find the note by its words (compare as `ExtractionChecks.quoteInText` does, both ways). A request for a note that is not in the set, or for `s41`, fails the test.
   - No line in `filed.jsonl`: throw `IOException`, as `FiledScorecard.Replay` does for a request it has no reply for.
   - Otherwise reply with the line's `items`, unchanged but for `link`: `{"kind", "note"}` becomes `{"kind", "to"}`, where `to` is the `n` of the first related item whose `words` (their first 40 characters) are in the named note's text. If none was offered, the link becomes null and is counted.
   - The reply's envelope (`content`, `stop_reason`, `usage`) is that of `FilerScoreTest.marks`.
   - It counts the requests for each note.
3. **`SpokenScorecardTest`** (Robolectric). One run, shared by its tests: `UnderstandingScorecard.run(notes, questions, filing = Filing(service.poster))`. That saves each note at its own time through the real save path and files it through the real `AnthropicFiler`, `FilingChecks`, `Projector` and hooks, then asks each question through the real `AskEngine`, with no model for questions. The clock is `UnderstandingScorecard.NOW` (Tuesday 24 November 2026), which the notes' `days_ago` count back from.
4. **Marking**: `Marker.mark`, unchanged. The questions are written for it:
   - A question whose older answer may be given only with a newer note shown has that newer note first in `answer_notes` and a phrase found only in it as `must_contain`. Stating the older day without showing the newer note is then W.
   - "No note says you bought saffron at Halloran's." is the right answer to `w05`: its `must_contain` is "no note says" and its `answer_notes` are the purchases shown under it.
   - `w13` has no answer note: a sentence that quotes notes is W, a list is M.
   - `must_not_contain` is read in the answer sentence only (a wrong day, "tarp", "2025", "no note says").
5. **Floors**: `Figures.of(emptyList(), run.questions)` gives the group's figures (the note figures are then all zero). After the first run, write `Bars.measured(mapOf("spoken" to figures))` to `src/test/resources/spoken/bars.json` with a dated `_comment`, and check every later run with `Bars.check`. **W and I are 0 and `w` is empty.** If the first run gives a W or an I, do not write a bar that allows it: stop and report (below). `eval/bars.json` is not touched; no existing floor or ceiling moves. The rule of `eval/bars.json` holds here too: raised only.
6. **Report**: `app/build/reports/understanding/spoken.md`, one line a question: id, mark, why, route (`Observed.route`), and the answer sentence. All of it is invented text, so it may be printed and read.
7. **Gate**: `SpokenScorecardTest` runs with the ordinary unit tests. Add it to `understandingGate`'s filter for the run without `-Pfiled`.

## Acceptance checks

`SpokenFilesTest` (plain, no Robolectric), as `FilerScoreTest.theSentencesAreWellFormedAndNotOfTheCorpus`:

- Ids `s01` to `s46` and `w01` to `w17` in order; no two notes at the same instant; every `answer_notes` id exists; `private_expected` is true exactly when an answer note is Private.
- Every item of `filed.jsonl` has exactly the reply's fields; its quote is in its note letter for letter; its place, thing, where, people and things are said in the note. The one exception is the first item of `s23`, and the test names it.
- Every link names an earlier note made within three hours.
- No note's text is a line of `eval/notes.jsonl` or `filer/kinds.jsonl`.

`SpokenScorecardTest`:

- 44 notes are filed by the model (`Filing.filed`). Each of the 45 notes that are not Private was asked for once; `s41` never; no link went unoffered.
- Every note's `privateRight` holds: the phone marked `s41` Private and no other.
- `s45` has no extraction by the filer. `s23` has one record. `s37` has eight things (card 52b changes this number). `s20` and `s38` have their place from the earlier note (`PlaceFrom.EARLIER_NOTE`); `s39` has the place it said.
- Every bar of `spoken/bars.json` holds; W 0, I 0, no private words shown.
- One test, as `aRaisedFloorFailsNamingTheBarAndTheQuestionsThatMissed`, shows that a raised floor fails.

Then: all unit tests; `:app:understandingGate`; and `:app:understandingGate -Pfiled=app/src/test/resources/filer/scorecard-replies-20261225.json`. Both must give the handoff's totals: this card changes no app code.

## What the first run should show

Worked out from the code by the auditor, **not run**. Put the real mark and route of each question beside this in "What was built", and explain each difference.

| | Question | A right answer | Expected | Rises with |
| --- | --- | --- | --- | --- |
| w01 | What did we buy at Halloran's last time? | The things of all three notes of 21 November | C: `s38` names no shop and is older than `s39`, so its things are left out and not pointed out | 62 |
| w02 | When was the last time I purchased oat milk and where did I get it? | 7 November, Halloran's; not the to-do of 15 November | A, `last_of` | |
| w03 | Can you tell me when I last bought pecans? | 24 October, with `s23` shown whole | A, `last_of`, "may change this" | |
| w04 | Do you know when I last bought batteries at Halloran's? | `s37` shown; never "No note says" | A or B, by the older routes or search | 52b |
| w05 | When did I buy saffron at Halloran's? | "No note says you bought saffron at Halloran's." | A, `last_of` | |
| w06 | When did we last buy candles? | `s32` shown; never a day in 2025 | A or B, by search (card 56 leaves the item with no day). W if card 56 is not in | 52b, once the lead changes `s32`'s reply to give no `when` |
| w07 | What did I get the last time I went to Finch's? | The trip heard as "finches" shown | A, `last_at`, "may change this" | 53 C |
| w08 | When were we last at Garden Gate? | The unsorted note `s45` shown | A, `last_at`, "not sorted yet" | |
| w09 | Where did I buy the paprika? | Finch's, 24 October | A, `last_of`; the diary note is pointed out | |
| w10 | How long ago did I buy salmon? | 31 October | A, `last_of` | |
| w11 | When did I last order furnace filters? | 3 November | A, `last_of` | |
| w12 | What did I last buy at a hardware store? | Both notes of 8 November; no tarp | A, `last_at`, "Probably at Dunmore's" | |
| w13 | When is the last time I bought a ladder? | No day: it was never bought | N or M | |
| w14 | When did I last buy a bracelet? | Counted, not shown | P | |
| w15 | When did I buy the heating pad? | Thursday 19 November | A, `last_of` | |
| w16 | When was my last trip to Halloran's? | Saturday 21 November | A, `last_at` | |
| w17 | How long ago did I take the allergy pill? | Monday 9 November | A or B by search; by a walk only if a time with no day keeps the note's day (below) | |

## Stop and report

- **A W or an I on the first run.** Give the question, the answer sentence and the route. Do not change app code under this card, and do not change the data. The lead decides: a fix card when the answer is wrong, or a correction to the question's strings (made by the lead or the auditor) when the answer is right and the marking is not.
- **A fault in a data file** (a quote that is not in its note, a link that is never offered, a note the phone marks Private).
- **A total of either existing gate that moves.**

## Out of scope

Any change to app code. Changing a floor in `eval/bars.json`. A held-out part: the set is small, its notes belong to one another, and it was written after cards 55 to 57 were specified. Instead: no builder of any card edits these files, and a later card does not make a question pass with a rule written for that question's wording.

## What this does not measure

- **The real filer on these notes.** The stand-in says what a correct filing is; whether the model gives it is not known. Measuring it sends these 45 invented notes: about 5 cents, with the owner's yes, later (card 52b's run). `filed.jsonl` is then what the replies are marked against.
- The model's answers to questions (card 42), reminders, errands, the Names screen.
- A name misheard by more than a letter or a sound. `s30` ("garden eight") is in the notes and no question asks for it: today the walk cannot see that it is Garden Gate. Card 53 C. A question for it ("What did I look at the last time I was at Garden Gate") can be added once two names can be joined.

## Seen while writing the data (for the lead; not checked by a run)

- **A time of day with no day may leave a filed item with no day.** `s21` ("Took the allergy pill at seven thirty") is filed with `when` holding only a time. `DateResolver.resolveDay` then gives null and `Projector` stores `day` null, where a note with no `when` at all gets the note's day. The walk would then not answer `w17`. If the first run shows this (route not `last_of`), it wants a small fix beside card 56: a `when` with a time and nothing else means the note's own day.
- **A follow-on note with no shop, when a later note of the same trip names the shop again, is not pointed out at all** (`w01`): it is not newer than the newest note that heads the answer. Card 62 should cover this order too.

## New wording (OWNER REVIEW)

None. The owner sees nothing of this card.

## Risks

- The expected marks were worked out by reading the code. A right answer may be marked wrong because a `must_contain` string was chosen badly; that is a fault in the data, to be reported and not worked around.
- What the older routes and search do with `w04`, `w06`, `w13` and `w17` is not predicted. A sentence that quotes the wrong note there is a real finding.
- The stand-in is kinder than a model: all but one of its quotes are exact. The floors say what the walks do when filing is right.

## What was built, and what differs

Built 2026-12-25. Test code and the gate's filter only; no app code and no data file changed. **The first run gave a W on `w07`, so the group's gate fails.**

**Where** (`app/src/test/java/app/stash/eval/`): `SpokenSet.kt` (loader, pretend service, the one shared run, `spoken.md`), `SpokenScorecardTest.kt` (6 tests), `SpokenFilesTest.kt` (5 tests); `EvalCorpus.notes()` and `questions()` take the file; `UnderstandingScorecard.run` has a new `inspect` hook for the stored-row checks; `app/build.gradle.kts` adds `SpokenScorecardTest` to `understandingGate` without `-Pfiled`; `resources/spoken/bars.json`.

| Question | Expected | Got | Route | Answer, first sentence or line |
| --- | --- | --- | --- | --- |
| w01 | C | C | last_at | "The last purchase you noted at Halloran's: sparkling water, paper towels, ... ground coffee." No toilet paper or ginger cookies |
| w02 | A | A | last_of | 7 November, oat milk, Halloran's |
| w03 | A | A | last_of | "may change this", 24 October, `s23` shown |
| w04 | A or B | B | search | "Notes that match:", `s37` first |
| w05 | A | A | last_of | "No note says you bought saffron at Halloran's." Only `s39` is shown under it |
| w06 | A or B | B | search | "Notes that match:" |
| **w07** | **A** | **W** | last_at | "A newer note, shown below, may change this. The last purchase you noted at Finch's: salmon, asparagus. Saturday 31 October." |
| w08 | A | A | last_at | "may change this", 21 October, `s45` shown as not sorted yet |
| w09 | A | A | last_of | 24 October, Finch's; the diary note pointed out |
| w10 | A | A | last_of | 31 October |
| w11 | A | A | last_of | 3 November |
| w12 | A | A | last_at | wood screws, sandpaper at Dunmore's, 8 November; "Probably at Dunmore's" for the blade |
| w13 | N or M | M | search, when_is | "Notes that match:" |
| w14 | P | P | search, last_event | "I couldn't find a note that clearly answers that. Closest:" |
| w15 | A | A | last_of | Thursday 19 November |
| w16 | A | A | last_at | Saturday 21 November |
| w17 | A or B | B | search | "I couldn't find a note that clearly answers that. Closest:" |

**Differences from what was expected**

- **`w07`.** The newer trip, `s42` ("ran over to finches", 22 November), is not shown at all. The notes pointed out as newer are `s31`, `s23` and `s24`, which write "Finch's"; `s33` ("Finches") is not shown either. The likely cause, from reading the code and not traced further: "finches" normalises to another name than "Finch's".
- `w17` took search, not `last_of`: what "Seen while writing the data" suspected (a time with no day).
- `s45` has a failed extraction row under the filer's name, as any unanswered request leaves. The test reads "no extraction by the filer" as none that stands.
- `SpokenFilesTest` exempts the whole first item of `s23` from the "said in the note" checks, not its quote alone: its `people` ("Maisie") is also a corrected spelling.

**Floors** (`spoken/bars.json`): A 10, AB 13, ABC 14, N 0, P 1; M 1, W 0, I 0, private leaks 0, `w` empty. The run measured W 1 (`w07`), which the bars do not allow. All note figures are 0. Every link was offered; 44 notes filed; 45 asked once.

**Counts.** Unit tests 1493 run, 2 failed (`everyBarHolds` and `nothingIsConfidentlyWrongInventedOrPrivate`, both `w07`), 2 skipped. `understandingGate` fails for the same two; the corpus totals are unchanged (A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0). With the recording: A 44, B 39, C 6, N 5, P 7, M 11, W 0, I 0; 0 requests not recorded.

### After the first run (lead, 2026-12-25)

- The W on `w07` was a real fault, not a marking string: "Finch's" asked and "finches" stored were two places, and the guard for newer notes did not see the other form either. Fixed the same night in `ask/Walk.kt` (a place's name is compared word by word in its possessive, plural and bare forms; storage and search unchanged). `w07` is now A.
- The group after the fix: A 11, B 3 (`w04`, `w06`, `w17`), C 1 (`w01`), N 0, P 1, M 1 (`w13`), W 0, I 0. Floors in `spoken/bars.json`: A 11, AB 14, ABC 15, P 1; M 1, W 0, I 0.
- Still open from this run: `w17` (a time with no day, card 56b); `w01` (card 62); a place stored twice under two heard forms is joined only when a question is asked (card 53c joins it for good).
