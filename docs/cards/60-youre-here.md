# 60 · You're here: learned spots, and the errands card when Stash is opened near one

**Status: written 2026-12-25, not built.** From [DESIGN_AUDIT_2026-12-25.md](../DESIGN_AUDIT_2026-12-25.md), findings F8 and F12. It is the learning half of card [54b](54b-place-from-location.md) and item 2 of stage 1 of card [11](11-place-reminders.md). [KINDS_DESIGN.md](../KINDS_DESIGN.md) section 6, the rows on learning. Read [00-READ-FIRST.md](00-READ-FIRST.md) and cards [54a](54a-fresh-position.md) and [59](59-errands.md) first.

**Buildable tonight on the PC with nothing sent: yes, after card 59**, with invented positions in unit tests. No database version change (`place_location` is in version 6). **Before building, the lead reads card 54a's week of counts on the phone** (`python -I tools/peek.py events`, the `POSITION` lines): if fewer than half the notes got an exact position, stop and report, since there would be little to learn from.
**Needs from the owner:** the wording at the end; whether the new switch starts on (recommended: on); a phone check at a shop.

| | |
| --- | --- |
| Size | Medium |
| Suggested builder | Opus for parts 1 and 2; Sonnet for the screens |
| Depends on | 54a (installed), 59; 53c for the place page |
| Needs the phone | For the counts first and the check last |
| Sends anything | No. A position never leaves the phone (D12) |

## Goal

Card 59 knows he is out only when a note says so. This card adds the second way, with no background location (D21, D62): Stash learns where a place is from the notes in which he says he is there, and when he opens Stash near such a spot it shows what he said to do there.

## Scope

**1. Learning a spot (`domain/PlaceSpots.kt`, pure; called from the hook card 59 adds).** A note teaches the spot of a place when all of these hold:

- the note is not Private, and has a position that passes `PositionRules.usable` (measured within two minutes of the note, 50 m or better);
- it holds an item that is not a to-do, with a place he said in this note (`place_from` null), spoken as being there: `said_now` true for a note the model sorted; for a note the phone's rules sorted, the note's words hold "I'm at", "I am at", "we're at", "just got to" or "pulled in at";
- the place is not of the kind town or region.

Then: if no spot of that place lies within 50 m, a `place_location` row is added (radius 100 m, `source` "SAID"); otherwise the nearest one's `updated_at` is set. At most eight spots a place; the ninth replaces the one not seen for longest.

Never from: a carried or guessed place, an item that says when it was, a to-do, a rough position, a position on app open (part 2).

**2. Spots follow the notes (`PlaceSpots.refresh(placeId)`).** A "SAID" spot stands only while a live note that taught it is still within 50 m and still says that place. `refresh` is run for the places touched when a correction is carried out or undone, a note is deleted, purged, made Private or read again. A spot he removed himself is kept as a row with `source` "REMOVED": it is never matched and it stops the same spot being learned again.

**3. Here (`domain/PlaceSpots.near(position, spots)`, pure).** With a usable position:

| Around the position | Result |
| --- | --- |
| Spots of exactly one place within their radius, and no other place's spot within 250 m | Near that place |
| Spots of two or more places within 250 m | Near each of them |
| None | Nothing |

**4. When it is looked at (`ui/MainViewModel.kt`).** When the main screen comes to the front, at most once in ten minutes, and when a note is saved (the position card 54a already asks for). Needs `Capability.LOCATION_AT_CAPTURE` with Precise allowed while in use, the new `Capability.PLACE_SPOTS`, and card 59's `OUTING_CARD`. The request is card 54a's `LocationSource.current()`: up to ten seconds, never holding up the screen. **The position asked for on opening is used once and dropped: it is not stored, logged or attached to anything.**

**5. What he sees.** Card 59's card, started by position: for each place he is near, its open to-dos under "Near Halloran's:", then the any-outing ones under "While you're out:", unless the place is home or work. It lasts while he stays on the screen and for card 59's three hours; "Not now" hides it. With nothing to do there, no card. No notification.

A place taken from position is never written on a note or an item (`place_from` stays as it is), never teaches a spot, never gives a kind, and never appears in an answer: that is the guessing half of card 54b, which waits.

**6. Managing spots (the place's page of card 53c; if 53c is not built, a list under the location switch in Settings).** For a place: how many spots, each with the day it was learned and "Remove". "I'm here now" adds a spot with `source` "OWNER" from a fresh exact position, or says why it cannot. No map and no coordinates on screen.

**7. Counting, for card 54b's decision.** One event per saved note that names no place (`Dbg.event`, numbers only): how many learned places it was near (0, 1, or 2 for more). No coordinate, name or word in any log (rule 11).

## Out of scope

Writing a guessed place on a note (54b). Geofences, arrival notifications, background location (card 11 stage 2: only if the owner asks). Addresses, maps, looking a position up anywhere. Learning from a place's done to-dos (card 11's second way: the spoken "I'm at" is enough to start).

## Acceptance checks

- Unit, new `PlaceSpotsTest`, invented positions: each row of parts 1 and 3; 49 m and 51 m; 249 m and 251 m; the ninth spot; a rough position teaches nothing; a Private note teaches nothing; a correction to another place moves the spot's support and `refresh` removes it; a removed spot is not learned again.
- Unit, `NotePositionsTest`: the position asked for on opening is not written to any row; ten minutes.
- Unit: a place from position reaches no record, no trace, no request (a test scans the filer's and the assistant's requests for it), and no log.
- Robolectric: the card with "Near …"; home or work shows no any-outing list; "Not now"; 200% text; 56 dp; the place page's list, Remove and "I'm here now" with and without an exact position.
- `CapabilityAndEnforcementTest`: with any of the three switches off, or only Approximate allowed, nothing is asked and nothing shown; the app works as before.
- `BackupModelTest`: spots, the removed ones included, survive backup and restore.
- Phone (lead, with the owner, one step at a time): at a shop, say an invented "I'm at …" note; leave and come back another time; open Stash; the card. Record how often the position was exact indoors.

## New wording (OWNER REVIEW)

| Where | Words |
| --- | --- |
| Card heading, from position | "Near Halloran's:" |
| Switch name | "Learn where the places you name are" |
| Switch, what it does | "When you say you are at a place and the phone knows exactly where it is, Stash remembers that spot. When you open Stash near it later, it shows what you said to do there." |
| Switch, what it sends | "Nothing leaves your phone. Spots are stored with your notes and in backups you make, and never go to a model." |
| Switch, what it costs | "When you open Stash it asks the phone where it is, once, for up to ten seconds. It does not follow you, and where you were when you opened it is not kept." |
| Switch, without it | "Stash shows things for a place only when a note says you are there." |
| Place page | "Spots learned for Halloran's: 2", "Learned 3 December, from a note", "Added by you, 3 December", "Remove", "I'm here now" |
| After "I'm here now" | "Saved this spot for Halloran's." or "The phone could not tell exactly where it is. Try again outside." |

## Risks

- Indoors the phone often has no exact position: the card then never shows, and nothing wrong is shown. The phone check measures it.
- Two shops side by side: both lists show under "Near …", which claims nothing.
- A chain with many branches gets a spot for each branch he names; eight is a guess.
- "I'm at" said in the car park of the wrong shop teaches a wrong spot; Remove is the cure, and nothing but the card depends on it.

## What was built, and what differs

(For the builder.)
