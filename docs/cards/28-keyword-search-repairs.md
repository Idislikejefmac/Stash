# 28 · Word search repairs: weighting, stemming, dates in questions

**Status: accepted 2026-11-24, not built.** Design: [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) section 5. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

| | |
| --- | --- |
| Size | Small to medium (one to two days) |
| Suggested builder | Sonnet |
| Depends on | 27 |
| Needs the phone | No (one install check at the end of the block, with card 29) |
| Needs an API key | No |

## Goal

The plain search stops returning notes that share only a common word with the question, puts the note with the rare matching word first, and uses a date said anywhere in the question. No schema change, no new library.

## Context

Read in the code on 2026-11-24:

- `ask/Lookups.kt` `rank`: a note qualifies when **any one** of the question's words is found (`.filter { it.second > 0 }`), and is ordered by how many words matched, all words counting the same. "What size furnace filter do I need?" therefore ranks a Home Depot note above the size.
- `domain/Search.kt`: the stop list lacks "need", "should", "said", "any", "been", "lately", "recently", "want", "good", "like" as question filler, and `stem` only removes a final "s". The index itself uses SQLite's porter tokenizer, so the two disagree.
- `ask/AskEngine.kt`: the fallback calls `lookups.searchNotes(question, includeSensitive = false)` with no date range, so "What was the weather like last Tuesday?" ignores "last Tuesday".
- `QuestionDates.parse` accepts a date only when the whole phrase is a date.

## Scope

1. `ask/QuestionReader.kt` (pure): from a question, returns content words (stop words removed, Porter-stemmed), a `DateRange?` found anywhere in it, a soft "recent" flag ("recently", "lately", "these days": the last 14 days as a boost, never a filter), and the words left after the date phrase is cut out.
2. A Porter stemmer in Kotlin (`domain/Porter.kt`, the standard algorithm, with the published test words as a unit test). `Searcher.stem` keeps its name and calls it. Check `TaskText.stems` and `itemKey` callers: where a behaviour change would alter task folding or item identity, keep the old function under a clear name (`pluralStem`) and use Porter only for search.
3. A larger stop list for questions (question words, auxiliaries, pronouns, "said", "note", "noted", "tell", "know", filler). Keep content verbs out of it: "watch", "read", "buy", "park" are signals.
4. Weighting: for each content word, a weight from how rare it is across the indexed documents (the count comes from one query per word against `search_fts`; cache per question). Score = sum of weights of matched words, with the existing field tiers (subject or item, then title, then quote) as multipliers. A note qualifies only if its score is at least 35% of the best possible score for the question, **or** it matches the single rarest word. Tune the 35% on the non-held-out cases; record the value in the log.
5. Date ranges: extend `QuestionDates` to find a date phrase inside a question (the existing forms, plus "in October", "on Saturday", "over the weekend", "this morning"). `AskEngine`'s fallback passes it as `on`. With a date and no content words left, the newest notes in the range are returned (as `capturesOn` does).
6. Trace: the `search_notes` step records the content words, the date range in words, and how many candidates were dropped by the threshold.
7. Bump `Router.VERSION`; raise the floors in `eval/bars.json` to the new scores.

## Out of scope

Meaning search (cards 36 to 38). Sound matching (card 30). New question shapes and answer wording (card 29). FTS5.

## Acceptance checks

- **Unit:** Porter stemmer against its reference pairs; "recommended" and "recommend", "sleeping" and "sleep", "filters" and "filter" meet.
- **Unit:** `QuestionReader`: 25 questions with their expected words and dates, including "What was the weather like last Tuesday?" (range is that Tuesday; words: weather) and "Who did I have lunch with yesterday?".
- **Unit:** seeded database: the size note outranks the Home Depot note for the furnace filter question; "What's a good cheap red wine?" puts the wine note first; a question whose only shared word is "need" returns nothing.
- **Unit:** every existing `AskLookupsTest`, `AskEngineTest`, `SearchTest`, `TaskRulesTest` case still passes, or its change is listed in the hand-back with the reason.
- **Scorecard:** no bar falls; "right note first" rises (expected from about 60% to about 70%; write the real figure).

## Notes and risks

- Changing the stemmer can change which tasks fold together (card 05). That is why item 2 keeps the old function where identity depends on it.
- Do not lower a floor to make this card pass.
