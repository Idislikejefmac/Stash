# 27 · The scorecard: the probe becomes a permanent test

*Status 2026-11-24:* Committed. Needs no phone. (An older status line below is as of its own date.)

**Status: built 2026-11-24 (JVM only; the card needs no phone). See "What was built, and what differs" at the end.** Design: [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) section 12. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

| | |
| --- | --- |
| Size | Small (about a day) |
| Suggested builder | Sonnet |
| Depends on | 03, 13, 05, 07, 08 pass 1 (all built) |
| Needs the phone | No |
| Needs an API key | No |

## Goal

Every later card in this block can be judged by a number. The 60 invented notes and 60 questions of the 24 November audit become committed files and a unit test that scores the real code, writes a readable report, and fails when a score falls below its floor.

## Context

The audit's raw output is `C:\jeffsource\stash-audit\probe-2026-11-24.txt` (outside the repository; copy the invented sentences from it, they hold nothing real). It ran the real `RulesExtractor`, pipeline and `AskEngine`. This card makes that repeatable. It changes no app code.

## Scope

1. `app/src/test/resources/eval/notes.jsonl`: one invented note per line: `id`, `days_ago` (a number, so dates are worked out against a fixed test clock), `text`, `private` (expected: `no`, `said`, `auto`), and `expect`: a list of records, each `{kind, category?, stance?, item?, where?, person?, at_place?, subject?, due_named?, readings?: [{metric, number}], corrects?}`. Start with the probe's 60, in its order.
2. `app/src/test/resources/eval/questions.jsonl`: `id`, `group`, `text`, `answer_notes` (note ids, best first; empty when the right answer is "no note"), `must_contain` (facts the answer must hold, lower case), `must_not_contain`, `all_required` (true for list questions), `private_expected`. Start with the probe's 60.
3. Grow both, in invented sentences only, to about 120 notes and 110 questions: parking; "last time I did X"; gift ideas; facts about people; receipts, return-by and warranty dates; medication and symptoms; who recommended what; promises made; 15 questions about things never noted; 10 misheard names (the note holds the wrong spelling); 10 questions sharing no content word with their note; 5 Private cases.
4. Mark one third of the added cases `"held_out": true`, spread across groups. Later cards tune only on the rest. Say so in a comment line at the top of each file.
5. `UnderstandingScorecard` (test source set, plain Kotlin): builds an in-memory database with a fixed clock, saves each note through the real save path, runs the real extraction pass, asks each question through the real `AskEngine`, and gives each question one mark: A, B, C, N, P, M, W or I, as defined in the design. Extraction is scored per note: kinds right, split right, fields right, filed `other`.
6. It writes `app/build/reports/understanding/scorecard.md` (totals; a table by group; held-out scored separately; every W, I and M with the question, what came back and the route) and `scorecard.json`.
7. `app/src/test/resources/eval/bars.json`: the floors. First run: set every floor to what today's code scores (the baseline). `UnderstandingScorecardTest` fails when any score is under its floor, and always fails on W above its floor. **Today W is 2**: record the floor as 2 with the two question ids named, so that card 29 must bring it to 0 and then lock it there.
8. A Gradle task `:app:understandingGate` that runs the test and fails on any floor miss or (later, card 39) stale hosted recordings. It is not part of `testDebugUnitTest`'s pass or fail beyond item 7.
9. Write the baseline in `docs/EXPERIMENT_LOG.md` under "Understanding scorecard": the table, and how it compares with the audit's 10 / 26 / 15 / 5 / 2 / 2.

## Out of scope

Any change to how notes are understood or found. Hosted scoring (card 39). Real notes (never; D53).

## Acceptance checks

- **Unit:** the scorer's marks on six hand-built cases (one each of A, B, C, N, M, W) are what the definitions say.
- **Unit:** the 60 original cases reproduce the audit within two questions per mark; any difference is explained in the log.
- **Unit:** raising a floor above the measured score fails the test with a message naming the bar and the questions that missed.
- **Unit:** no file under `eval/` holds a sentence from the owner's real notes (the files are invented; a source-scan test checks they contain no line from `eval/real/`, if that folder exists).
- The full suite still passes; the report file exists after a run.

## Notes and risks

- Keep the files plain and editable by hand: one JSON object per line, short keys.
- Do not make the scorer clever. "Contains the fact" is a lower-cased substring test on the answer sentence plus the quoted lines.
- The held-out cases are scored in the same run; they are simply not looked at while writing rules.

## What was built, and what differs

Built 2026-11-24. No app code changed, not even visibility. Baseline and run results: `docs/EXPERIMENT_LOG.md`, "Understanding scorecard".

**Built**

- `app/src/test/resources/eval/notes.jsonl` (120 notes), `questions.jsonl` (112 questions), `bars.json`. 20 added notes and 17 added questions are `held_out`; a held-out question names only held-out notes.
- `app/src/test/java/app/stash/eval/`: `EvalCorpus`, `Marker` (the marks), `ExtractionScore`, `UnderstandingScorecard` (the run), `Bars`, `ScorecardReport`, and the tests `UnderstandingScorecardTest`, `MarkerTest`, `EvalFilesTest`.
- Gradle task `:app:understandingGate` in `app/build.gradle.kts`.

**Differs from, or adds to, the card**

- **W is 3, not 2.** The third is q017 ("What do I need to do?" still lists taking the trash out). The audit's expected line says "not trash"; the audit's summary did not count it. `bars.json` names q001, q017, q019.
- The corpus is scored twice: the 60 probe cases alone in their own database (to compare with the audit) and the whole corpus. `bars.json` has bars for `probe`, `total` and `held_out`.
- Bars are counts, not percentages. Adding cases therefore needs them measured again (`scorecard.json` holds them under `measured`). A W question not named in `w` fails even when the count holds.
- The audit comparison test runs only while `Router.VERSION` is `r1`; after card 28 it is reported as skipped, and the probe bars hold the line.
- `due_named` is true or false (a due date was said). Private notes also carry `secrets`: strings that must never appear in an answer or its trace.
- The run is plain Kotlin but needs Robolectric for Room. Notes are saved and read one at a time, oldest first, at their own times, in UTC; then the clock is fixed at 2026-11-24 12:00 for the questions. The task and reading hooks run; the reminder planner and the daily task upkeep (expiry) do not.

**Marks: the rules, and where they are judgement**

- A sentence: facts are looked for in the sentence and the quoted lines; forbidden strings only in the sentence. All facts with a right note quoted is A. Some facts of an `all_required` question is C. Otherwise W. A sentence quoting no note on a never-noted question ("nothing for you to do at Pharmacy") is N.
- A list is judged by position only. Its facts and forbidden strings are not tested, so a list marked B may not say the answer (q050 "Where is olive oil cheapest?").
- A never-noted question answered with a list is **M** (none of the eight marks fits). It also counts against the N bar.
- "I don't have a note about that." when there is a note is **M**, as the audit counted it. Design section 12 can be read to make this W ("nothing asserted when a note exists"); that would add q034, q054, q088, q098 and q107.
- **I** is only given for a quoted line that is in no saved note. A fact invented inside a sentence is not detected; cards 39 and 40 need a real check before a model writes sentences.
- A Private question is P when Private matches are counted and no secret appears, even if other notes are listed (q111, q112).
- Substrings are blunt ("tom" is inside "tomorrow"). q014 "What have I lent out?" is A although the sentence also reports the borrowed tile cutter: the audit's expected line did not exclude it.
- q023 "What am I supposed to do tomorrow?" is B for listing the dry cleaning note, as the audit counted it, although that "tomorrow" is past.
- Misheard-name questions mostly share another word with their note (6 of 10 are already B), so they measure card 30 weakly. Only q088, q094, q096 and q097 miss today.
- Expected topics, kinds, fields and metric names in `notes.jsonl` are the builder's reading of design section 2; where the design is silent they are a choice that a later card may correct. Topic and stance score 0 until card 32 fills `ActualRecord.category` and `stance` in `UnderstandingScorecard`. A task has nowhere to hold a person today.

**Not done**

- The stale-recording check in the gate (card 39).
- The real-notes check compares nothing today: no `eval/real/` folder exists.
