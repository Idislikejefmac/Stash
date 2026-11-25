# 41 ◆ · Spike: can a small open language model sort Private notes on a capable phone? (optional)

**Status: accepted 2026-11-24, not built, not scheduled. The owner said yes (2026-11-24) to decision 8 in [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) (D92).** Design section 10.2. Read [00-READ-FIRST.md](00-READ-FIRST.md) and [card 12](12-spike-on-device-model.md) first.

| | |
| --- | --- |
| Size | Medium (two days), with a written verdict |
| Suggested builder | Opus or Fable |
| Depends on | 27, 32, 33 (so there is a phone-only score to beat); 38 if built |
| Needs the phone | Yes |
| Needs an API key | No |

## Goal

Find out, with numbers, whether a model of a few hundred megabytes running entirely on the phone files Private notes better than the phone's rules and meaning step do, by enough to be worth offering as something a person with a capable phone can add. An experiment with a written result; nothing in `src/main` changes.

## Context

This is the companion to card 12. Card 12 tries the model Android may already provide (Gemini Nano: nothing to bundle, but in beta, on some phones only, and under Google's terms). This card tries a model the app would bring itself, which works on any phone with enough memory and is under an open licence.

Read on the pages on 2026-11-24 (re-read on the day; record in `docs/LICENSES.md` before fetching, D78):

| Item | Licence | Size |
| --- | --- | --- |
| Qwen3-0.6B | Apache-2.0 | official 8-bit file 639 MB; a 4-bit file about 400 MB (not checked) |
| Qwen3-1.7B | Apache-2.0 | official 8-bit file 1.83 GB; 4-bit about 1.1 GB (not checked). Ceiling measurement only |
| llama.cpp | MIT | native library |
| LiteRT-LM | Apache-2.0, Kotlin API listed as stable | native library |

Check each model **file's** own licence, not only the family's: some sizes in a model family are sometimes published under research-only terms (from memory, not checked for this family). Anything not Apache-2.0, MIT or BSD: stop and ask.

D81 already decides the outcome's ceiling: a model of this size is never the default and never in the APK.

## Scope

1. Debug source set only (`app/src/debug/java/app/stash/debug/localmodel/`), a debug screen, `debugImplementation` dependencies. The model file is pushed to the phone by hand, as the speech pack is.
2. Run the non-held-out corpus notes through the model with card 39's prompt `p2` shortened, asking for JSON, parsed by `ExtractionJson`. Try with and without the runner's grammar or schema constraint. Results to `files/debug/localmodel-results.jsonl`, scored by card 27's scorer (a `--from-file` path).
3. Measure on the S25 Edge: load time; seconds per note; memory while loaded (PSS); battery over 50 notes; whether it runs in the background worker; what happens when Android kills it. Convert to a mid-range estimate (times three), and state the smallest memory size a phone would need.
4. Compare, in one table: rules-3 alone; rules-3 with the meaning step (if card 38 is built); this model; the hosted model's recorded scores (if card 39 is built).

## Out of scope

Wiring it into the pipeline. Delivering a model to other people's phones (card 26l's question). Answering questions with it. Fine-tuning.

## Acceptance checks

- `docs/LICENSES.md` entries, dated, before any download.
- `docs/EXPERIMENT_LOG.md`, "On-device language model (card 41)": the comparison table, the measurements, the estimates.
- **Verdict line**, one of:
  - **Worth offering:** at least 10 points better than the phone's own route on filed-`other` and on multi-part splitting, tasks found at least 90% with false tasks at most 5%, reading numbers at least 95%, under 15 seconds a note and under 1.2 GB while loaded on the mid-range estimate, and it runs from the background worker. Recommend a follow-up card: an opt-in pack for Private notes.
  - **Not yet:** say which bar failed and what would change the answer.
  - **No:** the phone's own route is as good or better. Close the question for a year.

## Notes and risks

- Small models are weakest at exactly the parts that matter here: exact numbers and not inventing a to-do. Read the false-task and number rows first.
- Invented corpus sentences only. No real note goes through this screen.
- Keep the debug code afterwards as the record of the experiment.
