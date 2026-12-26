# 54b · The place, from where the phone is

**Status: written 2026-12-23, not built.** [KINDS_DESIGN.md](../KINDS_DESIGN.md) section 6, "Learning", "Guessing" and "Shown and corrected". The last card of the design: read 54a's week of counts first.

**Changed 2026-12-25 (audit finding F12): this card is split. Build card [60](60-youre-here.md) first; what is left here waits.**

| Part of this card | Where it is now |
| --- | --- |
| Scope 1, learning a spot from a note that says "I'm at …" | Card 60, parts 1 and 2 (it adds: spots follow the notes, a removed spot is not learned again, eight spots a place) |
| Scope 5, the spots of a place with Remove, and the switch | Card 60, part 6 and its switch "Learn where the places you name are" |
| Scope 6, the distances (50, 100 and 250 m) | Card 60 uses them as written; its phone check and its count (part 7) are the evidence for changing them |
| Scope 2, guessing: writing `place_from = NEARBY` on an item with no place | **Waits here** |
| Scope 3, the "never" rules for a guess | **Waits here**; card 60 already keeps a place from position out of every record, answer, request and log |
| Scope 4, the line on the note (Yes, No, Somewhere else), and "No, don't guess again" | **Waits here** |
| The wording "Probably at … (the phone was there; you did not say)" and "Near … and …. Which?" | **Waits here**, not yet approved |

What it waits for: card 60 on the phone for at least two weeks, and its count of how many notes that name no place were made near exactly one learned place. If that is rare, this card is dropped rather than built. Card [62](62-a-place-said-minutes-before.md) covers the commoner case (the place said in a note a few minutes before) without location.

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
