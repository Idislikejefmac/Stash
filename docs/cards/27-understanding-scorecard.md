# 27 · The scorecard: the probe becomes a permanent test

**Status: accepted 2026-11-24, not built.** Design: [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) section 12. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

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
