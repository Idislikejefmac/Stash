# 36 ◆ · Spike: a small meaning model on the phone (which model, which runtime, does it fit)

**Status: accepted 2026-11-24, not built. The owner said yes (2026-11-24) to decision 6 in [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) (D86) before any library or model is fetched.** Design section 10.1. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

| | |
| --- | --- |
| Size | Medium (two days), with a written verdict |
| Suggested builder | Opus or Fable (native libraries, a licence check, a measurement to interpret) |
| Depends on | 27; 26d (built: the speech engine and its ONNX Runtime) |
| Needs the phone | Yes: timings and memory on the S25 Edge |
| Needs an API key | No |

## Goal

A written answer, with numbers, to four questions: which small model finds the right note most often on the scorecard; how it can run inside the app beside the speech engine; what it costs in size, memory and time on a mid-range estimate; and whether every part is licensed for a product. An experiment, not a feature: nothing in `src/main` changes.

## Context

Read on the models' own pages on 2026-11-24 (re-read them on the day; record each in `docs/LICENSES.md` **before** downloading anything, D78):

| Model | Licence | Size |
| --- | --- | --- |
| `sentence-transformers/all-MiniLM-L6-v2` | Apache-2.0 | 22.7M parameters, 384 numbers; ONNX 90.4 MB, 8-bit arm64 file 23 MB |
| `BAAI/bge-small-en-v1.5` | MIT ("can be used for commercial purposes free of charge") | 33.4M, 384; ONNX 133 MB; no official 8-bit file |
| `thenlper/gte-small` | MIT | 33.4M, 384 |
| `intfloat/e5-small-v2` | MIT | 12 layers, 384; needs "query: " / "passage: " prefixes |

ONNX Runtime 1.28.2 (MIT) is already in the app inside the sherpa-onnx library, which exposes only speech functions. Whether app code can use that same runtime for another model is the open technical question.

## Scope

1. **Licences first.** Add each candidate model and each candidate library to `docs/LICENSES.md` with the page, the date and the exact licence line. Note the training-data caution (MS MARCO and others) for the lawyer review (Q48). Stop and ask the owner if any page says anything other than Apache-2.0, MIT or BSD.
2. **Quality on the PC, no phone.** A JVM test-only harness (`testImplementation` only) embeds the corpus with each candidate and scores, for the meaning source alone and fused with card 28's keyword source: right note first, right note in the top three, and the "no note" questions. Report the 10 "no shared word" questions separately. Try each model's full and 8-bit file. Output: one table in the log.
3. **Tokenizer.** A word-piece tokenizer in pure Kotlin (`debug` or test source set for now) checked against the reference tokenizer's output for 200 corpus sentences (the reference ids are generated once on the PC and committed as a fixture).
4. **Runtime on the phone**, debug source set only, tried in this order, stopping at the first that works:
   - (a) ONNX Runtime's Android library at the version matching the one inside sherpa-onnx, sharing the one native file (`pickFirst`); confirm the speech engine still transcribes a recording afterwards;
   - (b) LiteRT (Apache-2.0) with a converted model;
   - (c) plain Kotlin matrix code for the 6-layer model (no native code).
   Record for each tried: APK size added, whether speech still works, load time.
5. **Measure on the S25 Edge**, model loaded then released, ten runs each: milliseconds to load; milliseconds per sentence (10, 20 and 60 words); memory added while loaded (`dumpsys meminfo`, PSS); time to embed 1,000 corpus sentences (the backfill case); time to scan 10,000 stored vectors for one question. Convert each to a mid-range estimate (times three, D81, D84).
6. **Thresholds.** From the PC run, propose the meaning score below which a note does not count as found, per model.

## Out of scope

Wiring anything into the app (card 37). A vector database. Sending text to any hosted embedding service (never: D14 "won't"). Languages other than English (note what a multilingual model would cost, in one line).

## Acceptance checks

- `docs/LICENSES.md` has the entries, dated, before any download.
- `docs/EXPERIMENT_LOG.md`, "Meaning model (card 36)", holds: the quality table; the runtime result for (a) and, if needed, (b) and (c); the measurements; the mid-range estimates; the proposed thresholds.
- **Verdict line**, one of:
  - **Pass:** fused search raises "right note first" by at least 10 points over keyword alone, at least 7 of the 10 "no shared word" questions find their note, the "no note" bar holds, and on the mid-range estimate: under 150 ms a sentence, under 150 MB added while loaded, under 40 MB added to the app, speech unaffected. Name the model, the file and the runtime for card 37.
  - **Partial:** quality passes but a cost bar fails. Say which, and what the smaller option gives.
  - **Fail:** say why. Cards 37 and 38 are not built; keyword and sound search stand.

## Notes and risks

- Two copies of a native library with the same file name is the likeliest trap in (a). If the speech engine breaks, that route is closed; do not ship a patched engine.
- Use only invented corpus sentences on the phone and the PC. No real note goes through any of this.
- Do not remove the debug code afterwards; it documents the experiment (card 12's rule).
