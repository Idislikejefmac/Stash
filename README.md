# Stash (working name): a capture-anything voice inbox for Android

"I have to remember to clean out the back of the car soon." … "Pool test: free chlorine 5, pH 7.2, alkalinity 70." … "I'm putting my reading glasses in the nightstand drawer." … "The Tide is on sale for $24.99." … later: "What should I handle?", "What was my pH last time?", "Where are my glasses?", "When did I last go out?", "What was that bottle at Total Wine a couple of weeks ago?"

One action from a locked phone starts a voice note. The words are saved on the phone at once and kept for good. Afterwards the app works out what was said (a placement, a loan, a task, a reading, an event, a fact, an idea), possibly several things from one note, and makes it findable; things to do come back as a gentle daily "You have 3 things you wanted to do". He never files or checks anything. Local first: no server, speech to text on the phone, an optional cheap hosted model that sees only note text and never anything marked Private.

**Scope (2026-11-11):** the owner's own phone only (Samsung Galaxy S25 Edge, Android 17), installed with `adb`, no Play developer account, no spend except an optional $5 of API credit (docs/QUESTIONS.md Q17). In development the owner grants every permission; every optional ability is nevertheless built behind its own switch so that lighter tiers are possible later. The first design's three-household plan is deferred, not dropped (`docs/archive/`, `docs/cards/archive/`).

**Status (2026-11-25).** In daily use on the owner's phone as a development build. Built and tested on the PC: cards 01, 03, 05, 06 (first pass), 07 and 08 (pass 1), 13, 16a to 16g, 23, 26a to 26h, 26j, 26k and 27 to 31; 1159 unit tests, 0 failed, 2 skipped. It saves voice notes with their recordings and writes them out on the phone, keeps pictures, lists to-dos and readings, and answers questions by quoting notes. **No model is called: nothing in the build sends a note anywhere, and there is no API key on the phone.** The database is unencrypted, and there is no app lock and no backup: read docs/PRIVACY.md ("The prototype today") before putting anything sensitive in it. The build with cards 27 to 31 was installed on 2026-11-24; a first phone check with typed notes behaved as built and found three noise problems. Those were fixed and tested on the PC on 2026-11-25 and installed the same day; their behaviour is not yet checked on the phone (docs/EXPERIMENT_LOG.md). Current detail and open checks: [docs/HANDOFF.md](docs/HANDOFF.md); rules: [CLAUDE.md](CLAUDE.md).

Revisions 2 and 3 added designs for trips and a leaving list, pictures and scanned codes, watches, diagnostics, a storage decision, capability switches and tiers, a choice of model provider, and one Private mark. [docs/PLAN_REVIEW.md](docs/PLAN_REVIEW.md) (2026-11-11) says why the order changed then.

## Documents

| File | What it is |
| --- | --- |
| [CLAUDE.md](CLAUDE.md) | **Entry point for a new session:** the agent's role and rules, keeping context small, every document's path |
| [docs/HANDOFF.md](docs/HANDOFF.md) | Current state, next steps, open checks (loaded by CLAUDE.md) |
| [docs/UNDERSTANDING_DESIGN.md](docs/UNDERSTANDING_DESIGN.md) | How notes are understood and found: the accepted design behind cards 27 to 41 |
| [docs/LICENSES.md](docs/LICENSES.md) | Every library and model, and its licence (D78) |
| [docs/PLAN_REVIEW.md](docs/PLAN_REVIEW.md) | An independent review of the whole plan: what changed and why, contradictions fixed, risks re-ranked, the first week |
| [REVISION_2_BRIEF.md](REVISION_2_BRIEF.md), [REVISION_3_ADDENDUM.md](REVISION_3_ADDENDUM.md) | The briefs for the latest revisions. [REVISION_1_BRIEF.md](REVISION_1_BRIEF.md) and [BRIEF_FOR_FABLE.md](BRIEF_FOR_FABLE.md) are the earlier ones |
| [docs/DESIGN.md](docs/DESIGN.md) | Scope, threat model, architecture, data model, the model design, search, reminders; and (§16–23) capabilities and tiers, trips, pictures and codes, diagnostics, watches, sensitive content, providers, storage |
| [docs/STORAGE.md](docs/STORAGE.md) | The storage decision record: what to decide now, what can wait, when to encrypt |
| [docs/PROVIDERS.md](docs/PROVIDERS.md) | The three tiers, every feature by tier and permission, model providers compared, the conformance set |
| [docs/EXPLANATION_CARDS.md](docs/EXPLANATION_CARDS.md) | The wording shown beside every switch, and the "What leaves my phone" screen |
| [docs/PRIVACY.md](docs/PRIVACY.md) | Plain-language account of where notes live, what leaves the phone and under what terms, and what cannot be promised |
| [docs/FEATURES.md](docs/FEATURES.md) | Every feature considered, ranked, with its tier, what it needs, and whether the prototype has it |
| [docs/RISKS.md](docs/RISKS.md) | Assumptions that could sink the design, each with a cheap test; the top five |
| [docs/DECISIONS.md](docs/DECISIONS.md) | Choices made and alternatives rejected, with superseded ones marked. **Read before reopening one.** |
| [docs/QUESTIONS.md](docs/QUESTIONS.md) | What only the owner can decide, each with a recommendation. Three are for this week |
| [docs/EXPERIMENT_LOG.md](docs/EXPERIMENT_LOG.md) | What the real phone did. **Cards read it before building; it overrides the design.** |
| [docs/cards/](docs/cards/) | Implementation cards. Start with [00-READ-FIRST.md](docs/cards/00-READ-FIRST.md). Retired cards: [ARCHIVE.md](docs/cards/ARCHIVE.md) |
| [docs/archive/](docs/archive/) | The first design's documents and revision 1's DESIGN, unchanged |

## Build order

**Card numbers are names, not the order.** Build in the order of this table. A card may be started only after every card it depends on is done. ◆ marks optional cards.

| Step | Card | Depends on | Needs the phone | Needs an API key |
| --- | --- | --- | --- | --- |
| 0 | *No code:* owner tests, desk spike of extraction ([card 04](docs/cards/04-hosted-extraction-and-scoring.md) §0) | — | Yes (tests) | **Yes** (spike; Q17) |
| 1 | [01 Data model, migration, foundations](docs/cards/01-data-model-migration.md) — **done** | — | Yes (his notes must survive) | No |
| 2 | [15 ◆ Spike: SQLCipher with this Room and phone](docs/cards/15-spike-sqlcipher.md) | 01 | Yes | No |
| 3 | [03 Extraction core](docs/cards/03-extraction-core.md) (pure Kotlin) — **done 2026-11-11** | 01 | No | No |
| 4 | [13 Capture pipeline, private notes, capability switches](docs/cards/13-capture-pipeline.md) — **built** | 01, 03 | Yes | No |
| 5 | [04 Hosted extraction, provider seam, scoring](docs/cards/04-hosted-extraction-and-scoring.md) | 03, 13 | Yes | **Yes** |
| 6 | [05 Tasks and "What should I handle?"](docs/cards/05-tasks.md) — **built** | 03, 13 | Yes | No (better with) |
| 7 | [06 Reminders](docs/cards/06-reminders.md) (pass 1) — **first pass built** | 05 | Yes, over a week | No |
| 8 | [07 Readings](docs/cards/07-readings-subjects.md) (pass 1) — **pass 1 built; checked on the phone in part** | 03, 13 | Yes | No (better with) |
| 9 | [08 Asking, with the answer trace](docs/cards/08-ask.md) (pass 1) — **pass 1 built; checked on the phone in part** | 03, 13, 05, 07 | Yes | For the loop |
| — | **STOP. Two weeks of use. Write the answer to RISKS.md R19 in the experiment log.** | | | |
| 10 | [09 Attention list and repair](docs/cards/09-attention-and-repair.md); second passes of 06, 07, 08 | 03, 13, 05, 07 | Yes | No |
| 11 | [10 Backup, export, delete everything](docs/cards/10-backup-export-delete.md) | 01 | Yes | No |
| 12 | [02 App gate and the second unlock for Private](docs/cards/02-app-gate.md) | 01 | Yes | No |
| 13 | [14 Encryption at rest and the release-signed build](docs/cards/14-encryption-at-rest.md) | 01, 10, 15 | Yes | No |
| 14 | [23 Explanation cards and "What leaves my phone"](docs/cards/23-explanation-cards.md) — **built; checked on the phone in part** | 13 | Yes | No |
| 15 | **Pictures**, split on 2026-11-12 into cards 16a to 16l ([index](docs/cards/16-share-and-pictures.md)); build in the order of the rows below | | | |
| 15.1 | [16a Attachments: table, encrypted file store, delete, sweep](docs/cards/16a-attachment-store.md) — **built; checked on the phone** | 01, 13 | Yes (his notes must survive the migration) | No |
| 15.2 | [16b Picture size and format](docs/cards/16b-picture-size-and-format.md) — **built; checked on the phone** | 16a | Yes | No |
| 15.3 | [16c Share to Stash and the "Anything to add?" screen](docs/cards/16c-share-and-annotate.md) — **built; checked on the phone** | 16a, 16b | Yes | No |
| 15.4 | [16d Pictures on a note: strip, add later, remove one](docs/cards/16d-pictures-on-a-note.md) — **built** | 16a, 16b, 16c | Yes | No |
| 15.5 | [16e A camera inside Stash](docs/cards/16e-camera.md) — **built; checked on the phone in part** | 16a, 16b, 16c | Yes (lock-screen check) | No |
| 15.6 | [16f Reading the words in a picture](docs/cards/16f-picture-text.md) — **built; checked on the phone in part** | 16a, 16b, 16c | Yes (ten labels) | No |
| 15.7 | [16g Note first: the "Add a picture?" offer](docs/cards/16g-picture-offer.md) — **built; phone check open** | 16a, 16d, 16e | Yes | No (better with) |
| any time after 16c | [16i ◆ Offer my latest screenshot](docs/cards/16i-recent-picture-offer.md) | 16a, 16b, 16c | Yes, over a fortnight | No |
| after 08 | [16h Finding pictures again](docs/cards/16h-finding-pictures.md) | 08, 16a, 16d, 16f | Yes | No |
| after 04 | [16j Sending a picture's words to the model](docs/cards/16j-picture-text-to-model.md) | 04, 13, 16f | Yes | **Yes** |
| after 23 | [16k Pictures: explanation cards, "What leaves my phone"](docs/cards/16k-picture-explanations.md) | 23, the 16x cards built | Yes | No |
| not scheduled | [16l ◆ Later: asking a hosted model about one picture](docs/cards/16l-hosted-vision.md) | 04, 13, 23, 02, 14, 16a, 16d, 16k, and a new decision | Yes | Yes |
| 15b | **Voice notes with audio**, written on 2026-11-12 as cards 26a to 26l ([index](docs/cards/26-voice-notes-with-audio.md), D82); build in the order of the rows below. Needs only 16a from the pictures block (and 16d's pattern for 26h), so the owner chooses whether it goes before or after 16b to 16g | | | |
| 15b.1 | [26a The recorder: our own microphone capture, when to stop](docs/cards/26a-recorder.md) — **built; check C2 passed** | 13 | Yes (answers check C2: recording from the locked phone) | No |
| 15b.2 | [26b The stored format: Opus while recording, fallbacks, reading it back](docs/cards/26b-audio-format.md) — **built; check C3 passed** | 26a | Yes (answers check C3: 12 kbps Opus by ear) | No |
| 15b.3 | [26c Keeping a recording: AUDIO attachment, `transcription` table, save path](docs/cards/26c-recording-store.md) — **built; in daily use** | 01, 13, 16a, 26b | Yes (his notes must survive the migration) | No |
| 15b.4 | [26d The speech engine: `Transcriber` seam, Moonshine adapter, model packs](docs/cards/26d-speech-engine.md) — **built; in daily use** | 13, 26a | Yes | No |
| 15b.5 | [26e Long notes inside the memory guide](docs/cards/26e-long-notes-and-memory.md) — **built** | 26d | Yes (decides Moonshine base or tiny) | No |
| 15b.6 | [26f Writing recordings out: the pass, states, retries](docs/cards/26f-transcription-job.md) — **built; check C1 passed on one screen-off run** | 13, 26b, 26c, 26d, 26e | Yes (answers check C1: the job with the screen off) | No |
| 15b.7 | [26g The capture screen records; the quick-note path; the one switch](docs/cards/26g-capture-with-recording.md) — **built; in daily use; some phone steps open** | 26a to 26f, **and checks C1, C2, C3 written in the experiment log** | Yes | No |
| 15b.8 | [26h On a note: listen, fix the words, write it out again, remove the recording](docs/cards/26h-listen-and-fix.md) — **built; checked on the phone in part** | 26c, 26f, 26g (16d for the pattern) | Yes | No |
| 15b.9 | [26j Recordings in Settings: space used, deleting many, what backup needs](docs/cards/26j-recordings-storage-and-delete.md) — **built; checked on the phone in part** | 26c, 26f | Yes, over a week | No |
| any time after 26f | [26i ◆ A mark on notes whose words may be wrong](docs/cards/26i-doubtful-words.md) | 26c, 26f (26h for the mark) | Yes, over a fortnight | No |
| after 23 | [26k Recordings: explanation card, "What leaves my phone"](docs/cards/26k-recording-explanations.md) — **built; checked on the phone in part** | 23, 26g | Yes | No |
| not scheduled | [26l ◆ Later: getting the speech model onto other people's phones](docs/cards/26l-model-delivery.md) | 26d, a new decision (13 and 23 for a download) | Yes | No |
| 16 | [21 Barcodes and QR codes](docs/cards/21-codes.md) | 16a, 16b, 16c, 16e | Yes | No |
| 17 | [17 Trips built from notes](docs/cards/17-trips-from-notes.md) | 01, 03, 13, 08 | Yes, on outings | No (better with) |
| 18 | [18 Leaving list and departure signals](docs/cards/18-leaving-checklist-and-departure.md) | 06, 17 | Yes, over a week | No |
| 19 | [19 Watches](docs/cards/19-watches.md) | 04, 06, 09, 13 | Yes, over weeks | Yes |
| any time after 04 | [12 ◆ Spike: the phone's own model](docs/cards/12-spike-on-device-model.md) | 04 | Yes | No |
| any time after 04 | [22 ◆ A second model provider](docs/cards/22-second-provider.md) | 04 | Yes | Yes, at that provider |
| any time after 13, 04 | [20 ◆ Diagnostics](docs/cards/20-diagnostics.md) (stage 1 now; the rest at product stage) | 13, 04 | Yes | No |
| after 05, 06 | [11 ◆ Place-aware reminders](docs/cards/11-place-reminders.md) | 05, 06 | Yes, over weeks | No |

**Accepted by the owner 2026-11-24: an "understanding and finding" block, cards 27 to 41.** An audit of 60 invented notes and 60 questions through the code as it then was found 32 notes filed `other`, no note split, and 2 confident wrong answers. [docs/UNDERSTANDING_DESIGN.md](docs/UNDERSTANDING_DESIGN.md) is the design (its first page is a plain summary and the nine choices the owner made); DECISIONS.md D85 to D94 record them. **Cards 27 to 31 are built** (PC tests; installed 2026-11-24; partly checked on the phone). On the scorecard's 112 invented questions, confidently wrong answers went from 3 to 0 and correct sentences or quotes from 12 to 39; 24 are still missed. Next is card 32. Build in number order; **the first twelve need no API key**:

| Card | What | Depends on | Size | Builder | API key |
| --- | --- | --- | --- | --- | --- |
| [27](docs/cards/27-understanding-scorecard.md) | The scorecard: the audit as a permanent test — **built** | 08 | Small | Sonnet | No |
| [28](docs/cards/28-keyword-search-repairs.md) | Word search repairs: weighting, stemming, dates in questions — **built** | 27 | Small to medium | Sonnet | No |
| [29](docs/cards/29-quoted-answers-and-no-note.md) | Quoted answers, honest "no note", no confident wrong answer — **built** | 27, 28 | Medium | Sonnet | No |
| [30](docs/cards/30-sound-matching.md) | Names that sound alike — **built** | 27, 28 | Small | Sonnet | No |
| [31](docs/cards/31-private-marking-and-number-blanking.md) | Phone numbers not Private; long numbers blanked before sending — **built** | 27 | Small to medium | Opus | No |
| [32](docs/cards/32-categories-and-new-kinds.md) | Topics, opinions, wishes: shape version 2, database version 6 | 27 | Medium | Opus | No |
| [33](docs/cards/33-rules-v3.md) | The phone's own sorting, version 3: splitting and new shapes | 27, 32 | Large | Opus | No |
| [34](docs/cards/34-refile-and-corrections.md) | One tap to re-file; corrections that link themselves | 32, 33 | Medium | Sonnet and Opus | No |
| [35](docs/cards/35-lists.md) | Lists that keep themselves | 32, 33, 34 | Medium | Sonnet | No |
| [36 ◆](docs/cards/36-spike-embedding-on-phone.md) | Spike: a small meaning model on the phone | 27 | Medium | Opus or Fable | No |
| [37](docs/cards/37-vector-store-and-embedding-job.md) | Meaning vectors: model, table (version 7), job | 36, 32 | Medium to large | Opus | No |
| [38](docs/cards/38-hybrid-retrieval.md) | Search by meaning; topic by meaning | 28, 30, 32, 34, 37 | Medium | Opus | No |
| [39](docs/cards/39-hosted-extraction-v2.md) | The online model sorts ordinary notes (**amends card 04**; build them as one) | 04, 27, 31, 32, 33 | Large | Opus or Fable | **Yes** |
| [40](docs/cards/40-hosted-answer-with-quotes.md) | The online model words an answer, every quote checked (**defers card 08 section D**) | 39, 29, 31 | Medium | Opus or Fable | **Yes** |
| [41 ◆](docs/cards/41-spike-small-model-on-phone.md) | Spike: a small language model on the phone for Private notes (beside **card 12**, which no longer needs 04) | 27, 32, 33 | Medium | Opus or Fable | No |

Why this order, in three sentences: what is least known is whether a model files his real speech well and whether he keeps using the app, so those come first and everything else waits behind a written check. Hardening (backup, gate, encryption, release build) is one block, done when the build stops being a debug build and before pictures, trips and watches raise what is at stake. Watches are last because they are the furthest from the core and send a different kind of thing. The full reasoning is in [docs/PLAN_REVIEW.md](docs/PLAN_REVIEW.md) and DECISIONS.md D56.

**Added 2026-11-12 (D77, D78):** voice notes will keep their audio. [Card 24](docs/cards/24-spike-keep-audio.md) (spike, done: verdict C, the phone's recogniser cannot take recorded audio and cannot share the microphone) leads to [card 25](docs/cards/25-spike-speech-engine.md) (spike: which engine of our own, if any, on the owner's voice; also the smallest legible audio size and the licence check). A later card 26 builds voice notes with audio if 25 says yes. Every dependency and model is recorded in [docs/LICENSES.md](docs/LICENSES.md) before use. Order chosen by the owner: 25, then 16.

**Card 16 was split on 2026-11-12 (D79)** into twelve small cards, 16a to 16l; `16-share-and-pictures.md` is now their index. The owner's order stands: **card 25's engine spike first, then pictures**, which means 16a, 16b, 16c, 16d, 16e, 16f, 16g in that order (16i is optional at any time after 16c). Those seven have no technical need of the hardening block (10, 02, 14) and may be built before it; the index says what that costs until the block is done. Four wait for another card whatever the order: 16h for 08, 16j for 04, 16k for 23, and 16l (sending a picture to a model: designed, not scheduled) for the hardening block, card 23 and a new decision by the owner. The attachment store in 16a is written so that a voice note's audio (D77, a later card 26) uses the same encrypted files with no change.

**Card 26 was written on 2026-11-12 (D82)** as twelve small cards, 26a to 26l; `26-voice-notes-with-audio.md` is their index. Card 25's spike proposed verdict A with Moonshine base (as accurate as the phone's recogniser on the owner's voice, not more; it writes out a whole note, works from a file and can be run again). The cards record with the app's own recorder, keep the recording as an `AUDIO` attachment in 16a's encrypted store (Opus, about 170 KB a minute), save before anything is written out, and write out in the foreground or in a background job. One switch turns recording off and the phone's recogniser is then used as today. **Three checks still need the owner on the phone** and each decides between named alternatives in the index: the background job with the screen off (C1, run in 26f), our recorder from the locked phone (C2, in 26a), and whether 12 kbps Opus can be followed by ear (C3, in 26b). 26a to 26f can be built before those answers; **26g, which changes how real notes are captured, waits for them**. The block needs 16a and none of the hardening block; where it goes relative to 16b to 16g is the owner's call. **Status 2026-11-24:** 26a to 26h, 26j and 26k are built and installed; checks C1 (one run), C2 and C3 passed, and voice notes are in daily use. The phone checks still open are listed in [docs/HANDOFF.md](docs/HANDOFF.md).

### Milestones

1. **Measured (step 0):** the three phone facts are recorded and extraction quality is a number. *Stop and talk if the scores in RISKS.md R11 are badly missed after two prompt changes.*
2. **It understands me (steps 1–5):** his notes are in the new model and safe from a reinstall; say anything; several things per note; private notes stay home; tier 0 says what it could not do.
3. **Useful daily (steps 6–9):** tasks, the daily digest, readings, proper answers with "Why this answer?". **Then the stop:** two weeks of use and the R19 check.
4. **Safe to rely on (steps 10–14):** doubts have somewhere to go; a lost phone is not lost notes; a fingerprint to read; the database encrypted; a release build; every switch explains itself.
5. **Out and about (steps 15–18):** pictures and codes; trips; the leaving list.
6. **Last (step 19):** watches.
7. **If it becomes a product:** card 20's report, card 22's second provider, the sealed inbox (STORAGE.md), a lawyer's view (Q48), and the deferred first-design work.

## Building

Prototype app, package and application id `app.stash`, `minSdk 35`, target/compile SDK 37, Kotlin + Compose + Room (KSP). Versions are pinned in `gradle/libs.versions.toml` (Room 2.8.4, KSP 2.3.6; the rest copied from the HomeLights project).

```sh
# Windows (PowerShell): $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
./gradlew testDebugUnitTest   # JVM and Robolectric tests (1159 run, 0 failed, 2 skipped on 2026-11-25)
./gradlew understandingGate   # the understanding scorecard against its floors (card 27)
./gradlew assembleDebug       # build app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug        # build and install on a phone connected with USB debugging (adb in Android SDK platform-tools)
```

### What is in the app

- Capture: `capture/CaptureActivity` (over the lock screen), from the notification action, the Quick Settings tile or the app. A voice note is recorded, saved first, then written out by the speech model inside Stash (`app.stash.audio`, `speech/Transcriber`); with the switch "Keep a recording of each voice note" off, or with no model, the phone's recogniser is used and no sound is kept. Also typed notes, shared items, pictures and a camera.
- Understanding: offline rules only (`domain/`, `model/rules/`, `pipeline/`): word corrections, to-dos, readings, reminders.
- Asking (`ask/`): routed questions, word search with rare words weighted, sound-alike names, answers that quote the note with its age and date, "I couldn't find a note about that.", and "Why this answer?".
- Screens: Ask, Notes (listen, fix words, write out again, remove a recording), To handle, Readings, Settings (switches with explanation cards, "What leaves my phone", recordings and their storage).

### Privacy and storage, as built

- **The database is plain, unencrypted SQLite (Room).** Recordings and pictures are encrypted files. Android backup is off (`allowBackup=false`) and there is no backup of our own yet (card 10). The app lock is card 02, encryption at rest card 14.
- **The app is signed with this PC's automatic debug key.** A build from another PC cannot be installed over it without an uninstall, which deletes the notes.
- Private notes are marked (spoken, by button, by the owner's words, or automatically for secrets) and left out of anything that could be sent. Reading screens block screenshots (`FLAG_SECURE`; a debug-only switch can lift it).
- **Nothing sends a note anywhere:** the hosted client in `model/hosted/` has no caller. Google's on-phone text reader sends Google usage figures when words in pictures are read.
- Location: the last known position is stored with a note if permission was granted; no background location. No analytics or crash reporting.

### Not built

Cards 02, 04, 09 to 12, 14, 15, 16h to 16l, 17 to 22, 26i, 26l and 32 to 41: no app lock, backup or encryption at rest, no hosted or on-phone language model, no meaning search, no new note kinds or lists, no trips, watches or codes.

## Ground rules (full list in docs/cards/00-READ-FIRST.md)

- The words he said are saved first and kept for good; everything the app works out from them can be redone.
- Audio, location and note times never leave the phone (D89 will let a note's age in words go with a question once card 40 is built). A voice note's recording is kept only as the app's own encrypted file, until it is deleted (D77). Only note text and the word list may go to a hosted model (D88), never anything marked Private or a topic kept on the phone (D91), and with long numbers blanked (D90). Pictures stay on the phone. A watch sends only words the owner approved.
- Every optional ability has its own switch and says what it sends and what is lost without it.
- The app is fully usable with no API key.
- Adding a note is allowed while locked. Reading always needs the user's fingerprint, face or PIN.
- No telemetry, analytics or crash reporting. Logs hold events and codes, never words.
- What a phone actually did goes in the experiment log, so nothing is tried twice.

## Owner test script (first prototype, 2026-11-11; superseded)

Kept for the record. It describes the first prototype; current phone checks are in docs/HANDOFF.md and the experiment log.

Install: connect the S25 Edge with USB debugging, `./gradlew installDebug` (adb must be on PATH or use the SDK's `platform-tools\adb.exe`). Then write what you see in `docs/EXPERIMENT_LOG.md` (the "Prototype build" table). Note down: what happened, any message, and whether it needed your PIN or fingerprint.

**Set up (unlocked)**
1. Open Stash. Allow Microphone, Notifications, and Location (approximate is enough).
2. Settings: check the words Syd, Costco, frunk, Frank, Tesla and the correction `sid -> Syd`.
3. Pull down the Quick Settings panel, edit it, and drag the "Add a note" tile in.
4. Confirm the "Stash / Add a note" notification is visible.

**Unlocked**
5. Tap the notification's Add a note. Do you hear a short beep? Say "I'm putting my reading glasses in the nightstand drawer", then stop talking. Note: second tone, "Saved: ..." text, whether the screen closes by itself, how many seconds from the end of speech to "Saved".
6. Same with the tile. Same with "I loaned my guitar to Frank on Tuesday" and "I need to remember to buy milk at Costco".
7. Say "Syd has the spare key in the frunk". Does it print Syd (not Sid)? Is "frunk" right? Note anything wrong.
8. In Notes, tap "Correct a word" on a note with a wrong word, fix it, then dictate that word again: is it right now?
9. Ask tab: type "Where did I put my glasses?" and tap Ask. Then tap Speak and ask it aloud. Is the answer right and does it say how long ago?
10. Put the reading glasses somewhere else with a new note; ask again. Latest should win, and the old place appears after "Before that".
11. Ask about something you never noted. It should say it has no note, not guess.

**Locked (the key test)**
12. Lock the phone (screen off, then wake it; stay on the lock screen). Is the "Add a note" notification visible and does it show a button? Tap it. Does the capture screen appear **without** a PIN? Does it beep? Say a note. Does it save and close? Write down exactly what happened (asked for PIN / opened / nothing).
13. Same from the lock screen's Quick Settings tile (pull down the shade while locked). Does the tile appear, and does tapping it open the capture screen or ask to unlock?
14. After capture while locked, unlock and check the note is in Notes and the text is correct. Does the phone go back to the lock screen afterwards?
15. Try step 12 with the phone on silent or vibrate: are the beeps still heard? And once with Wi-Fi and mobile data off (airplane mode): does speech to text still work (tells you whether the recognizer is on-device)?
16. Swipe the notification away; does it come back after a reboot or when you open Stash?
17. On the lock screen, confirm the Stash app never shows any stored note text (only the note being spoken).

**Also useful to note**: battery use after a day, any time the notification vanishes, notes that were structured wrongly (item/place shown on each note card), and whether you reached for it naturally during a day.

**Hosted model (only once you have a key)**: Settings, paste the key, Save. Add a note, check it still works; switch the model off and check it still works. With airplane mode the note must still save (it falls back to offline rules).
