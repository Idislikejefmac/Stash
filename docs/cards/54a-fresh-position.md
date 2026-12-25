# 54a · A fresh position for each note

**Status: built 2026-12-23, changed 2026-12-24 (rough positions kept), installed 2026-12-25, one indoor and one outdoor note seen with a position (log).** [KINDS_DESIGN.md](../KINDS_DESIGN.md) section 6, "What must change first". Built before version 6 is installed (section 13, step 4).

| | |
| --- | --- |
| Size | Small to medium |
| Suggested builder | Sonnet |
| Depends on | 51 (`capture.loc_at`) |
| Needs the phone | Yes, later: the owner grants precise location |
| Sends anything | No. Coordinates never leave the phone |

## Goal

A note carries where the phone was when it was made, and when that was measured, or nothing. Today it can carry an old position from somewhere else.

## Scope

1. **`LocationSource`**: a fresh position asked for when a note is started, for at most ten seconds, only while the app is in use. No background location. No new library.
2. **Saving never waits.** The note is saved at once; the position is attached when it arrives, with `loc_at`. Attaching must not undo an edit made meanwhile, start another filing, or fail the note. Covers every way in that takes a position today (`CaptureEntry`, `RecordingSaver`, `Container`, a quick note on a locked phone).
3. **Usable** is one pure function: `loc_at` present, within two minutes of the note, 50 m or better. A last known position is kept only if it passes too.
4. **Asking**: precise and approximate together, with the explanation card first. Approximate chosen: the app works as now.
5. **Saved positions are not touched**, and are never usable (no `loc_at`).
6. **Counts for the week**: how many notes got a usable position. Numbers only, no coordinates in any log.

## Out of scope

Learning a place, guessing one, any use of the position (54b).

## Acceptance checks

- Unit, with a fake source and invented coordinates: a stale fix, a 2,000 m fix, a fix with no time, a late fix, none at all; the save does not wait; the note deleted or edited before the fix arrives; a position saved earlier is never usable.
- Unit: no coordinate in any log or request.
- Phone (lead, one step at a time): the owner approves the wording, then grants precise location; one note indoors, one outdoors; the week of counts starts. Log it.

## New wording (OWNER REVIEW, needed before the install)

Section 6: the sentence before Android's dialog. The rest of its card text belongs to 54b: this card must not promise "probably at" before that is built. The existing location card (`ExplanationTexts`, `EXPLANATION_CARDS.md`) and `PRIVACY.md` say the app reads "the position the phone already has"; that stops being true and changes here.

## Risks

- Indoors a fix may often be too poor. That gives no position, never a wrong one; the counts show how often.

## What was built, and what differs (2026-12-23)

- `LocationSource.current()` (platform fused provider, high accuracy, no new library) plus the last known positions; `NotePositions` asks when a note starts and attaches after the save, writing only `lat`, `lon`, `accuracy_m`, `loc_at`, `updated_at` of a live note that has no `loc_at`. `PositionRules.usable` is the one test. No database version change.
- The position left `Inbound.Capture`: nothing can put one on a note at the door any more.
- Asked when started: a recording (when it starts) and a quick note (when it starts listening). Typed and shared notes ask at the save.
- **A recording longer than two minutes asks a second time at the save**, because a position from its start could never pass the two-minute test.
- **A position that fails the test is not stored at all.** So with Approximate only, a note now gets no position (before, it got a rough one). Nothing on screen or in an answer used it except the "location saved" tag on a note. The card's "the app works as now" is met for everything else; say if rough positions should be kept too.
- Precise location: the card is shown once when the app is opened (switch on, precise not allowed), then Android is asked for both. The launch no longer asks for location by itself. In Settings the switch and "Allow" show the card first; with Approximate the card says so and offers Allow.
- Count for the week: one `CAPTURE` / `POSITION` event per note (`n1` 1 = got a position, 0 = not). `tools/peek.py events` shows them; the app keeps the newest 5,000 events. The same count is `loc_at` present among the week's captures. No event when the switch or permission is off.
- A position is lost, and the note kept, if the app's process ends within the ten seconds.
- Not checked without the phone: Android's dialog and the upgrade from Approximate, whether a fix arrives from the lock screen, how often one is usable indoors.

## Changed 2026-12-24: rough positions are kept

The owner: "keep rough". This replaces "50 m or better" in scope 3 for storing, and the fourth bullet of the list above. A position measured within two minutes of the note is stored with its accuracy, however rough; an exact one is preferred. Only an exact one (`PositionRules.usable`) counts in the week's figure and may be used by 54b.

## New wording (OWNER REVIEW)

| Where | Words |
| --- | --- |
| Above the card, before Android's dialog | "To remember where you made a note, Stash asks for your exact position while you are using it. It stays with your notes, on this phone and in backups you make." |
| Card, What it sends | "Nothing leaves your phone. Positions are stored with your notes and in backups you make, and never go to a model." |
| Card, What it costs | "The Location permission "while using the app", set to Precise. When you make a note, Stash asks the phone where it is, for up to ten seconds; saving does not wait, and it does not follow you. A position more than two minutes from the note is not kept, so some notes have none. A rough one is kept too; with Approximate every position is rough." |
| Settings, state line when Approximate | "On, but approximate only, so notes get a rough position. Tap Allow to choose Precise." |

The same changes are in `EXPLANATION_CARDS.md` ("Where you were") and `PRIVACY.md` (two sentences).
