# 30 · Names that sound alike: finding "Dune" in "doon"

**Status: accepted 2026-11-24, not built.** Design: [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) section 5. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

| | |
| --- | --- |
| Size | Small (about a day) |
| Suggested builder | Sonnet |
| Depends on | 27, 28 |
| Needs the phone | No |
| Needs an API key | No |

## Goal

A question that names something the speech engine wrote down wrongly still finds the note. No model, no library, no schema change.

## Context

The speech engine misspells names it has not seen ("doon part two"). The word list and `domain/Corrector` fix the ones the owner has taught it; everything else stays misspelt in the note. The audit's "Did I want to see Dune?" missed for this reason.

## Scope

1. `domain/SoundKey.kt` (pure Kotlin, no dependency): a phonetic key for one word, a Metaphone-style reduction: lower case; drop non-letters; collapse doubled letters; map sound-alike groups (c, k, q; s, z, soft c; f, ph, v; d, t; m, n kept apart; silent initial k, g, w, p before n, r, s); drop vowels after the first letter; keep at most six symbols. Document the rules in the file; they are the specification.
2. `ask/SoundIndex.kt`: for the documents the full-text index holds, the set of sound keys of their words, kept in memory and rebuilt lazily when the index changes (a version counter on `SearchIndex`). At a few thousand short notes this is tens of thousands of short strings.
3. Use, inside the retriever: only for question words that look like names (capitalised in the question as typed, or absent from a bundled list of about 3,000 common English words, `assets/common-words.txt`, written by the builder from general knowledge and not copied from a licensed list), and only when the keyword source found no document for that word. A sound match scores below any exact match and is labelled in the trace ("matched by sound: dune ~ doon").
4. Multi-word names: "Liquid Mike" matches when every word matches by spelling or by sound, in order.
5. `SubjectResolver`: when a new subject's sound key equals an existing subject's and their spellings differ, flag a near-miss for the attention list (card 09). **Never merge silently** (D39).
6. On the note screen, when a sound match answered a question and the owner did not tap "That's not it", offer once: `Is "doon" really "Dune"? · Fix it` which opens card 26h's fix-the-words action with the word selected. A fix adds the pair to the correction rules as today.

## Out of scope

Meaning search. Changing what the speech engine writes. Sound matching of ordinary words.

## Acceptance checks

- **Unit:** 40 pairs that must share a key (dune/doon, Mike/Myke, Sid/Syd, Allegrini/Alegreeni, Valpolicella/Valpolichella, Severance/Sevrance, Hail Mary/Hale Mary) and 40 that must not (Frank/Fred, Tom/Tim, Sarah/Sid, Costco/Safeway). Pairs that differ only by a vowel (Tom/Tim) are the hard ones: if the key cannot tell them apart, require the first vowel to match and say so in the file.
- **Unit:** a common word never triggers a sound search ("need", "watch", "car").
- **Unit:** seeded database: "Did I want to see Dune?" returns the "doon part two" note with the sound label in the trace; a question naming something never noted still gives "no note".
- **Unit:** the near-miss flag is raised and nothing is merged.
- **Scorecard:** the 10 misheard-name questions: at least 8 find their note; the "no note" bar does not fall.

## Notes and risks

- False matches are the cost. That is why sound runs last, on names only, and ranks last. If the "no note" bar falls, tighten (require the first letter to match in spelling) before loosening anything else.
- English only. Say so in the file header.
