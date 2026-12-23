# Handoff (updated 2026-12-23)

Current state only. The entry point, with the rules and the document list, is [CLAUDE.md](../CLAUDE.md), which loads this file. Restart and reset: [LANE_RULES.md](LANE_RULES.md). Keep this short: replace old state, and put history in `EXPERIMENT_LOG.md`.

## Restart block (LANE_RULES section 8)
1. **Written:** 2026-12-23, by the session that set up the rules; code at this commit (card 42 audit fixes).
2. **Running:** nothing.
3. **Held for the owner:** push the branch (no line given yet); the answer word check, as built or narrowed; a window colour for `/back`.
4. **Committed since the last handoff:** `777f5d0` (session rules, `/back`) and the audit fixes (this commit).
5. **Next action:** safety copy of the notes once the phone is connected, then install card 42.
6. **Only this session knows:** nothing.

## Where things stand

| | State on 2026-12-23 |
| --- | --- |
| Branch | `card-26h`; newest code is card 42 (the assistant, reading only). Nothing has been pushed. |
| Unit tests | 1196 run, 0 failed, 2 skipped (rerun by the lead session); scorecard gate passes, marks unchanged. |
| Scorecard (112 invented questions) | A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0. At the start: A 12, B 42, M 29, W 3 |
| On the phone | The `8e1c8cd` code (noise fixes), installed over the top 2026-11-25 08:15: opens, no crash, database integrity ok, version 5, and the same counts before and after (111 captures, 106 records, 77 attachments, 4 notes Private because the owner said so). Last safety copy: `C:\jeffsource\stash-safety-31` (2026-11-24; none for this install, no database change) |
| Checked on the phone | Cards 28, 29 and 31 with typed notes and questions, 2026-11-24: they behave as built; three noise problems found (`EXPERIMENT_LOG.md`, "Cards 28, 29 and 31: phone check"). Not checked: spoken questions, source-line tap, largest text, card 30's offer |
| Hosted model | Card 42 calls it for questions the phone cannot answer. Run on invented notes 2026-12-23 (A 58, W 0 of 95; about $0.25 spent in all); **not installed on the phone; no key on the phone.** The switch is on by default, so saving a key starts sending |

Built: cards 42, 01, 03, 05, 06 (first pass), 07 (pass 1), 08 (pass 1), 13, 16a to 16g, 23, 26a to 26h, 26j, 26k, 27 to 31. Not built: 02, 04, 09 to 12, 14, 15, 16h to 16l, 17 to 22, 26i, 26l, 32 to 41. "Built" means tested on the PC; what has been seen on the phone is in the log.

## Next
Design: `docs/ASSISTANT_DESIGN.md`, accepted 2026-12-23 (D95 to D100). It replaces the old order of cards 32 to 41.
1. **Safety copy of the notes** (phone not connected on 2026-12-23; owner asked to turn on wireless debugging).
2. **Ask the owner whether to narrow the answer word check** (`EXPERIMENT_LOG.md`, 2026-12-23, last table: 58 correct sentences as built, 69 narrowed). Recorded run done. Then install card 42 and have the owner type the key, after telling them what goes.
3. **Backup and restore** (card 10, step 0) and a phone try-out of exact reminders.
4. Step 2, the filer (database version 6): card to be written. Then actions, then one-button capture.
5. Still unchecked: the three noise fixes installed 2026-11-25.

## Open questions and reviews for the owner
- Card 42: spoken questions are now answered by the phone alone (card 43 would send them). Dates written in digits inside a note are blanked as long numbers.
- Card 42's new wording: listed in its "What was built" section.
- New wording to approve, listed in each card's "What was built, and what differs": cards 29, 30 and 31; the OWNER REVIEW sentences of cards 23 and 26k.
- Card 31 blanks **prices** of six or more digits too, following D90 where the card text kept an exception. Allowing prices is a small change.
- Before card 40 ships, the wording "a note's date is never sent" must change (D89).
- Optional: about ten invented sentences and questions in the owner's own way of speaking, for the scorecard.

## Known limits and things to watch
- "Where is my passport?" style: if the newer move was not filed as a placement, the headline still gives the older place and quotes the newer note under it. Cards 33 and 34 are meant to fix this. The scorecard counts it as correct.
- Card 29 quotes a note that holds every word of a question even when it does not answer it. W = 0 on the corpus does not mean none on real notes.
- The held-out third of the corpus is weaker evidence than intended: builders of cards 28 and 29 saw some held-out ids and questions in failure output (logged in `EXPERIMENT_LOG.md`).
- One held-out question's list differed between runs during card 30; the likely cause was fixed (search now reads `body` only), not confirmed against that question.
- `SpeechEngineTest.theModelIsLoadedOnFirstUseKeptAndReleasedOnRequest` failed once on 2026-11-24 and passed on rerun; not investigated.
- Another project's session (`C:\jeffsource\EmbodiedAgent`) runs Gradle on this PC. Stash builds have been stopped or left a locked file. One orphaned Stash test process (parent gone) was holding `classes.jar`; stopping that one process fixed it. Never stop the other project's processes or run `gradlew --stop`.

## Phone checks still open (older cards)
- 26h: output device, the other speech model, 200% text and TalkBack, could-not-write note, long note, history line, call or alarm during playback (owner chose to skip).
- 26j: the real bulk delete ("Older than one day" would remove nearly all recordings: only with the owner's agreement and a fresh safety copy), waiting-line tap, no-model state, 200% text, TalkBack.
- 23 and 26k: camera first-use card, a card before a permission dialog, switching recording off and on, an aeroplane-mode day (then `ExplanationTexts.AEROPLANE_TEST_PASSED`). The first-use recording card needs a fresh install: do not do it.
- 26g steps with no recorded result: long ramble, aeroplane mode, spoken Private note, leaving mid-sentence, Cancel, switch off or model removed, Undo, keys tapped nearby, Done without speaking, idle memory (D83), asking the owner about not seeing words while speaking. (Locked recording, the "Saved: <words>" line and the stop in noise are confirmed.)
- 16g's "Add a picture?" offer on the Saved screen; further screen-off runs for check C1.

## Older open items
- Microsoft SwiftKey's mic (hold comma) typed nothing into "Type a note"; retest with the Samsung keyboard.
- Card 16m (proposed in the log, no card file): rank picture text by nearness to the centre.
- `DebugSettingsActivity` has no Back button.
- Eigen 3.4.0 is MPL-2.0 (not confirmed compiled in); lawyer review Q48; Q35 unanswered.

## State to restore, and cleanup
- Phone: the screen timeout is back to 300000 (restored 2026-11-24).
- Phone: the debug screenshot toggle is **on** (`shared_prefs/debug_screen_flag.xml`, `debug_allow_screenshots`), so recents and screenshots show note text in this debug build. Font scale was restored to 1.15.
- Phone: delete `files/spike25` (via `run-as`) when corpus work is finished.
- PC, delete when no longer needed (ask first for the safety copies): `C:\jeffsource\stash-safety*` (they hold real notes), `C:\jeffsource\spike25-models`, `C:\jeffsource\stash-builds`, `C:\jeffsource\tmp26g`, `C:\jeffsource\tmp` (empty).
- `C:\jeffsource\stash-audit\probe-2026-11-24.txt` is the audit's raw output (invented text).
