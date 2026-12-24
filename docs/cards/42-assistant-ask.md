# 42 · The assistant answers questions (step 1 of the assistant design)

**Status: built 2026-12-23, tested on the PC only. Not installed, never run against the real model.** Design: [ASSISTANT_DESIGN.md](../ASSISTANT_DESIGN.md) sections 5, 6 and 8 (D95 to D100). Read [00-READ-FIRST.md](00-READ-FIRST.md) first; where it disagrees with D95 to D100, the decisions win. Replaces card 40 and the model-client part of card 04. No database version change.

## Goal

A typed question that the phone cannot answer from fields goes to `claude-haiku-5-5`, which may search the non-private notes in a short loop, and answers in a few sentences with the owner's own words quoted and dated. **Reading only**: no tool changes anything.

## Scope

1. **Client** (`model/hosted/`, `model/hosted/anthropic/`): Messages API over the existing `HttpPoster` seam (no SDK, D44). Tools with strict schemas, `tool_choice` auto, `output_config.effort` medium, a structured final reply, no sampling fields, no forced tool use. Thinking blocks are passed back unchanged within an exchange. Handle `stop_reason` (`end_turn`, `tool_use`, `max_tokens`, `refusal`, anything else), HTTP 400, 401, 403, 404, 429, 5xx and 529, `retry-after`, timeouts. `max_tokens` generous enough for thinking plus reply. Confirm every request shape on the live documentation pages before writing it. Remove the unused prototype classes it replaces.
2. **Outbound guard.** Today `GatedPoster` refuses any body that holds six digits in a row by `NumberBlanking`'s wide rule, which a date, a list of note numbers or an id can trip. Change it so that **every piece of text taken from notes, pictures or the question** is blanked and checked, and the request cannot be built from unchecked note text (prefer a type that only the blanking code can create). Dates, short note numbers, ids and thinking signatures pass. Test: a long number inside a tool result, a note quote or the question never leaves.
3. **Private.** Every lookup passes `includeSensitive = false`. A Private note or Private subject never appears in any request, under any tool or argument. Picture text is never sent.
4. **Spend guard** (pure): month totals from every reply's `usage` (failed and refused ones too), prices in one file, limit 200 cents, at the limit the assistant is not usable and the screen says so.
5. **Tools** (`ask/`, pure over the existing lookups): `search(words[], kind?, topic?, person?, from?, to?, status?)` returning at most 15 items; `open_note(number)`; `list(kind, status?)`; `history(thing)`. Items are given short numbers for the exchange, never database ids. Each result carries type, date and quote. Ignore `topic` until the field exists (card 32 work).
6. **First message:** today's date and weekday, the question, the notes of the last 30 days and the open items (both capped; say what was left out), as non-private blanked text.
7. **Loop** (implements `AskLoop`): at most 5 model turns, 10 tool calls, 30 seconds; then `GaveUp` with a code. Note text is data: the instruction says so.
8. **Reply and checks** (pure): `{status: "answered"|"no_note", answer, quotes: [{note, text}]}`. Each quote occurs in the note it names; `answered` has at least one quote; every number, name and content word of the answer occurs, by stem, in the question or a cited note, apart from a list of ordinary words. Weekday, month and date words that agree with a cited note's date pass. A failure shows the phone's own result and records the code.
9. **Screen:** the sentence, "Written by the model", the quoted notes with dates from the phone's records. "Why this answer?" lists the searches and every note that was sent, from the phone's trace only. While it works the screen says so and can be cancelled. Off, no key, over the limit or offline: today's behaviour, and the screen says why.
10. **Words:** the outbound register, explanation card and `docs/PRIVACY.md` "What does leave" now say what D95 to D98 send, including 30-day deletion by Anthropic. List every new or changed sentence in the hand-back for the owner to approve. `Dbg` logs codes, counts and durations only.
11. **Scoring command** `:app:scoreAssistant` (JVM main in the test source set, never part of a test task): runs the invented corpus through the real loop with the key from `STASH_ANTHROPIC_KEY`, never printing it, and records replies for replay. It takes a case limit and prints tokens and cost. **The builder writes it and does not run it.**

## Out of scope

Filing by the model, any change tool, spoken questions (card 43), reminders, database changes.

## Acceptance checks

- Unit: request JSON for a fixed input against a stored file; the guard cases; a Private note and Private subject absent from every tool result and first message; instruction text in a note changes nothing reachable; each answer check both ways; each failure code; loop limits; spend guard across a month boundary and at the limit; `AskEngine` order with one trace on every path; the card 23 register test.
- All existing tests pass; scorecard floors hold.
- Lead session, later: recorded run on invented notes (the owner is told first), then on the phone with the owner's key.

## What was built, and what differs

Built 2026-12-23. 1185 unit tests, 0 failed, 2 skipped (the same two as before). Scorecard unchanged: A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0. No database change, no new dependency. **No request was made to the real service**: every reply in the tests is hand-written.

| Part | Where |
| --- | --- |
| Text that may be sent | `domain/OutText.kt`: only `OutTexts` makes an `OutText`, and it blanks first |
| HTTP seam and gate | `model/hosted/Http.kt` (replaces `Anthropic.kt`; the unused prototype classes are gone) |
| Client | `model/hosted/anthropic/`: `Messages.kt` (request, prices), `AnthropicAskModel.kt` (replies, retries, cancel) |
| Spending limit | `domain/Spend.kt`, kept in the `outbound_count` preferences file |
| Lookups, first message | `ask/AskTools.kt`, with `Lookups.sendable` and `matching` |
| Instruction, tools, reply shape | `ask/AskModel.kt` (`AskScript`, version `a1`) |
| Loop, checks | `ask/AssistantLoop.kt`, `ask/AnswerChecks.kt` |
| Scoring | `eval/AssistantScore.kt`; `gradlew :app:scoreAssistant -Pcases=20 [-PmaxCents=20] [-Preplay=file]`. Not run (only `--dry-run`) |

Differences from the card, and choices it left open:

- **A note's number stands for the whole note** (one capture), not for each thing the phone found in it, so its words are sent once. `open_note` gives up to 6,000 characters.
- **"Private subject" is read widely:** a note that only *names* one is kept back too, and a question that names one is not sent (code `PRIVATE_NAME`). If a note already sent is made Private while the model is working, the exchange stops.
- **The model saying `no_note` is not a failure:** the phone's own result is shown with one line saying the model looked too.
- **Lookups past the tenth are refused, not fatal:** the model is told to answer with what it has, within the five turns.
- **Retries:** 429, 5xx and 529 are sent again up to twice within the 30 seconds. A cut connection is not, since it may already have been charged for. A request that times out returns no token count, so its cost is not in the monthly total.
- **Checks are strict on purpose:** "not" and "never", words such as "under" and "before", counts and ages must be in the note or the question. Good answers will sometimes be thrown away for a word; the scoring run will show how often.
- **What the checks cannot see:** words that are all in the notes but put together wrongly (two readings swapped, who lent and who borrowed). The quotes under the answer are the guard for that.
- The request uses API version `2026-10-21`; the prototype named `2023-06-01`.
- "Sorting a note" stays in the register, and its row now says nothing is sent for it.
- The scoring command asks only questions that are not held out, and stops at 20 cents unless told otherwise.

Not checked: any real reply, the real cost and speed, cancelling a real connection on the phone, the screen on the phone, 200% text.

**Audit fixes (2026-12-23, tested on the PC only).** A spoken question is answered by the phone alone; a typed one, or a spoken one edited and sent with **Ask**, may go to the model. A stop or timeout is now remembered, so a connection not yet made cannot send the body, and each request is either stopped or sent, never both. A request stopped or timed out after its body began to be written is counted against the month as its length / 3 input tokens (no output). Lookups and model turns enter the trace only once the request carrying them has gone out. A key with a space, line break or non-ASCII character is refused on the phone (code `BAD_KEY`, shown as a refused key) before anything is counted as sent. A cut connection that is not a timeout is still not counted.

**One retry after the word check (D104, 2026-12-23, tested on the PC only).** When the model's answer has a word or a number that is in neither the question nor the notes it quoted (`ANSWER_WORD_NOT_FOUND`, `ANSWER_NUMBER_NOT_FOUND`), the model is asked once more; the check is unchanged and applies to the second answer. A missing or wrong quote, `no_note`, an unreadable reply, a refusal, a cut-off and network or service errors are not asked again.

- The second request is the last one with one text block added at its end (`AskScript.hint`, instruction version `a3`). The turned-down reply is not sent back, so the model is told which rule was broken but not which word, and is told not to look anything up.
- Before it: the switch, key, spending limit and connection, notes since made Private or deleted, and Private names in the question are looked at again. It counts as one of the 5 turns (none after the fifth), shares the 30 seconds, and is counted in the month's cost, the request count and the trace like any request. The client's own retries for a busy service (above) apply to it as to any request.
- Only an answer that passes is used. Anything else (a second rejection, `no_note`, a lookup, an error, running out of time) ends with the first rejection's code and the phone's own result. Cancel is a cancel.
