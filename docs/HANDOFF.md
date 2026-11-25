# Handoff (updated 2026-11-25)

Current state only. The entry point, with the rules and the document list, is [CLAUDE.md](../CLAUDE.md), which loads this file. Keep this short: replace old state, and put history in `EXPERIMENT_LOG.md`.

## Where things stand

| | State on 2026-11-25 |
| --- | --- |
| Branch | `card-26h` (see `git log`; newest code is `8e1c8cd`, the 2026-11-25 noise fixes). Nothing has been pushed. |
| Unit tests | 1159 run, 0 failed, 2 skipped (run by the lead session, not only the agent). Skipped: `RealPackImportTest` (needs `STASH_REAL_PACK_ZIP`) and the probe-reproduces-audit test (router version has moved on) |
| Scorecard (112 invented questions) | A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0. At the start: A 12, B 42, M 29, W 3 |
| On the phone | The `8e1c8cd` code (noise fixes), installed over the top 2026-11-25 08:15: opens, no crash, database integrity ok, version 5, and the same counts before and after (111 captures, 106 records, 77 attachments, 4 notes Private because the owner said so). Last safety copy: `C:\jeffsource\stash-safety-31` (2026-11-24; none for this install, no database change) |
| Checked on the phone | Cards 28, 29 and 31 with typed notes and questions, 2026-11-24: they behave as built; three noise problems found (`EXPERIMENT_LOG.md`, "Cards 28, 29 and 31: phone check"). Not checked: spoken questions, source-line tap, largest text, card 30's offer |
| Hosted model | Nothing in the build calls one (`NoHostedExtractor`, Ask `loop = null`, no caller for `model/hosted/Anthropic.kt`'s classes). No key is on the phone |

Built: cards 01, 03, 05, 06 (first pass), 07 (pass 1), 08 (pass 1), 13, 16a to 16g, 23, 26a to 26h, 26j, 26k, 27 to 31. Not built: 02, 04, 09 to 12, 14, 15, 16h to 16l, 17 to 22, 26i, 26l, 32 to 41. "Built" means tested on the PC; what has been seen on the phone is in the log.

## Next
0. **First thing next session, remind the owner** (asked 2026-11-25) to add the clean-up rule (`CLAUDE.md`, "Clean up what you open") to their other projects too, such as `C:\jeffsource\EmbodiedAgent`. Do not edit another project without their go-ahead. Remove this line once reminded.
1. **Behaviour check of the three noise fixes** (installed 2026-11-25, not yet tried on the phone: repeat the three questions): picture matches are labelled and never the headline; "glass" no longer counts as "glasses" in newer notes; long notes holding half the question or less get no "Also:" line.
2. **Card 32** (topics, opinions, wishes; database version 6, so a safety copy first), then 33 to 35. Builders are suggested on each card.
3. Cards 36 to 38 (meaning search) start with a spike on the phone. D86 holds only if it passes.
4. Cards 39 and 40 need the API key. Read the key rules in `CLAUDE.md` first.

## Open questions and reviews for the owner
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
