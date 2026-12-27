# 65 · A reply cut short is asked for once more, with more room

**Status: built on the PC 2026-12-26, not installed; paid check passed 2026-12-26.** Card written 2026-12-26. Found by card [52b](52b-instruction-f5-from-real-speech.md) item 8: at effort "medium" (D108) 2 of 45 spoken-shaped notes, the two longest (`s10`, `s25`), were stopped at the 4,000 tokens the filer allows for a reply, thinking included. The phone then filed each itself and the 0.26 cents each had cost bought nothing (log, 2026-12-26, last entry). The owner's own notes are often long.

**Buildable on the PC with nothing sent: yes.** **Needs from the owner:** nothing to build (no new sentence). A yes before the paid check in "Acceptance checks" (about 1 cent, invented notes).

| | |
| --- | --- |
| Size | Small |
| Suggested builder | Sonnet |
| Depends on | 46, 49, 52b |
| Needs the phone | No |
| Sends anything | Only the paid check, after the owner's yes |

## Rule

In `AnthropicFiler.extract`, when the first reply is a good HTTP reply whose `stop_reason` is `max_tokens`:

1. Send the same request **once** more. It is the first request with one thing changed: `max_tokens` is `FilerRequest.MAX_TOKENS_AGAIN` = 16,000. Nothing else differs: same model, instruction, effort, schema, note, word list and related items, built by the same code (`FilerRequest.body(text, maxTokens)`; the first call's default stays 4,000 so its bytes do not change).
2. The second request passes the same door as the first (`GatedPoster`, `Outbound.EXTRACT_NOTE`, the number blanking), so a switch turned off between the two stops it.
3. The second request may wait longer: `AnthropicFiler.TIMEOUT_AGAIN_MS` = 120,000 (the first stays 30,000). Both the coroutine limit and the request's own `timeoutMs` use it.
4. What the second reply gives is the result, by the existing reply table, with these differences:
   - cut again (`max_tokens`): `Failed("MAX_TOKENS", retryable = false)`, as today. **Never a third request.**
   - no reply in time (the coroutine limit or a socket timeout): `Failed("MAX_TOKENS", retryable = false)`. Not "TIMEOUT, try again": a try again would pay for the cut first reply and the long second one each time.
   - every other row as the table has it (429, 5xx, network, switched off: try again later; refusal, bad shape, no items: the phone's filing stays).
5. `ExtractResult.Ok.tokensIn` and `tokensOut` are the two requests added together, so the note's stored cost is what was paid. `onUsage` is told of each reply as now (the call does this already): check it, do not double it.
6. One debug event when a reply is cut and asked again (`DbgComponent.OUTBOUND`; a new `DbgCode` if none fits; `n1` the first reply's output tokens), so the phone check can see it in `peek.py events`. No note text in it.
7. Just before the second request the note is looked at again: it goes only if it is still there and not binned, still sendable (not Private, not kept back), its words are those that were sent, and the switches the first request needed still hold. If not, nothing more is sent: `Failed("MAX_TOKENS", retryable = false)`, and the phone's filing stays. What would go with it now (word list, related items, day) must also be what went.

`FilerRequest.MAX_TOKENS` stays 4,000 and the first request stays byte for byte what it is (`src/test/resources/filer/request.json`, `AnthropicFilerTest.theRequestIsTheStoredOne`). The scorecard recording is keyed on the whole request body; it holds 171 replies, none cut, so nothing in it is asked again and it replays as before. The rehearsal's recording holds 111 replies, none cut.

## Why this and not something else (checked on Anthropic's pages, 2026-12-26)

- **Raising the limit for every request:** the limit is in the request body, so the recording would stop replaying (a new one is about 15 cents and the gate hangs on one reply in 171), for a fault in about 1 long note in 20.
- **Continuing the cut reply ("Resumable Messages", beta):** a request with an output format gets no token to continue from at `max_tokens`, and switching it on adds a field to every request. Not usable here.
- **Continuing by hand (sending the cut text back):** this model refuses a prefilled reply.
- **16,000:** Anthropic's suggested size for a request that is not streamed. This model allows far more, but a longer reply than that should be streamed, and the filer does not stream.
- Thinking counts toward the limit, so the cut replies may have held little or no answer: the second request starts from nothing and is paid in full.

## Cost (to tell the owner)

A cut note is paid for twice: the first reply (measured 0.26 cents) and the second. The second can cost at most about 0.86 cents (16,000 tokens out at $0.50 a million, plus the note in), so a cut note costs at most about 1.1 cents against 0.129 for an ordinary long one; what it costs in practice is measured by the paid check. Seen so far: 2 notes in 45 of the long spoken kind, 0 in 111 real notes at effort "low".

## Out of scope

- Any change to the instruction, the effort, the schema or the first request.
- Streaming.
- The day's spending limit is checked before a note's first request only (`canSpend()` in the pipeline); the second request can pass it by one reply. Left as it is; say so in "What was built".
- Card 42's question requests (`AnthropicAskModel`).

## Acceptance checks

Unit tests with a fake service (`AnthropicFilerTest`), no network:

1. First reply cut, second good: `Ok` with the second reply's records; exactly two requests; the second body equals the first except `max_tokens` (compare as parsed JSON with that one key removed, and assert the two values 4,000 and 16,000); the second request's `timeoutMs` is 120,000 and the first's 30,000; `tokensIn` and `tokensOut` are the sums; `onUsage` was told twice.
2. First cut, second cut: `MAX_TOKENS`, not retryable; exactly two requests.
3. First cut, second times out (socket timeout, and separately the coroutine limit with a short injected limit): `MAX_TOKENS`, not retryable.
4. First cut, second 429, 500, network error: the table's code, retryable. Second refusal, not JSON, no items: the table's code, not retryable.
5. First cut, the switch turned off before the second: the second is not sent; `SWITCHED_OFF`, retryable.
6. First good: exactly one request, `max_tokens` 4,000 (the stored request test still passes untouched).
7. `eachRowOfTheReplyTable`: its `max_tokens` row now makes two requests; correct its count of usages and say why in the commit.
8. Every existing test of the filer, the pipeline and the gates still passes: `:app:testDebugUnitTest --rerun`, `:app:understandingGate`, and the filed gate with `scorecard-replies-20261226.json` (no `recording` failure: nothing missing, nothing unused).

For the paid check (the lead runs it, after the owner's yes): `scoreFiler` for the spoken set must be able to file chosen notes only. Add an option `-Ponly=s10,s25` (ids, comma separated; refused with any set but `spoken` unless it is simple to allow everywhere; unknown ids refused), and have the report line for a note say when it was asked again, with each request's tokens and the seconds the second took. Then: `:app:scoreFiler -Pset=spoken "-Ponly=s10,s25" -PfirstTokens=1500 -PmaxCents=3`. The first request's room is cut to 1,500 on purpose: with only these two filed they go with few or no related items, so they might not be cut at 4,000 and the asking again would not be tried. Pass: both lines say `asked again` and both are filed by the model. Record cost and seconds in the log; the first request's share of the cost is smaller than for a real cut.

## Risks

- A long reply may take more than 120 seconds on a slow day: the note is then filed by the phone, as today, having cost more. The paid check's seconds say how near this is.
- An old report replayed from `app/build/reports/filer/replies-20261226-152742.json` (item 8) holds two cut replies and no second reply: under this card a replay of it asks again and finds nothing. It is a build file, not a gate; say what happens in "What was built".

## What was built, and what differs

**Built**
- `FilerRequest`: `MAX_TOKENS_AGAIN` = 16,000; `body(text, maxTokens = MAX_TOKENS)`.
- `AnthropicFiler`: a cut first reply is asked for once more. `timeoutAgainMs` and `firstMaxTokens` are constructor values with the card's figures as defaults.
- Rule 7: `Extractor` has a second `extract(text, stillMaySend)` that by default just calls `extract(text)`; only the filer overrides it. The pipeline's check uses `ExtractionRunner.lookAgain` (the context built again), `Sensitivity.sendable`, and the same switch test as the first request.
- `DbgCode.MODEL_CUT` (new): written when a cut note is asked again; `n1` is the cut reply's output tokens.
- `scoreFiler -Ponly=`: `spoken` only; unknown ids, an empty list and the Private `s41` are refused. `-PfirstTokens=` (200 to 4000, only with `only`): the report's first line says the run is not an ordinary one. In PowerShell quote `"-Ponly=s10,s25"`. A cut note's line reads `asked again: first 700 in, 4000 out; second 10 in, 1 out, 0.0 s`.

**Differs**
- The card's rule: nothing. The follow-up asked for one `extract` with a default argument; two functions were used so that no other extractor or test fake had to change.
- In the app a switch turned off between the two is now caught by rule 7 first: `MAX_TOKENS`, not tried again. Rule 2's `SWITCHED_OFF` is what the filer alone gives.

**To know**
- The day's spending limit is checked before a note's first request only; the second can pass it by one reply.
- Item 8's old report no longer replays well: the cut notes are asked again, nothing is recorded, and the retry takes later notes' replies (10 of 45 by the model). Add a second copy of each cut reply to a copy of the file first (43 of 45).
- Rule 7 also compares what would go now with what went (the lead's addition after the build): the blanked note, the word list, the related items and the day must be the same, so an earlier note made Private or binned during the first request is not sent again as a related item. If anything differs the note is not asked again.
- Found by a probe, older than this card and not changed: a note whose words are corrected while a request is out ends `DONE` with the filing of the old words, so it is not read again.

**Tests** (1711 run, 0 failed, 2 skipped; both gates pass, the filed one with 0 requests not recorded and 0 replies not asked for)
- Added, `AnthropicFilerTest`: checks 1 to 6, the debug event, may-not-go (one request), asked only after a cut reply.
- Added, `FilerPipelineTest`: left alone (sent again); made Private, binned, corrected, switched off, or an earlier related note made Private while out (not sent again).
- Added, `FilerScoreTest`: `only` and `firstTokens` and what they refuse; what is sent, and the report's lines.
- Changed: `eachRowOfTheReplyTable` counts 7 usages, not 6, because its cut reply is now two requests.
- Removed: none. `theRequestIsTheStoredOne` and `request.json` are untouched. `PrivateThingsTest` needed no line.

**The paid check (2026-12-26, 19:34, owner: "paid check yes"): passed.** `s10` and `s25`, each cut at the 1,500 tokens set for the run, were asked again and filed by the model. Second request: 5,596 and 5,359 tokens out, 21.3 and 22.4 seconds (16,000 and 120 allowed). The run cost $0.00902; a second request is about 0.33 cents, so a real cut note costs about 0.6 cents. Both replies needed more than 4,000 tokens with nothing beside the note: notes this long are cut at 4,000 every time (log, "card 65's paid check").
