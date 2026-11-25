# 30 · Names that sound alike: finding "Dune" in "doon"

*Status 2026-11-24:* Committed and installed; phone check open. (An older status line below is as of its own date.)

**Status: built 2026-11-24 (JVM only; nothing run on the phone). See "What was built, and what differs" at the end.** Design: [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) section 5. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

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

## What was built, and what differs

Built 2026-11-24. Scores: `docs/EXPERIMENT_LOG.md`, "Understanding scorecard". No schema change, no new library, no model, nothing run on the phone.

**Built**

- `domain/SoundKey.kt`: the key and its rules (the file is the specification).
- `domain/CommonWords.kt` and `app/src/main/resources/common-words.txt` (registered in `docs/LICENSES.md`).
- `ask/SoundIndex.kt`: which words of a question are names (`QuestionNames`), the keys kept in memory, and the matching. `SearchIndex.version` counts index writes; the kept keys are dropped when it changes.
- `ask/Lookups.kt`: a name word that no visible note holds is looked for by sound inside `rank`. `ask/AskEngine.kt`, `ask/Trace.kt`: the match is in `AskResult.sounds`, in the `search_notes` step (`sound`: "dune ~ doon") and in "Why this answer?" ("Matched by sound: dune ~ doon.").
- `domain/SubjectResolver.kt`: a new subject that sounds like an existing one is flagged `SAME_AS` and never merged.
- `domain/SoundOffers.kt` and the screens: a note opened from an answer that found it by sound asks once `Is "doon" really "Dune"? · Fix it`.
- Tests: `SoundKeyTest` (45 pairs alike, 45 not), `AskSoundTest`, one in `ProjectorTest`, one in `ListenAndFixTest`.

**Differs from, or adds to, the card**

- **A sound match never asserts.** Typed lookups ("where is", loans, to-dos, "did I") do not use sound. A note matched by sound does not count as holding that word, so it is not quoted as the answer, does not count towards the "Notes that match" heading, and does not count as mentioning a place under "I have nothing filed ...". It appears in a list. A note found by sound alone that scores under card 28's threshold is not shown at all.
- **Private notes are not listened to, even for the count** "1 private note also matches". A misheard name in a Private note is therefore not counted.
- A record is heard in its quote, title, subject and item names; the whole capture only when it has no record (a capture can also hold words about a Private subject).
- **The key adds to the card's groups:** the class of the first vowel (Tom and Tim differ; "oo" and "u" do not), a mark for a sounded last vowel (Dana is not Dan), and English digraphs (ch, sh, th, gh, silent letters). The card's "silent initial k, g, w, p before n, r, s" is read as only kn, gn, wr, pn, ps. Two words must also be within 3 letters in length.
- **A single word of a note is matched only when it is not an ordinary word.** A name may also be matched against two or three words run together ("Caitlin", "Kate Lynn"; "Celadon", "Sell A Don"): only when typed with a capital, with 3 consonant sounds, and, when all those words are ordinary, only if the note wrote the first and last with capitals. The card did not ask for this; the split misheard names need it, and it is the loosest rule here.
- A name of several words is capitalised words in a row. It matches word for word in order, or run together ("Bon Iver", "Boney Vair").
- A capital that only starts a sentence does not make an ordinary word a name; when every word is capitalised, capitals are ignored.
- **The word list is `app/src/main/resources/common-words.txt`, not under `assets/`**, so the app and the JVM tests read it the same way. It holds about 12,700 words, not 3,000: a longer list means fewer sound searches.
- "Fix it" opens card 26h's panel with the word selected when the note has a recording; otherwise the "Which word is wrong?" box, filled in. The note screen is the one opened from an answer. "Once" is once per note, kept as note ids in preferences (`sound_offered`).
- `Router.VERSION` stays `r3`: no pattern changed.

**Known false matches** (each puts a wrong note in a list; none makes it the answer)

- d and t share a symbol: "Tina" finds "Dina" (tested).
- Long and short vowels, and doubled letters, share a key: "Jack" and "Jake", "Carl" and "Carol", "Sid" and "Sit" (in a note, an ordinary word such as "sit" is not matched alone).
- A rare word the list lacks can sound like a name; words run together can sound like a name they only resemble.
- The heading can still be "Notes that match:" when the other words match well enough and a listed note was also matched by sound.
- A never-noted name that sounds like a noted one now shows the closest note instead of "I couldn't find a note about that." (not seen in the corpus).

**Known limits**

- "Siobhan" written "Shivon" is not matched (b and v are kept apart, as the card's groups say).
- Nothing is listened for when the typed word begins any indexed word ("Dan" and "dance"), because the index matches prefixes.
- A misheard name competes with ordinary words: in two corpus questions the right note is third.
- English only. A name typed in lower case is matched only if it is not an ordinary word, and not across words run together.

**Not done**

- Nothing on the phone: the offer, the selected word and "Fix it" have not been seen there. The offer's wiring on the Ask screen has no screen test (its rules and the panel selection do).
- Wording for the owner to review: `Is "doon" really "Dune"? · Fix it`; "Matched by sound: dune ~ doon."

**Fix found during card 30 (2026-11-24, by the parent session):** `SearchDao.match` searched the whole `search_fts` row, so a typed word could match a row's random id or its type ("record" matched every record, and a short word such as "bed" could match part of an id). It now searches `body` only, with a test in `AskSearchRepairTest`. Full run after it: 1130 tests, 0 failed, 2 skipped; scorecard marks unchanged.
