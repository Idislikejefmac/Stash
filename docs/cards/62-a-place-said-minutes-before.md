# 62 · A place he said minutes before counts as said

**Status: written 2026-12-25, built on the PC 2026-12-26, and turned on the same day with a guard on the owner's yes ("yes all", D107; see "Turned on" at the end), not installed.** From [DESIGN_AUDIT_2026-12-25.md](../DESIGN_AUDIT_2026-12-25.md), finding F6. It reopens one part of D103 ("place carried from an 'I am at' note within three hours, labelled"). Read cards [52](52-filer-fills-kinds.md), [53](53-walks-questions-names.md) and [55](55-walk-guards-whole-note.md) first.

**Buildable tonight on the PC with nothing sent: yes, switched off.** The code and tests can be built now behind one constant; the constant is turned on only after the owner's yes.
**Needs from the owner:** one decision and one sentence (both below).

| | |
| --- | --- |
| Size | Small |
| Suggested builder | Opus |
| Depends on | 53 A and B, 55 |
| Needs the phone | No |
| Sends anything | No |

## The owner's decision

ACTION ITEM: When you say where you are in one note ("I'm at Halloran's") and within the hour say what you got without naming the shop, may Stash answer "at Halloran's" as a fact, adding that you named the shop a few minutes earlier, instead of only "Probably at Halloran's"? Yes or no.

Recommendation: **yes.** It is how he speaks: the shop is said once, the things follow in a second and third note. Today the newest visit never leads an answer, and the answer given is the visit before. A place taken from the phone's position stays a guess either way.

## Goal

A filed item that names no place, that the model linked (`adds_to`) to a note of the same day made at most 60 minutes before in which he said the place himself, may head a "last time" answer for that place. The answer says so in one sentence and shows the earlier note.

## The faults today

- Invented notes: "I'm at Dunmore's getting wood screws" and, 12 minutes later, "And a new blade for the hacksaw". Asked "what did I last buy at Dunmore's", the blade is only a line "Probably at Dunmore's (you did not name the place):" under the answer. When the first note buys nothing ("I'm at Dunmore's"), the answer is the visit before, with the newer one as a doubt.
- When a third note of the same trip names the shop again, the second note is not shown at all: it is not newer than the newest head, so no doubt is raised (card 58, question `w01`).

## Scope

**1. What the walk is told (`data/AskRepository.kt`, `ask/Walk.kt`).** `Filed` gains `placeEarlierMs: Long?` and `placeEarlierRecord: String?`. They are set when the record's `place_from` is `EARLIER_NOTE` and, read now and not when it was filed, the record it is linked to:

- is still there, not replaced by a correction, not Private;
- still has the same place, and he said that place in that note (`place_from` null, `CORRECTED` or `OWNER`).

`placeEarlierMs` is the time between the two notes. Otherwise both are null. `NEARBY` never sets them.

**2. The rule (`Walks`).** New constructor argument `earlierPlaceLeads: Boolean`, given by `Lookups.walk` from `WalkRules.EARLIER_PLACE_LEADS` (new constant, **false until the owner says yes**). `saidEarlier(r)` is true when the argument is on, `placeEarlierMs` is in 0 to `SAID_EARLIER_MS` (60 minutes), and both notes are of the same day in the note's zone.

- `Asked.firm`: a guessed place no longer bars a row when `saidEarlier(r)`.
- `walked()`: the place is shown for such a row; `Walked` gains `placeEarlier: NoteRow?` (the earlier note's row).
- `doubt()` and `none()`: a row that is `saidEarlier` is not given as `GUESSED_PLACE`.
- The kind list without an act (`list`, the names of places) still counts only places said in the note itself.
- Because such rows are heads, the third-note order needs no rule of its own: all three notes of the trip head the answer.

**3. The sentence (`ask/WalkWords.kt`).** When a head has `placeEarlier`, the claim is followed by the one new sentence, and the earlier note is added to the notes shown under the answer (once, even for several heads). When every head names the place itself, nothing is added.

**4. Unchanged.** `RecordLinks.carryPlace` still carries for three hours; a place carried from more than 60 minutes before, or on another day, stays "Probably at …". What is sent to a model is unchanged: a carried place is never sent as said (`KINDS_DESIGN.md` section 12).

## Out of scope

A place from the phone's position (54b, waiting). Carrying without the model's link. Changing the three hours.

## Acceptance checks

`WalksTest`, invented notes, each with the argument off (today's answers, unchanged) and on:

1. The two Dunmore's notes: on, the answer lists wood screws and the blade and ends with the new sentence; no "Probably at" line.
2. "I'm at Dunmore's" (nothing bought), then the blade 12 minutes later, and an older purchase there: on, the answer is the blade's day; the older visit does not lead.
3. Three notes of one trip, the third naming the shop again: on, the things of all three.
4. 61 minutes; the day before; a link to a to-do; the earlier note since corrected to another shop; the earlier note deleted; the earlier note Private: each stays as today.
5. A `NEARBY` place never leads, on or off.
6. "When did I last buy a hacksaw blade" (no place asked): on, the answer adds ", at Dunmore's" and the new sentence.

`AskLookupsTest`: the two new fields, read from stored records, for each bullet of scope 1.

Card 58's spoken set, with the constant on: `w01` and `w12` reach A with no "Probably at"; raise their floors then. Both gates: no bar falls, W and I stay 0.

## New wording (OWNER REVIEW)

| Where | Words |
| --- | --- |
| After the answer, when the place comes from the earlier note | "You named Halloran's 12 minutes earlier, in another note." |

With one minute: "1 minute earlier". With none: "just before".

## Risks

- The model links a follow-on note to the wrong earlier note (two shops within the hour). The link is kept only to an item sent as related, and the earlier note is shown under the answer, so a wrong shop can be seen. Card 52's floor ("place wrong: at most 1 in 60") covers it; measure it again in card 52b's run.
- If the owner says no: leave the constant off and build only the fix for the third-note order (a carried row of the head's day and place is then shown as "Probably at …" even when it is older than the newest head).

## What was built, and what differs

Built 2026-12-26 on the PC, **switched off**: `WalkRules.EARLIER_PLACE_LEADS` in `ask/Walk.kt` is false. To turn it on, change that one line, turn round the one test that fails with it (`WalksTest.theAppAnswersWithTheRuleOff`) and raise the spoken floors. Tests turn it on through `Lookups.earlierPlaceLeads`.

With the constant on for one run (then put back), the spoken set gave `w01` A (it was C) and `w12` A with no "Probably at" (it was already A), and no other mark moved; every other unit test passed.

Where the card left room, or something was added:

- **Two places in one answer** ("any hardware store", two shops on one day): the sentence comes once for each place. For several items at one place, the minutes are those of the newest.
- **The list with an act** ("what did I buy at any hardware store") counts such a row, since it uses the same rule; it then also gives the sentence and the earlier note, so that the place is never stated without saying where it came from.
- **"No note says you bought …"** names the newest purchase there; when that one's place comes from an earlier note, a line with the sentence and that note follows it.
- **A correction of the earlier note that he has not answered yet** is pointed out under the answer, as one of the answer's own note is.
- Minutes are rounded to the nearest.
- The sentence is also given when another note of the same day names the place itself, as in check 3 and `w16`.

Not covered by the rule as written, to weigh before turning it on: the earlier note may be about another day ("yesterday I was at Dunmore's") or only mention the shop ("Dunmore's closes at nine"), and the item is then still taken as bought there on its own day. Such a wrong place shows only in the earlier note quoted under the answer.

**OWNER REVIEW:** "You named Halloran's 12 minutes earlier, in another note.", with "1 minute earlier" and "just before".

## Turned on, with a guard (2026-12-26, D107)

`WalkRules.EARLIER_PLACE_LEADS` is `true`. `Walks.saidEarlier` now also asks, beside the 60 minutes and the same day:

- the earlier note's linked item is a "happened" item (`RecordKind.EVENT`) that the filer marked as said of now (`saidNow`, carried to the walk as `Filed.now`), and its stored day is the day the note was made. So "yesterday I was at Dunmore's", "tomorrow I'm going to Dunmore's" and "Dunmore's closes at nine" (filed as a fact) do not count;
- the item being answered is of that same day too, so "yesterday I also got a blade" said after "I'm at Dunmore's" is not given as bought there.

When any of these fails the answer says "Probably at ..." as before. Limits:

- It is as good as the model's `now`. Something that happened and is wrongly marked as now (a call from the shop) would still count.
- It errs towards "Probably at": an earlier "I got screws at Dunmore's" with no sign of being there now no longer counts.
- Only the linked item of the earlier note is looked at, not its other items.

Tests: `WalksTest.aShopMentionedOrSaidOfAnotherDayDoesNotLead` (new), `theAppAnswersWithTheRuleOn` (was `...Off`, turned round); the "I'm at ..." seed notes in `WalksTest` now set `saidNow`, as the filer does. Spoken group: `w01` from C to A; A 14, B 1, C 0, P 1, M 1, W 0, I 0; floors A 13 to 14 and AB 14 to 15 (`spoken/bars.json`).
