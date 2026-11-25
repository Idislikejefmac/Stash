# 37 · Meaning vectors: the model in the app, the table, and the job that fills it

**Status: accepted 2026-11-24, not built. Build only if card 36's verdict is Pass (or the owner accepts a Partial).** Design: [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) sections 3, 4 and 10.1. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

| | |
| --- | --- |
| Size | Medium to large (two to three days) |
| Suggested builder | Opus (a migration, a native model, a background job, memory limits) |
| Depends on | 36 (its verdict names the model, file and runtime), 32 |
| Needs the phone | Yes: migration over his notes; memory and battery over a day |
| Needs an API key | No |

## Goal

Every note and record has a meaning vector, made on the phone, kept in a table that can be thrown away and rebuilt. Nothing reads the vectors yet (card 38 does). Nothing is sent.

## Scope

1. **The seam.** `meaning/Embedder`: `val id: String` (model and file version, e.g. `minilm-l6-v2-q8/1`), `val dim: Int`, `suspend fun embed(texts: List<String>): List<FloatArray>` (unit-length vectors), `fun release()`. `NoEmbedder` (returns nothing; used when the capability is off, the model is missing, or the build has no runtime). `OnnxEmbedder` (or whichever runtime card 36 chose) with the Kotlin word-piece tokenizer moved from the spike into `meaning/`.
2. **The model file** ships in the APK's assets (about 23 MB for the first candidate), with its vocabulary and licence text under `assets/licenses/`. Its sha256 is checked at first load. The loader also accepts a pack directory, as the speech loader does, so that bundling stays a build choice (D82 point 5).
3. **Capability** `MEANING_SEARCH` ("Find notes by meaning", default on, no permission), with its explanation card text from the design's section 9 added through `ExplanationTexts.of`. "What leaves my phone" gains **no row** (it sends nothing); the card-23 test that pairs capabilities with cards must pass.
4. **Storage, version 7.** Table `embedding` (`doc_id` primary key, `doc_type`, `capture_id` indexed, `model`, `dim`, `vec` BLOB of little-endian floats, `text_hash`, `created_at`). `MIGRATION_6_7` creates it empty; statements copied from `7.json`.
5. **What is embedded:** the same documents as the full-text index (`SearchDocs.recordBody`, `SearchDocs.captureBody` without picture words). One vector each.
6. **The job.** After projection (an `AfterProjection` hook) the capture's documents are queued; `pipeline/EmbeddingPass` embeds what is missing or whose `text_hash` or `model` differs, oldest first, in batches of 16, from the existing WorkManager worker chain. The model is loaded for the pass and released at its end. It follows card 26e's memory rule: if free memory is under the guide, the pass waits. It never runs while a recording is being written out (one heavy model at a time).
7. **Backfill** on first run and on a model change: 200 documents per pass, charging not required, stops when the battery is under 20%.
8. **Private notes are embedded too** (it is on the phone) and are excluded by the reader, not here.
9. **Treated as words.** Purge deletes a capture's vectors in the same transaction. Backup (card 10) leaves the table out; "delete everything" drops it; `peek.py dump` prints counts, never vectors; no log line holds a vector.
10. Settings, under the card: "N of M notes ready for meaning search" and **Rebuild**.

## Out of scope

Using the vectors (card 38). Any hosted embedding. A vector extension for SQLite. Vectors for pictures or recordings.

## Acceptance checks

- **Unit:** tokenizer against the committed reference ids. `Embedder` contract with a fake (deterministic vectors) drives every other test; the real model is loaded only in a test that is skipped when the file is absent (the `RealPackImportTest` pattern).
- **Unit, migration:** a real version 6 file opens at 7 with every existing table identical; `embedding` empty.
- **Unit:** the pass embeds new documents, re-embeds on a text fix, on a model id change, and removes vectors on delete and purge; with `NoEmbedder` it does nothing and reports "0 of M".
- **Unit:** the pass never overlaps a transcription pass (fake clock and a fake busy flag).
- **Unit:** source scan: nothing under `meaning/` opens a connection; the network allow-list test still passes.
- **Real phone:** safety copy; install over the top; notes intact; after backfill Settings shows all notes ready; `dumpsys meminfo` after the pass is back within 10 MB of before; a note saved in aeroplane mode gets its vector. A day of ordinary use: write the battery share and any kill in the log.

## Notes and risks

- With the speech AAR absent (`NoTranscriber` builds), the chosen runtime may be absent too: the build must still compile and run with `NoEmbedder`.
- The APK grows by the model. Write the before and after sizes in `docs/LICENSES.md` with the entry.
- If idle memory with all libraries has still not been measured (HANDOFF, D83), measure it here and record it.
