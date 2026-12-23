# 54a · A fresh position for each note

**Status: written 2026-12-23, not built.** [KINDS_DESIGN.md](../KINDS_DESIGN.md) section 6, "What must change first". Built before version 6 is installed (section 13, step 4).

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
