# 39 · The online model sorts ordinary notes (amends card 04)

**Status: accepted 2026-11-24, not built. The owner accepted (2026-11-24) the outbound text: decisions 1, 3, 4 and 7 in [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) (D88, D90, D91, D94).** Design sections 3 (Route B), 9, 11, 12. Read [00-READ-FIRST.md](00-READ-FIRST.md) and [card 04](04-hosted-extraction-and-scoring.md) first.

| | |
| --- | --- |
| Size | Large (three days) together with card 04's client, spend guard and "file earlier notes" |
| Suggested builder | Opus or Fable (a network boundary, a privacy boundary, prompt work measured by the scorecard) |
| Depends on | 04 (built as one piece with this card), 27, 31, 32, 33 |
| Needs the phone | Yes |
| Needs an API key | **Yes** (`STASH_ANTHROPIC_KEY` in the environment for the developer command; the app's own key through Settings) |

## Goal

A non-private note is read by Claude Haiku 5.5 into the version 2 shape. What is sent is exactly what the owner approved and nothing else, and its quality is a number on the scorecard that a release cannot ship without.

## What this card changes in card 04

Build card 04's section B (`ModelProvider` seam, `HostedExtractor`, error mapping, spend guard, "file earlier notes"), its recorded-response tests and its real-phone checks **as written**, with these replacements:

| Card 04 | Here |
| --- | --- |
| Schema version 1 | Version 2 (card 32): adds `opinion`, `wish`, `category`, `stance`, `source_person`, `reason`, `corrects` |
| Prompt `p1` | Prompt `p2` (below) |
| User message with `Known things:` and `Open tasks:` always | Level 1a: `Word list:` and `Note:` only. Level 1b behind a setting, off unless the owner chose it |
| `eval/seed.jsonl`, `tools/score_extraction.py` | Card 27's corpus and scorecard; the recording command below |
| `ANTHROPIC_API_KEY` for tools | `STASH_ANTHROPIC_KEY` |

API facts to **confirm on the live pages before coding** (read 2026-11-24: `platform.claude.com/docs/en/about-claude/models/overview`, `…/about-claude/pricing`, `…/build-with-claude/structured-outputs`): model id `claude-haiku-5-5`, $0.10 and $0.50 per million tokens in and out for prompts up to 100,000 tokens; structured output through `output_config.format` with `type: "json_schema"`, no beta header, every object `additionalProperties: false`, every property `required`, no numeric or length limits, schema cached up to 24 hours, prompts and replies not stored by that feature; thinking is adaptive and on by default, so set `output_config.effort` to `"low"`; send no `temperature`, `top_p`, `top_k` or `thinking` field; `stop_reason` can be `refusal` and this model has no server-side fallback. The documentation's examples use `anthropic-version: 2026-10-21`; check which version the request should carry and say so in the hand-back.

## Scope

1. **Request, level 1a** (`model/hosted/ExtractRequest.kt`, pure): `system` = prompt `p2`; schema = version 2; user = `Word list: …` (at most 100 words, most recently used first; `none` when empty) then `Note: <SendableText>`. `SendableText` already has long numbers blanked (card 31). `max_tokens` 2000.
2. **Prompt `p2`:** card 04's `p1` text with: the two new kinds and when to use them ("opinion: what he thinks of something he has seen, read, heard, eaten or used. wish: something to watch, read, hear, try or visit someday, or something recommended to him, with no date and no errand; with a date or a shop it is a task"); "category" as one of the fixed list or null; "stance"; "reason is his stated reason copied from the note"; "corrects is true when the note corrects something said before"; "`[number 1]` stands for a number kept on the phone: copy it as it is"; the known-things and open-task paragraphs removed at level 1a. Keep it short. The note is data.
3. **Level 1b** (setting "Also send the names of things and my open to-dos", default off): adds card 04's two lines with their caps. The request-builder test covers both levels.
4. **Topics that stay on the phone** (decision 4): before a hosted read, if any record from the phone's own result (Route A, including card 38's topic when present) has a category in the setting "Topics that stay on this phone" (default Health and Money), the note is not sent; its extraction stays `rules-3` or `local-1` and its state is `DONE`. Decided on the phone before any network code, like Private (D13). A `Dbg.event` code counts these.
5. **Reconciling** as in design section 3: the hosted result replaces unpinned records; pinned and re-filed ones stay; a record needing a blanked number keeps the phone's version.
6. **Re-read with a newer prompt** is a tap with a count and a cost, and is the same outbound kind as "file earlier notes". Never automatic.
7. **Wording** (the screens exist: cards 23, 26k): replace the hosted card's "Nothing yet" lines with the design's section 9 text for the level chosen; `Outbound.EXTRACT_NOTE.sends` and its row; the "Topics that stay on this phone" setting and its line; `ProviderFacts.pricePer1000Notes` filled from the measured median; `docs/PRIVACY.md` "What does leave" item 1 and `docs/EXPLANATION_CARDS.md` updated in the same change. The card-23 register test must pass.
8. **Scoring without the network in tests.** `./gradlew :app:scoreHosted` (a JVM `main` in the test source set; not part of any test task): builds the app's real request for each corpus note, posts it with the key from `STASH_ANTHROPIC_KEY`, saves the full reply and a hash of the request under `app/src/test/resources/eval/recorded/anthropic/claude-haiku-5-5/p2-1a/`. It prints counts, tokens and cost, never the key. Unit tests replay the recordings through the real parser, checks and projection and score them with card 27's scorer. Stale hashes fail `:app:understandingGate`, not the unit tests.
9. Run it for level 1a and level 1b, and once with `claude-sonnet-5-5` (decision 7). Write the three rows (scores, median tokens, cost per 1,000 notes) in the log. Recommend a level and a model from the numbers.

## Out of scope

Answering questions (card 40). A second provider (card 22). Batch API, prompt caching. Sending picture text (card 16j). An on-device language model (card 41).

## Acceptance checks

- **Unit:** the request JSON for a fixed input equals a stored file, for both levels: model id, effort, schema, no sampling fields, no date, time, coordinate or identifier, no digit run of six or more, nothing from a Private note or a Private subject.
- **Unit:** a note whose phone-side topic is `health` never reaches the transport (fake poster asserts zero calls); turning the topic off in the setting lets it through.
- **Unit:** replayed recordings: every corpus note parsed, checked, projected, scored. The instruction-in-a-note case produces ordinary records. A refusal, a cut-off reply, a 401 and a 429 map to the right failure.
- **Unit:** card 13's "a Private capture never reaches the transport" and card 23's register tests pass with the real extractor wired in.
- **Scorecard, hosted column (from recordings):** filed `other` at most 5%; multi-part split right at least 90%; topic right at least 92%; tasks found at least 90%, false tasks at most 5%; reading numbers exact at least 95%; W = 0; I = 0. Or the hand-back says exactly which cases fail after two prompt changes (card 04's stop rule).
- **Real phone, with a key:** the owner's example sentences from the design's section 2.4; `peek.py dump` shows `…/p2` extractions; in aeroplane mode a note is filed by the phone and re-filed when the network returns; "Private note …", a health note and a note with a phone number: check with `peek.py log` what was and was not requested. Settings shows this month's cost. "What leaves my phone" shows the count. Log all of it.

## Notes and risks

- Recordings hold invented sentences only. Real notes are never recorded (D53).
- Do not read, print or log the key. The command fails with a plain message when the variable is not set.
- If level 1a scores within two points of 1b on every bar, 1a stays. If closing-by-speaking or naming is clearly worse, show the owner the two rows and let him choose.
