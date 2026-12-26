# Handoff (updated 2026-12-26)

Current state only. The entry point, with the rules and the document list, is [CLAUDE.md](../CLAUDE.md), which loads this file. Restart and reset: [LANE_RULES.md](LANE_RULES.md). Keep this short: replace old state, and put history in `EXPERIMENT_LOG.md`.

## Restart block (LANE_RULES section 8)
1. **Written:** 2026-12-26 14:07, by the Stash session, at the commit after `93eea5c` (where the code last changed).
2. **Running:** nothing. Daemons ended by process ID, scratch files deleted. The phone was not reachable over adb (last looked 12:42); nothing is installed.
3. **Held for the owner:** push. `rehearsal again yes` or `no`: sort the PC copy of his real notes a second time under the new instruction (about 12 cents now; the non-Private notes go from the PC to Anthropic again; his yes to item 5 covered one run). Whether to hold "Sort earlier notes" on the phone (the lead recommends holding). He was told the filer now costs about 0.087 cents a note, from 0.075 (D108), and did not object; say it again when the filed gate passes.
4. **Committed since the last handoff:** card 52b part B: the instruction f5 (`ca8ea37`, `6b62977`), effort "medium" (`93eea5c`, D108), then the two recordings and the documents. **Spent today: $0.6642** (rehearsal $0.0947; card 52b $0.5695 of a ceiling of $1.00 the owner gave for its runs on invented notes: "Haha - feel free to go up to $1.00").
5. **Next action:** the filed gate does not pass, so f5 must not be installed yet. Write and build a small card (Sonnet, or Opus if the walk is tangled): on the answering side only, a "last reading" answer must see the newest note that holds the measures asked for even when the filer left its subject empty (by the note's words), or else answer with a list, never a sentence that skips it. Check it for free with `./gradlew.bat :app:understandingGate "-Pfiled=app/src/test/resources/filer/scorecard-replies-20261226.json"` (today: probe W 2, `q047` and `q048`; everything else holds) and with the `-first` recording (today: total N 4, floor 5, from one search word; that one may stay failing). Change nothing that alters a request (what is stored for a note, `Lookups.matching`), or the recording stops replaying. **Do not record again hoping for a pass** (15 cents each; log, last entry). Then: remove the two recordings not kept; `s32` in `spoken/filed.jsonl` to `"when": null` and raise the spoken floors if they rise; item 8 (`:app:scoreFiler -Pset=spoken`, about 4 cents, tell the owner first); the rehearsal again if he says yes. Then the phone (safety copy `C:\jeffsource\stash-safety-49`, `installDebug`, checks one step at a time), card 61, card 60.
6. **Only this session knows:** nothing. Paid runs: read the key in PowerShell from the user variable into the process (`$env:STASH_ANTHROPIC_KEY = [Environment]::GetEnvironmentVariable('STASH_ANTHROPIC_KEY','User')`), then call `C:\jeffsource\PersonalAssistant\gradlew.bat` by its full path in the same command; a recording takes about 11 minutes, so run it in the background. Free replay of the rehearsal: `./gradlew.bat :app:rehearseFiler "-Pdb=C:\jeffsource\stash-safety-46\databases" "-Pout=<new folder outside the repository>" "-Preplay=<the replies file in run1>" -Pquestions=asked`; delete the out folder afterwards (real note text).

Open: should reminders and To handle also hide a note that only names a Private person or thing (some reminders would stop)? Card 48 lists already hide them.

## Where things stand

| | State on 2026-12-23 |
| --- | --- |
| Branch | `card-26h`; the phone has the newest code (`72fde44`). Nothing has been pushed. |
| Unit tests | 1680 run, 0 failed, 2 skipped (2026-12-26, 13:41); the plain gate passes; **the filed gate does not pass under f5 yet** (restart block, item 5). Old corpus A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0; with model-filed notes (f4, 2026-12-25) A 44, B 39, C 6, N 5, P 7, M 11, W 0, I 0; under f5 A 45, B 35, C 8, N 5, P 7, M 12, with 2 wrong on the probe set; spoken-shaped group (card 58, 17 questions) A 15, B 0, C 0, P 1, M 1, W 0, I 0. |
| Scorecard (112 invented questions) | A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0. At the start: A 12, B 42, M 29, W 3 |
| On the phone | `9ad8b62`, installed over the top 2026-12-25: database version 6, same counts (135 notes, 106 attachments), no crash. Key `Stash phone`, expires 2027-01-22. Latest safety copy: `C:\jeffsource\stash-safety-46` |
| Checked on the phone | Cards 28, 29 and 31 with typed notes and questions, 2026-11-24: they behave as built; three noise problems found (`EXPERIMENT_LOG.md`, "Cards 28, 29 and 31: phone check"). Not checked: spoken questions, source-line tap, largest text, card 30's offer |
| Hosted model | Card 42 calls it for questions the phone cannot answer. Run on invented notes 2026-12-23 (A 58, W 0 of 95; about $0.25 spent in all); **installed 2026-12-23; the key is on the phone.** The switch is on by default, so saving a key starts sending |

Built: cards 49, 50, 52b (parts A and B; B's filed gate not passing), 53c, 55, 55b, 56, 56b, 57, 58, 59, 62 (on, with a guard), 63 (all PC only, not installed), 42, 01, 03, 05, 06 (first pass), 07 (pass 1), 08 (pass 1), 13, 16a to 16g, 23, 26a to 26h, 26j, 26k, 27 to 31, 44 to 48, 51, 52, 53 (A and B), 54a. Not built: 02, 04, 09 to 12, 14, 15, 16h to 16l, 17 to 22, 26i, 26l, 32 to 41, 53 (D), 60, 61, 54b. "Built" means tested on the PC; what has been seen on the phone is in the log.

## Next
Design: `docs/ASSISTANT_DESIGN.md`, accepted 2026-12-23 (D95 to D100). It replaces the old order of cards 32 to 41.

**Kinds (D103, accepted 2026-12-23):** `docs/KINDS_DESIGN.md`, cards 51 to 54, order in its section 13. Card 52 floors met 2026-12-25 (log). Card 53 A and B are tested only on hand-filed invented notes; run the gate with topics and kinds filled before card 49 goes on.
1. Card 10 pass 1 (backup, restore, JSON export) is built, audited (Fable), fixed and installed 2026-12-23. Backup and restore on the same phone work (2026-12-25, log); the written code is untested (the phone never asks for its own). Still to check: readable file, cloud folder, restore elsewhere. Its new wording needs the owner's approval (in the card).
2. Phone checks, one step at a time: the second Costco question was spoken 2026-12-23: model answer rejected by the word check (log). The first typed question looked right to the owner. Answer word check stays strict (D101).
3. A phone try-out of exact reminders. Card 10 later pass: delete everything, scheduled backup, QR, test restore, Markdown/CSV, privacy page.
4. Step 2, the filer (database version 6): card to be written. Then actions, then one-button capture.
5. Still unchecked: the three noise fixes installed 2026-11-25.

## Filer (cards 44 to 50)
- 44 to 49 built, 50 not. Card 49 is on the PC only; the phone's code cannot file by the model. Main wording approved 2026-12-25 ("wording ok"); the rest is listed in the card.
- Before card 49 goes on: only the owner's `install ok`, and a safety copy. Done 2026-12-25: all wording approved; `PRIVACY.md` checked (a topic goes with a question, none when a note is sorted); a reminder time with no day is nudged on its day; the scorecard with model-filed notes passes.
- A change to how search ranks or drops notes changes which earlier notes go with a new one, so the saved filing recording stops replaying (the gate's `recording` failure): keep `Lookups.matching` as it is, or record again (about 11 cents, the owner's yes first).
- "When did I last", "did I", notes on a date, "about" and readings can still quote a corrected note as current (card 47).

## Open questions and reviews for the owner
- Card 42 wording "your chat subscription does not cover this" is out of date: Max and Ultra plans include monthly API credit.
- Card 10: approve its wording; whether to add a "Copy code" button.
- Card 42: dates written in digits inside a note are blanked as long numbers.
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
- PC: `C:\jeffsource\stash-rehearsal\run1` holds the rehearsal's report, recorded replies and a working copy of the database (real note text): delete it when card 52b part B has been run on the copy (its replies are the "before" to compare with).
- PC, delete when no longer needed (ask first for the safety copies): `C:\jeffsource\stash-safety*` (they hold real notes), `C:\jeffsource\spike25-models`, `C:\jeffsource\stash-builds`, `C:\jeffsource\tmp26g`, `C:\jeffsource\tmp` (empty).
- `C:\jeffsource\stash-audit\probe-2026-11-24.txt` is the audit's raw output (invented text).
