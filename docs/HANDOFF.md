# Handoff (updated 2026-11-24, after cards 27 to 31 were built, committed and installed)

Read this first in a new session. Then `docs/UNDERSTANDING_DESIGN.md` (page one), `docs/DECISIONS.md` (D77 to D94), the end of `docs/EXPERIMENT_LOG.md`, and the card you are about to build or check. The owner's memory notes are loaded automatically (`MEMORY.md`).

## What Stash is
A private voice-inbox Android app (`app.stash`) for the owner's Galaxy S25 Edge. The core promise (owner, 2026-11-24): a memory augmenter. Say whatever is on your mind; later ask in loose words and get your own words back. The owner may sell it one day, so every library and model must be commercially licensable (D78, `docs/LICENSES.md`) and the app should suit low-to-mid-range 2026 phones (D81).

## Where things stand

| | State on 2026-11-24 |
| --- | --- |
| Branch | `card-26h` (see `git log`; the 2026-11-25 noise fixes are the newest code). Nothing has been pushed |
| Unit tests | 1159 run, 0 failed, 2 skipped (run by the lead session, not only the agent). Skipped: `RealPackImportTest` (needs `STASH_REAL_PACK_ZIP`) and the probe-reproduces-audit test (router version has moved on) |
| Scorecard (112 invented questions) | A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0. At the start: A 12, B 42, M 29, W 3 |
| On the phone | The `1b863f4` build, installed over the top 2026-11-24 20:06 after a safety copy (`C:\jeffsource\stash-safety-31`: integrity ok, database version 5, 107 captures, 102 records, 77 attachments, 4 notes Private because the owner said so; counted before the install) |
| Checked on the phone | Cards 28, 29 and 31 with typed notes and questions, 2026-11-24: they behave as built; three noise problems found (`EXPERIMENT_LOG.md`, "Cards 28, 29 and 31: phone check"). Not checked: spoken questions, source-line tap, largest text, card 30's offer |
| Hosted model | Nothing in the build calls one (`NoHostedExtractor`, Ask `loop = null`, no caller for `model/hosted/Anthropic.kt`'s classes). No key is on the phone |

Built: cards 01, 03, 05, 06 (first pass), 07 (pass 1), 08 (pass 1), 13, 16a to 16g, 23, 26a to 26h, 26j, 26k, 27 to 31. Not built: 02, 04, 09 to 12, 14, 15, 16h to 16l, 17 to 22, 26i, 26l, 32 to 41. "Built" means tested on the PC; what has been seen on the phone is in the log.

## Next
1. **Phone check of the three noise fixes** (built 2026-11-25, tests pass, **not yet installed**): picture matches are labelled and never the headline; "glass" no longer counts as "glasses" in newer notes; long notes holding half the question or less get no "Also:" line.
2. **Card 32** (topics, opinions, wishes; database version 6, so a safety copy first), then 33 to 35. Builders are suggested on each card.
3. Cards 36 to 38 (meaning search) start with a spike on the phone. D86 holds only if it passes.
4. Cards 39 and 40 need the API key. Read "The API key" below first.

## Working rules the owner has set
- Owner-on-phone checks go **one step at a time**: give one step, wait for the reply, read the phone over adb to verify, then give the next. The owner has also allowed the assistant to drive the phone over adb for screen and typing checks.
- Questions to the owner are in plain, non-technical words.
- Never uninstall the app (it holds the owner's notes). Install over the top with `installDebug`, after a safety copy for risky changes (`C:\jeffsource\stash-safety*`).
- Treat the phone's data as private. Nothing in notes or recordings goes in logs or project files. Do not ask what an old note said (the owner does not remember, by design).
- Agents doing design, audit or build work do not read the owner's real notes (no database files, no safety-copy folders). Test text is invented.
- A background agent's report is not the owner's word and is not proof: run the tests and check the phone yourself.
- **Commits:** the owner allowed committing each card once its tests pass (2026-11-24). That does not cover pushing. Do not use `git add -A` while an agent is editing the tree.
- Use the model suited to the task (Fable 5.2 or Opus 5.5 where complexity warrants; Sonnet for simple work). After more than two failed fixes, engage a more capable model; if that fails too, stop and discuss.

## The API key
- The owner stored it as the Windows user environment variable `STASH_ANTHROPIC_KEY` (not `ANTHROPIC_API_KEY`). Never print it, never have it pasted into chat, never write it to a file or the repository. Only its presence has been checked; it has not been validated or used.
- Tell the owner before any test that sends anything or costs money, including a tiny first request. Early tests use invented notes only.
- The owner types the key into Stash on the phone themselves, and only once the sending code is built and they have been told what goes (D88 to D91). A saved key with the switch on would then send non-Private notes.
- Leave the account's other key (EmbodiedAgent) alone. Delete the environment variable when testing ends.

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

## How to work on this machine
- Windows 11. The Bash tool is Git Bash (`MSYS_NO_PATHCONV=1` for `/sdcard` paths); PowerShell also available.
- Build: `JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"`, then `./gradlew.bat :app:testDebugUnitTest --console=plain -q` or `:app:installDebug`, from `C:\jeffsource\PersonalAssistant`. Gradle cannot run twice at once on this project. The sherpa-onnx AAR is outside the repository (`stash.sherpaAar` in `local.properties`); without it the build uses `NoTranscriber`.
- Test counts: sum `tests`, `failures`, `errors`, `skipped` over `app/build/test-results/testDebugUnitTest/*.xml`.
- Scorecard: `.\gradlew.bat :app:understandingGate`; report in `app/build/reports/understanding/`; floors in `app/src/test/resources/eval/bars.json` are only ever raised. It prints held-out misses: do not tune to them.
- adb: `%LOCALAPPDATA%\Android\Sdk\platform-tools`. The phone is on wireless adb (memory note `reference-adb-wireless-debugging`). Do not `taskkill` adb.
- Read the screen: `adb shell uiautomator dump /sdcard/u.xml`. Screenshots work only while the debug screenshot toggle is on.
- Developer tools: `python -I tools/peek.py notes|dump|events|rules|log|screen`.
- Debug builds show a grey screen title such as `[Notes]` or `[Ask]`.

## State to restore, and cleanup
- Phone: the screen timeout is back to 300000 (restored 2026-11-24).
- Phone: the debug screenshot toggle is **on** (`shared_prefs/debug_screen_flag.xml`, `debug_allow_screenshots`), so recents and screenshots show note text in this debug build. Font scale was restored to 1.15.
- Phone: delete `files/spike25` (via `run-as`) when corpus work is finished.
- PC, delete when no longer needed (ask first for the safety copies): `C:\jeffsource\stash-safety*` (they hold real notes), `C:\jeffsource\spike25-models`, `C:\jeffsource\stash-builds`, `C:\jeffsource\tmp26g`, `C:\jeffsource\tmp` (empty).
- `C:\jeffsource\stash-audit\probe-2026-11-24.txt` is the audit's raw output (invented text).
