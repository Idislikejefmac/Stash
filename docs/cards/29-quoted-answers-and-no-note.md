# 29 · Quoted answers, an honest "no note", and no confident wrong answer

*Status 2026-11-24:* Committed and installed; partly checked on the phone 2026-11-24, which found three noise problems (see the experiment log). (An older status line below is as of its own date.)

**Status: built 2026-11-24 (JVM only; the phone check is still to do). See "What was built, and what differs" at the end.** Design: [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) sections 5 and 6; decision D87. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

| | |
| --- | --- |
| Size | Medium (two days) |
| Suggested builder | Sonnet; hand to Opus if the two wrong answers are not at zero after two tries |
| Depends on | 27, 28 |
| Needs the phone | Yes: one install and six spoken questions (after a safety copy; install over the top) |
| Needs an API key | No |

## Goal

Every answer quotes the note it came from with its date, or says there is none. The two confident wrong answers in the audit become correct, and that bar is locked at zero.

## Context

The two wrong answers (probe file, questions "Where is my passport?" and "What do I need from Home Depot?"):

- The passport answer used the older placement because the newer note ("I moved my passport to the safe") was filed `other`.
- "I don't have anything for you to do at Home depot" was asserted although a note says what is needed there (card 08's "what differs": an empty task list is answered by code).

Card 33 will make both notes understood. This card makes the answer safe **even when a note is not understood**, which will always happen sometimes.

## Scope

1. **The answer shape** (`ask/AnswerWriter.kt`): a headline, then one line per source: `You said: "<quote>" · <age>, <weekday day month>`. The date is formatted on the phone from the capture's time and zone. Coded headlines stay where a route produced one. Add `AskResult.Kind.QUOTE` for "one clear note, no fields": the headline is the quote itself.
2. **From list to quote.** When the fallback search's top note clearly leads (its score is at least 1.5 times the second's, or it is the only one), show it as a quote answer with up to two "Also:" lines, instead of a bare list. Otherwise the list, headed "Notes that match:" (the "Without a model…" sentence goes; it is no longer a reason).
3. **Newer mention.** Before a `where_is`, `loans` or `last_event` coded answer is returned, ask the retriever for notes newer than the answer's source that mention the same item or subject and are not among the sources. If any: append `A newer note also mentions your <item>: "<quote>" · <age>`. The trace records the step.
4. **Empty is not "none".** When a typed lookup returns nothing for a named place, item or person, do not assert. Run the fallback search on the name. Notes found: show them ("I have nothing filed as a to-do for Home Depot. Notes that mention it:"). None: "I don't have a note about that." The unqualified list ("What do I need to do?" with no tasks) may still say "You have nothing on your list."
5. **The middle band.** When candidates exist but none passes card 28's threshold: "I don't have a note that clearly answers that. Closest:" with up to three. `miss_log` gets the question.
6. **More question shapes** in `ask/Router.kt`, each sending to an existing lookup or to the fallback with a kind hint: "have you seen / do you know where / any idea where X" → `where_is`; "did I (ever) V…" and "have I V…" → `last_event` with a yes or no headline; "when is / when's X" → fallback, quote answer; "what did I think of X / is X any good / did I like X" → fallback (card 32 gives it a typed lookup); "what was that X I…" → fallback with X as a word hint; "who recommended X / what did P recommend" → fallback. Keep them few and literal (card 08's rule).
7. Bump `Router.VERSION`. Set the W floor in `eval/bars.json` to 0 and note in the file that it is never raised.
8. **Added 2026-11-24 from card 27's baseline (these two override the wording above).**
    - **Never claim absence after a search.** Where this card says "I don't have a note about that.", write "I couldn't find a note about that." A search can miss, and the design counts "nothing" asserted when a note exists as W. With this wording a miss stays M. `Marker` recognises the new line as the "no note" answer; keep its marks otherwise unchanged.
    - **A to-do a newer note says is done (q017, the third W).** In an open-task answer, when a newer note mentions the task's thing with a plain done phrase ("I took out the trash"), leave the task out of the headline sentence and add a line under it: `May be done: <task>. A newer note says: "<quote>" · <age>`. The task itself stays open and no data changes. Add unit tests, including a newer note that mentions the thing without saying it was done (the task stays in the headline).

## Out of scope

New kinds and their typed lookups (card 32). Meaning and sound search. The hosted model. Read-aloud.

## Acceptance checks

- **Unit:** the passport case with the "moved" note filed `other`: the answer holds both the drawer and the newer-note line quoting the safe. With the note filed correctly (a seeded `PLACED` record): the safe, "before that" the drawer, and no newer-note line.
- **Unit:** the Home Depot case: never the sentence "I don't have anything for you to do at"; the furnace-filter note is quoted.
- **Unit:** every answer kind carries at least one source with a quote and a date, or is the "no note" line. A test walks every `AnswerWriter` output and asserts it.
- **Unit:** 20 new router cases and 10 that must not route.
- **Unit:** the 15 "no note" questions: at least 12 answer "I don't have a note about that." or the "closest" form; none gives a headline.
- **Scorecard:** W = 0 on all cases including held-out; A rises (write the figure; expected about 30%); no other bar falls.
- **Real phone, S25 Edge** (one step at a time, verified over adb): ask "Where are my glasses?", a question about something never noted, and four of the owner's choosing; each shows the quote and the date; "Why this answer?" names the newer-note step when it ran. Log it.

## Notes and risks

- A date is shown on screen, never placed in a trace argument that could be sent later; the trace keeps ids.
- The 1.5 ratio in item 2 is a starting value; tune on the non-held-out cases and write the value in the log.

## Noise fixes after the phone check (2026-11-25, JVM only)

- A word a note holds only in its picture's text is named on its line: `· Found in its picture: <word>` (new wording for the owner to review). Such a note is never the quoted headline.
- A newer note mentions "glasses" only if it says "glasses" (`Lookups.ONLY_PLURAL`; other plurals still meet their singular).
- An "Also:" line needs more than half of the question's weight in the note's own words, or some of it in a note of 25 words or fewer (`AskEngine.ALSO_SHORT_WORDS`). Requiring more than half for every note was tried and dropped: it made q036 (the movie question) confidently wrong by hiding the other movie note.

## What was built, and what differs

Built 2026-11-24. Scores and the phone steps: `docs/EXPERIMENT_LOG.md`, "Understanding scorecard". No schema change, no new dependency, no model, nothing run on the phone.

**Built**

- `ask/AnswerWriter.kt`: sources carry an age and the day ("Wed 18 Nov", in the note's own zone); the quote answer (`AskResult.Kind.QUOTE`); "newer note" and "May be done" lines (`AskResult.extras`); the new "no note" wording and headings.
- `ask/AskEngine.kt`: quote, list, closest or nothing after a search; the search on the name when a typed lookup is empty; the newer-note step (`newer_notes` in the trace); Private matches stop a quote answer; closest answers go to the miss log.
- `ask/Lookups.kt`: newer mentions, done to-dos, the strict "did I" lookup, dates for sources.
- `domain/DonePhrase.kt`: a later note says a to-do was done.
- `ask/Router.kt`: the new shapes; `Router.VERSION` is `r3`. `ask/Trace.kt` and `ui/AskAnswer.kt` to match.
- `eval/bars.json`: W 0 with no question named; A, A+B and A+B+C raised.
- Tests: `AskQuotedAnswersTest`, `DonePhraseTest`, `eval/NeverNotedTest`, 20 router cases and 10 that must not route, one screen test.

**Differs from, or adds to, the card**

- **A quote answer needs more than leading.** The first note must also hold every content word of the question, no Private note may also match, and it is not used when only a person's or subject's name was searched for (an empty "loans" or "about" lookup) or after a model gave up. The lead is 1.5 as the card says (on the cases that are not held out, 1.0 gives one W; 1.25 to 3.0 give none, with A falling as it rises).
- **The "closest" form** is also used when notes pass card 28's threshold but the first holds neither every word nor half of the question's weight (`AskEngine.CLEAR_SHARE` 0.50, tuned on the cases that are not held out; at 0.4, 8 of 10 never-noted ones were hedged, at 0.5, 9, at 0.6, 10, while more questions with a right note got the hedged heading: 8, 15, 21). The marks do not change with it.
- Item 8's wording is applied to the closest heading too ("I couldn't find ...").
- Newer notes: up to 2 about one thing and 3 under one answer, newest first. A note mentions the thing when it holds every word of one of its names, or has the same subject. "Did I ...?" answers get them too. The step is in the trace every time it runs, found or not.
- "May be done" is strict: the task's own verb in the past ("buy" and "get" count for each other), said as "I" or "we" or with no subject, then every word of the thing in the same clause, and the task's "out" or "up". If every task on a list may be done, the headline says so.
- "Did I ...?" answers only "Yes", from an event that holds every word and does not deny it, on the day named if one was. Otherwise it is a search. It never says "No".
- "When is", "what did I think of", "is X any good", "did I like", "what was that X I ...", "who recommended", "what did P recommend" are plain searches on the words that name the thing. There is no separate kind hint.
- The screen: "From these notes:" and the title on each source are gone; each source is one line (what he said, age, day). A day in an earlier year has the year.
- The trace's stored answer holds the added lines, and their notes are in its source ids, so a purge blanks them.
- `docs/PROVIDERS.md`: the row about a question outside the fixed patterns has the new wording.

**New wording for the owner to review**

1. I couldn't find a note about that.
2. Notes that match:
3. I couldn't find a note that clearly answers that. Closest:
4. I have nothing filed as a to-do for Home Depot. Notes that mention it:
5. You said: "..." · 6 days ago, Wed 18 Nov
6. You said this · 6 days ago, Wed 18 Nov (under a quoted headline)
7. Also: "..." · 6 days ago, Wed 18 Nov
8. A newer note also mentions your passport: "..." · 5 days ago ("the tile cutter" for a borrowed thing)
9. May be done: Take the trash out tonight. A newer note says: "..." · yesterday
10. Everything on your list may be done. / Everything on your list for Costco may be done.
11. Yes. You took the trash out yesterday.
12. Why this answer: "I checked for newer notes that mention the same thing and found 1 note."
13. Why this answer: "I checked newer notes for to-dos they say are done and found 1 note."
14. Why this answer: "I looked for something you did like "..." and found 1 event."
15. Why this answer: "No note clearly answered it, so the app showed the closest ones."
16. Why this answer: "Nothing matched, so the answer says I couldn't find a note about that."
17. Why this answer: "The answer quotes the one note that matched best, chosen by the app, not the model."
18. Why this answer, the kind of question: 'did I', 'what did I think', 'when is', 'what was that', 'who recommended'.

**Scorer changes (please check)**

- `Marker` judges a quote answer as a sentence (A or W, never B). The card added the kind; judging it as a list would have hidden a wrong headline.
- `UnderstandingScorecard` counts the notes quoted in the added lines as quoted on screen, and checks those lines for Private words and invented quotes. Without this q001 stays W.
- The marker reads facts from the headline and every quoted line, so a quote answer whose fact is only under "Also:" can score A. One does (q036). Not changed.

**Existing tests changed**

- `AskEngineTest`: router `r3`; the `newer_notes` step; one matching note is now quoted; an empty "where is" gives the closest heading; the new "no note" line.
- `AskRouterTest`: `r3`; "When is my dentist appointment" left the not-routed list (it is a "when is" shape now); the "why" wording.
- `AskScreenTest`: the source line replaces "From these notes:" and the heading's new name.
- `MarkerTest`: the new "no note" line.

**Known limits**

- A note that holds every word of a question is quoted even if it does not answer it; the quote and its date are what is claimed.
- A newer-note line can be about something else with the same word (any later note about "the dog" under "when did I last wash the dog"), and misses a note that uses another word.
- "How have I been sleeping" and "What do I want to watch" are list questions answered with one quoted note (both C).
- N did not change (5 of 15): the never-noted questions shown as "closest" are still M to the scorer.

**Not done**

- The phone check.

