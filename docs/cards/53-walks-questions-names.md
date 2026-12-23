# 53 · The walks, the question shapes, the Names screen

**Status: written 2026-12-23, not built.** [KINDS_DESIGN.md](../KINDS_DESIGN.md) sections 4, 7, 8 and 11.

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
