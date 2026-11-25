# 38 · Search by meaning: fusing word, sound and meaning; topic by meaning

**Status: accepted 2026-11-24, not built.** Design: [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) sections 3 (Route A) and 5. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

| | |
| --- | --- |
| Size | Medium (two days) |
| Suggested builder | Opus (thresholds, fusion, and a classifier that must not be allowed to invent) |
| Depends on | 28, 30, 32, 34, 37 |
| Needs the phone | Yes: ten questions of the owner's own |
| Needs an API key | No |

## Goal

"What music have I found recently?" finds "I discovered the band Liquid Mike today". A question about something never noted still gets "I don't have a note about that." And a note the rules left as `other` gets a topic, on the phone.

## Scope

### A. The retriever

1. `ask/Retriever.kt` replaces the body of `Lookups.rank`. Sources: keyword (card 28), sound (card 30), structure (card 32's topic and stance filters as a ranked list), and **meaning**: the question is embedded and compared with every stored vector the caller may see (a plain scan; dot product of unit vectors); the top 20 above a floor.
2. **Fusion:** reciprocal rank, `score = Σ 1 / (60 + rank)` over the sources that returned the note; then the small fixed boosts (topic or stance agrees with the question's hints; subject or item above title above quote; current above superseded; newer on a tie). A record and its capture are one result (the record wins).
3. **Was anything found?** A result list is "found" only if its top note has a rare-word match (card 28) **or** a meaning score at or above the model's threshold (from card 36, stored beside the model id). Otherwise the middle band or "no note" (card 29's wording). The date range, when given, is a hard filter before fusion.
4. With `NoEmbedder`, the capability off, or vectors not ready, the meaning source returns nothing and everything else works as after card 30. The answer's "Why this answer?" says which sources contributed ("found by meaning", "found by its words", "found by sound").
5. `privateMatchCount` uses the same retriever over Private rows and returns a number only, as today.
6. The question's vector is never stored: not in the trace, not in a log.

### B. Topic by meaning (the phone's own understanding, `local-1`)

7. `assets/topic-examples.jsonl`: about 15 invented example sentences per topic and per new kind (opinion, wish, life-log event), written for this app. Their vectors are computed on the phone on first use and cached.
8. After the rules have filed a note, for each record: nearest examples (bundled ones plus the owner's own re-filed records from card 34's `Examples`) vote on the topic. If the best agrees with the second and its score is above a threshold, and the record has no topic, set it.
9. **Limits, enforced in code and tested:** the step may set `category` on any record. It may change `kind` only from `OTHER`, only to `EVENT`, `OPINION` or `WISH`, and only when a word cue from card 33's lists is also present in the quote. It may never produce `TASK`, `READING`, `PLACED` or `LOAN`, never change a pinned record, and never touch a record a hosted extractor produced. The extraction's name is then `local-1`.
10. It runs inside the embedding pass (the note's vector is already there), so it adds no model load.

## Out of scope

Hosted anything. Re-ranking with a second model. Summaries. Clustering.

## Acceptance checks

- **Unit (fake embedder with hand-made vectors):** fusion order; a note found only by meaning is returned and labelled; a date filter removes a near note outside the range; the "found" rule both ways.
- **Unit:** the limits in item 9, one test each, including an example set poisoned to say "task".
- **Unit:** Private rows never appear in results without `includeSensitive`, by any source; the trace holds no vector.
- **Scorecard, with the real model (the skipped-when-absent pattern) and written in the log:** right note first at least 88%; top three at least 96%; missed at most 3%; "no note" at least 90%; at least 8 of the 10 "no shared word" questions; topic right at least 80%; filed `other` at most 20%; W = 0, I = 0. Held-out reported separately.
- **Real phone:** ten questions in the owner's words about notes he made that week, worded differently from the notes. Write how many found the note first, and the two worst. One step at a time.

## Notes and risks

- If the "no note" bar falls, raise the meaning threshold before touching anything else. An answer for everything is the failure this card must not introduce.
- The examples file is part of the app's behaviour: changing it is a version change (`local-2`) and a background re-read.
