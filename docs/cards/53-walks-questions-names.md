# 53 · The walks, the question shapes, the Names screen

**Status: parts A and B built 2026-12-23 (PC only); C, D and the scorecard group not built.** [KINDS_DESIGN.md](../KINDS_DESIGN.md) sections 4, 7, 8 and 11.

| | |
| --- | --- |
| Size | Large: build A and B first, then C, then D |
| Suggested builder | Opus for A, B and D; Sonnet for C |
| Depends on | 52; 49 installed, so that real notes are filed |
| Needs the phone | Later, one step at a time |
| Sends anything | D only: the additions of section 12, with a question, once the owner has approved card 49's wording |

## Goal

"What did I last buy at Costco?" and "when did I last buy chicken at Costco?" are answered on the phone, with no network, from the filed items, and never state a guess as fact.

## Scope

- **A. Lookups** (section 4): last at a place, last of a thing, any of a kind. Filters in code: Private (through the same rule as `AskRepository.rows()`, things included, never a second copy of it: card 52 item 9), deleted, replaced, corrected. The three guards: unfiled notes, guessed places, dates from the phone only.
- **B. `Router`** (section 8): `LastAt`, `LastOf`, `ByKind` from fixed, tested word lists, before plain search. A name that is an ordinary word counts only through a stored link.
- **C. Screens** (section 7): "Counted as … Change" under an answer; the Names screen, from Settings and Lists. A change sets `kinds_by = OWNER` and writes a `revision` (a new `RevisionKind`; no database change). Correcting an act, thing or place on one item; stamp the record (card 51). Read `day` with care: a restored file may hold any number.
  *Changed 2026-12-25:* the Names screen, "Counted as … Change" and the wording are now card [53c](53c-names-screen-and-same-as.md), which adds "Same as…" for a name heard two ways (audit finding F9). Correcting an act, thing or place on one item is not in 53c and waits for its own card.
- **D. The assistant** (section 8): `search` gains five arguments; sent notes carry act, kinds and "place guessed"; a new `AskScript` version. When its answer fails the checks, the fallback is the phone's own walk. D101 stays strict.
- **Scorecard group** (section 11): about fifteen invented questions and a hand-written file standing in for the filer. Someone other than the builder splits them; the builder reads no held-out question.

## Out of scope

Guessing from location (54b), kinds for people, a built-in shop list, sending names alone (decisions 6 and 8).

## Acceptance checks

- Unit: the walks and router shapes of section 11's first bullet, near misses included; each guard; "no note says …" when nothing matches.
- Unit, screens (Robolectric): kinds set, cleared and kept through a filing; 200% text; 56 dp.
- Scorecard: gate passes with topics and kinds filled; no existing bar moves; confidently wrong, invented and Private-sent stay at zero; the new group's floors come from its first run.
- Phone (lead, with the owner): the two questions, spoken.

## New wording (OWNER REVIEW)

The list in section 7's last bullet: plain names of the kinds and acts, the Names screen, "Counted as", "set by the model", "set by you", "No kind yet", and section 4's answer sentences. Write them out in this card before building C.

## Risks

- "Last" is only as good as what is filed; the first guard must be tested hardest.
- Kinds on things may add little; they are scored apart and can be left out of `ByKind`.

## What was built, and what differs (parts A and B)

Built 2026-12-23. 1437 unit tests, 0 failed, 2 skipped (26 new, `WalksTest`); the scorecard gate passes. No database change. Not installed, nothing sent.

| Part | Where |
| --- | --- |
| Walks and guards | `ask/Walk.kt` (`Walks`), called by `Lookups.walk` |
| Question shapes | `Router.walk` (router version `r4`) |
| Sentences, kind words | `ask/WalkWords.kt` |
| Filer's fields and names for the lookups | `NoteRow.filed`, `placeAndThingNames` in `data/AskRepository.kt` |

**How it falls back.** `AskEngine` tries a walk before the older routes. When the filer has filed nothing, or nothing safe can be said, the walk gives null and the question goes on exactly as before (old route, model, search), with no step in the trace.

**What may head an answer:** an item the model filed and was sure of, marked with the act asked, at a place he named himself, with a day that can be right, and not replaced. Everything newer that could be the answer is shown under it, up to three, and the headline then opens with "A newer note, shown below, may change this."

**Differs from the design**

- **No separate database query.** The walks go over the rows of `AskRepository.rows()`, so the Private rule is the one that exists. The two new indexes are not used by it.
- **"No note says you bought ..."** is said only for "buy" and "purchase", only when purchases at that place are filed, and never when an unsorted, unsure, undated, similarly named or Private note leaves room for one. Otherwise the question goes on as before.
- **"No, it was turkey"** (open from card 52): the correction names no place, so it is not counted, but it is pointed out. The older visit is not given as the last without that line.
- **A name spelled nearly as asked** ("Cosco") is never counted together with the one asked; a newer note of it is pointed out. When only such a name exists, the answer says how it was taken. The existing sound rule does not match Cosco with Costco, so one letter more, less or other also counts here.
- **A loose day** ("last week") is told in his words, not as a date.
- **Kind questions** also say how many notes are not sorted, and point out a purchase at a place with no kind. "Counted as ..." is plain text; "Change" is part C.
- **Verbs:** buy, purchase, get, pick up, eat, have, drink, take (a medicine), and for a visit go to, visit, be at. `paid` has no shape. A purchase or a meal at a place counts as a visit.

**Limits**

- "What did I last buy at Costco" does not point out a newer purchase filed with no place at all; "when did I last buy chicken at Costco" does.
- With filing on and then off for a long time, the answer is the newest filed item, with at most three newer unsorted notes under it.
- A list by kind leaves out guessed places, unsure items and undated ones without saying so.
- The scorecard group is not written, and the gate has not been run with topics and kinds filled: its corpus files nothing, so the gate shows only that nothing else moved.
- "Any thing of a kind" ("the last medicine I took") is not built.

### New wording of parts A and B (OWNER REVIEW)

1. "The last purchase you noted at Costco: bin bags, coffee. Saturday 19 December."
2. "The last time you noted eating or drinking at ..." / "being at ..." / "buying chicken at ..." / "having ..." / "taking ...", each followed by the day and the things.
3. "(you said "yesterday", on Wednesday 16 December)"; for a loose day, "You said "last week", on Friday 18 December."
4. "A newer note, shown below, may change this."
5. "A newer note mentions Costco and is not sorted yet:" (or "mentions it")
6. "Probably at Costco (you did not name the place):"
7. "This note does not say where:"
8. "This note gives no clear day:"
9. "A later note may correct this:"
10. "At Zupans, which has no kind yet:"
11. "No note says you bought chicken at Costco.", then "The last purchase you noted at Costco:" and "On your list:"
12. "I took "cosco" as Costco."
13. "Counted as grocery stores: Costco, Sprouts."
14. "Hardware stores in your notes: Ace." / "Purchases you noted at grocery stores. Costco: ..." / "And 3 more."
15. "1 newer note is not sorted yet." / "3 newer notes are not sorted yet." / "3 notes are not sorted yet."
16. Under "Why this answer?": "I took this as a 'last at a place' question." (or 'places of one kind') and "I went through your sorted notes from the newest day back and found 2 notes."
