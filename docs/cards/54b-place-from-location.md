# 54b · The place, from where the phone is

**Status: written 2026-12-23, not built.** [KINDS_DESIGN.md](../KINDS_DESIGN.md) section 6, "Learning", "Guessing" and "Shown and corrected". The last card of the design: read 54a's week of counts first.

| | |
| --- | --- |
| Size | Medium |
| Suggested builder | Opus for the rules; Sonnet for the line on the note |
| Depends on | 52, 53, 54a |
| Needs the phone | Yes, with the owner |
| Sends anything | No, except "place guessed" beside a note sent with a question (card 53 D) |

## Goal

A note made at a known spot with no place named is marked "probably at" that place, for the owner to confirm. A wrong guess is never stated as fact.

## Scope

1. **Learning** (pure rules, then stored in `place_location`, `source = SAID`): only from a filed item that names a place, with `now` true and a usable position.
2. **Guessing**: the table in section 6, `place_from = NEARBY`. One known place, clearly alone, or no guess.
3. **Never**: a guess never teaches a spot, never gives a name a kind, never goes to the model as a place he said.
4. **The line on the note**: Yes (`OWNER`, and the spot is added), No (removed and remembered), Somewhere else.
5. **Names screen**: spots remembered, with Remove. A switch that stops learning and guessing.
6. Set the 50, 100 and 250 m figures and the ten seconds from the counts, and log why.

## Settled (2026-12-23, audit of card 51)

- **`now`** is read from `record.said_now`, stored by card 52. Null (not filed with `f2`) teaches nothing and is never guessed for.
- **"No, don't guess again"** is a new `RevisionKind`, written with the note's `capture_id` and the declined place's `subject_id`. It is not stored in `place_from`. Filing the note again gives its records new ids, so the check goes by the note. No database change.

## Out of scope

Background location, arrival reminders (card 11), a map or any map service, positions saved before 54a.

## Acceptance checks

- Unit, invented coordinates: every row of section 6's tables; a second branch and a big shop add spots; two places close by give no guess; "No" is not asked again; a link that disagrees with the position.
- Unit: a guessed place never heads an answer; no coordinate in any log or request; a backup and restore keep the spots; purging the note that taught a spot (decide and test what stays).
- Scorecard: gate passes; a guess stated as fact counts as confidently wrong.
- Phone (lead, with the owner): one shop named, then a note there with none named. Log it.

## New wording (OWNER REVIEW)

Section 6: "Probably at … (the phone was there; you did not say)", "Near … and …. Which?", the buttons, and the explanation card.

## Risks

- A spot for "home" is as sensitive as an address: it is in the encrypted backup and nowhere else.
