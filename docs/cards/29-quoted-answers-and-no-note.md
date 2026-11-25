# 29 · Quoted answers, an honest "no note", and no confident wrong answer

**Status: accepted 2026-11-24, not built.** Design: [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) sections 5 and 6; decision D87. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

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
