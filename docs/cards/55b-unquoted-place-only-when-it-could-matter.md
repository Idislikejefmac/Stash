# 55b · A place in unquoted words counts only when it could change the answer

**Status: written 2026-12-25, built on the PC 2026-12-26 (see the end), not installed.** A fix to card [55](55-walk-guards-whole-note.md) as built (the lead's question (a), 2026-12-25). Read card 55 first.

**Buildable tonight on the PC with nothing sent: yes.** **Needs from the owner:** nothing (no new sentence).

| | |
| --- | --- |
| Size | Small |
| Suggested builder | Opus |
| Depends on | 55 |
| Needs the phone | No |
| Sends anything | No |

## The fault

Invented example. An older note: "Got chicken at Halloran's." A newer note: "I'm at Halloran's. Got bread", of which the model quoted only "Got bread" (bread, bought, at Halloran's). Asked "when did I last buy chicken at Halloran's", card 55 adds "A newer note also mentions Halloran's:" with the whole newer note, although nothing in it could be chicken. The same words also stop "No note says you bought saffron at Halloran's" (`Walks.none` returns null for any filed note with the place in unquoted words).

## The ruling

The builder's suggestion (ignore the place in unquoted words when an item of that note is already filed at that place) is right for one case and too narrow for the other. The rule is by what was asked:

1. **A thing was asked** (`LastOf`, `a.thing != null`). Unquoted words that name only the place raise nothing, unless an item of that note is the thing asked, is the act asked, and has no place of its own: then the unquoted place may be its place, and the note is pointed out as now. Unquoted words that name the thing are as card 55 built them.
2. **Only a place was asked** (`LastAt`). The place in unquoted words raises nothing when a happened item of that note is filed at that place and he said the place in that note (not carried, not guessed): that item already makes the note the answer, or gives it its own doubt. With no such item the doubt stays (card 55's second test).

## Scope

`ask/Walk.kt` only.

- `Asked` gains `placeUnquotedCounts(r)`: `placeUnquoted(r)` and, with a thing asked, `done(r) && of(r) && r.f.placeId == null`; with no thing asked, no row of `r`'s note has `kind == EVENT`, `placeId in place.ids` and `!placeGuessed`.
- `doubt()` and `none()` use it where they use `placeUnquoted(r)` today. `thingUnquoted` is unchanged.

## Acceptance checks

`WalksTest`, new tests, invented notes:

1. The example above: the older note is the answer with no doubt line.
2. The same notes, asked "when did I buy saffron at Halloran's": "No note says you bought saffron at Halloran's."
3. "Stopped at Halloran's on the way home. Got chicken", only "Got chicken" quoted and filed with no place: asked about chicken at Halloran's, the note is pointed out whole ("A newer note also mentions Halloran's:"), not "This note does not say where:".
4. Asked "what did I last buy at Halloran's": a newer note with "Halloran's" only in unquoted words and no item there is still pointed out, whole. A newer note whose bread item is filed at Halloran's with no clear day gets "This note gives no clear day:" with its quote, not the whole-note line.
5. Card 55's tests pass unchanged, `aQuoteThatIsNotInTheNoteLeavesAllOfItUnquoted` included.

Both gates: no bar moves. Card 58's spoken set: `w03` and `w05` keep their marks.

## Risks

- "I'm at Halloran's. Got it." (the thing said only as "it") is not caught, before or after this card: no code can tell what "it" was.

## What was built, and what differs

Built 2026-12-26: `placeUnquotedCounts` in `ask/Walk.kt`, used by `doubt()` and `none()`. PC only, nothing sent.

**2026-12-26, lead's ruling:** a flat "No note says" must not be said when a note's unfiled words say he went to the place and nothing of that note is filed there; a hedge is cheap and a wrong "no" is not. This replaces ruling 1 and the Scope's formula where they differ:

1. With a thing asked, the unquoted place also counts when no item of that note happened at that place (as well as the card's own exception). So check 5 holds: card 55's tests pass unchanged.
2. A replaced (superseded) item filed at the place does not account for the unquoted name.

So the formula is now one test for both questions (nothing of the note happened there), plus the thing-with-no-place case. New tests in `WalksTest`: the four checks, `aThingAskedStillHedgesWhenNothingOfTheNoteIsFiledAtThePlace` and `aReplacedItemAtThePlaceDoesNotAccountForTheUnquotedName`.

Results: unit 1536 run, 0 failed, 2 skipped; both gates unchanged; filed replay "0 requests not recorded"; spoken group unchanged, `w03` and `w05` still A.
