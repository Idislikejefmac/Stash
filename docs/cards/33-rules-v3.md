# 33 · The phone's own sorting, version 3: several records from one note, and the new shapes

**Status: accepted 2026-11-24, not built.** Design: [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) sections 2.4 and 3 (Route A). Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

| | |
| --- | --- |
| Size | Large (three days); may be built as 33a (splitting) then 33b (new shapes) |
| Suggested builder | Opus. Many small patterns that interact; a false to-do nags. Sonnet is acceptable for 33b once 33a is in and the scorecard guards it |
| Depends on | 27, 32 |
| Needs the phone | Yes: ten spoken notes |
| Needs an API key | No |

## Goal

With no model and no network, the phone files most of what the owner says: opinions, wishes, weather, sleep, symptoms, parking, corrections, facts, and a note that holds several things. This is the route every Private note takes and the whole app for someone with no key. The audit's 32 of 60 filed `other` should fall below 15 of 60.

## Context

`model/rules/RulesExtractor.kt` (`rules-2`) returns exactly one record per note and tries, in order: task, price, loan, placed, measurements, event, idea, plain. Its patterns are anchored at the start of the note. It never invents: an unrecognised note is one `other` record. Keep that promise.

## Scope

### A. Splitting (33a)

1. `model/rules/Clauses.kt` (pure): cut a note into clauses at sentence ends, semicolons, and " and / but / then / also " **when what follows can stand alone** (starts with a subject and a verb, an imperative from the task list, or "the X is…"). Do not cut inside a list of things ("paper towels and dish soap"), inside a measurement run, or inside a place phrase. Each clause keeps its character span in the note.
2. Each clause is filed by the patterns below. Adjacent clauses filed `other` are joined back into one. A clause that is only a reason ("because I hear it's great", "too slow") is attached to the record before it as `reason`. At most eight records (D37); more → one whole-note record, as `ExtractionChecks` already does.
3. Each record's `quote` is its clause exactly as it stands in the note. A pronoun item ("it", "one") still borrows from the clause before, as today.
4. One rule guards against harm: **splitting may not create a task, reading, placement or loan that the whole note, filed unsplit, would not also contain.** Test it as a property over the corpus.

### B. New shapes (33b)

5. **Opinions:** "I (really) like / love / enjoyed / hated / didn't like / couldn't stand X"; "X is / was (really / pretty / so) good / great / excellent / amazing / bad / terrible / disappointing / boring / overrated"; "X was the best / worst…". Subject = X without a leading "the show / movie / book / band / podcast / restaurant" word, which sets the topic. "on Netflix / Apple TV / Spotify / at P" → `place`.
6. **Wishes:** "I should / need to / want to / have to / gotta (watch | see | read | listen to | check out | try | visit | play) X" with no date and no shop; "P says I should… / P recommended / told me about X" → `RECOMMENDED`, `source_person` P; "I hear X is great" → `RECOMMENDED`. A date or a shop keeps it a task.
7. **Life log** (kind `event`): weather ("it is / it's raining, snowing, sunny, windy, hot, cold…", "beautiful day", "N degrees") → `weather`; sleep ("slept…", "got up at…", "woke up…", "can't sleep", "N hours of sleep") → `health`; symptoms and medication ("I have a headache / a cold…", "my X hurts", "I took / started taking / stopped taking X") → `health`; discoveries ("I discovered / found / came across the band / show / book X") with the topic from the noun.
8. **Places of things:** "I parked…" with no item → item "car", topic `car`; "I moved X to Y", "X is not in A, it's in B", "X is now in Y" → `placed` with `corrects`; "X are in Y" with no article ("Christmas lights are in the attic") → `placed`.
9. **Tasks:** "when / next time I'm at P I need to… / remind me to…" → task at place; "we're out of X", "we need (more) X" → task tagged shopping, low confidence; "I promised / told P I would…" → task with person; "return X by D" → task with due.
10. **Facts** (kind `reference`): "X's birthday / anniversary is D" → `person`; "X's name / number / address / email is…" → `person`; "the X size / model / part number is…" → `product` or `home`; "my X is Y" (plate, shoe size) → `reference`; "X is under warranty until D" → `product`.
11. **Events:** widen the past-tense list (got, had, went, saw, met, visited, started, stopped, gave, took, fed, ran, walked…) with a stop list of non-events; "I gave P money" → `event`, `money`, person P (not a loan unless "lent" or "owes" is said).
12. **Corrections:** a clause starting "actually", "correction", "I meant", or holding "not X" beside a value → `corrects = true` on the record it produces.
13. **Loose readings:** "my weight is 182 pounds", "tire pressure front left 34, front right 35" (a subject, then position words as metric names).
14. `category` is set by every pattern that knows it. The extractor's name becomes `rules-3`.
15. On update, unpinned notes whose current extraction is `rules-2` are re-read in the background on the phone, 50 per pass. Nothing is sent. Pinned records are kept.

## Out of scope

Topic by meaning (card 38). The hosted model. Re-filing by tap (card 34). Languages other than English.

## Acceptance checks

- **Unit:** every pattern, with at least three positive and three negative sentences each. Negatives matter most for tasks: "I should have watched it" is not a wish; "It is raining men" is allowed to be weather.
- **Unit:** the property in item 4 over every corpus note.
- **Unit:** all existing `RulesExtractorTest` cases pass unchanged except those that now split; each changed expectation is listed in the hand-back.
- **Unit:** the three multi-part probe notes split as expected ("I fed the dog and I need to buy more dog food and the leash is in the car" → event, task, placed).
- **Scorecard** (non-held-out and held-out reported separately): filed `other` at most 25%; multi-part split right at least 75%; tasks found at least 90%, false tasks at most 5%; W still 0. If held-out is more than 10 points below non-held-out on any bar, say so: the rules are fitted to the examples.
- **Real phone:** ten notes of the owner's own wording across the new shapes; `peek.py dump` shows `rules-3` and the records. Log each.

## Notes and risks

- Write the negatives before the patterns.
- When two patterns could claim a clause, the order is: task, wish, price, loan, placed, readings, opinion, life log, event, fact, idea, other. Record why in a comment at the top of the file.
- This card is where over-fitting to the corpus is most likely. Do not open the held-out lines while writing patterns.
