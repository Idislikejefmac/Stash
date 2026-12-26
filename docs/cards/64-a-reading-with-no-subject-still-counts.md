# 64 · A reading filed with no subject still counts for "last reading"

**Status: built on the PC 2026-12-26, not installed.** A fix found by card [52b](52b-instruction-f5-from-real-speech.md) part B: the filed gate's second recording (`scorecard-replies-20261226.json`) fails only on probe W 2, `q047` and `q048` (log, 2026-12-26, last entry).

**Buildable on the PC with nothing sent: yes.** **Needs from the owner:** nothing (no new sentence; the list uses the existing heading "Notes that match:").

| | |
| --- | --- |
| Size | Small |
| Suggested builder | Sonnet |
| Depends on | 07, 08, 49 |
| Needs the phone | No |
| Sends anything | No |

## The fault (certain from the code and the recording)

When the filer leaves the subject off a note of readings ("Pool test: pH 7.4, free chlorine 2.5, alkalinity 90" filed with `thing` empty), its readings are stored with no subject, under metrics that have no subject (`SubjectResolver.resolve(null, "pH")` makes a second "pH").

- "What was the pool pH last time?": `ReadingQuestions.metricNamed` finds the pool's own pH metric as the specific match and never looks at the subjectless one. `ReadingAnswers.lastValue` then says the older value as the last, in a sentence.
- "How is the pool?": `ReadingRepository.latestSession` keeps only rows whose `subjectId` is the pool's, so the older test is given as the last.

It is a confident wrong answer, and it would happen on real notes: the rehearsal's copy of the real notes holds one reading note with no subject whose words name the subject, and three measure names that exist both under a subject and under none.

## Rule

Nothing stored changes, no filer request changes, `Lookups.matching` is not touched: the saved recording must still replay. Everything here is on the reading side.

**Terms.** A *loose* reading has no subject. Its *note's words* are its record's quote and the whole text of its note. Words *name* a subject when `ReadingQuestions.norm` of the words holds `norm` of the subject's name, or of one of its other names, as a run of whole words ("pool" is not in "carpool"). Two metrics are the *same measure* when `norm` of any of label, key and other names of one equals any of the other's.

1. **A loose reading goes to the subject its note names.** In `ReadingRepository`, where the visible rows are read: a loose reading whose note's words name **exactly one** subject that has a metric of the same measure (among the subjects the caller may draw: only those with a visible reading) is treated as a reading of that subject and of that subject's metric (subject id and name, metric id and label). Every query of the repository works from these rows: `latest`, `series`, `all`, `latestSession`, `sessionsFor`, `metricsFor`, `findMetric`, `catalog`, `summaries`, `answer`. So the question matcher, the answers, the readings list and the lookup `Lookups.readings` all see it the same way. A loose metric none of whose readings stay loose is no longer in the catalog.
2. **A session is the whole record.** `latestSession`: the newest record holding a reading of the subject (after rule 1); its rows are all of that record's rows whose subject is this one or none, in the order said. So the pool test above is given with all three values even though the pool had no "alkalinity" before.
3. **Otherwise a list, never a sentence.** A reading that is still loose after rule 1, of the same measure as what is asked, and newer than the newest reading the answer would give:
   - `LastValue` whose metric has a subject, and `LastSession` (same measure as any metric of the subject): the answer is a list with the existing heading `AnswerWriter.LIST_MATCHES`, kind `LIST`, written by code, the hosted model not asked. Its notes: the loose notes concerned, newest first, then the note the sentence would have given.
   - `LastValue` whose metric is itself loose: unchanged (it already gives the newest).
   - The lookup `Lookups.readings(subject, metric, lastN)` with a subject: such loose rows are added to what it returns, with `subject` null. (Written for card 08 as a tool for the hosted model; nothing in the app calls it today, so the hosted model has no readings tool. Corrected after the build.)
4. A loose reading older than the newest, naming no subject, changes nothing.

No new wording. The trace keeps its existing steps (`readings`, `last_session`), with the ids of every note shown.

## Out of scope

- A subject the filer split in two ("Pool" and a second subject for the same pool). Seen in the rehearsal's copy; it is a filing matter (card 53c's "Same as" mends it by hand).
- "What was the pool's alkalinity?" when alkalinity was only ever filed loose: it goes to search as today (a list or a quote of the note, not a wrong sentence).
- `ReadingHook` (the attention mark made at filing) and `SearchIndex`: stored, so untouched.

## Acceptance checks

Write the failing tests first and see them fail. Invented notes only. Pool has "Pool pH 7.8 chlorine 1.0" ten days ago, filed with the subject.

1. A newer note "Pool test: pH 7.4, free chlorine 2.5, alkalinity 90", three days ago, filed with no subject:
   - "What was the pool pH last time?" gives 7.4 as the last and 7.8 as "Before that".
   - "How is the pool?" gives the newer test with 7.4, 2.5 and 90.
   - "What was my pH last time?" gives 7.4, and 7.8 before that.
   - the readings list (`summaries`) counts two pH values under the pool, newest 7.4, and has no second pH line.
   - `Lookups.readings("pool", "pH")` gives 7.4 first.
2. The newer note is "Tested the water: pH 7.4" (names nothing), no subject: both pool questions give a list, heading "Notes that match:", kind `LIST`, the newer note first and the pool's last note second; no sentence, and "7.8" is not said as the last. `Lookups.readings("pool", "pH")` holds the loose row, subject null.
3. Two subjects with pH (pool and spa) and a newer loose note naming both: it stays loose, so the pool question gives the list.
4. A loose pH note older than the pool's newest, naming nothing: the sentence is as today and the loose value is not in "Before that".
5. A loose note that names the pool but holds only a measure the pool has never had: nothing moves ("How is the pool?" as today).
6. Whole words: with a subject "Pool", a loose pH note saying "carpool" is not the pool's; "pools" is.
7. Private: a loose reading in a Private note is never drawn or moved when the caller may not draw Private notes, and a Private subject is never the one a loose reading goes to.
8. A loose "temperature" when no subject has one: unchanged.

Both gates:
- `./gradlew.bat :app:understandingGate` (plain): no bar moves.
- `./gradlew.bat :app:understandingGate "-Pfiled=app/src/test/resources/filer/scorecard-replies-20261226.json"`: the `recording` check still passes (no request changed), probe W 0, `q047` and `q048` right. Marks may rise, never fall.
- The same with `scorecard-replies-20261226-first.json`: only total N 4 (floor 5) fails, as before.

## Risks

- A long note that mentions the pool in passing and holds a loose pH of something else is given as the pool's. It needs both the name and the same measure, and the answer shows the note under it.
- Someone who logs the same measure for himself with no subject and for a named subject ("weight" for the dog) gets a list, not a sentence, for the named one whenever his own is newer. Safe, but less than before; watch for it on the real notes.

## What was built, and what differs

2026-12-26. PC only: not installed, nothing sent, nothing committed by the builder. The database stays at version 6.

**Built**
- Rule 1 is in `ReadingRepository`: a reading with no subject is read as a subject's when its record's quote, or the whole text of its note, names exactly one subject that has the same measure. Every query of the repository works from these rows. The word matching is the small `LooseReadings` object in `domain/ReadingRules.kt`. The readings query now also fetches the note's text.
- Rule 2: a session is the newest record's rows that are the subject's or have none.
- Rule 3: `ReadingRepository.looseAfter` finds the newer readings that are still loose. The Ask engine then gives a list ("Notes that match:", the loose notes newest first, then the note the sentence would have given), traced the way plain search traces a list. `Lookups.readings` with a subject puts those rows first, with no subject.

**Differs from the card, or goes beyond it**
- "A subject that has a metric of the same measure" counts only metrics with a reading the caller may draw, not ones known only from Private notes.
- If a subject has two metrics of the same measure, the loose reading joins the one read most recently.
- `ReadingRepository.answer` returns a sentence or nothing, so where the rule asks for a list it returns nothing. Nothing in the app calls it, only tests.
- `Lookups.readings` adds at most `lastN` loose rows, so the reply stays bounded.
- The hosted model has no `readings` tool today: nothing in the app calls `Lookups.readings`. It was changed as the card says, and only tests exercise it.

**Tests**
- Added: nine in `ReadingsTest` (acceptance 1 to 8), one in `AskLookupsTest` (the tool), one in `AskEngineTest` (the list, its trace and "Why this answer?"). `AskTestSeed` gained `filed`, a reading note filed with or without a subject. Seven of the new tests failed before the change; the other four guard behaviour that had to stay.
- Changed: `AskQuotedAnswersTest` requires every answer writer to be listed, so the new `readingList` was added to it.
- Removed: none.

**Results**
- Unit tests: 1691 run, 0 failed, 2 skipped.
- Plain gate: all bars hold; A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0.
- Filed gate, `scorecard-replies-20261226.json`: all bars hold; no request unrecorded or unused; A 45, B 35, C 8, N 5, P 7, M 12, W 0, I 0; probe A 39, B 12, C 7, P 2, M 0, W 0. `q047` and `q048` are right sentences (7.4 as the newest).
- Filed gate, `-first`: only total N 4 (floor 5) fails, as before.
