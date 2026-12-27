# Experiment log

What was tried on real phones, what was measured, and what worked. Newest entries at the bottom of each section. Keep adding to it: the point is to never re-try something that already failed. Each card's acceptance checks say what to record here. (The spike tables just below belong to the first design's archived cards; they are kept empty for when that work resumes.)

**Status key:** ✅ worked (seen on the phone) · 🧪 built and tested, not yet confirmed on the phone · ❌ tried and failed · ↩️ tried and reverted · ⏳ open

## The phones

Fill this in before the first spike; several design choices depend on it.

| Person | Phone | Android version | One UI / Moto version | Security patch | Default assistant today | Auto Blocker (Samsung) | Notes |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Owner | Galaxy S25 Edge | 17 | | | | | |
| Wife | Motorola razr ultra 2025 | | | | | n/a | |
| Parents | Galaxy Z Flip 7 | | | | | | |

## Triggers from a locked phone (spike 01)

| Status | Date | Phone | Trigger | Reached the capture screen without unlocking? | Microphone recorded real audio? | Start and save cues heard? | Notes |
| --- | --- | --- | --- | --- | --- | --- | --- |

## Cover screens (spike 02)

| Status | Date | Phone | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |

## Speech to text on the phone (spike 03)

| Status | Date | Phone | Engine and model | Sentences right / total | Names right ("Frank", "Costco", "frunk") | Seconds from end of speech to text | Size on disk | Notes |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |

## Language model: structuring and answering (spike 04)

| Status | Date | Model | Sentences structured correctly / total | Tokens in / out per call (median) | Cost per 100 notes | Notes |
| --- | --- | --- | --- | --- | --- | --- |

## Place reminders and battery management (spike 05)

| Status | Date | Phone | Setup (battery setting, location permission) | Arrivals notified / arrivals made | Delay after arriving | Notes |
| --- | --- | --- | --- | --- | --- | --- |

## Installing and updating (spike 06)

| Status | Date | Phone | Method | Result | Notes |
| --- | --- | --- | --- | --- | --- |

## Open questions

Add anything a spike raised that no card answers yet.

## Prototype build (2026-11-11, thin prototype, S25 Edge only)

Nothing below has been run on a phone yet: the builder had no device. Every row is 🧪 (built, unit-tested where pure logic, not confirmed on the phone). Owner: fill in the result column using the "Owner test script" in README.md.

| Status | Date | Phone | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |
| 🧪 | 2026-11-11 | S25 Edge | Notification action "Add a note" opens CaptureActivity from the **locked** screen without unlocking | not yet run | Built with `Notification.Action.Builder.setAuthenticationRequired(false)`, activity has `showWhenLocked` and `turnScreenOn`. If it asks for the PIN, record that: the notification trigger then needs the user to unlock first. |
| 🧪 | 2026-11-11 | S25 Edge | Quick Settings tile "Add a note" from the locked shade | not yet run | Uses `startActivityAndCollapse(PendingIntent)`. A locked phone may refuse to run the tile or ask for unlock; record which. The tile must be added to the panel by hand. |
| 🧪 | 2026-11-11 | S25 Edge | Microphone gives real speech (not silence) when capture starts from the locked screen | not yet run | Android allows the microphone from a visible activity started by a user action; to be seen. |
| 🧪 | 2026-11-11 | S25 Edge | Start beep and saved tone audible (Android 17 background-audio hardening) | not yet run | Played with `ToneGenerator` on `STREAM_MUSIC` from the visible activity. Check with the phone on silent / vibrate too. |
| 🧪 | 2026-11-11 | S25 Edge | Which speech recognizer is used: `android-on-device` or `android-default`; works with airplane mode on? | not yet run | The engine name is stored only in code; to find out, try with airplane mode on. |
| 🧪 | 2026-11-11 | S25 Edge | Dictation of "Syd", "Costco", "frunk", "Frank", "Tesla"; "Sid" rewritten to "Syd" | not yet run | Rule Sid to Syd is seeded; the word list is passed as `EXTRA_BIASING_STRINGS`. |
| 🧪 | 2026-11-11 | S25 Edge | Does the end-of-speech silence setting (1.8 s) take effect | not yet run | Samsung and Google recognizers may ignore the extras. |
| 🧪 | 2026-11-11 | S25 Edge | Notification survives the user swiping it away / after reboot | not yet run | Android lets users dismiss ongoing notifications; the app re-posts it at boot, on app update and when the app is opened. |

## Revision 1 (2026-11-11)

Findings that fed the design revision. Nothing here was run by the designer on a phone; each row says where it came from.

| Status | Date | Phone | What | Result | Source and notes |
| --- | --- | --- | --- | --- | --- |
| ✅ | 2026-11-11 | S25 Edge | First real note, spoken: "I am updating the app for stash right now" | Transcribed correctly. Filed as `OTHER`. | Reported in `REVISION_1_BRIEF.md`; not observed by the designer. Which trigger was used, whether the phone was locked, and whether a key was set were not recorded. The `OTHER` result matches the code: `RulesStructurer` has no pattern for this sentence. This is the gap revision 1 addresses (new kind `EVENT`, model extraction). |
| ⏳ | 2026-11-11 | S25 Edge | The "Prototype build" rows above (locked notification, locked tile, cues, aeroplane-mode speech, end-of-speech setting) | Still not recorded | The prototype has been used on the phone, but none of the test-script results have been written here. `docs/PRIVACY.md`'s statement that speech stays on the phone depends on the aeroplane-mode row. |
| 🧪 | 2026-11-11 | — (code reading) | Save path order in the prototype | `Repository.saveNote` calls the hosted model before inserting the note; the HTTP timeout is 15 s | Read in `data/Container.kt` and `model/hosted/Anthropic.kt`. Means a slow network delays the save tone. Fixed by card 03. |
| 🧪 | 2026-11-11 | — (code reading) | Private notes in the prototype | `localOnly` exists as a column but nothing ever sets it; with a key set, every note's text and the word list are sent | Searched `app/src/main`. Fixed by card 03. |
| 🧪 | 2026-11-11 | — (code reading) | Network code location | The only file using `java.net` / `HttpURLConnection` is `model/hosted/Anthropic.kt` | Searched `app/src`. No test enforces it yet (card 03). |

### To record next (no code needed)

| What | How | Why it matters |
| --- | --- | --- |
| Owner test script steps 12–15 | README | Whether capture works locked; whether speech is on the phone |
| Pool sentence, ten times (RISKS.md R12) | Dictate "Pool test: free chlorine 5, pH 7.2, alkalinity 70, cyanuric acid 40" from a card with natural pauses; note cut-offs and wrong numbers | Decides how much the readings feature can rely on the recogniser |

## Language model: extraction and questions (new cards 04 and 08)

| Status | Date | Model and prompt version | Seed set: tasks found / false tasks / reading numbers exact / right record count | Tokens in / out per call (median) | Cost per 100 notes | Notes |
| --- | --- | --- | --- | --- | --- | --- |

## Revisions 2 and 3 (2026-11-11)

Findings from reading the prototype's code and build files. **Nothing here was run on a phone.** Facts from the web are not experiments and are in DESIGN.md, STORAGE.md and PROVIDERS.md with their confidence, not here.

| Status | Date | Phone | What | Result | Source and notes |
| --- | --- | --- | --- | --- | --- |
| 🧪 | 2026-11-11 | — (code reading) | How the app is signed | `app/build.gradle.kts` has no `signingConfigs` and no `buildTypes` block, so every build is signed with the building PC's automatic debug key | Means a build from another PC, or a release build with another key, cannot be installed over the app without an uninstall, which deletes the notes. `allowBackup` is false, so nothing else holds a copy. RISKS.md R21; fixed by card 01 item 0. |
| 🧪 | 2026-11-11 | — (code reading) | Logging in the prototype | No call to `android.util.Log`, `println` or `printStackTrace` anywhere under `app/src/main` | Searched. So no note text is in logcat today; `tools/peek.py log` shows only system lines about the app. Card 13 adds a test to keep it so. |
| 🧪 | 2026-11-11 | — (code reading) | Unused columns in the `note` table | `placeName` and `expiresAt` exist and nothing writes them (`Repository.saveNote` sets neither) | Card 01's migration drops them and its test documents the assumption. |
| 🧪 | 2026-11-11 | — (code reading) | Position stored with a note | `Repository.lastKnownLocation()` returns the newest *last known* fix from any provider; it does not ask for a fresh one | A note's coordinates can be stale by minutes and hundreds of metres. Matters for trips (RISKS.md R23). |
| 🧪 | 2026-11-11 | — (manifest reading) | Ways into the app | One exported activity (the launcher), the tile service, the boot receiver. No share target, no camera, no media or Bluetooth permission | Baseline for cards 16, 18, 21 and for card 02's manifest test. |
| ⏳ | 2026-11-11 | S25 Edge | Owner test script; ten dictations of the pool sentence | **Still not recorded** | Third revision running. They take twenty-five minutes together and three documents hedge on their results. |

### To record next, in this order (no app code needed)

| # | What | How | Time | Decides |
| --- | --- | --- | --- | --- |
| 1 | Copy the debug keystore somewhere safe | `C:\Users\<you>\.android\debug.keystore` | 2 min | Whether a PC problem can cost you the notes |
| 2 | Owner test script steps 12–15 | README | 10 min | Whether capture works locked; whether speech is on the phone |
| 3 | Pool sentence, ten times; then a price sentence five times ("the Tide is on sale for twenty four ninety nine") | RISKS.md R12 | 20 min | How far readings and prices can rely on the recogniser |
| 4 | Ten labels and five shelf tags through the phone's own text selection | RISKS.md R31 | 20 min | Whether "find the bottle by its label" is realistic |
| 5 | For one week: on each outing, did you make a note? | paper | — | Whether trips-from-notes will have anything to show (R23) |
| 6 | The desk spike, once there is a key | card 04 section 0 | 2 h | RISKS.md R11, the central one |

## SQLCipher spike (card 15)

| Status | Date | Library version | Loaded on the phone? | Counts match / FTS works | FTS4 · FTS5 · JSON1 in compile options | Cold open plain / encrypted (ms) | Search plain / encrypted (ms) | APK size before / after | 16 KB aligned? | Verdict |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |

## Providers: conformance runs (cards 04 and 22)

| Status | Date | Provider and model, prompt version | Tasks found / false tasks / reading numbers exact / right record count | Tokens in / out (median) | Cost per 100 notes | Notes |
| --- | --- | --- | --- | --- | --- | --- |

## Tier 0 day (RISKS.md R22)

| Status | Date | Notes made | Sorted by rules | "Not sorted" | Questions answered / list only | Owner's verdict |
| --- | --- | --- | --- | --- | --- | --- |

## Pictures and codes (cards 16 and 21)

| Status | Date | What | Result | Notes |
| --- | --- | --- | --- | --- |

## Departures (card 18, stage 2 week)

| Status | Date | Signal | Departures made / noticed | Seconds from car connect to reminder | False starts | Battery setting | Notes |
| --- | --- | --- | --- | --- | --- | --- | --- |


## Card 01: data model and migration (2026-11-11)

| Status | Date | Where | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |
| ✅ | 2026-11-11 | Developer PC (JVM, Robolectric 4.16.1, `sdk=36`) | Migration 1 to 2 on a real version-1 file built from the committed `1.json`, then opened through Room | 92 unit tests pass (28 new). Room's own schema check on open passed, so tables, indices and the FTS table match the entities | Robolectric has no API 37 yet; 36 is used. `MigrationTestHelper` is instrumented only and `connectedAndroidTest` uninstalls the app, so it was not used. |
| ✅ | 2026-11-11 | S25 Edge (R3CY40Y9N3W) | In-place `installDebug` over the prototype, then app opened | Database went from version 1 to 2. Before: 4 notes in `note` (the phone held 4, not the 2 in the earlier backup, because the owner had added 2 since). After: 4 captures, 4 records, 4 extractions; every text identical (compared `peek.py notes` before and after); all PENDING; 5 words and 1 correction unchanged | Same signing key, so no uninstall. Process alive, nothing in the crash log. |
| ✅ | 2026-11-11 | S25 Edge | Safety copy | `files/stash-v1-backup.db` exists after the first launch (40,960 bytes); pulled with `exec-out`, it is at `user_version` 1 and holds 4 notes | Made before Room opened the file. |
| ✅ | 2026-11-11 | S25 Edge | Debug dump | `python -I tools/peek.py dump 100` prints the same 4 captures with their records | Receiver exists only in `src/debug`. |
| ⏳ | 2026-11-11 | S25 Edge | Add a note by voice after the migration; ask "where did I put ..." about an old note; view the Notes list on screen | Not done | The screen was off and voice cannot be driven from the PC. The new save path is covered by JVM tests only. Owner: please do one capture and one question. |

Finding: under Robolectric the manifest's `StashApp` runs its own start-up (opens the real database file, seeds the word list) beside every test. `robolectric.properties` now sets `application=android.app.Application`; without it, tests were polluted by the seed words.

## 2026-11-11: pause while thinking, then a retry loop (owner, locked phone, notification shade)

- **Seen:** From the lock screen, the shade's "Add a note" opened the capture screen without unlocking, and a note saved normally. On another attempt the owner paused to think; it timed out ("I didn't catch that", 6 s), and every "Try again" then failed at once with "Speech recognition needs a connection" and a busy-tone buzz, until stopped.
- **Log evidence (a different, successful run):** the recogniser is Google's on-device engine (SodaSpeechRecognizer via AiAi) and it works offline. The failed run's log had already scrolled away, so the actual error code was not captured. `RemoteSpeechRecognitionService: Connection to speech recognition service lost` appears after the app destroys a recognizer.
- **Hypothesis (not proven):** the app destroyed the recognizer at the timeout and created a new one immediately; the service reported a lost connection, which the app showed as "needs a connection"; a late callback from the destroyed recognizer could also end the new session.
- **Change made:** a pure retry policy (`SpeechRetryPolicy`, unit-tested): lost/busy/network errors restart on a fresh recognizer after 700 ms, then on the default recognizer, then are reported with the error code; callbacks from an older recognizer are ignored; silence no longer fails (it quietly listens again for up to 25 s with "Take your time"), with no error tone; the engine logs error code and engine name (never speech) under the tag `StashSpeech`.
- **To verify on the phone (owner):** pause 10 s before speaking (should keep listening, no buzz); pause 30 s (should end with "I didn't catch that", no buzz); then Try again (should listen). If it ever loops again, `python tools/peek.py log 200` and look for `StashSpeech` lines.

## Card 03: extraction core (2026-11-11)

| Status | Date | Where | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |
| ✅ | 2026-11-11 | Developer PC (JVM) | Unit tests for the extraction shape, sensitivity, number words, checks, date resolution, projection, subject resolution, the rules extractor and `ExtractionRunner` over a real in-memory Room database | 246 tests pass (154 new). The owner's real sentences (candle at Ross, finish adding features, updating the app, glasses, guitar loan on January fifth, ground beef at Costco, pool reading, vague "clean the car soon", Tide price) all come out as the card describes | The rules file the sentences as: candle = task (item "warm tobacco pipe candle", place Ross); "Finish adding..." = task; "I am updating the app..." = event, no task; pool = one reading, three values as spoken |
| ⏳ | 2026-11-11 | S25 Edge | Install over the app and confirm the notes are intact | Not run: the phone was not connected (`adb devices` empty) | Nothing in this card changes the schema (`2.json` unchanged) and nothing calls the new code from the app, so the installed build's behaviour is unchanged. Do `./gradlew installDebug` and `python -I tools\peek.py notes` when the phone is plugged in |
| ⏳ | 2026-11-11 | S25 Edge | Do the owner's dictated sentences survive the recogniser and the rules the same way as typed text | Not yet run | Needs his voice; the card 13 pipeline must exist first to see the records in the app |

Finding: `RecordRepository.replaceRecordsFor` deletes a re-read capture's unpinned records after the new projection was computed, so a "which placements are current" query must ignore supersession links that come from the capture being re-read; otherwise a later placement's own older link hides the very record it should supersede. Fixed in `WhereaboutsDao.currentItemRecords(exceptCaptureId)` and covered by a test.

## Card 24: keep the audio of a voice note (2026-11-12, S25 Edge, debug spike `AudioSpikeActivity`)

| Status | Date | What | Result | Notes |
| --- | --- | --- | --- | --- |
| ✅ | 2026-11-12 | Our own `AudioRecord` (16 kHz mono PCM) | Works. Loudest sample 21575/32767 on a real sentence | Raw PCM about 1,870 KB/min |
| ✅ | 2026-11-12 | AAC (MediaCodec, 32 kbps, M4A) of that audio | 262-271 KB/min; encode about 0.4 s for 3 s of audio; plays back | Size is not a problem: about a quarter of a megabyte per minute |
| ❌ | 2026-11-12 | Feed our audio to the recogniser live through a pipe (`EXTRA_AUDIO_SOURCE`) | `ERROR_CLIENT` (5) after about 13 ms, in all four combinations: on-device or default service, with all format extras or the audio source alone | The recogniser refuses the audio-source request outright. Do not retry |
| ❌ | 2026-11-12 | Our recorder and the recogniser using the microphone at the same time | Recorder got real audio; recogniser returned `ERROR_NO_MATCH` (7), i.e. heard nothing | The microphone goes to one of them. Do not retry |
| ❌ | 2026-11-12 | Transcribe a saved file by giving the recogniser a file descriptor | `ERROR_CLIENT` (5) after 6 ms | Pipe from file also failed: 0 of 140,800 bytes read |
| ⏳ | 2026-11-12 | Locked-phone run of the spike | Not run; superseded by the verdict | Needed again for whichever engine is chosen |

**Verdict C:** the phone's recogniser cannot be given audio, so keeping the audio and using that recogniser are mutually exclusive. To keep the audio and still get text, the app must record itself and use a transcription engine it ships (D7, D8 reopened by D77). The same engine can re-transcribe a saved note later, which is the owner's actual complaint (odd transcriptions that become "the fact"). Next: a spike measuring a bundled engine (sherpa-onnx or Whisper-class, English) on this phone: APK size, seconds per note, and accuracy on the owner's own sentences, side by side with the phone's recogniser.

Process finding: a spike result shown only on screen was lost when the activity restarted; read it from the phone with `uiautomator dump` straight after each run. adb over Wi-Fi (paired 2026-11-12) is steadier than this PC's USB cable.

## Card 25: corpus and the phone's recogniser baseline (2026-11-12, S25 Edge)

15 sentences recorded by the owner as 16 kHz mono WAV (some with a tap running, one quiet, one with leading silence); the same sentences said again to the phone's live recogniser (on-device, no word hints, no correction rules). Recordings and texts are in `docs/spike25/` (kept out of any repository).

| Status | Sentence | Phone's recogniser heard | Note |
| --- | --- | --- | --- |
| ✅ | s03, s04, s06, s11 (noise), s13 (quiet), s14 (silence first) | exact words | plain sentences were right, including noisy and quiet ones |
| ❌ | s01 "cyanuric acid" | "cyanoric acid" | rare word |
| ❌ | s02 "twenty four ninety nine" | "2499" | price lost its decimal point |
| ❌ | s05, s12 "Syd" | "Sid" | name (the app's correction rule fixes this) |
| ❌ | s07 "Valpolicella by Allegrini" | "Devalocello by Al Greenie" | both wine names wrong |
| ❌ | s08 "Cavit", "eleven ninety nine" | "Cavett", "1199" | brand and price |
| ❌ | s09, s15 "and the" | "in the", "in pH" | small words |
| ⏳ | s10 (27.7 s ramble) | not comparable | The text heard was from a second, faster re-saying of the sentence from memory, not from the recording, so it says nothing about the recogniser on the recorded speech. Redo by playing the recording aloud while the recogniser listens (button added 2026-11-12). An earlier version of this row wrongly called the result invented detail; corrected.

Owner's text for s10 (reference, with fillers "um", "uh... yeah", which scoring ignores): "So I got up um a little late today, more like after 7 I made coffee as usual, did what dishes we had then I came in to work with the agents on the immersive sim and get started on my workday here. Uh... yeah. And I had tuna for lunch".

Findings: the baseline is good on plain speech and fails on **names, brand and wine words, and numbers and prices** (long free speech is untested, see s10), which are the things the app most needs to find again. (s10 is not part of this finding: see its row.) Caveat: this pass did not use the app's word-hint list or correction rules, so it overstates the failures on Syd, Costco and Tesla. Also: the first press of the baseline button after idle gave `ERROR_SERVER_DISCONNECTED` (11) once; the second press worked. Harmless; consistent with the earlier lost-connection finding.

### Card 25 baseline: decisions (2026-11-12)

| Status | What | Result | Notes |
| --- | --- | --- | --- |
| ❌ | Play the recording through the phone's own speaker while its recogniser listens | `ERROR_NO_MATCH` (7), no text, on sentence 9 and others | Hypothesis, not proven: echo cancellation on the recogniser's microphone path removes sound the phone itself plays. Do not retry. |
| ↩️ | Play the recording from the PC through headphones held at the phone's microphone | Built (`CorpusRecorderActivity` accepts `--ei idx N --ez listen true`) but **not run** | Owner judged it over-engineered for one number. The "said it again" results (s01 to s09, s11 to s15) are the baseline. |
| ⏳ | s10 (30-second free speech) baseline | Not scored | The recogniser stops at pauses and filler words ("um", "uh"), so it cannot be given a fair word-accuracy score on long, pause-heavy speech. That limit is itself a finding for the engine comparison: file-based engines transcribe the whole recording. |

## Card 25: engine results (2026-11-12, S25 Edge SM-S937U, Android 17, debug build)

Every number below was measured on the phone over wireless adb on 2026-11-12, except the rows marked **estimate**, which are calculations. Raw outputs are in `docs/spike25/results/<run>/summary.tsv` (git-ignored with the corpus, D53); scoring is `python -I docs/spike25/score.py` (and `--detail <run>`).

### Set-up and versions

| What | Value |
| --- | --- |
| Runner | sherpa-onnx **v2.0.1** (newest numbered release on the day; v2.0.2 to v2.1.1 do not exist), `sherpa-onnx-2.0.1.aar`, 49,441,341 bytes, sha256 `a8d09d1d32f3eb8520482c6d3d43fae674681c5b050385967c70a3c2c9bf0ee7`, from github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.1. Kept outside the repository (`C:\jeffsource\spike25-models\aar\`); `debugImplementation(files(...))`, debug-only `abiFilters arm64-v8a`; release classpath checked: no sherpa, ONNX or ML Kit entry |
| Code | `app/src/debug/spike25/java/app/stash/debug/` (`EngineSpikeActivity`, `Spike25Runner`, `Spike25Codec`, `Spike25MlKit`, `Spike25Worker`/`Spike25WorkReceiver`); compiled only when the AAR file exists. Runs in the app's own process: a separate `:spike25` process crashed in `StashApp.onCreate` (WorkManager not initialised there) and would have run the app's start-up twice, so it was dropped. Cold load = first load after `am kill app.stash` (cached process only; no force-stop) |
| Settings, every run | CPU provider, int8 (as packaged), `num_threads` 2 unless stated, greedy search unless stated, no NNAPI/GPU/NPU, 16 kHz WAV straight from `files/spike25/` |
| Memory | `Debug.getMemoryInfo().totalPss` sampled every 200 ms inside the app (= dumpsys TOTAL PSS) **and** `dumpsys meminfo <pid>` polled about once a second from the PC (catches less on 2-second runs; both stored per run). Figures below are the in-app peak |
| Phone | `getconf PAGE_SIZE` = **4096** (4 KB kernel). CPU: 6 cores at 3.53 GHz plus 2 at 4.47 GHz, all big cores (no slow cores to pin to) |
| ML Kit GenAI Speech Recognition | `com.google.mlkit:genai-speech-recognition:1.0.0-alpha2` (debugImplementation, measured only, owner's yes 2026-11-12). Needed `-Xskip-metadata-version-check` on debug Kotlin compiles (the library is built with Kotlin 2.4 metadata; the project is on 2.2.10). Runs under Google's terms and reports usage metrics to Google |

Model files (all downloaded 2026-11-12 to `C:\jeffsource\spike25-models\`, never into the repository; sizes and sha256 in `docs/LICENSES.md`): `sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8` (131.7 MB), `sherpa-onnx-moonshine-base-en-quantized-2026-02-27` (141.3 MB), `sherpa-onnx-moonshine-tiny-en-quantized-2026-02-27` (44.2 MB, extra, see below), Whisper `base.en` int8 (160.6 MB) and `small.en` int8 (375.5 MB) from huggingface.co/csukuangfj, `sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8` (661.3 MB), `silero_vad.onnx` (643,854 bytes).

### 16 KB alignment (leg E)

| Check | Result |
| --- | --- |
| `zipalign -c -P 16 -v 4` (SDK build-tools 36.0.0) on the debug APK | **Verification successful**; every `lib/arm64-v8a/*.so` OK |
| ELF LOAD segment alignment (no NDK on this PC, so no `llvm-objdump`; read with a 20-line Python ELF program-header reader in the scratchpad) | `libonnxruntime.so`, `libsherpa-onnx-c-api.so`, `libsherpa-onnx-cxx-api.so`, `libsherpa-onnx-jni.so`: every LOAD at `2**14`. **All 16 KB aligned** |
| Native library load | Loaded first time (`nativeloader ... libsherpa-onnx-jni.so ... ok`); no load error with any model |
| "Page size compat mode" warning on first launch | None seen, but the kernel is 4 KB, so the warning could not appear on this phone |

### Accuracy (the corpus: 15 sentences, 195 reference words and 49 key tokens; 147 and 43 without s10)

Scoring: lower case, no punctuation, numbers as digits ("five" = "5", "seven point two" = "7.2", "fifth" = "5th" = "5", "3:30" = "three thirty", "20x25x1" = "20 by 25 by 1"); a price spoken as "twenty four ninety nine" and written "24.99" both become "24 99" and match, "2499" does not; fillers (um, uh, yeah) ignored. Key tokens counted by the script (contiguous match after the same normalisation) and checked by eye in the `--detail` output. **With 147 to 195 words, a difference of one or two words or one or two key tokens is noise.** The baseline is a different saying of the same sentences (live), so it is compared on "no s10" only.

"As recorded (inferred)": every file-based engine, across three different model families, heard "**I put the password, I put the passport** in the bedroom drawer" (s13) and "...and **I think** I had tuna for lunch" (s10). The recordings very probably contain those words, which the reference text does not. That costs every engine 4 to 6 words that the baseline (a separate saying) does not pay. The last WER column uses the inferred text for those two sentences only. **Not confirmed: the owner should listen to s13 and s10.**

| Run | WER (all 15) | Keys (all) | WER (no s10) | Keys (no s10) | WER no s10, as recorded |
| --- | --- | --- | --- | --- | --- |
| **Phone's recogniser (baseline, live)** | n/a | n/a | **0.122** | **35/43** | 0.122 |
| Parakeet TDT-CTC 110M | 0.138 | 39/49 | 0.129 | 35/43 | 0.099 |
| Parakeet 110M + VAD | 0.149 | 40/49 | 0.136 | 36/43 | 0.106 |
| Moonshine base | **0.113** | **43/49** | **0.102** | **37/43** | **0.073** |
| Moonshine base + VAD | 0.159 | 41/49 | 0.163 | 35/43 | 0.132 |
| Moonshine base + VAD, 0.3 s padding, 10 s max | 0.154 | 41/49 | 0.150 | 35/43 | 0.119 |
| Whisper base.en | 0.154 | 40/49 | 0.136 | 35/43 | 0.106 |
| Whisper base.en + VAD | 0.210 | 36/49 | 0.197 | 31/43 | 0.166 |
| ML Kit GenAI, Basic mode | 0.138 | 43/49 | 0.109 | **38/43** | 0.079 |
| ML Kit GenAI, Advanced mode | 0.133 | 43/49 | 0.116 | 37/43 | 0.086 |
| Whisper small.en | **0.092** | 43/49 | **0.075** | 37/43 | **0.046** |
| Parakeet-TDT 0.6B v2 (ceiling), greedy | 0.108 | 41/49 | 0.109 | 35/43 | 0.079 |
| Parakeet-TDT 0.6B v2 (ceiling), modified beam search | 0.097 | 43/49 | 0.095 | 37/43 | 0.066 |
| Moonshine tiny (extra) | 0.154 | 39/49 | 0.150 | 34/43 | 0.119 |

Findings:
- **Every candidate is within noise of the baseline on key tokens** (34 to 38 of 43, baseline 35). No small engine is clearly more accurate than the phone's recogniser; the best (Moonshine base, ML Kit Basic) gain about 2 key tokens and 2 to 3 words. The ceiling model (Parakeet v2, 630 MB) gets no more key tokens than Moonshine base (37/43). Whisper small.en has the lowest WER but the same key tokens.
- Misses common to almost every engine: "Syd" (heard "Sid", "sit"; a homophone the app's correction rule already fixes), "frunk" ("front", "frk", "franc"), "Cavit" ("Cabot", "caveat", "Cavet"). Engines that wrote prices kept the separation ("24.99", "$24.99", or "twenty four ninety nine"); the baseline wrote "2499" and "1199" (ML Kit Basic and Moonshine tiny each wrote "1199" once).
- **The VAD hurt every engine here** (by 3 to 6 words): it starts a segment at the first speech frame, which cut the first word ("The dentist" became "dentist"), and splitting s07 in two broke the wine names. Padding (0.3 s) fixed the clipped words but not the split. On the silence-first and noise sentences (s14, s11, s12), the engines without VAD did as well or better, and **no engine invented text on the leading silence**, Whisper included. The VAD's real use is memory (below), not accuracy.
- The long ramble (s10) was transcribed whole by every file engine (Moonshine base 7/48 word errors, 6/6 key tokens), which the live recogniser cannot do.

### Word steering (hotwords)

| Engine | Result |
| --- | --- |
| Parakeet-TDT 0.6B v2 (sherpa-onnx `nemo_transducer`, `modified_beam_search`, 20-word list, score 1.5) | **Rejected by the release**: `offline-model-config.cc:Validate:114 bpe_vocab: '' does not exist`, "failed to create native OfflineRecognizer". The packaged model folder has no `bpe.vocab` (archive lists encoder, decoder, joiner, tokens, README only). Reported without steering, as the card directs. The "without" run used `modified_beam_search` (row above) |
| Parakeet 110M (CTC), Moonshine | No steering exists in sherpa-onnx for these; not run |
| Whisper (whisper.cpp `initial_prompt`) | **Not run.** Whisper small.en is within the card's "about two key tokens" of the best (37 vs 38), so the leg qualified, but whisper.cpp must be built from source with the NDK, which is not installed here; and Whisper small.en fails the D81 size, memory and mid-range speed bars whatever its accuracy, so steering could not make it a verdict-A candidate |
| ML Kit GenAI | No word-list option in the alpha API |

### Speed, load, memory, size (S25 Edge)

Real-time factor (RTF) = processing seconds / audio seconds, model load excluded. Mid-range estimate = S25 RTF x 10 s x **3 (a guess, per D81)**, using the 1-thread figure where measured. `taskset` could not be used to pin the app's threads to fewer or slower cores: `taskset: failed to get pid's affinity: Permission denied` both as the adb shell user and through `run-as app.stash`; and the S25 has no slow cores anyway. `num_threads` 1 worked.

| Candidate | RTF median / worst (2 thr) | RTF 1 thr | 4 thr | **Est. mid-range, 10 s note, warm** (bar 5 s) | Load cold / warm | Model on disk (bar 200 MB) | Peak PSS, notes up to 8.4 s (bar 400 MB) | Peak PSS incl. 27.7 s ramble |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Parakeet 110M | 0.011 / 0.014 | 0.014 | 0.012 | 0.4 s (passes) | 0.58 s / 0.52 s | 131.7 MB (passes) | 400 MB (on the bar) | 552 MB (misses by 38%); with VAD 437 to 451 MB |
| Moonshine base | 0.015 / 0.024 | 0.018 | 0.015 | 0.5 s (passes) | 0.52 s / 0.43 s | 141.3 MB (passes) | 351 MB (passes by 12%) | 486 MB (misses by 22%); with VAD 444 MB |
| Moonshine tiny (extra) | 0.009 / 0.015 | n/r | n/r | 0.3 s (passes) | 0.26 s / 0.23 s | 44.2 MB (passes) | 243 MB (passes) | 376 MB (passes by 6%) |
| Whisper base.en | 0.069 / 0.125 | n/r | n/r | 2.1 s (passes) | 0.55 s / 0.77 s | 160.6 MB (passes) | 505 MB (misses by 26%) | 660 MB (misses by 65%) |
| ML Kit Basic | 0.063 / 0.081 | n/a | n/a | about 1.9 s (guess; the model runs in Google's system service) | `warmup()` 0 ms (already on the phone) | none in the app; system-managed, already present | app 127 MB; **the model's memory is in a system process and was not measured** | same |
| ML Kit Advanced | 0.384 / 0.469 | n/a | n/a | about 11.5 s (misses by 2.3x) | `warmup()` 1.7 s | none in the app; 63.9 MB system download (10.4 s) | app 126 MB; model outside, not measured | same |
| Whisper small.en | 0.201 / 0.352 | n/r | n/r | 6.0 s (misses by 20%) | 0.93 s / 1.95 s | 375.5 MB (misses by 88%) | 1,095 MB (misses by 2.7x) | 1,352 MB |
| Parakeet v2 (ceiling) | 0.035 / 0.039 (0.038 with beam search) | n/r | n/r | 1.1 s | 1.33 s / 1.30 s | 661.3 MB (misses by 3.3x) | 947 MB | 1,213 MB |

(n/r = not run: threads 1 and 4 only for the leaders.) Memory notes: the ONNX Runtime memory pool grows on the long ramble and does not shrink afterwards. A breakdown taken right after loading Moonshine base showed native heap 194 MB (the model), graphics 45 MB (the spike's own screen) and 46 MB of mapped native libraries in the APK. A background job has no screen, so its total is lower (next table). The app itself idles at about 26 MB (main process, no screen) to 76 MB (spike screen open).

**Runner size in the APK:** the four arm64 libraries are 31.4 MB, stored uncompressed (about 11.7 MB deflated, which is roughly what a store download would cost). The models compress poorly: Moonshine base 141 MB to 107 MB, Parakeet 110M 132 MB to 101 MB, Moonshine tiny 44 MB to 29 MB. **Delivery:** about 107 MB compressed plus 12 MB of libraries fits under Google Play's 200 MB base-download limit (as remembered; not checked today), but only narrowly. An install-time asset pack or a first-use download of about 141 MB is the realistic route. A download is a new outbound request and needs its own explanation card (card 23).

### Background job and battery

| Status | Check | Result |
| --- | --- | --- |
| ✅ | WorkManager job, Moonshine base, s10 (27.7 s), app process cold, **screen on** | Started 59 ms after enqueue, finished: load 1.08 s, transcription 2.0 s (RTF 0.073, about 3x slower than the same sentence in the foreground, 0.024: background CPU limits), peak PSS **418 MB** (misses the 400 MB guide by 5%), not killed |
| ✅ | WorkManager job, s01 (8.4 s), screen on | Moonshine base: load 1.23 s, RTF 0.052, peak **401 MB** (on the bar). Parakeet 110M: load 1.27 s, RTF 0.029, peak **299 MB** (passes by 25%) |
| ⏳ | Same job with the **screen off** (does Samsung delay it; is it killed) | **Needs the owner** (it means switching his screen off). Steps: phone unlocked and idle, run `adb shell am broadcast -n app.stash/app.stash.debug.Spike25WorkReceiver --es model moonshine-base --es tag work-screenoff --es ids s10 --ei delaySec 60`, press the power button within 60 s, wait 2 minutes, unlock, then `adb exec-out run-as app.stash cat files/spike25/out/work-screenoff/work.txt` (start and end times, `interactiveAtStart=false` expected) and `.../summary.tsv` |
| ⏳ | Leg D11: start our recorder from the **locked** phone through the notification action | **Needs the owner** (needs him to lock the phone, tap a notification and speak). Steps: lock the phone, open the Stash notification's record action, say a sentence, then check the saved file's loudest sample as in card 24 (`AudioSpikeActivity` has `showWhenLocked`) |
| ✅ (rough) | Battery and heat, Moonshine base, screen on, 2 threads | Ten passes take only 21 s, too short to move the gauge, so **100 passes** of the corpus (about 168 minutes of audio, 258 s of work) were run: battery **67% to 64%**, battery temperature **28.7 to 34.3 °C**, thermal status 0 (none) throughout. Rough: one run, screen on, gauge in whole percent |

### Audio size (leg C), best open engine (Moonshine base) on each

Encoders on this phone: `c2.android.aac.encoder`, `c2.sec.aac.encoder`, `OMX.google.aac.encoder` (AAC, 8 to 48 kHz) and `c2.android.opus.encoder` (Opus, 8/12/16/24/48 kHz, 6 to 510 kbps; software). Opus written to Ogg with `MediaMuxer` `MUXER_OUTPUT_OGG`: **worked**, with no errors on any of the 75 files. Opus decodes at 48 kHz (resampled to 16 kHz for the engine).

| Setting | Measured bytes per minute | WER (all) | Keys (all) | Keys (no s10) | vs the WAV run (43/49) |
| --- | --- | --- | --- | --- | --- |
| WAV 16 kHz (reference) | 1,920,000 | 0.113 | 43/49 | 37/43 | n/a |
| AAC-LC 32 kbps | 257,000 | 0.159 | 40/49 | 34/43 | loses 3 |
| AAC-LC 16 kbps | 134,000 | 0.164 | 40/49 | 35/43 | loses 3 |
| Opus 24 kbps | 259,000 | 0.123 | 43/49 | 37/43 | none lost |
| Opus 16 kbps | 200,000 | 0.113 | 42/49 | 36/43 | loses 1 (noise) |
| **Opus 12 kbps** | **170,000** | 0.108 | 43/49 | 37/43 | **none lost** |

The Opus encoder's output is well above its nominal bitrate (12 kbps should be about 90 KB/min; it measured 170 KB/min, Ogg included), so "16 kbps" is not smaller than "12". Engine-wise, the **smallest legible setting is Opus 12 kbps, about 170 KB a minute** (10 MB an hour). AAC is worse for the engine at both rates. **Not yet checked: whether a person can understand it by ear (needs the owner).** All 75 encoded files are in `docs/spike25/results/enc/<setting>/` to play on the PC. Listen to `opus12/s07.ogg` (wine names) and `opus12/s13.ogg` (quiet).

### Examples, heard vs written (harmless)

| Said | Phone's recogniser (live) | Moonshine base | Parakeet 110M | ML Kit Basic |
| --- | --- | --- | --- | --- |
| The Valpolicella by Allegrini is in the Italian section, row 5, bucket 10 | Devalocello by Al Greenie is in Italian section row 5 bucket 10 | The Valpolicella by Allegrini is in the Italian section row 5 bucket 10. | The Val Picella by Allegrini is in the Italian section row five Bcket ten. | The valve policella by Allegrini is in the Italian section row 5, bucket 10. |
| The Tide is on sale for twenty four ninety nine at Costco | The tide is on sale for 2499 at Costco | Tied his own sale for twenty-four ninety-nine at Costco. | Tide is on sale for twenty four ninety nine c at Costicco | Tide is on sale for 24.99 at Costco. |
| Total Wine has the Cavit Pinot Grigio for eleven ninety nine | Total Wine has the Cavett Pinot Grigio for 1199 | Total wine has the Cabot Pinot Grigio for eleven ninety nine. | Total Wine has the caveat Pinogrigio for eleven ninety nine. | Total Wine has the Cabot Pinot Grigio for 1199? |
| Syd has the spare key in the frunk | Sid has the spare key in the frunk | Sit as a spare key in the front. | Sit as a spare key in the frk. | Sit as a spare key in the frunk. |

### Licences (leg F, copied from `docs/LICENSES.md`)

| Item | Licence | Commercial use | Attribution |
| --- | --- | --- | --- |
| sherpa-onnx 2.0.1 (runner) | Apache-2.0 | yes | licence text |
| ONNX Runtime (inside the AAR) | MIT, Microsoft | yes | licence and copyright line; ThirdPartyNotices |
| Moonshine base and tiny, English | MIT (English models; the package's LICENSE file, read 2026-11-12, says so; non-English Moonshine models are non-commercial and were not downloaded) | yes | MIT text |
| Parakeet TDT-CTC 110M, Parakeet-TDT 0.6B v2 | CC-BY-4.0 (the v2 package README says so too) | yes | credit NVIDIA, licence link, say the files were converted |
| Whisper base.en, small.en | MIT (OpenAI) | yes | MIT text |
| Silero VAD | MIT | yes | MIT text |
| ML Kit GenAI Speech Recognition 1.0.0-alpha2 | Google ML Kit terms plus "ML Kit GenAI API Additional Terms of Service" (read 2026-11-12, last modified 14 May 2025): preview or experimental services may not be used in production; users must be 18 or over; the app must tell users about metrics processing; no clinical use. Benchmarking is not mentioned | **not while alpha** | n/a; disclose metrics to Google |

### Verdict proposed (the owner decides), against the D81 bars

| Candidate | Accuracy vs baseline | Mid-range speed (bar 5 s) | Memory (bar about 400 MB) | Disk (bar 200 MB) | 16 KB | Licence | Fits verdict A? |
| --- | --- | --- | --- | --- | --- | --- | --- |
| **Moonshine base** | keys +2, WER 0.02 better (both within noise: "as good as") | 0.5 s fg, 1.6 s bg: passes 3x to 10x | short notes 351 MB fg (passes by 12%), 401 MB bg (on the bar); 28 s ramble 418 MB bg (misses by 5%), 486 MB fg (misses by 22%) | 141 MB (passes by 29%) | yes | MIT | **yes, except long notes miss memory by 5 to 22%** |
| Parakeet 110M | keys equal, WER 0.007 worse (noise) | 0.4 s fg, 0.9 s bg | short 400 fg, 299 bg; ramble 552 fg (misses by 38%) | 132 MB | yes | CC-BY-4.0 | near: equal accuracy, ramble memory misses more |
| Moonshine tiny (extra) | keys 1 below, WER 0.03 worse | 0.3 s | 243 to 376 MB (passes) | 44 MB | yes | MIT | the only one that passes every size and memory bar; accuracy about the baseline's, slightly below |
| Whisper base.en | keys equal, WER 0.014 worse | 2.1 s | 505 to 660 MB (misses by 26 to 65%) | 161 MB | yes | MIT | no (memory) |
| ML Kit Basic | keys +3, WER 0.013 better | about 1.9 s (guess) | not measurable from the app | 0 in the app | n/a | Google terms; alpha may not be used in production | **no: not usable in production while alpha**. Basic mode is on API 31+, so mid-range reach looks good |
| ML Kit Advanced | keys +2 | about 11.5 s | not measured | 64 MB system download | n/a | as above | no (speed; listed only for flagship chips: SM8750, SM8845, SM8850, SM8950, SM8975, MT6991/3/5, Exynos 2600, Pixel 10/11) |
| Whisper small.en | keys +2, best WER | 6.0 s (misses by 20%) | 1.1 to 1.35 GB | 376 MB | yes | MIT | no (size, memory, speed) |
| Parakeet v2 (ceiling only) | keys +2 with beam search | 1.1 s | 0.95 to 1.2 GB | 661 MB | yes | CC-BY-4.0 | not a candidate (D81) |

**Proposal: verdict A, narrowly, with Moonshine base** (MIT, 141 MB, about 31 MB of native libraries) as the default engine for card 26: record, save, transcribe in the background, keep the audio as Opus 12 kbps, replay and re-transcribe. Reasons: it is as accurate as the phone's recogniser on his voice (not more; the gains are within noise); it transcribes long, pause-heavy speech whole, which the live recogniser cannot; it is 3 to 10 times inside the mid-range speed bar; its libraries are 16 KB aligned; its licence is clean. Its one miss is memory on long notes, by 5% (background job) to 22% (with a screen open). **Card 26 must cap that**, for example by splitting long recordings only at real pauses (the plain VAD split cost accuracy here) or by limiting ONNX Runtime's memory pool, then re-measure on the 28-second note. If the owner treats 400 MB as a hard line, the fallbacks are **Moonshine tiny** (passes every bar, 44 MB, accuracy one key token below the baseline) as the default with base as an opt-in, or **verdict B**. The ceiling run says a large opt-in model is **not worth offering**: Parakeet v2 at 630 MB gets no more key tokens than Moonshine base, and Whisper small.en gains about 4 words in 147 over Moonshine base.

What would change this: a real mid-range phone (the 3x factor is a guess); the owner's ear test of Opus 12 kbps; screen-off and locked-phone runs; a NeMo `bpe.vocab` that makes Parakeet hotwords work (the names, brands and wine words that all engines miss are exactly what steering targets); ML Kit GenAI leaving alpha.

Not run, and why: Whisper prompt (whisper.cpp needs an NDK build; see steering); fp16/fp32 for the winner (no float package of the newest Moonshine base packaging is published; the older `moonshine-base-en-int8` is a different export); threads 1 and 4 for non-leaders; screen-off WorkManager and locked-phone recording (need the owner); the ear test (needs the owner); a cheaper phone (none available).

Process findings: the spike screen's results were always pulled from files (`summary.tsv`), never read off the screen. `adb push` of a scratchpad path failed under `MSYS_NO_PATHCONV=1` (Git Bash path not converted); use the Windows form of the path. On the phone, the models left in `files/spike25/models/` are Moonshine base and tiny, Parakeet 110M and the VAD (303 MB); the large models were deleted. The encoded copies (`enc/`, `dec/`) and results (`out/`) are there too. The owner's `sNN.wav` and `sNN.phone.txt` files were not touched. Delete `files/spike25/` when the spike is closed.

## Card 16a: attachment table and encrypted file store (2026-11-12)

| Status | Date | Where | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | `./gradlew testDebugUnitTest` | 423 tests pass, 0 fail (29 new: `AttachmentStoreTest` 11, `AttachmentTest` 15, `MigrationTest` +2, `ConsistencyCheckTest` +1) | Covers every unit check on the card |
| ✅ | 2026-11-12 | Developer PC (JVM) | Tink 1.24.0 `AesGcmHkdfStreaming(rawKey, "HmacSha256", 32, 4096, 0)` round trip | Constructor exists (`javap` on the Maven Central jar, sha1 `c2ca30c9d3654a37a3966dff064c7bf063e81f9a`); 0 B, 1 B, 4,096 B, 300 KB and 3 MB read back identical; flipped byte, wrong key, other attachment id, truncation, unknown version and missing file all fail as `AttachmentUnreadable` | JVM only; the phone is the next row |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | Migration 2 to 3 on a real version-2 file built from the committed `2.json`, 3 captures with records, opened through Room | Version 3; every capture and record column unchanged; `attachment` empty with its index; search and the consistency check clean | Room's own schema check on open passed. The SQL equals `3.json` (test) |
| ✅ | 2026-11-12 | Developer PC | Debug APK size, before and after Tink | 72,116,326 → 74,507,889 bytes (+2.39 MB, dex only; unminified debug build, the card 25 spike libraries in both) | "Before" is the APK built on this PC at 18:14 the same day, just before this work. Release size not measured |
| ⏳ | 2026-11-12 | S25 Edge | Install over the existing app; the migration 2 to 3 on his real notes | Not run: needs the owner | Steps below. Nothing was installed and no adb command was sent |
| ⏳ | 2026-11-12 | S25 Edge | Debug self-test: 1 MB through `AttachmentRepository` and the store, read back, removed; `files/att` empty afterwards | Not run: needs the owner | Proves Tink's streaming AEAD on the phone. The rows go to a throwaway in-memory database, not his notes |

**Needs the owner (in this order; never uninstall, which would destroy the notes):**

1. Before: `python -I tools\peek.py notes > notes-before.txt`. Optional safety copy (only a table is added, but rule 14): `adb exec-out run-as app.stash cat databases/stash.db > stash-v2-copy.db` (and the same for `stash.db-wal` if it exists).
2. `.\gradlew.bat installDebug` from this PC (same debug key, so it installs over the app), then open Stash once.
3. After: `python -I tools\peek.py notes > notes-after.txt` and compare with the "before" file (same notes, same words). `python -I tools\peek.py dump 5`: `version` is 3 and `attachment` is an empty list. `adb logcat -b crash -d`: nothing from `app.stash`.
4. Self-test: `adb shell am broadcast -n app.stash/app.stash.debug.AttachmentSelfTestReceiver`, wait a few seconds, then `adb shell run-as app.stash cat files/debug/attachment-selftest.json` (expect `"pass":true` and the `writeMs` and `readMs` for 1 MB). Then `adb shell run-as app.stash ls -l files/att` is empty.
5. Write the results here.

### Card 16a: phone check done (2026-11-12, S25 Edge, wireless adb)

| Status | What | Result | Notes |
| --- | --- | --- | --- |
| ✅ | Safety copy before the migration | `C:\jeffsource\stash-safety\` holds `stash.db` (331,776 bytes), `-wal`, `-shm` and `notes-before.txt` | Made before the install; outside the project |
| ✅ | In-place `installDebug` over the existing app; app opened once | 10 notes before, 10 after; text and ids identical (`diff` of `peek.py notes`) | Same signing key, no uninstall. No `app.stash` entry in the crash log |
| ✅ | Schema 2 to 3 migration on the real database | `peek.py dump` lists the `attachment` table with 0 rows; every other table present | |
| ✅ | Attachment store self-test (`AttachmentSelfTestReceiver`) | `pass: true`; 1,048,576 bytes written 33 ms, read back 15 ms, identical; removed; file gone | Rows in a throwaway in-memory database; real `files/att/` used and left empty afterwards |
| ⏳ | Samsung Smart Switch honours `data_extraction_rules.xml` for `files/att/` | Not checked | Needs a real device transfer; low priority |
| ⏳ | A voice capture after the upgrade | Owner not asked yet | Still pending from card 01 as well |

## Card 16b: picture size and format (2026-11-12)

| Status | Date | Where | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | `./gradlew testDebugUnitTest` | 446 tests pass, 0 fail (23 new: `PictureSizingTest` 12, `PicturePreparerTest` 10, `WebpEncodingTest` 1) | No schema change, no new dependency |
| ✅ | 2026-11-12 | Developer PC (Robolectric native graphics) | Real `Bitmap.compress(WEBP_LOSSY, 75)` through `AndroidPictureEncoder` | Output is `RIFF....WEBP` with chunks `VP8X, ICCP, VP8 `: no `EXIF`, no `XMP ` | Skia writes an `ICCP` colour profile; allowed by `WebpChunks.onlyImageData`, see the card. Not a phone result |
| ⏳ | 2026-11-12 | S25 Edge | Debug screen `PictureSizeActivity` with five pictures at three sizes: bytes, ms, chunk list | Not run: needs the owner | Steps below |
| ⏳ | 2026-11-12 | S25 Edge | Portrait and landscape come out upright; 200 MP photo without out-of-memory; HEIC reads | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | Is the smallest print readable in the Standard and Small copies of a text-heavy screenshot? | Not run: needs the owner | Write his answers |

**Needs the owner (nothing installed, no adb command sent):**

1. `.\gradlew.bat installDebug` (over the existing app, never uninstall), then `adb shell am start -n app.stash/app.stash.debug.PictureSizeActivity`.
2. Tap "Pick a picture" and choose each of: a gallery photo taken with location tagging on; a 200-megapixel photo if the camera has that mode; a screenshot of a text-heavy page; a HEIC photo; a PNG. For each, copy down the three result lines (stored size, bytes, ms, chunk list). Pass: every output is WebP with only image chunks (`EXIF` and `XMP ` absent), no crash, Standard photos roughly 100 to 500 KB.
3. Pick one portrait and one landscape photo: "View standard" must show them upright.
4. With the text-heavy screenshot, tap "View standard" and pinch to zoom: can he read the smallest print? Then "View small". Write his answers. If Standard is not readable, try quality 85 for screenshots before raising the size and record both.
5. Tap "Discard all", then `adb shell run-as app.stash ls files/att` must be empty and `adb shell run-as app.stash ls cache` must hold no picture (both only read).
6. Write each result in this table.


## Card 16c: Share to Stash and the "Anything to add?" screen (2026-11-12)

| Status | Date | Where | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | `./gradlew testDebugUnitTest` | 489 tests pass, 0 fail (43 new: `ShareRulesTest` 7, `ShareViewModelTest` 3, `ShareEntryTest` 7, `ShareActivityTest` 26) | No schema change, no new dependency |
| ⏳ | 2026-11-12 | S25 Edge | Screenshot toolbar Share: is Stash offered? Pick it, say a sentence, Save; count the taps | Not run: needs the owner | Also: is Stash in the top row of the share sheet (the shortcut)? |
| ⏳ | 2026-11-12 | S25 Edge | Five gallery pictures shared, Save without words; `files/att` sizes against the originals | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | Share a web link from the browser: the address is in the text field | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | Recent-apps card blank or absent; screenshot refused | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | Share a picture, Cancel: `files/att` has no new file | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | Rotate with three pictures ready: nothing lost, nothing prepared twice | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | Does listening start by itself, and is it startling (D80: review after two weeks) | Not run: needs the owner | |

**Needs the owner (nothing installed, no adb command sent):**

1. `.\gradlew.bat installDebug` over the existing app (never uninstall), then open Stash once so the share shortcut is published.
2. Take a screenshot in another app, tap Share on the toolbar. Is Stash offered (in the list, and in the top row)? Pick it, say a sentence, tap Save. Count the taps from the screenshot to "Saved". If it is not offered from the toolbar, repeat from the gallery's Share.
3. In the gallery select five pictures, Share, Stash, Save without words. `adb shell run-as app.stash ls -l files/att` shows five files; write their sizes next to the originals'.
4. Share a link from the browser: the address is in the text field. Save.
5. With the annotate screen open press recent apps (card blank or absent) and try a screenshot (refused).
6. Share a picture, then Cancel: `files/att` has no new file.
7. Share three pictures, rotate the phone: three pictures still there, `files/att` still three files.
8. Turn Pictures off in Settings (the new row) and share a picture: the message and Close.
9. Write each result in the table above.


## Card 16d: Pictures on a note (2026-11-12)

| Status | Date | Where | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | `./gradlew testDebugUnitTest` | 529 tests pass, 0 fail (40 new: `PictureStripTest` 9, `ScreenshotToggleAbsentFromReleaseTest` 3, `PicturesOnNoteTest` 21, `StoredPictureLoaderTest` 4, `ScreenFlagTest` 3) | No schema change, no new dependency |
| ✅ | 2026-11-12 | Developer PC | The release source set holds none of the debug switch's names | `ScreenshotToggleAbsentFromReleaseTest` passes (scans `app/src/main` and `app/src/release`) | Not a check of a built APK |
| ❌ | 2026-11-12 | Developer PC (Robolectric) | Launch the real `MainActivity` with `@Config(application = StashApp::class)` | "WorkManager is not initialized properly" from `StashApp.onCreate` | Not retried; the flag is covered by a source test and a real-window test instead |
| ⏳ | 2026-11-12 | S25 Edge | Five shared pictures: five thumbnails in order; open the third, swipe to the fifth, zoom in on small print | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | Add two from the gallery (they go last); remove the first; `files/att` file count 5, 7, 6 | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | Delete the whole note: its pictures vanish from the app | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | Private note with pictures: only the row until Show | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | Recent apps shows no picture; screenshot refused; with the debug switch on, `peek.py screen` sees it | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | Thirty pictures in one note: stutter, `dumpsys meminfo` before and after | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | 200% font and TalkBack: "Picture 2 of 5"; Add and Remove reachable | Not run: needs the owner | |
| ⏳ | 2026-11-12 | Release APK | `grep -c ScreenshotToggle` over its dex files prints 0 (also `DebugSecureInit`, `DebugSettingsActivity`) | Not run: no release build made | Card 14's checklist should carry this line |

**Needs the owner (nothing installed, no adb command sent):**

1. `.\gradlew.bat installDebug` over the existing app (never uninstall). Open Stash: screenshots of it are now refused (`FLAG_SECURE`, the owner's D80 decision). For development: `adb shell am start -n app.stash/app.stash.debug.DebugSettingsActivity`, turn on "Allow screenshots of the main screen", go back to Stash: `python tools/peek.py screen` now shows it. Turn it off again before checks 7 and 8.
2. Share five pictures into one note (card 16c). Open Stash, Notes: five thumbnails in the order shared. Open the third, swipe to the fifth, pinch to zoom in on small print, drag to pan.
3. On that note tap Add a picture and choose two from the gallery: "Adding 2 of 2" shows, then they appear last. Open the first picture, tap Remove picture, Keep (nothing changes), Remove picture again, Remove: the rest keep their order. `adb shell run-as app.stash ls files/att | wc -l` goes 5, 7, 6.
4. Delete the whole note: its pictures vanish. (They leave the disk at the 30-day purge.)
5. Mark a note with pictures Private: only "N private pictures · Show" shows until you tap it; leave the app and come back: hidden again.
6. Make a note that is only a picture (share one with no words) and remove its picture: "This note is only this picture. Remove the note?"; Remove: the note is gone from the list.
7. With pictures showing, open recent apps: the Stash card shows no picture. Take a screenshot: refused.
8. Share thirty pictures into one note and scroll the list and the strip: note any stutter, and `adb shell dumpsys meminfo app.stash` before and after.
9. At 200% font size and with TalkBack: each thumbnail is announced "Picture 2 of 5"; Add a picture and Remove picture can be reached.
10. Settings: "Pictures: N, using M MB" matches the number of files in `files/att`.
11. When a release build exists: `unzip -p app-release.apk 'classes*.dex' | grep -c ScreenshotToggle` must print 0; same for `DebugSecureInit` and `DebugSettingsActivity`.
12. Write each result in the table above.


## Card 16e: A camera inside Stash (2026-11-12)

| Status | Date | Where | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | `./gradlew testDebugUnitTest` | 581 tests pass, 0 fail (52 new: `CameraRulesTest` 19, `CameraActivityTest` 21, `CameraEntryTest` 5, `CameraSourceScanTest` 4, `CameraRotationTest` 3) | One new dependency family (CameraX 1.6.2, below); no schema change |
| ❌ | 2026-11-12 | Developer PC (Robolectric) | First run of `CameraActivityTest`: expected the permission question as a started activity (`nextStartedActivityForResult`) | The permission test failed: no activity was started | Cause: the request goes through `Activity.requestPermissions`, which Robolectric records as `lastRequestedPermission`. Test changed to read that; passes |
| ✅ | 2026-11-12 | Developer PC | Rotation applied once, with the platform decoder (Robolectric native graphics) | A 40 by 20 JPEG whose bytes say "turn 90" decodes as 20 by 40 once; a camera rotation of 0 over a picture already tagged 90 decodes as 40 by 20 (old tag replaced, not added) | Proves the rule, not the phone: which value the S25 Edge camera reports is the phone check below |
| ✅ | 2026-11-12 | Developer PC | A scan of `app/src/main` finds none of the gallery or file forms of taking a picture | `CameraSourceScanTest` (also: one `takePicture(` call, the executor-and-callback form; no network words in the camera files; no `Log.` or `println(`) | |
| ✅ | 2026-11-12 | Developer PC | Debug APK built with CameraX | 74,918,507 bytes before, 83,848,843 after: **+8.93 MB** (debug, unminified, both include the card 25 spike libraries) | Release with R8 not measured |
| ✅ | 2026-11-12 | Developer PC | `zipalign -c -P 16 -v 4 app-debug.apk` (build-tools 36.0.0) | "Verification successful"; every `.so` reported OK, including the two CameraX ones: `libimage_processing_util_jni.so` (32,528 bytes) and `libsurface_util_jni.so` (4,896 bytes) | CameraX native libraries are 16 KB aligned in the built APK |
| ⏳ | 2026-11-12 | S25 Edge | Photo into Stash, "test bottle", Save; Samsung Gallery and Google Photos do not show it; `files/att` has one file (write its size) | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | Upright and sideways pictures are both upright in the strip | Not run: needs the owner | The unit tests trust the camera rotation and write it into the picture's own tag; if a picture comes out turned twice or not at all, write which |
| ⏳ | 2026-11-12 | S25 Edge | Three photos into one note with Add another, Camera: one note, three pictures, in order | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | From a note row: Add a picture, Take a picture, two shots, Done: they are on that note, last | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | **Lock screen (RISKS R33).** Camera over the lock screen: opened and took a picture / asked to unlock / preview black / other; again after a restart, one unlock, lock again | Not run: needs the owner | The build ships the documented fallback (label "Unlock to take a picture", unlock first) because the real behaviour is unknown; to run the spike set `CameraRules.UNLOCK_FIRST_WHEN_LOCKED = false` |
| ⏳ | 2026-11-12 | S25 Edge | If it worked while locked: after Save the phone returns to the lock screen; the picture is absent from everything visible while locked | Not run: needs the owner | |
| ⏳ | 2026-11-12 | S25 Edge | Seconds from tapping the shutter to the annotate screen showing the picture | Not run: needs the owner | The app also logs `CAMERA/TAKEN` with the milliseconds to prepared |

**Library facts read on 2026-11-12 (Google Maven metadata and POMs):** `androidx.camera:camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`, all **1.6.2**. The metadata lists 1.7.0-rc01 and rc02 as newest (release candidates); 1.6.2 is the newest stable. Every POM names "The Apache Software License, Version 2.0"; `camera-core` also lists "BSD-3-Clause". Resolved extras (`debugRuntimeClasspath`), each POM licence read: `camera-camera2-pipe` 1.6.2, `camera-video` 1.6.2 (brought in by `camera-view`), `featurecombinationquery` 1.6.2, `viewfinder-core` 1.5.1, `concurrent-futures` and `concurrent-futures-ktx` 1.1.0, `exifinterface` 1.4.2, `core-backported-fixes` 1.0.0, `tracing` and `tracing-ktx` 1.3.0, `jspecify` 1.0.0 (all Apache 2.0); `dagger` 2.59 ("Apache 2.0"), `javax.inject` 1 (Apache 2.0), `atomicfu` 0.28.0 ("Apache-2.0"), `listenablefuture` 9999.0-empty-to-avoid-conflict-with-guava (no licence in its POM; its parent guava-parent says Apache 2.0), `auto-value-annotations` 1.6.3 (no licence in its POM; the parent chain auto-parent 7 says "Apache 2.0"). Only POM fields were read, not licence texts or NOTICE files.

**Needs the owner (nothing installed, no adb command sent):**

1. `.\gradlew.bat installDebug` over the existing app (never uninstall). Open Stash, Settings: a "Take pictures inside Stash" switch is on. On the Ask or Notes screen tap **Take a picture**; allow the camera when asked.
2. Take one photo, tap Save after typing "test bottle". Open Samsung Gallery and Google Photos: the photo is in neither. `adb shell run-as app.stash ls -l files/att`: write the new file size.
3. Hold the phone upright and take one; turn it sideways and take one: both are upright in the strip. If not, write whether the picture was turned twice or not at all.
4. Take three photos into one note: after the first, tap Camera (beside Gallery), repeat. One note, three pictures, in the order taken.
5. On a note row tap Add a picture, then Take a picture, take two, tap Done: they are on that note, last.
6. Time the seconds from the shutter to the annotate screen showing the picture.
7. Lock screen: lock the phone, start a note from the lock-screen notification, let it save, tap the button on the ready screen. As built the label says "Unlock to take a picture" and the phone asks to unlock first. To run the spike itself, set `CameraRules.UNLOCK_FIRST_WHEN_LOCKED = false`, rebuild, install, and write exactly which happened: camera opened and took a picture / the phone asked to unlock / the preview was black / something else. Do it a second time after restarting the phone, unlocking once and locking again. Then set the constant to match what the phone did (true for the unlock fallback) and say so here.
8. If it worked while locked: after Save does the phone return to the lock screen, and is the picture absent from everything visible while locked?
9. Switch the camera off in Settings: no camera button on the main screen or the ready screen, and Add a picture goes straight to the gallery. Deny the permission: the camera screen says so and offers the gallery.
10. Write each result in the table above.


## Card 16f: Reading the words in a picture (2026-11-12)

Built and tested on the JVM only. Nothing was installed on the phone and no adb command was sent. 610 unit tests pass (29 new). No schema change.

| Check | Result | Status |
| --- | --- | --- |
| Newest stable of `com.google.mlkit:text-recognition` on Google Maven (maven-metadata read 2026-11-12) | 16.0.1 (lastUpdated 2024-08-07); older: 16.0.0 and 16.0.0-beta1 to beta6. Pinned as `mlkitTextRecognition = "16.0.1"` | done |
| POM licence of `text-recognition:16.0.1` | "ML Kit Terms of Service", https://developers.google.com/ml-kit/terms (Google's own terms, not an open licence; owner accepted under D78/D80) | done |
| Kotlin metadata / compiler flag | None needed. Compiles with Kotlin 2.2.10, no `-Xskip-metadata-version-check` | done |
| Transitive libraries and the licence each POM states | See the list below | done (POM fields only, not licence texts) |
| Debug APK size before and after | 83,848,843 bytes before (the existing `app-debug.apk` of 19:59, which includes the card 25 spike libraries) and 94,218,879 after: **+10,370,036 bytes (about 9.9 MiB)**. Of that, `libmlkit_google_ocr_pipeline.so` is 11,064,544 bytes uncompressed (arm64-v8a only in debug), plus the model files under `assets/mlkit-google-ocr-models/` (about 1.5 MB uncompressed) and the support libraries. A release build, which compresses native libraries, was not measured. The "before" file was not rebuilt from the same source, so treat the delta as close, not exact | measured |
| `zipalign -c -P 16 -v 4` on the debug APK (build-tools 36.0.0) | "Verification successful"; `libmlkit_google_ocr_pipeline.so` at offset 49250304 is OK, as are all other `.so` files in the APK | pass |
| ELF `p_align` of the library's native code | `libmlkit_google_ocr_pipeline.so` and `libimage_processing_util_jni.so`: all LOAD segments 0x4000 (16 KB) | pass |
| First read does not crash on Android 17; reading time; labels; screenshot; aeroplane mode | not run | needs the owner |

Transitive libraries (resolved, from the release runtime classpath; licence = the POM's own licence field):
- `com.google.mlkit:text-recognition:16.0.1`: ML Kit Terms of Service. Its POM lists as dependencies:
- `com.google.mlkit:text-recognition-bundled-common:17.0.0`, `com.google.mlkit:common:18.11.0`, `com.google.mlkit:vision-common:17.3.0`, `com.google.mlkit:vision-interfaces:16.3.0`, `com.google.android.gms:play-services-mlkit-text-recognition:19.0.1`, `com.google.android.gms:play-services-mlkit-text-recognition-common:19.1.0`: all "ML Kit Terms of Service".
- `com.google.android.gms:play-services-base:18.5.0`, `play-services-basement:18.4.0` (resolved to 18.9.0), `play-services-tasks:18.2.0`, `com.google.android.odml:image:1.0.0-beta1`: "Android Software Development Kit License" (https://developer.android.com/studio/terms.html). Another proprietary licence: it needs the same "ask first" treatment as the ML Kit terms.
- `com.google.android.datatransport:transport-api:2.2.1`, `transport-backend-cct:2.3.3`, `transport-runtime:2.2.6`; `com.google.firebase:firebase-components:16.1.0`, `firebase-encoders:16.1.0`, `firebase-encoders-json:17.1.0`, `firebase-annotations:16.0.0`: "The Apache Software License, Version 2.0".
- Also on the path: `com.google.code.gson:gson:2.13.2` (Apache-2.0), `jsr305:3.0.2` (Apache 2.0), `auto-value-annotations:1.6.3` (no licence in its own POM; already recorded in the card 16e entry).
- Note: `transport-backend-cct` is a Google data transport library (probably the route for the library's usage figures; not verified). Merged manifest permissions and any network code that ML Kit brings were NOT inspected in this card beyond the library list; the "What leaves my phone" screen and card 23's explanation card carry the fixed disclosure.

**Needs the owner (nothing installed here):**

1. `.\gradlew.bat installDebug` over the existing app (never uninstall: it destroys the notes). Settings: a switch "Read the words in pictures" is on, with the Google disclosure line under it.
2. Share a screenshot of an article, and type nothing. On the annotate screen, "Read from the picture: ..." shows up to four lines. Save. In Notes the note is titled with the first two lines (or "Picture"). Search for a word that appears only in the picture: the note is found. Write the result.
3. Take or share ten wine or product labels in shop lighting (RISKS.md R31). For each, write whether the name, the maker and the shelf-tag price were read correctly. Pass: the name is findable by search for at least 8 of 10. If it fails, say so here and in the hand-back; the feature still works by his words, place and date.
4. Switch on aeroplane mode and add a picture: its words are still read. Write the result.
5. `python tools/peek.py events` (debug build): the `PICTURE READ` events carry lines, characters and milliseconds. Write the milliseconds for a label and for a full screenshot. A `FAILED` or `TIMED_OUT` event means the picture was stored without words.
6. Turn the switch off, add a picture (no words read, no ML Kit use), turn the switch on: a `CAUGHT_UP` event with the number of pictures read; the picture is now findable and its engine ends in `/stored`.
7. Tap a note's "Read from the picture (show)": the words open under the strip. For a Private note they are behind "Show".
8. Write the first-read result on Android 17 (no crash; the library has native code) and the release-build APK size if you build one.



## Card 16g: The quiet "Add a picture?" offer (2026-11-12)

Built and tested on the JVM only. Nothing was installed on the phone and no adb command was sent. 632 unit tests pass (22 new). No schema change, no new dependency.

| Check | Result | Status |
| --- | --- | --- |
| `PictureOffer.show`: true for PENDING, no picture, not Private, 1 h old; false for NONE, DISMISSED, one picture, Private, 25 h | as stated | pass (JVM) |
| Upkeep closes a 25 h PENDING and leaves a 1 h one; expiry uses the repository clock, no sleeping | as stated | pass (JVM) |
| Add a picture closes the offer; removing it does not bring it back; re-read leaves DISMISSED; a note with a picture stays NONE | as stated | pass (JVM) |
| `SavedNote`: offer at 2 s keeps Undo and idle open until 10 s; unchanged with no offer | as stated | pass (JVM) |
| Nothing posts a notification or sets `record.attention` (shadow notification manager empty across the flow) | as stated | pass (JVM) |
| Saved screen drawing the button, the 500 ms poll, the row line, tapping through to the camera | no Robolectric test drives `CaptureActivity` | needs the owner |
| Seconds from save tone to the button with the model off; the next-day expiry; lock screen; model on | not run | needs the owner |

Phone steps are listed at the end of `docs/cards/16g-picture-offer.md`.


## Card 26a: the recorder, the level rule and the locked-phone check (2026-11-12, JVM only so far)

No phone result exists yet; nothing below marked "not run" has been tried. Built without touching the phone.

| Status | Date | What | Result | Notes |
| --- | --- | --- | --- | --- |
| ✅ | 2026-11-12 | JVM tests, `RecorderLogicTest` (23) and `RecorderCheckAbsentFromReleaseTest` (2): buffer, level rule, `MicHealth`, verdict, session with a fake recorder | 657 of 657 pass (632 before) | Synthetic samples (quiet pattern about 0.0015 of full scale, 220 Hz tone); time counted in samples, no clock |
| ⏳ | | C2: record from the locked phone | not run | needs the owner; steps are at the end of `docs/cards/26a-recorder.md` |
| ⏳ | | Unlocked: "Syd has the spare key in the frunk"; pause of 4 s with the 5 s setting; 25 s of nothing; quiet sentence; tap running; a call or screen-off during recording | not run | same steps |
| ⏳ | | `EMPTY_PEAK` | provisional 40 of 32767, **not measured**; set it from the silent-room and quiet-sentence peaks | |

Memory: 16,000 samples a second x 2 bytes = 1.92 MB a minute. The ceiling is 180 s, so 5.76 MB held; ending the note copies the blocks into one array once (about 11.5 MB for an instant), then the recorder lets go of its blocks. A note cannot exceed the ceiling: `PcmBuffer` drops what does not fit.


## Card 26b: the stored format, Opus while recording, fallbacks, decoding (2026-11-12, JVM and PC only so far)

Nothing was installed on the phone and no adb command was sent. 686 unit tests pass (29 new). No schema change, no new dependency.

| Status | Date | What | Result | Notes |
| --- | --- | --- | --- | --- |
| ✅ | 2026-11-12 | JVM tests, `AudioCodecLogicTest` (18) and `StreamingEncoderTest` (11): resampler, WAV, Ogg CRC and pages, Opus headers, TOC, fallback rule with fake encoders, compactor, source checks | 686 of 686 pass (657 before) | Fake encoders only: no Android codec runs on the JVM |
| ✅ | 2026-11-12 | Card 25's 15 `opus12` files read page by page on the PC (`MediaMuxer` output from the S25) | **One 20 ms packet per Ogg page** in every file. 143,491 of 285,941 bytes (50.2%) are Opus packets; the rest is 28-byte page headers. At 24 kbps, 67.3% are packets | So "Opus 12 kbps = 170 KB a minute" was page overhead, not the encoder: the packets alone are about 85 KB a minute |
| ✅ | 2026-11-12 | The same packets put 50 to a page (as the app's own writer does), computed on the PC | **12 kbps: 91,093 bytes a minute; 24 kbps: 180,034; 16 kbps: 120,991** (100.7 s of speech) | A calculation from real packets, not a phone measurement. The packets are identical, so card 25's key-token result stands |
| ✅ | 2026-11-12 | Other things the phone's Ogg muxer wrote | No end-of-stream flag on the last page; granule = start of each page's packet, not its end; `OpusHead` pre-skip 104 (6.5 ms counted at 16 kHz; RFC 7845 wants 48 kHz, 312); vendor "libopus"; all 267 page CRCs of `s13.ogg` match libogg's CRC | Harmless for decoding; the app's writer follows the RFC |
| ↩️ | 2026-11-12 | E1 or E2 | **E2 (the app's own Ogg writer) made the default** on the size finding above. E1 (MediaMuxer into `memfd`) is built too, used for AAC, and run beside E2 by the debug screen | Not a phone result. If the phone cannot read E2's files, one constant (`OpusContainer.DEFAULT`) switches back |
| ⏳ | | E1 works (muxer accepts the memory file), E2 decodes (`MediaExtractor` reads the app's Ogg), length within 50 ms | not run | needs the owner; steps at the end of `docs/cards/26b-audio-format.md` |
| ⏳ | | 10 s and 3 min notes in `OPUS_12`: bytes a minute, Stop to `finish` (bars 300 ms and 1 s), queue not growing, warmth | not run | same steps |
| ⏳ | | Forced `AAC_32` and forced `WAV` play back | not run | same steps |
| ⏳ | | **Check C3** (12 kbps by ear) | not run | Q1 / Q2 / Q3; same steps |


## Card 26c: the recording store, the `transcription` table, migration 3 to 4 (2026-11-12, JVM only so far)

Nothing was installed on the phone and no adb command was sent. 715 unit tests pass (29 new; 686 before). Schema version 4. No new dependency.

| Status | Date | Where | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | `.\gradlew.bat testDebugUnitTest` | 715 tests pass, 0 fail (29 new: `RecordingStoreTest` 22, `MigrationV4Test` 3, `RecordingSourceScanTest` 3, `ConsistencyCheckTest` +1) | Covers every unit check on the card |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | Migration 3 to 4 on a real version-3 file built from the committed `3.json`: six notes with records, a task, a reading, a placement, revisions, a note in the bin, a tombstone, and three `PHOTO` attachments with real encrypted files | Version 4. Every table except `capture` is identical cell for cell, the keys included. `capture` rows are identical with `transcribe_state` null and `transcribe_attempts` 0 appended. `transcription` is empty and has its index. Search, the picture bytes and the consistency check are all clean | Room's own schema check on open passed. The SQL equals `4.json` (test) |
| ⏳ | | S25 Edge | Install over the existing app; the migration 3 to 4 on his real notes | Not run: needs the owner | Steps below |
| ⏳ | | S25 Edge | Self-test: 10 s of tone saved through `RecordingSaver`, read back, written out, removed, purged; nothing left in `files/att` | Not run: needs the owner | The rows go to a throwaway in-memory database, not his notes |

**Needs the owner (in this order; never uninstall, which would destroy the notes):**

1. **Safety copy first.** This migration changes the `capture` table, which holds his notes.
   1. `python -I tools\peek.py notes > notes-before-26c.txt`
   2. `mkdir C:\jeffsource\stash-safety-26c`
   3. `adb exec-out run-as app.stash cat databases/stash.db > C:\jeffsource\stash-safety-26c\stash.db`, and the same for `stash.db-wal` and `stash.db-shm` if they exist. All three commands only read the phone.
   4. Check that the copy is not empty: `stash.db` should be a few hundred KB.
2. Note what is already in the file folder: `adb shell run-as app.stash ls files/att > att-before-26c.txt`.
3. `.\gradlew.bat installDebug` from this PC. It uses the same debug key, so it installs over the app. Then open Stash once.
4. After:
   1. `python -I tools\peek.py notes > notes-after-26c.txt`, and compare it with the "before" file: the same notes and the same words.
   2. `python -I tools\peek.py dump 5`: `version` must be 4, `transcription` an empty list, and every `capture` row must show `transcribe_state` null and `transcribe_attempts` 0.
   3. `adb logcat -b crash -d`: nothing from `app.stash`.
5. Self-test:
   1. `adb shell am broadcast -n app.stash/app.stash.debug.RecordingSelfTestReceiver`, and wait a few seconds.
   2. `adb shell run-as app.stash cat files/debug/recording-selftest.json`: expect `"pass":true`, `leftoverFiles` 0, and the `saveMs` and `readMs` values.
   3. `adb shell run-as app.stash ls files/att` must list the same files as `att-before-26c.txt`.
6. Write the results here.

### Phone check after cards 16b to 26c (2026-11-12, S25 Edge, wireless adb)

First install since card 16a: everything from cards 16b, 16c, 16d, 16e, 16f, 16g, 26a, 26b and 26c, plus the card 25 spike code, over the existing app.

| Status | What | Result | Notes |
| --- | --- | --- | --- |
| ✅ | Safety copy before the install | `C:\jeffsource\stash-safety-26c\` holds `stash.db` (344,064 bytes), `-wal`, `-shm`, `notes-before.txt` | Outside the project |
| ✅ | In-place `installDebug`, app opened | 10 notes before, 10 after; text and ids identical (`diff` of `peek.py notes`) | Same signing key; no uninstall; crash log empty for `app.stash` |
| ✅ | Schema 3 to 4 migration on the real database | `peek.py dump`: `database version 4`; `transcription` table present and empty; `attachment` empty | |
| ✅ | Attachment store self-test (16a) | `pass: true`; 1 MB written 29 ms, read 16 ms | |
| ✅ | Recording store self-test (26c) | `pass: true`; 320,044 bytes; first writing-out `WORDS`; recording removed; purged; `leftoverFiles` 0; save 15 ms, read 5 ms | Throwaway in-memory database; `files/att` empty afterwards |
| ⏳ | All the per-card phone checks listed in the "Card 16b" to "Card 26b" sections | Not run | They need the owner (pictures, camera, voice, lock screen) |

## Card 26d: the speech engine seam, sherpa-onnx in the real build, model packs, open source notices (2026-11-12, JVM and PC only so far)

Nothing was installed on the phone and no adb command was sent. 753 unit tests pass (38 new; 715 before), in both build configurations. No schema change.

| Status | Date | Where | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | `.\gradlew.bat testDebugUnitTest` with `stash.sherpaAar` set (in `local.properties`) | 753 pass, 0 fail, 0 skipped | Includes the real-pack import below |
| ✅ | 2026-11-12 | Developer PC | The same with `-Pstash.sherpaAar=` (no engine; `NoTranscriber`) | 753 pass, 0 fail, 1 skipped (the real-pack test, which needs `STASH_REAL_PACK_ZIP`) | `compileDebugKotlin` ran with `src/nosherpa/` |
| ✅ | 2026-11-12 | Developer PC | `tools/make_model_pack.py` on the card 25 folders in `C:\jeffsource\spike25-models\` | Every file matched; base zip 141,314,584 bytes (sha256 `2de3eaf6...4b0d`), tiny zip 44,257,224 bytes (`d5d90c0a...e11`); entries stored, 4 a pack | The official `.tar.bz2` archives are no longer on the PC; the script also reads them |
| ✅ | 2026-11-12 | Developer PC (JVM) | `ModelImporter` on the real base zip, real `KnownModels` hashes | Installed, 141,313,910 bytes verified, 460 and 658 ms in two runs; `ModelLocator` finds it | `RealPackImportTest` |
| ✅ | 2026-11-12 | Developer PC | A wrong `stash.sherpaAar` path; a file with the wrong hash | Plain messages: "...there is no file there..." at configuration; "...is not sherpa-onnx-2.0.1.aar: its sha256 is ..., expected a8d09d1d..." from `verifySherpaAar` | |
| ✅ | 2026-11-12 | Developer PC | APK sizes (unsigned release; arm64 only from this card on) | Before this card, no engine, all four ABIs: 81,048,163 bytes. After, without the AAR: 50,988,872. After, with the AAR: 82,774,158, so **the engine adds 31,785,286 bytes** (31.4 MB of libraries, stored uncompressed, plus about 0.4 MB of classes and 0.1 MB of compressed licence texts) | The fall from 81.0 to 51.0 MB is `abiFilters` arm64 dropping ML Kit's and CameraX's other-ABI libraries. Debug APKs: before 95,005,522 (spike AAR and ML Kit GenAI, arm64), after with the AAR 103,153,508, without 94,219,198; the debug figures come from incremental packaging and are not comparable |
| ✅ | 2026-11-12 | Developer PC | `zipalign -c -P 16 -v 4` (build-tools 36.0.0) on the release-type APK with the engine | **Verification successful**; `libonnxruntime.so`, `libsherpa-onnx-c-api.so`, `libsherpa-onnx-cxx-api.so`, `libsherpa-onnx-jni.so` and the other four `.so` all OK | Also successful on the debug APK and the release APK without the engine |
| ✅ | 2026-11-12 | Developer PC | Classpaths | No `genai` entry in the debug or release runtime classpath; the release APK holds `com.k2fsa.sherpa.onnx.OfflineRecognizer` and no `app/stash/debug/` class | |
| ⏳ | | S25 Edge | Every "Real phone" check of card 26d | Not run: needs the owner | Steps below |

**Needs the owner (in this order; never uninstall, which would destroy the notes):**

1. **Safety copy first**, as for card 26c: `adb exec-out run-as app.stash cat databases/stash.db > C:\jeffsource\stash-safety-26d\stash.db` (and `-wal`, `-shm` if present). These only read the phone.
2. `.\gradlew.bat installDebug` (the engine is included because `local.properties` names the AAR). Open Stash once. `adb logcat -b crash -d`: nothing from `app.stash`.
3. **Settings.** Settings → "Voice notes" must say "Speech model: none..." and offer "Add the speech model". Nothing native is loaded yet: `adb shell run-as app.stash cat /proc/$(adb shell pidof app.stash)/maps | findstr sherpa` should print nothing.
4. **Import through the PC route.** `python -I tools\make_model_pack.py C:\jeffsource\spike25-models\moonshine-base\sherpa-onnx-moonshine-base-en-quantized-2026-02-27 --push`. It prints `files/debug/model-import.json`: expect `"result": "INSTALLED"`, `"pack": "moonshine-base-en-2026-02-27"`, `bytes` 141313910, `ms`, and `modelsDir` listing the four files and `.verified`. Write the time here.
5. **Flip one byte.** Make a copy of the zip, change one byte inside the decoder (for example with a hex editor at offset 50,000,000), and push it the same way: `adb exec-in run-as app.stash sh -c "mkdir -p files/model-import && cat > files/model-import/pack.zip" < bad.zip`, then `adb shell am broadcast -n app.stash/app.stash.debug.ModelImportReceiver`. Expect `"result": "WRONG_FILE"`, `"file": "decoder_model_merged.ort"`, the base pack still installed and no `.tmp` folder in `modelsDir`.
6. **Import through the file picker.** Copy `moonshine-base-en-2026-02-27.zip` to the phone's Downloads (Explorer over USB). Settings → "Remove" the model, then "Add the speech model", pick the zip. Expect the percentage line, then "Speech model: Moonshine base, 141 MB · Remove" and the licence line. Time it.
7. **The corpus through `Container.transcriber`.** With only this screen open: `adb shell am start -n app.stash/app.stash.debug.TranscriberCheckActivity --ez autostart true`. When it says Done: `adb exec-out run-as app.stash cat files/spike26/transcriber-check/summary.tsv > tc.tsv`. The `text` column (7th) must equal `docs/spike25/results/moonshine-base-t2/summary.tsv` sentence for sentence (compare with `python -I -c "import sys;r=lambda f:{l.split('\t')[0]:l.rstrip('\n').split('\t')[-1] for l in open(f,encoding='utf-8') if l[:1]=='s'};a,b=r('tc.tsv'),r('docs/spike25/results/moonshine-base-t2/summary.tsv');print([k for k in b if a.get(k)!=b[k]] or 'all equal')"`). **Any difference means the configuration was not copied faithfully: stop and say so.** Write `coldLoadMs`, `warmLoadMs`, `peakPssKb`, `pssAfterReleaseKb` and `pssIdleKb` from the `#` lines.
8. **An 8-second note alone:** run step 7 again with `--es ids s01` and write the same numbers (expect a peak of about 350 MB, and after release a figure near the idle one).
9. **Notices at 200% font size.** Phone font size to the largest, Settings → "Open source notices": three entries; open each and scroll to the end.
10. **Aeroplane mode** on for steps 4 to 9 (they need no network).
11. Write the results here.

## Card 26e: long notes cut at real pauses, and the base-or-tiny rule (2026-11-12, JVM only so far)

Nothing was installed on the phone and no adb command was sent. 770 unit tests pass (17 new; 753 before) in both build configurations. No schema change, no new dependency. **No outcome (M1, M2 or M3) yet: it needs the phone run below.** Until then `DefaultPack.DEFAULT_PACK_ORDER` is base then tiny with no length limit, which is 26d's behaviour.

| Status | Date | Where | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | `.\gradlew.bat testDebugUnitTest` with `stash.sherpaAar` set (in `local.properties`) | 770 pass, 0 fail, 1 skipped (`RealPackImportTest`, which needs `STASH_REAL_PACK_ZIP`) | `LongNotesTest` 17 of them |
| ✅ | 2026-11-12 | Developer PC | The same with `-Pstash.sherpaAar=` (no engine) | 770 pass, 0 fail, 1 skipped | `src/nosherpa/` compiled |
| ✅ | 2026-11-12 | Developer PC (JVM, synthetic sound) | `PauseSplitter`: tone = speech, low noise = pause | 19 s: one piece. 49 s with a 0.7 s pause every 6 s: at least 3 pieces, each 9 to 20 s, no forced cut, every cut inside a pause with at least 200 ms of quiet each side, every sample once. 50 s of continuous tone: forced cuts, 300 ms overlaps, every piece at most 20 s. A 0.3 s gap of digital silence at the aim is not used when a 0.6 s pause is in the window. Three minutes: 9 to 20 pieces, none over 20 s | Synthetic only. Says nothing about real speech: that is the phone run |
| ✅ | 2026-11-12 | Developer PC (JVM) | `ChunkedTranscriber` with a fake engine | Joined in order with one space; a two-word repeat dropped once after a forced cut and kept after a natural one; a failure in piece 2 of 3 fails the job and piece 3 never starts; `chunks` = pieces; a one-piece note reaches the engine as the same object | |
| ✅ | 2026-11-12 | Developer PC | Can ONNX Runtime's memory arena be limited through sherpa-onnx 2.0.1? | No: `OfflineModelConfig` (read with `javap` from the AAR's `classes.jar`) has no arena or memory field | Not tried further (card: report, do not depend on it) |
| ⏳ | | S25 Edge | Item 4 table (base and tiny, three lengths, in a WorkManager job), item 6 score, the outcome, the corpus through the wrapper | Not run: needs the owner | Steps below |

**Needs the owner (in this order; never uninstall, which would destroy the notes):**

1. **Safety copy first**, as for 26c and 26d: `adb exec-out run-as app.stash cat databases/stash.db > C:\jeffsource\stash-safety-26e\stash.db` (and `-wal`, `-shm` if present). These only read the phone.
2. `.\gradlew.bat installDebug` (the engine is included because `local.properties` names the AAR). Open Stash once. `adb logcat -b crash -d`: nothing from `app.stash`.
3. **Both packs.** If 26d's steps were not run: `python -I tools\make_model_pack.py C:\jeffsource\spike25-models\moonshine-base\sherpa-onnx-moonshine-base-en-quantized-2026-02-27 --push`. Then the tiny pack the same way: `python -I tools\make_model_pack.py C:\jeffsource\spike25-models\moonshine-tiny\sherpa-onnx-moonshine-tiny-en-quantized-2026-02-27 --push`. Each must print `"result": "INSTALLED"`.
4. **The recording is still there:** `adb shell run-as app.stash ls -l files/spike25/s10.wav` (27.7 s of 16 kHz WAV is about 886 KB).
5. **Six runs, each from a freshly killed process.** For each pack `base`, `tiny` and each length `s10`, `x3`, `3min` (six runs): phone unlocked with the screen on (as card 25's job run), Stash **not** on screen (press Home), then:
   - `adb shell am kill app.stash`
   - `adb shell am broadcast -n app.stash/app.stash.debug.LongNoteMemoryReceiver --es pack base --es length s10` (change `base` and `s10` each time)
   - wait until `adb shell run-as app.stash cat files/spike26/long-notes/base-s10/work.txt` prints `endedAt` (a few seconds for `s10`; allow a minute for `3min`).

   Then `adb exec-out run-as app.stash cat files/spike26/long-notes/table.tsv` (numbers only). In every row `processAgeMs` must be a few thousand at most: a larger figure means the kill did not take; repeat that run. If a run's `result` is `FAILED_OUT_OF_MEMORY` or the process died (no row, no `endedAt`), write that down: it is a result.
   For comparison with card 25's 418 MB, one extra run uncut: `--es pack base --es length s10 --ez uncut true --es tag base-s10-uncut`.
6. **Write the table here:** length, pieces, `peakPssKb` in the job, `procMs` and `wallMs`, for base and tiny, plus `pssIdleKb`, `availMemMb` and `totalMemMb`. A cheaper phone: the peak is the figure that carries over (the model is the same size everywhere); compare it with that phone's free memory. If an older or cheaper phone is to hand, repeat step 5 on it: worth more than this estimate.
7. **Score the ramble (item 6).** In `cmd` (PowerShell's `>` changes the encoding): `mkdir docs\spike25\results\moonshine-base-26e-cut` then `adb exec-out run-as app.stash cat files/spike26/long-notes/base-s10/summary.tsv > docs\spike25\results\moonshine-base-26e-cut\summary.tsv`, then `python -I docs\spike25\score.py --detail moonshine-base-t2 moonshine-base-26e-cut`. Write s10's words wrong uncut (card 25: 7 of 48) and cut, and the difference. Only those numbers go in this log, never the texts.
8. **The outcome.** Put base's three background-job peaks (in MB) and the difference from step 7 into `DefaultPackRule.decide` (for example in a scratch unit test), with `MemoryGuide.HARD_LINE` as the owner decides (question 5; `false` today). Write "M1", "M2 (L = … s)" or "M3" here, in those words. Then set `DefaultPack.MEASURED`, `DEFAULT_PACK_ORDER` and `BASE_UP_TO_MS` to the decision, and `KnownModels.BASE.workingSetBytes` / `TINY.workingSetBytes` to the measured `peakPssKb - pssIdleKb` of the `s10` runs, rounded up. For M2, Settings must also say both packs are needed (not built here).
9. **The corpus through the wrapper.** `adb shell am start -n app.stash/app.stash.debug.TranscriberCheckActivity --ez autostart true`, then compare as in 26d's step 7. The 14 sentences other than s10 must give exactly 26d's texts, with `segments` 1. s10 (27.7 s) is now cut: write its `segments` (expect 2) and leave its text to step 7's score.
10. Aeroplane mode on throughout (nothing here needs the network).

## Card 26f: the transcription pass, retries, kill detection, and check C1 (2026-11-12, JVM only so far)

Nothing was installed on the phone and no adb command was sent. 805 unit tests pass (35 new; 770 before) in both build configurations. No schema change, no new dependency. **Check C1 has not been run: no outcome yet.** Until it is, `TranscriptionWorkShape.OUTCOME` is J1 (expedited job, no charging constraint), as the card says to start.

| Status | Date | Where | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | `.\gradlew.bat testDebugUnitTest` with `stash.sherpaAar` set (in `local.properties`) | 805 pass, 0 fail, 1 skipped (`RealPackImportTest`, which needs `STASH_REAL_PACK_ZIP`) | `TranscriptionJobTest` 25, `TranscriptionPolicyTest` 10 |
| ✅ | 2026-11-12 | Developer PC | The same with `-Pstash.sherpaAar=` (no engine) | 805 pass, 0 fail, 1 skipped | `src/nosherpa/` compiled |
| ✅ | 2026-11-12 | Developer PC (JVM, fake transcriber and decoder, real Room and encrypted files) | The card's unit checks | All pass: written out, corrected, extraction asked once; back-off then success; GAVE_UP at the fifth failure with the recording kept; no model stays PENDING with no attempt and is written out after `requestNow()`; unreadable and undecodable files GAVE_UP at once, others done; two background kills, then only a foreground pass; two foreground kills GAVE_UP; "again" makes an offer; two callers enter the engine once; store not available retries and changes nothing; Private written out and nothing reaches the outbound gate; `release()` only after real work; WAV compacted | Fakes only. Says nothing about Samsung's job scheduling: that is C1 |
| ✅ | 2026-11-12 | Developer PC (the live WorkManager page, "Define work requests") | Does an expedited `CoroutineWorker` need a notification on Android 12 and later? | No: the foreground service and its notification are only for "platform versions older than Android 12"; minSdk is 35 | No `getForegroundInfo()`, no notification, no service |
| ⏳ | | S25 Edge | With the app open: save the 8-second recording, time from `AUDIO STORED` to `TRANSCRIBE OK` | Not run: needs the owner | Step 2 below |
| ⏳ | | S25 Edge | **Check C1** (screen off): J1, J2 or J3 | Not run: needs the owner | Step 3 below |
| ⏳ | | S25 Edge | Reboot with a note PENDING; remove and re-add the pack; battery setting | Not run: needs the owner | Steps 4 to 6 below |

**Needs the owner (in this order; never uninstall, which would destroy the notes).** The debug tool saves corpus recordings as **real notes** among his notes, through the same path card 26g will use. Delete them from the Notes list at the end (step 7). The files it writes hold numbers, names and row ids only.

1. **Prepare.** Make a safety copy as for 26c to 26e: `adb exec-out run-as app.stash cat databases/stash.db > C:\jeffsource\stash-safety-26f\stash.db` (and `-wal`, `-shm` if present). Then `.\gradlew.bat installDebug` (the engine is included because `local.properties` names the AAR). Open Stash once. The base pack must be installed (26d's steps; Settings, Voice notes says "Speech model: Moonshine base"). Check the corpus is still there: `adb shell run-as app.stash ls -l files/spike25/` (s10.wav is the 27.7 s ramble, about 886 KB). **Use wireless adb and unplug the cable for steps 3 and 4**: a phone on USB is charging, and charging changes what Samsung allows.
2. **With the app open.** Stash on screen (the Notes tab). Pick the corpus sentence of about 8 seconds, `sNN.wav` (the report prints `durationMs`, so a wrong guess shows):
   - `adb shell am broadcast -n app.stash/app.stash.debug.TranscriptionCheckReceiver --es step save --es file spike25/sNN.wav`
   - The new note shows "Saved with its recording. Not written out yet." for a moment, then its words.
   - `adb shell am broadcast -n app.stash/app.stash.debug.TranscriptionCheckReceiver --es step report`, then `adb exec-out run-as app.stash cat files/debug/transcribe-report.json`.
   - Write down `okAfterMs` (expect about a second) and `by` (must be `foreground`). Compare the words on screen with the corpus text by eye; do not copy them here.
3. **Check C1, the screen off.** Phone unlocked, battery not charging, Stash on screen, then:
   1. `adb shell am broadcast -n app.stash/app.stash.debug.TranscriptionCheckReceiver --es step arm --ei delay 60` (saves `spike25/s10.wav` from an alarm 60 seconds later).
   2. Press Home at once (do not swipe Stash from recents). Within the minute, press the power button. Do not touch the phone.
   3. Wait three minutes (the minute until the save, then the card's two minutes).
   4. Unlock. **Do not open Stash** (opening it starts a foreground pass, which would finish the note in the job's place).
   5. `adb shell am broadcast -n app.stash/app.stash.debug.TranscriptionCheckReceiver --es step report`, then `adb exec-out run-as app.stash cat files/debug/transcribe-report.json` and `adb exec-out run-as app.stash cat files/debug/transcribe-check.json`.
   6. **How to read it.** In the save line, `screenOnAtSave` must be `false` (if it is `true`, the screen was not off when the note was saved: repeat). Also note `standbyBucket` (10 active, 20 working set, 30 frequent, 40 rare, 45 restricted) and `ignoringBatteryOptimizations`. In the report's line for that note:
      - `startedAfterMs` is the delay from stored to started;
      - `okAfterMs` says whether it finished (null: it did not);
      - `by` must be `job`;
      - `killed` is the number of `KILLED` events.

      `python tools\peek.py events 40` shows the same events (`AUDIO STORED`, `TRANSCRIBE STARTED` with n2 = 1 for the job, `TRANSCRIBE OK`, any `KILLED`). Peak memory is not logged by the job; 26e's run gives it.
   7. Repeat 1 to 6 three times. Then once more after the phone has been left alone, screen off, for 30 minutes (Samsung's "sleeping apps"): arm with `--ei delay 1800`, press Home and power at once, leave it 33 minutes, then 4 to 6.
   8. **The answer.** The report's `reading` is the worst run so far:
      - J1: every run finished by the job, started within 90 s;
      - J2: all finished, but some late (write the delays seen);
      - J3: any killed, or not finished after the wait (write what was seen: `KILLED`, or no `STARTED` at all).

      If the runs differ, take the worst, as the card says. Write "C1: J1", "C1: J2 (delays …)" or "C1: J3 (…)" in this log. Then set `TranscriptionWorkShape.OUTCOME` in `app/src/main/java/app/stash/pipeline/TranscriptionPolicy.kt` (the one constant) and run the tests. Under J3, card 26e's pack choice for background work is to be revisited (not built).
4. **Reboot with a note waiting**, in aeroplane mode, the pack installed. Press Home (Stash not on screen), then in one line: `adb shell am broadcast -n app.stash/app.stash.debug.TranscriptionCheckReceiver --es step save ; adb reboot` (s10, the longest, so the job is least likely to finish first). After the boot, unlock, **do not open Stash**, wait two minutes, and run the report.
   - `okAfterMs` present, with the boot between saving and finishing: written out after boot without opening the app.
   - No `okAfterMs`: open Stash, run the report again. If it is there now, it was written out only when Stash was opened (expected under J2 or J3).
   - It finished before the reboot (the job was quicker than the reboot): write that down and try once more.
5. **Remove the model, save, add it back.** Settings: Remove the speech model. Save a note (`step save`). The row says "Not written out yet: needs a speech model". Add the pack again (Settings' file picker, or `make_model_pack.py --push`). Without any other action the note gets its words. The report's line has `okAfterMs` after the import.
6. **Battery setting.** Settings, Apps, Stash, Battery: write down "Unrestricted", "Optimised" or "Restricted" as it was during C1. If time allows, change it and repeat one C1 run; write whether the answer changed.
7. **Clean up.** Delete each note the tool saved (Delete on its row). They are ordinary notes and go through the usual 30-day bin.


## Card 07, pass 1: readings, flags, the coded answers and a plain Readings tab (2026-11-12, JVM only so far)

Built and tested on the JVM only. Nothing was installed on the phone and no adb command was sent. 855 unit tests pass (50 new) with the sherpa AAR configured and with `-Pstash.sherpaAar=` (empty). No schema change, no new dependency, no network code. Pass 2 (Things tab, subject page, chart, rhythm, CSV, edit and remove) is not built.

| Check | Result | Status |
| --- | --- | --- |
| Outlier: history 7.4, 7.6, 7.2 flags 72 and not 7.8; under 3 earlier values and a zero median never flag; exactly 5 times and exactly one fifth do not flag | as stated | pass (JVM) |
| Pool sentence "Pool test: free chlorine 5, pH 7.2, alkalinity 70" stored as three reading rows (values as said, no unit invented, one subject) | as stated | pass (JVM) |
| "The Tide is on sale for $24.99 at Costco": a reading of "price" for Tide with its place; answered "Tide was $24.99 at Costco, three weeks ago." | as stated | pass (JVM) |
| Unit drift: the first unit heard becomes the metric's unit; another unit flags `UNIT_CHANGED`; the stored values are not changed | as stated | pass (JVM) |
| Answer wording: one value, two values, a word value, a session, a price with a place, a name under two subjects; no word of judgement | as stated | pass (JVM) |
| Question patterns with negatives ("what was my plan last time" matches only once a metric "plan" exists) | as stated | pass (JVM) |
| `findMetric`: "ph", "pH", "free chlorine", an alias, one name under two subjects | as stated | pass (JVM) |
| Private readings are returned only with `includeSensitive = true`; a public reading is never flagged against Private history; no app code passes true | as stated | pass (JVM) |
| Readings tab: metrics with latest values, a metric's value list with dates, place and flag, empty and Private cases | as stated | pass (JVM, Robolectric) |
| Spoken pool sentence three times, "pH 72" flagged, the Readings tab and the coded answer on the phone; what the recogniser does with decimals (R12) | not run | needs the owner |

## Card 08, pass 1: the router, read-only lookups, plain-search fallback, the answer trace, migration 4 to 5 (2026-11-12, JVM only so far)

Built and tested on the JVM only. Nothing was installed on the phone and no adb command was sent. No new dependency, no network code. Schema version 5 (`answer_trace`). Pass 2 (the tool loop, read aloud) is not built.

| Status | Date | Where | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | `.\gradlew.bat testDebugUnitTest` with the sherpa AAR configured (local.properties) | 902 tests, 0 failures, 1 skipped (47 new; 855 before) | The skipped one is `RealPackImportTest`, which needs `STASH_REAL_PACK_ZIP`, as before |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | `.\gradlew.bat testDebugUnitTest -Pstash.sherpaAar=` (no engine) | 902 tests, 0 failures, 1 skipped | Same skip |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | Migration 4 to 5 on a real version-4 file built from the committed `4.json`: seven notes (placement with subject, three pool readings, a Private pinned task with revision and nudge, a shared note with two `PHOTO` attachments, a voice note with its `AUDIO` recording and two `transcription` rows, a recording waiting for words, a note in the bin), a tombstone, an event, a miss, the word list, a correction; every encrypted file real | Version 5. All eighteen existing tables identical cell for cell, keys included. `answer_trace` empty with its index. Search, the pictures, the recording and the consistency check all clean; nothing queued. The migrated database then answered three questions and kept three traces | Room's own schema check on open passed. The two statements equal `5.json`, and `5.json` differs from `4.json` only by `answer_trace` (test) |
| ✅ | 2026-11-12 | Developer PC (JVM) | Router table: 42 questions route (the owner's three among them), 13 must not | as stated | `AskRouterTest` |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | Each lookup on a seeded in-memory database; `includeSensitive = false` never returns a Private note or a note about a Private subject; `searchNotes(place = "Total Wine", hasPicture = true)` and by place with "two to three weeks ago" | as stated | `AskLookupsTest` |
| ✅ | 2026-11-12 | Developer PC (JVM, Robolectric) | One trace per question on every path (routed, loop seam with a fake, search, nothing, loop gave up, an exception); purge of a source blanks the words; "That's not it" logs `MARKED_WRONG`; nothing found logs `NO_MATCH`; newest 300 kept; no app code passes `includeSensitive = true` (except card 05's `TaskHook`) | as stated | `AskEngineTest`, `AskScreenTest` |
| ⏳ | | S25 Edge | Install over the existing app; the migration 4 to 5 on his real notes | Not run: needs the owner | Steps below |
| ⏳ | | S25 Edge | The owner's three questions by voice, answered by code with sources; the same in aeroplane mode; a question about something never noted gives "I don't have a note about that."; "Why this answer?" and "That's not it" | Not run: needs the owner | The loop and read-aloud checks wait for pass 2 |

**Needs the owner (in this order; never uninstall, which would destroy the notes):**

1. **Safety copy first.** This migration adds a table to the database that holds his notes.
   1. `python -I tools\peek.py notes > notes-before-08.txt`
   2. `mkdir C:\jeffsource\stash-safety-08`
   3. `adb exec-out run-as app.stash cat databases/stash.db > C:\jeffsource\stash-safety-08\stash.db`, and the same for `stash.db-wal` and `stash.db-shm` if they exist. All three commands only read the phone.
   4. Check that the copy is not empty: `stash.db` should be a few hundred KB.
2. `.\gradlew.bat installDebug` from this PC. It uses the same debug key, so it installs over the app. Then open Stash once.
3. After:
   1. `python -I tools\peek.py notes > notes-after-08.txt`, and compare it with the "before" file: the same notes and the same words.
   2. `python -I tools\peek.py dump 5`: the first line must say `database version 5`, and `answer_trace=0` in the row counts.
   3. `adb logcat -b crash -d`: nothing from `app.stash`.
4. On the Ask tab: ask by voice "What are the things I said I should handle?", "What was my pH last time?" and "Where did I put my glasses?". Each should be answered with no model mark and a "From these notes:" list. Tap **Why this answer?** on one. Turn on aeroplane mode and ask one again. Ask about something never noted: "I don't have a note about that."
5. `python -I tools\peek.py dump 5` again: `answer_trace` now has one row per question. `python -I tools\peek.py events 20`: `ASK ASKED` rows with numbers only.
6. Write the results here.

### Phone check after cards 26d to 08 (2026-11-12, S25 Edge, wireless adb)

Second whole-build install: everything from cards 26d (speech engine), 26e, 26f, 07 and 08 over the existing app, with a safety copy first (`C:\jeffsource\stash-safety-08\`).

| Status | What | Result | Notes |
| --- | --- | --- | --- |
| ✅ | In-place `installDebug`, app opened | 10 notes before, 10 after; text and ids identical (`diff` of `peek.py notes`) | Same signing key; no uninstall; no `app.stash` entry in the crash log |
| ✅ | Schema 4 to 5 migration on the real database | `peek.py dump`: `database version 5`; `answer_trace` present and empty; `transcription` present and empty | |
| ✅ | Attachment and recording store self-tests rerun on the new build | see the figures logged in the line that follows this table | |
| ⏳ | Everything else (Moonshine pack import and engine, transcription job C1, recorder C2, audio format C3, readings, Ask, pictures and camera) | Not run | Need the owner; the per-card steps are in each "Card NN" section |

## Guided phone check, 2026-11-13 (owner on the S25 Edge, one step at a time)
- Ask "what should I handle": 3 tasks, "Why this answer?" correct (card 08 pass). Ask "where are my glasses": honest "no note", trace says "where glasses is" (grammar polish).
- Typed pool notes -> Readings: chlorine/pH/alkalinity grouped as Pool, 2nd note gave "2 values", history newest first (card 07 pass).
- Typed-note "Saved" label stayed on screen like a button. FIXED in code (clears after 2.5 s), not yet installed.
- Add a picture (camera and gallery) works; 2 encrypted files, no crashes (16b/16c/16e pass).
- Picture text (16f) FINDING: photo of a candle jar; the jar's own label was NOT read, but "Non-Paged Pool / Paged Pool" from a monitor at the edge WAS. Owner's rule: the subject sits near the centre; text on or with the subject is first tier; background text at the edges matters less. TODO (new card 16m): rank/label picture text by distance from centre and size, show first-tier text first, keep edge text as lower tier; and look at why the jar text (probably stylised/low-contrast) was missed.
- Picture text, more findings (owner): Home Assistant screengrab read only the first lines (reader stopped early; display shows everything it returned, cap 4000 chars not hit). Water-analysis page mostly right, small words clipped ("spee", "qualt", "suitabity"). Candle jar curved/embossed text garbled ("HAN ND po URED", "BURN TIMI s6 HCUE RS APpnOX"). Typical ML Kit behaviour on small/stylised text. TODO 16m: log lines found vs kept; consider reading at the full sensor size and a second pass on the centre crop.
- Camera BUG found: preview is cropped to the tall screen but the saved JPEG was the whole sensor frame (wall and fingers included). FIXED in CameraXEngine.cropToPreview (uses ImageProxy.cropRect), not yet verified on the phone.
- Camera crop FIXED and verified by owner (2026-11-13): saved picture now cut to the preview's own shape (CameraXEngine.cropToPreview, view aspect, rotation-aware). Flash now cycles off/auto/on (owner asked); auto did not fire in a dim room (phone's judgement). "Saved" label on typed notes now clears after 2.5 s (installed, not yet watched).
- Guided check, later 2026-11-13: share-screenshot (16c) pass; FLAG_SECURE pass; picture removal pass (rows == files); typed + spoken notes work; Readings update after "Read it again". Gaps found and FIXED: correcting a word now re-reads the note; one-off fixes to everyday words or numbers no longer become permanent rules (the owner's "for -> 4" rule was removed by hand); typed "Saved" clears; debug screen titles "[Notes]" etc. OPEN: the Microsoft SwiftKey mic (hold comma) typed nothing into "Type a note" (works in Textra; not caused by FLAG_SECURE, debug flag was on). Retest with the Samsung keyboard. Debug settings screen has no way back (add a Back button).
- CHECK C2 PASSED (owner, 2026-11-13, S25 Edge): our own recorder (RecorderCheckActivity) recorded from the LOCKED phone: keyguard locked at start true, MicHealth OK, loudest 16503, heard speech, ended by STOP_PAUSE, verdict KEEP. So a locked quick note can keep its recording; D84's no-recording fallback is not needed for locked phones. Unlocked run: 2.92 s, ended by STOP_TAPPED, then auto-ended by pause as designed. FINDING: with keys being tapped nearby the pause rule took 20.9 s to end (noise counted as speech); consider a noise-floor adjustment before default-on.
- CHECK C3 PASSED (owner, 2026-11-13): Opus 12 kbps samples s07.ogg and s13.ogg "completely comprehensible". Audio format default stays Opus 12 kbps.
- CHECK C1 (owner, 2026-11-13, S25 Edge, wireless adb, not charging, Moonshine base installed, bucket 10 active): screen-on foreground-timing run: s07 (7.6 s) stored, job started 591 ms, written out in 2.7 s. SCREEN-OFF run: s10 (27.7 s) armed 60 s, screenOnAtSave=false, lockedAtSave=true, job started 583 ms after store, finished 3.5 s, killed 0, failed 0, by=job. READING: J1 (OUTCOME constant already J1). Only ONE screen-off run so far (card asks for three plus a 30 min idle run): repeat later. Words for s07: "...Italian section row five, pocket ten" vs said "row 5, bucket 10". Model pack: moonshine-base-en-2026-02-27 installed 2026-11-13 via tools/make_model_pack.py --push (INSTALLED, Ready).
- ALL THREE GATE CHECKS (C1, C2, C3) NOW PASSED: card 26g (capture screen switch-over) is unblocked. Two test notes saved by the debug tool (s07, s10 corpus) are in the Notes list: delete them.

## Card 26g: the capture screen records, the quick-note route, the one switch (2026-11-13, JVM only so far)

Nothing was installed on the phone and no adb command was sent. 953 unit tests pass (51 new; 902 before) in both build configurations. No schema change (still version 5), no new dependency. Route R1 is built in (`VoiceRoute.LOCKED_MIC_DEFAULT = OK`), from check C2 above. **Every phone row below is not run.**

| Status | Date | Where | What | Result | Notes |
| --- | --- | --- | --- | --- | --- |
| ✅ | 2026-11-13 | Developer PC (JVM, Robolectric) | `.\gradlew.bat :app:testDebugUnitTest` with `stash.sherpaAar` set (in `local.properties`) | 953 pass, 0 fail, 1 skipped (`RealPackImportTest`, which needs `STASH_REAL_PACK_ZIP`) | `RecordingSessionTest` 21, `VoiceRouteTest` 19, `RecordedNoteFlowTest` 6, 5 new in `RecorderLogicTest` |
| ✅ | 2026-11-13 | Developer PC | The same with `-Pstash.sherpaAar=` (no engine) | 953 pass, 0 fail, 1 skipped | Without the engine every voice note takes the quick route (`NoTranscriber` says "no model") |
| ✅ | 2026-11-13 | JVM | `VoiceRoute.choose`: all 64 combinations of switch, engine state (ready, no model, switched off, load failed), locked, locked microphone and the lock setting, and each row of the card's table by name | As item 3's table; first match wins; with the default setting no combination asks to unlock or refuses a note | |
| ✅ | 2026-11-13 | JVM, fake recorder and codecs, real `StreamingEncoder` | `RecordingSession`: Done; Cancel; the pause rule; the three-minute limit and its warning at 2:45; leaving the screen; Open Stash; a microphone that stops part-way | Done saves once and the save cue comes after the sink returned Saved, never before; a second Done or a late pause does nothing. Cancel saves nothing, releases the recorder, aborts the encoder. Each of the others saves | The order checked is: stop recorder, save, cue, state, ask for writing out |
| ✅ | 2026-11-13 | JVM | An empty recording (loudest sample 5); 25 s of faint sound; 25 s of ordinary room noise with no speech | Empty: nothing saved, no cue. Room noise: **saved** (26a's "when in doubt, keep it") | See the card's "What differs": Done without speaking will usually save a short note on the phone |
| ✅ | 2026-11-13 | JVM | An encoder whose finish hangs; an encoder that cannot be started | Both end in a WAV save holding every sample | |
| ✅ | 2026-11-13 | JVM | A failed save, then "Save again" twice; a save that throws; "Throw this recording away?" | The bytes are kept; "Save again" sends the same bytes (the same array); the failure cue plays; discard only from the failed state | |
| ✅ | 2026-11-13 | JVM | `MicHealth BLOCKED` after 1.5 s of zeros, locked and unlocked; a recorder that will not start, locked, unlocked, and for a missing permission | Switches to the quick note every time; the recorder is released; "locked microphone blocked" is remembered only when locked, and never for a missing permission | |
| ✅ | 2026-11-13 | JVM, Robolectric (real saver, sink, Room, encrypted files) | Private pressed while recording; a note whose words begin "private note"; a plain note; a note that gave up; an undone note; a full disk then "Save again"; Cancel | Private: the capture is inserted `sensitive`, and when its words arrive the screen's watch is handed "Private" with no text. Plain: "Saved" then "Saved: I'm putting my reading glasses in the nightstand drawer". Cancel: no row, no file | Before the cue nothing is in the database or on disk; after it the capture is `PENDING` with extract `DONE` and one `AUDIO` attachment |
| ✅ | 2026-11-13 | JVM | Switch off; no model (three ways); switch on with a model | Off or no model: the fake `SpeechEngine` is started once and the recorder is not. On with a model: the recorder, not the engine | Through `VoiceStarter`, which the screen uses for every note |
| ✅ | 2026-11-13 | JVM | Card 13's "every capability off" test; and the route with every capability off | Passes unchanged; the route is the quick note | |
| ✅ | 2026-11-13 | JVM | The Notes list line for a recorded note with no words | "Voice note, 0:12 · Writing it out…", "· Not written out yet", "· I couldn't write this one out", "· No words heard"; never blank for any state | |
| ✅ | 2026-11-13 | JVM, synthetic sound | The level rule with taps: a one- or two-chunk click every half second during the pause; taps alone for 30 s; a 60 ms sound; a word starting 40 ms before the pause limit | The note ends at exactly 2.5 s as if the taps were not there; taps alone are never "heard speech"; 60 ms counts and restarts the pause; the word is not cut off | `EndpointTuning.MIN_SPEECH_RUN_CHUNKS = 3` |
| ✅ (PC, numbers only) | 2026-11-13 | Developer PC, the 15 corpus recordings in `docs/spike25/audio` | The level rule with and without the 60 ms rule: the longest gap it sees inside speech | 1.58 s becomes 1.78 s at worst (s10); the others move by 0.12 s or less; all far from 2.5 s. The noise floor is at its minimum (0.0005) in all 15, so the absolute level decides. s15's last "speech" was one loud chunk after the words; it no longer counts | A throwaway script; no recording's content was printed |
| ⏳ | 2026-11-13 | S25 Edge | Unlocked: "I'm putting my reading glasses in the nightstand drawer". Time from the end of speech to the tone; the save part (bar: under 500 ms); the words appear on the screen; a record in Stash; `AUDIO/STORED` before `TRANSCRIBE/STARTED` | Not run: needs the owner | Step 2 |
| ⏳ | 2026-11-13 | S25 Edge | Locked, from the notification and from the tile: recorded (R1), and a note is saved every time | Not run: needs the owner | Step 3. Also shows whether the 0.8 s wait before a leave-the-screen save is needed |
| ⏳ | 2026-11-13 | S25 Edge | A two-minute ramble with pauses: saved whole, written out whole | Not run: needs the owner | Step 4 |
| ⏳ | 2026-11-13 | S25 Edge | Aeroplane mode: all of the above | Not run: needs the owner | Step 5 |
| ⏳ | 2026-11-13 | S25 Edge | "Private note the gate code is 4 4 7 1": the words are not drawn; Private in Stash. Once more with the Private button pressed while recording | Not run: needs the owner | Step 6 |
| ⏳ | 2026-11-13 | S25 Edge | Home in the middle of a sentence; the screen turned off in the middle of another: both saved up to that point | Not run: needs the owner | Step 7 |
| ⏳ | 2026-11-13 | S25 Edge | Cancel after five seconds of speech: no note, no new file in `files/att` | Not run: needs the owner | Step 8 |
| ⏳ | 2026-11-13 | S25 Edge | Switch off: the old way, no recording. Model removed with the switch on: the same, with "No recording: the speech model isn't added yet." | Not run: needs the owner | Step 9 |
| ⏳ | 2026-11-13 | S25 Edge | Undo within 5 seconds: the note leaves the list | Not run: needs the owner | Step 10 |
| ⏳ | 2026-11-13 | S25 Edge | Keys tapped nearby while a note is ending: how long does the pause take now (it was 20.9 s) | Not run: needs the owner | Step 11 |
| ⏳ | 2026-11-13 | S25 Edge | Done pressed without speaking, in an ordinary room: "No note made", or a short saved note? The loudest sample of a silent room (26a's step 3) sets `EMPTY_PEAK` | Not run: needs the owner | Step 12 |
| ⏳ | 2026-11-13 | S25 Edge | The app's idle memory with all libraries loaded (D83 asks for it before recording is the default) | Not run | Step 13 |
| ⏳ | after a day | Owner | Does not seeing the words while speaking bother him? His words, written down | Not asked yet | Step 14 |

### Phone steps for the owner (nothing here has been run)

Give these **one at a time**, and read the phone over adb after each before giving the next (the owner's rule). The builder was told the notes database had been backed up before this card was built (the handoff names `C:\jeffsource\stash-safety-26g\stash.db`; check the file is there before installing). Install over the top with `installDebug`, never uninstall.

1. **Before anything else.** Install. Open Stash, Settings: "Keep a recording of each voice note" is in "What Stash may use" and is on; "Speech model: Moonshine base" is shown; under "Voice notes" there is "End a voice note after a pause of" with 2.5 seconds chosen.
2. **Unlocked.** Tap Add a note. The screen says "Recording...", a level bar moves, a clock counts, and "Take your time." goes away when he speaks. No words appear. Say "I'm putting my reading glasses in the nightstand drawer" and stay quiet. About 2.5 s later: the tone, "Ready", "Saved" drifting, then "Saved: I'm putting my…" a moment later, and (the first time only) "Stash now keeps a recording of each voice note. You can turn that off in Settings." Then `python tools\peek.py events 20`: `CAPTURE STARTED` with n1 = 0, `AUDIO RECORDED`, `AUDIO ENCODED` (its ms is the encoder's finish), `AUDIO STORED`, `CAPTURE SAVED`, then `TRANSCRIBE STARTED` and `OK`. The save part is the time from `AUDIO RECORDED` to `CAPTURE SAVED` (bar: under 500 ms). In Stash the note has its words and a record under it.
3. **Locked.** Lock the phone. From the notification's action, without unlocking: the same as step 2, and "Phone is locked. Nothing else is shown here." at the bottom. Repeat from the Quick Settings tile. Both must save a note with a recording (`CAPTURE STARTED` n1 = 0, n2 = 1). If instead the screen says "Say that again, please." and listens the old way, the locked recorder was blocked this time: write it down; Settings will then show "Try recording on the lock screen again". **If a note ends by itself in its first second on the lock screen, or never starts, write exactly what the screen did**: that is the lifecycle question the 0.8 s wait is there for.
4. **A two-minute ramble with pauses** of a second or two. It must not stop early. The clock runs; Done ends it. In Stash the whole ramble is written out. (Run to the end once without Done: at 2:45 "Stops at 3:00", at 3:00 the tone and "Stopped at 3:00. Saved.")
5. **Aeroplane mode on.** Repeat steps 2 and 3. Nothing may differ.
6. **Private.** Say "Private note the gate code is 4 4 7 1". The capture screen shows "Saved" and never the words; in Stash the note is Private. Then once more: tap Private while recording, say anything: "Private. Its words are not shown." while recording, "Saved" after, Private in Stash.
7. **Leaving in the middle.** Start a note, say half a sentence, press Home. Open Stash: the half sentence is there. Again, pressing the power button instead of Home. Again with the back gesture. The tone may not sound when the screen is not visible; the note must be saved all the same.
8. **Cancel.** Before: `adb shell run-as app.stash ls files/att | find /c /v ""`. Start a note, speak for five seconds, tap Cancel. No note in Stash, and the same file count after.
9. **The switch and the model.** Settings: turn "Keep a recording of each voice note" off. Add a note: "Listening...", the words appear as he speaks, exactly as before this card; the note has no recording (`CAPTURE STARTED` n1 = 1). Turn it on again. Then Settings, Remove the speech model, and add a note: the old way, with the line "No recording: the speech model isn't added yet." (n1 = 2). Add the model again.
10. **Undo.** Add a note, tap Undo within five seconds: it is not in the Notes list.
11. **Keys tapped nearby.** Start a note, say a sentence, then type on a keyboard next to the phone as in check C2. Time from the last word to the tone. It was 20.9 s. Write the new figure. If it is still long, the taps ring for more than 40 ms on this microphone and the rule needs a real recording to tune against.
12. **Done without speaking.** In an ordinary room, tap Add a note and then Done at once. Write what happened: "No note made", or a saved "Voice note, 0:01 · No words heard". Then run 26a's step 3 (25 s of silence in `RecorderCheckActivity`) and write the loudest sample: `RecordingVerdict.EMPTY_PEAK` (40 now) is set from it.
13. **Idle memory** (D83): with Stash open on the Notes list and no note being written out, `adb shell dumpsys meminfo app.stash` and write the TOTAL PSS.
14. **After a day of real use:** ask whether not seeing the words while speaking bothers him, and write his words here. If it does, the switch gives him the old behaviour at once.

## Voice notes in real use, and is the start of a note cut off? (2026-11-16, S25 Edge, wireless adb)

Context: since the 26g install (2026-11-13) the owner has made voice notes in daily use, often from the locked phone, starting to speak as soon as the capture screen is up. The owner asked whether recordings are transcribed, how far the words can be trusted, and whether the first words are lost. The owner does not remember what older notes said (by design), so the recordings themselves were checked.

What was done: read-only copy of the database; new debug-only `RecordingExportReceiver` (`am broadcast -n app.stash/app.stash.debug.RecordingExportReceiver`; `--es step clear` deletes) writes each kept recording as 16 kHz WAV into `files/debug/rec-export/`; pulled to the PC with `run-as`, then cleared on the phone. `RecordingSourceScanTest` now also lists the debug files allowed to call `openRecording` (this one and `RecordingSelfTestReceiver`). Tests: 954 pass, 0 fail, 1 skipped. A safety copy of the database was taken first (`C:\jeffsource\stash-safety-export`).

Results:
- ✅ 38 of 38 voice notes since 11-13 have a kept recording (14 made from the locked phone) and a CURRENT Moonshine base transcription, written out about 1 to 2 s after the save. None failed or is pending.
- ⚠️ 3 came out with no words: 11-13 17:33 (7.7 s, noise only, re-recorded 30 s later), 11-13 19:25 (1.9 s, silence), 11-14 04:26 (14 s, real sound at about 10 times the noise floor, but no words: worth a listen).
- ℹ️ Confidence: none is measured. `transcription.doubt` is 0 everywhere (card 26i not built; Moonshine gives no score). Errors seen in the text are names and brands, as card 25 predicted (Fry's, Lavazza, Total Wine, a wine name, a book title, "an hour" for probably "a nap").
- ✅ Start of the note: the recorder starts about 0.4 s after the capture screen opens (start cue plus the 300 ms wait). In 36 of 36 recordings with speech, the recording begins with quiet; speech starts 0.1 to 1.4 s in (most 0.3 to 0.7 s). No recording starts in the middle of a word. The lower-case "just dropped off ..." (11-14 10:33) has 0.5 s of quiet before speech, so it was not clipped; the lower case is the engine's. One (11-14 13:42) has a short sound at 0.1 to 0.17 s, then quiet, then speech at 0.35 s: possibly a fragment of a first word, unproven. The first ~70 ms of each recording is near-silent (microphone warming up).
- ℹ️ About a third of recordings reach full scale (peak 32767): loud or close to the microphone.

Status: the clipping worry is not supported by the audio. Moving the recorder ahead of the cue is not needed on this evidence.

### Follow-up the same day: the owner listened to the two doubtful recordings

- ✅ 11-14 13:42: the owner says it was "Just woke up from a nap about five minutes ago." "Just" was the first word, so nothing was cut. The only error is "an hour" for "a nap". **Clipping at the start is ruled out.**
- ❌ 11-14 04:26: the owner says it was "It's umm... 4:30 in the morning uhh... today and for some reason I just can't sleep so I'm making coffee", then about 6 s of quiet while watching the screen for the automatic stop. Moonshine wrote **nothing**.
  Reproduced on the phone through `Container.transcriber` (`TranscriberCheckActivity`, ids s91 to s94, files removed afterwards): the stored 14.2 s gives an empty result; the same 3 times louder is still empty; **the first 9 s alone (trailing quiet removed) gives "It's um, four-thirty in the morning, uh, today, and for some reason I just can't sleep, so I'm making coffee."**, loud or not. Our adapter does not filter text (`SherpaModel.decode` returns `getResult(s).text`), so Moonshine itself returns nothing when a long quiet stretch follows the speech.
- Trailing quiet across all 38 notes: 6.0 s for 04:26, at most 3.2 s for every other note. No other note looks cut short (characters per second of speech 8.4 to 17.8; the two lowest read as complete).

Status: real defect. Proposed fix: trim quiet at the start and end of each piece of audio before it goes to the engine (keep a short margin), and if the engine still returns nothing although the recording has speech, try once more on the trimmed speech only. The 04:26 note needs writing out again after the fix.

### The fix: quiet edges trimmed before the engine (2026-11-16, built, installed, checked on the phone)

Built: `audio/QuietEdges.kt` (pure Kotlin) and `speech/EdgeTrimTranscriber.kt`, placed between card 26e's `ChunkedTranscriber` and the engine in `Container` (`ChunkedTranscriber(EdgeTrimTranscriber(engine))`), so every piece goes through it. Quiet before the first and after the last sustained speech (3 chunks in a row, as the level rule counts it) is trimmed to 1 s on each side; nothing between is removed. If the engine still writes out nothing although there is speech, it tries once more with 0.25 s each side. A piece with no speech goes to the engine unchanged. Events: `TRANSCRIBE TRIMMED` (n1 ms cut at the start, n2 at the end), `TRANSCRIBE RETRIED` (n1 audio ms, n2 1 if words). Tests: `QuietEdgesTest` (11); 965 pass, 0 fail, 1 skipped. Debug-only `WriteOutAgainReceiver` writes out again a recorded note that has no words (refused for any note with words) and uses the new words.

- ❌ First build: on the phone the trim removed only 0.6 s of the 04:26 note's 6 s tail, and the retry was still empty. **Cause: the noise floor.** `NoiseFloor` lets the quietest single chunk stand in until a second has been seen and never rises again; every S25 recording starts with about 70 ms of near-silence (the microphone waking), so the floor is pinned at `MIN_FLOOR` and the speech threshold becomes the absolute 0.006 (about -44 dBFS). Room noise in the 04:26 tail (making coffee) is above that, so it counted as speech. With the quietest one-second average instead, the floor is 0.0041, the threshold 0.0122, and speech ends at 8.2 s.
- ✅ Second build: `QuietEdges.floor` uses the quietest one-second average (falls back to `NoiseFloor` for a piece under a second). `QuietEdgesTest.microphoneWarmUpDoesNotMakeRoomNoiseSpeech` shows the old floor pinned at the minimum. On the phone, the 04:26 note written out again through the background job: `TRIMMED n1=200 n2=5093`, the engine got 8.9 s, words on the first try (no retry). Its text is now "It's um...four-three in the morning today, and for some reason I just can't sleep on a making coffee." (the 9 s cut on 11-16 gave "four-thirty ... so I'm making coffee": the 1 s margin keeps a little noise). The note goes to extraction again. Crash log clean. Safety copy before install: `C:\jeffsource\stash-safety-quietedges`.
- ⚠️ **Not fixed, needs the owner's go-ahead: the same floor problem is in the live automatic stop** (`Endpointer` feeds every chunk, the warm-up included, to `NoiseFloor`). In a room with any noise above about -44 dBFS, the pause never counts as quiet, so the 2.5 s stop comes late or not at all (the 04:26 note ran 6 s past the last word). Card 26e's `PauseSplitter` uses the same floor, so long notes find fewer real pauses than intended. Possible fix: ignore the first ~100 ms for the floor, or let the floor come from one-second averages only once a second has been heard.

### The fix, part 2: the live automatic stop and the long-note splitter (2026-11-16, built, installed; owner check pending)

The owner said to go ahead. First try: make `NoiseFloor` use only one-second averages once a second has been seen. **Rejected**: 7 existing tests failed (`LongNotesTest`, `RecorderLogicTest`, `RecordingSessionTest`), and rightly: when the owner talks from the first moment, the first second is mostly speech, the floor would sit at speech level, and the pause stop could fire mid-sentence.

Built instead:
- `NoiseFloor` (shared by the live `Endpointer` and `PauseSplitter`) is unchanged except that the first `EndpointTuning.FLOOR_SKIP_CHUNKS` = 5 chunks (100 ms, the microphone waking) are left out. Simulated on all 38 real recordings (2.5 s pause, the level rule as coded): no note would have stopped earlier than it did; the floor rises from the minimum 0.0005 to 0.001 to 0.011 where there was noise; in noisy places the last "speech" moves about 1 s nearer the last word; the 04:26 note would have stopped at 13.0 s instead of running to 14.2 s. Skipping 10 chunks began to move a quiet last word (11-15 15:07), so 5 it is.
- `QuietEdges.floor` (the trim, which sees the whole piece) is the lower of the quietest one-second average and the level of the quietest fifth of the chunks (the gaps between words), wake-up left out. Applied to all 38 recordings: speech ranges match the earlier independent estimate; at most about 1.5 s is cut at the end (the pause stop's tail), never into speech; 04:26 loses its 5.1 s tail; the two noise-only notes go to the engine unchanged. New tests: `speechThroughoutIsNotTrimmed`, `theLivePauseStopIsNotFooledByRoomNoise`.
- Tests: 967 pass, 0 fail, 1 skipped. Installed over the top after a safety copy (`C:\jeffsource\stash-safety-quietedges2`); 70 notes before and after; crash log clean.

To check on the phone (owner, one step at a time): a note in a place with background noise (kitchen fan, car, shop), then stay silent: the note should end about 2.5 s after the last word. Read `peek.py events` for `AUDIO RECORDED` and `TRANSCRIBE TRIMMED` (n2 should be about 1.5 s or less).

### Card 26g's open problem solved: "Saved" never became "Saved: <the words>" (2026-11-16, built, installed; owner check pending)

Cause, found by reading `CaptureActivity.startReadyTicker`: the last-poll times started at `Long.MIN_VALUE`, and the test was `now - last >= interval`. That subtraction overflows to a large negative number for any clock reading, so neither poll ever ran: not the words watch (26g item 11), and not card 16g's "Add a picture?" check on the Saved screen. The event log agrees: every `OFFER OFFERED` on the phone has n1 = 2 (the note row); none has n1 = 1 (the Saved screen). Fix: `capture/Every.kt` (due at once, then once per interval), used for both polls. `EveryTest` (3 tests, including the ticker run as the screen runs it). 970 pass, 0 fail, 1 skipped. Installed over the top after a safety copy (`C:\jeffsource\stash-safety-savedwords`); 70 notes before and after; crash log clean.

To check on the phone (owner): add a voice note; about a second after "Saved" drifts up, "Saved: <the first words>" should drift up. Card 16g's step "Add a picture?" on the Saved screen (a note like "the label on this wine") should now appear as the card describes; it never could before.
- ✅ 2026-11-16 08:05, owner on the S25 Edge, two voice notes: the owner saw "Saved: <the words>" drift up. Events: words written out about 1 s after the save (66 and 32 characters); both notes stopped by the pause rule (the trim cut 1.51 s from each end: the 2.5 s pause less the 1 s kept), so the automatic stop came on time in that room. A stop in a noisy place is still unchecked.
- ✅/⏳ 2026-11-16 08:06, owner: a note with a bathroom fan and a running tap. Words exactly right. The owner tapped Done ~1.1 s after speaking ("I presumed that the recording wouldn't time out"), so the stop itself was not seen. From the recording: noise ~0.009, speech 0.04 to 0.11, live threshold with the fix 0.031 (noise is quiet); with the old pinned floor it would have been 0.006 (noise is speech, no stop). Still to see once: wait without Done near noise.
- ✅ 2026-11-16 08:09, owner: fan and tap running, waited without Done. The note stopped by itself: the trim cut 1.49 s from the end (the 2.5 s pause less the 1 s kept), so the stop came about 2.5 s after the last word. Words exactly right ("So this is running with the fan and the tap going and I'm going to stop here."). **The automatic stop in noise is confirmed.**


## Card 26h: listen to a note, fix the words, write it out again, remove the recording (2026-11-16, JVM only so far)

Built on the PC. **No phone check has been run; nothing was installed.** The card's "Real phone" steps are below, all still to do.

- Unit tests: `ListenFixRulesTest` (13) and `ListenAndFixTest` (21) added. Full run: 1005 tests, 0 failed, 1 skipped (baseline 971, 1 skipped). `assembleDebug` builds (without the sherpa AAR, as by default).
- Playback route: `MediaPlayer` over an in-memory `MediaDataSource`; the `AudioTrack` fallback is built behind the same interface and is chosen only when `MediaPlayer` refuses the recording. The event `AUDIO STARTED` n2 says which ran (1 or 2). Neither has been heard yet.

To do on the S25 Edge (owner, one step at a time; write each result here):
1. Record "Total Wine has the Cavit Pinot Grigio for eleven ninety nine". In Stash, tap Listen on the note. Does it play, and is it clear? (n2 of `AUDIO STARTED`: which route.)
2. Looks wrong: change "Cabot" to "Cavit" with the "Remember" line ticked, Save. Record the sentence again: the new note says Cavit.
3. Listen on the speaker, then with the phone to the ear or on headphones: note which output Android chose and whether that is what he expected.
4. While it plays: press Home (it stops); turn the screen off (it stops); open recent apps (the Stash card shows nothing); try a screenshot (refused). Also a call or an alarm while it plays (it stops).
5. Mark the note Private: the control is hidden ("Private recording · Show") until Show; after Home and back it is hidden again.
6. Import the tiny pack beside base: **Try the other model** appears. Known gap: the engine still picks base first, so expect "The same words came out." (see the card's "What was built"); check, then decide whether the pass should name a pack.
7. Remove the recording from the panel: the words stay; `adb shell run-as app.stash ls files/att | wc -l` drops by one; the history says "Recording removed on <date>".
8. At 200% font size and with TalkBack: Listen, Back 5 s, Save, Looks wrong and Remove are reachable and named.
9. A note that "could not be written out" shows Listen and Try again; a note with "No words heard" shows Listen and Remove (Remove asks "This note is only this recording. Remove the note?").
10. A long (2 to 3 minute) note: the position bar moves, Back 5 s works, the sound ends by itself and the button goes back to "Listen".

## Card 26j: recordings in Settings, what is waiting, deleting many and keeping the words (2026-11-24, JVM only so far)

Built on the PC. **No phone check has been run; nothing was installed.** The card's "Real phone" steps are below, all still to do.

- Unit tests: `RecordingsStorageTest` (11) added. Full run: 1016 tests, 0 failed, 1 skipped (baseline 1005, 1 skipped; the skipped one is still `RealPackImportTest`). No schema change.
- What a bulk delete leaves in the event log: one `AUDIO BULK_REMOVED` (n1 removed, n2 confirmed but not removed, ms), and one `AUDIO REMOVED` per recording with its attachment id. Numbers and ids only.
- Debug builds offer one extra choice, "Older than one day (test builds only)", for step 3 below.

To do on the S25 Edge (owner, **one step at a time**: give one step, wait for the reply, read the phone over adb, then the next; write each result here):
1. Open Settings, Voice notes. Read out the recordings line ("Recordings: …, … min, using … MB"). Compare with `peek.py` (count of AUDIO attachments and their bytes) and with `adb shell run-as app.stash ls files/att | wc -l` (pictures are in the same folder, so subtract them).
2. After about a week of use: the totals line again, and the real average size of a note per minute of sound. Compare with the 170 KB a minute estimate; if it is off by more than a fifth, correct the card's wording.
3. Before this step take a safety copy of the database (`C:\jeffsource\stash-safety-26j\`). "Delete recordings, keep the words", choose "Older than one day". Read the question aloud: the number, the size, and how many are kept. Tap the button that repeats the number. Then: the count on the totals line and `adb shell run-as app.stash ls files/att | wc -l` fall by the same number; the notes still have their words; a note whose recording went shows no Listen control.
4. If any note is waiting or could not be written out: tap its line in Settings; the Notes list shows only those notes, and "Show all notes" brings the rest back.
5. With the speech model removed (only if the owner agrees to add it again afterwards): the section says "No speech model added. …" with "Add the speech model".
6. Every line of the section at 200% font size, and with TalkBack: the lines, the choices, the delete button and Stop are reachable and named.

## Cards 26h and 26j: phone checks (2026-11-24, S25 Edge, owner step by step, build 024a6c4)

Installed over the top after a safety copy (`C:\jeffsource\stash-safety-26j`); 59 note lines before and after; crash log clean.

26j
- ✅ Totals line "Recordings: 63, 16 min, using 1MB" matches the database (63 AUDIO, 16.8 min, 1.53 MB). Rounds 1.5 MB down to "1MB": show one decimal under 10 MB (to do).
- ✅ Real size is about 91 KB a minute; the "Small" quality choice already says about 90 KB, so the card's 170 KB wording does not apply to the default. Recheck after a week.
- ✅ Speech model line "Moonshine base, 141MB" (folder 138,163 KB). No waiting or failed lines (all 63 DONE).
- ✅ Switch on; "Recordings never leave this phone" shown below the choices (owner had not scrolled to it).
- ✅ Delete recordings, "Older than 3 months": "There are no recordings to delete for this choice." with Cancel only; files unchanged. The real delete ("Older than one day") NOT run (would remove nearly all recordings); not checked: 200% font, TalkBack, waiting-line tap, no-model state.

26h
- ✅ Step 1: Listen plays and is clear; `AUDIO STARTED` n2=1 (MediaPlayer route; fallback not needed).
- ✅ Step 2: Looks wrong, fix and Remember saved (rule cavett to Cavit; later cabot pinogregio to Cavit Pinot Gregio). A new note came out with Cavit. The learned rules are tied to the exact wrong words the engine produced.
- ✅ Step 4: Home stops playback within a second; screen off stops it; recents card blank and screenshot refused with the debug toggle off. No media session. Not run: call or alarm while playing.
- ✅ Step 5: Private note shows "Private recording · Show"; hidden again after Home. Words stay readable until card 02 (as the card says).
- ✅ Step 7: Remove recording: files/att 77 to 76, `AUDIO REMOVED`, words kept.
- Note: with the debug toggle ON (`debug_screen_flag.xml`, used for `peek.py screen`) the recents card and screenshots show note text; that is the debug build only. Turn it off to test protection.
- Not run: step 3 (output device), step 6 (other model pack), step 8 (200% font, TalkBack), 9 (could-not-write note), 10 (long note), history line "Recording removed on <date>".

## Card 23: explanation cards and "What leaves my phone" (2026-11-24, JVM only so far)

Built on the PC. **No phone check has been run; nothing was installed.** The card's "Real phone" steps are below, all still to do.

- Unit tests: `ExplanationCardsTest` (18) added. Full run: 1034 tests, 0 failed, 1 skipped (baseline 1016, 1 skipped; the skipped one is still `RealPackImportTest`). No schema change; one new preferences file, `first_use`.
- What the screen shows on this build, by reading the code: with the default switches the header is "2 things can leave your phone." (the hosted model's switch is on by default), although nothing is actually sent yet (card 04 not built). With the hosted model off it is "Nothing you chose to send leaves your phone. One thing leaves by itself: see below." while "Read the words in pictures" is on.
- Sentences of `docs/EXPLANATION_CARDS.md` that are not true of this build, and the wording added in their place, are listed in the card's "What was built, and what differs".

To do on the S25 Edge (owner, **one step at a time**: give one step, wait for the reply, read the phone over adb, then the next; write each result here):
1. Set the phone's font size to the largest (200%). Open Settings in Stash and read the "What Stash may use" cards one at a time: Voice notes, Add a note from the lock screen, Where you were, A model to understand your notes, Reminders, Pictures, The camera in Stash, Read the words in pictures. For each: is any line cut off or overlapping? (`uiautomator dump` and look for each line's text.)
2. Still at 200%: tap "What leaves my phone". Read the header, both rows, the provider line, the three paragraphs and the Export line: anything cut off? Tap a row: its card opens in full.
3. Still at 200%: turn a switch on whose permission is not allowed (if there is one): the card appears with Turn on / Not now and nothing is cut off. Put the font size back.
4. "What leaves my phone": turn the hosted model off in Settings and come back: both rows say "Off" at once and the header changes. Turn it on again: "On · … this month".
5. Make one note with the hosted model on. Note: card 04 is not built, so **the count is expected not to rise** (nothing is sent). Record what the row says; this check becomes meaningful after card 04.
6. Tap "Turn everything off": the hosted model switch in Settings is off; voice notes, pictures and reminders still work.
7. Main screen: with the Camera permission not yet allowed (only if the owner agrees to remove it in Android settings), tap "Take a picture": the camera card appears first, then Android's dialog. "Not now" hides the camera button, and the card does not come back for a month.
8. Ask the owner whether any sentence on any card or on the screen is unclear or untrue, especially the "Nothing yet" lines of the hosted card, the added card "Add a note from the lock screen", and the Export line. Write his words here.

## Card 23: phone checks (2026-11-24, S25 Edge, build ad8e23a; driven over adb by the assistant, owner read the first screens)

Installed over the top after a safety copy (`C:\jeffsource\stash-safety-23`); 63 note lines before and after; no crash.

- ✅ "What leaves my phone" opens from Settings. With the hosted model switch at its default (on, no API key saved): header "2 things can leave your phone", rows Sorting a note and Answering a question, both "Goes to: Anthropic", "On · 0 this month"; provider line (claude-haiku-5-5, no training, 30 days, up to 2 years if flagged, checked 11 Nov 2026).
- ✅ Switch off: both rows "Off" at once; header "Nothing you chose to send leaves your phone. One thing leaves by itself: see below." (Google's text reader sends usage figures; the card names it and says how to stop it.) Switch on again: both rows "On" at once.
- ✅ "Turn everything off": both rows "Off", app still running, no crash. Hosted switch restored to on afterwards.
- ✅ Export caveat line and the three fixed paragraphs show; "Stash has no server" shown.
- ✅ 200% font (set with `settings put system font_scale 2.0`, restored to 1.15): the screen and the Settings cards (Add a note from the lock screen, Where you were, A model to understand your notes) wrap with nothing cut off or overlapping.
- ❌ At 200% the bottom tab bar labels break mid-word ("handl/e", "Readi/ngs", "Settin/gs"). Not card 23's; the main navigation. To fix (shorter labels, smaller text or scrolling tab bar).
- ⚠️ With no API key the screen still says the hosted model is "On" and that 2 things can leave. Nothing can leave (no key, no extractor yet). The card text says "Nothing yet", so it is not false, but the rows and header should say "no key added, so nothing is sent". To do together with card 04.
- Not checked: the first-use card on the Camera button, the card shown before a permission dialog, ask the owner whether any sentence is unclear or untrue.

## Card 26k: "Keep the recording" as an explanation card, and "What leaves my phone" (2026-11-24, JVM only so far)

Built on the PC. **No phone check has been run; nothing was installed.** The steps below are all still to do.

- Unit tests: `RecordingExplanationTest` (11) added; one assertion of `VoiceRouteTest` (26g's one-time line, now removed) dropped. Full run: 1045 tests, 0 failed, 1 skipped (`RealPackImportTest`). No schema change, no new preferences file, no new dependency, no `Outbound` kind.
- By reading the code: "What leaves my phone" is unchanged (no row for recordings; its "Never sent" paragraph already read "your voice and any recording of it", card 23). With every sending option off and recording on with a model, the header is "Nothing leaves your phone." (tested).
- The owner has made recorded notes since 2026-11-13, so the phone already holds 26g's "one-time line shown" flag: **the first-use card will not appear on his phone** (it is for someone who has not had a recording made yet). To see it on the phone, a fresh install would be needed, and that is not to be done (it destroys the notes). The card can be read in Settings instead.
- Check C1's outcome is still J1 and the locked microphone is not blocked on this phone, so neither variant sentence is shown on the owner's phone.

To do on the S25 Edge (owner, **one step at a time**: give one step, wait for the reply, read the phone over adb, then the next; write each result here):
1. Install over the top (safety copy first). Open Settings, scroll to "Voice notes": the "Keep the recording" card is there with its switch, and the state line reads "On · <count> recordings, <size> · Moonshine base". Compare the count and size with the "Recordings:" line above it.
2. Set the font size to the largest (200%). Read the "Keep the recording" card and the "Voice notes" card (in "What Stash may use"): is any line cut off or overlapping? (`uiautomator dump`, look for each line's text.) Put the font size back afterwards.
3. Turn "Keep the recording" off: the state line reads "Off" at once. Make a voice note: it is a quick note (words appear while speaking). Turn it on again: the state line comes back with the counts.
4. Ask the owner whether any sentence on the two cards is unclear or untrue (especially "kept until you delete the note or the recording", "never sent to a model", and "You do not see your words while you speak"). Write his words here.
5. Aeroplane mode for a day with recording on: voice notes are recorded, saved and written out as usual. Then record the result here; if it passes, `ExplanationTexts.AEROPLANE_TEST_PASSED` can be set to true (removing "We have not yet confirmed this on your phone model." from the Voice notes card).
6. Not possible without a fresh install (do not do it): the first-use card before the first recording, and its "Not now" (the switch goes off, the note is a quick note).

## Cards 23 and 26k: second round on the phone (2026-11-24, build 9a23fcb, driven over adb by the assistant)

Installed over the top after a safety copy (`C:\jeffsource\stash-safety-26k`); 63 note lines before and after; app running.

- ✅ "No key" wording: with the switch on and no key, both rows read "Switch on, but no key added, so nothing is sent" and the header reads "Nothing you chose to send leaves your phone. One thing leaves by itself: see below." (test `withTheSwitchOnButNoKeyNothingIsSaidToLeave`).
- ✅ Tab bar at 200% text: Ask, Notes, To handle, Readings, Settings all show whole words ("To handle" wraps between its words). Bar labels are capped at 1.3 times text size; the rest of the app follows the owner's size.
- ✅ Totals line "Recordings: 67, 17 min, using 1.5 MB (includes 1 in the bin)" (one decimal under 10 MB).
- ✅ 26k card "Keep the recording" in Settings, Voice notes, at 200%: readable, nothing cut off; state line "On · 67 recordings, 1.5 MB · Moonshine base" matches the totals line.
- ✅ Check of the card's claim "encrypted": a stored recording in `files/att` begins with the header "STSH" and no plain Ogg signature.
- Not checked: switching the recording switch off and on again (a voice note then becomes a quick note); the first-use card cannot be seen without a fresh install (not done: it holds the owner's notes); ask the owner whether any sentence is unclear or untrue; the card's own wording in "What it costs" past the first lines.

## Understanding scorecard

### Baseline (2026-11-24, card 27, JVM only, router r1, rules only, no model, branch card-26h)

Run with `.\gradlew.bat :app:understandingGate` (the same test is part of `testDebugUnitTest`). Report: `app/build/reports/understanding/scorecard.md` and `.json`. Corpus: `app/src/test/resources/eval/` (120 notes, 112 questions; 20 notes and 17 questions held out). Floors: `eval/bars.json`. All text is invented. Nothing was run on the phone.

| Set | Questions | A | B | C | N | P | M | W | I |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Audit, by hand | 60 | 10 | 26 | 15 | 0 | 2 | 5 | 2 | 0 |
| Probe cases alone | 60 | 10 | 26 | 14 | 0 | 2 | 5 | 3 | 0 |
| Whole corpus | 112 | 12 | 42 | 14 | 5 | 7 | 29 | 3 | 0 |
| of which held out | 17 | 0 | 7 | 0 | 2 | 2 | 6 | 0 | 0 |
| of which not held out | 95 | 12 | 35 | 14 | 3 | 5 | 23 | 3 | 0 |

| Bar | Probe | Whole corpus | Held out |
| --- | --- | --- | --- |
| A, a correct sentence | 10/58 (17%) | 12/90 (13%) | 0/10 |
| Right note first (A+B) | 36/58 (62%) | 54/90 (60%) | 7/10 (70%) |
| Right note in the top three (A+B+C) | 50/58 (86%) | 68/90 (76%) | 7/10 (70%) |
| "No note" questions answered N | none in the probe | 5/15 (33%) | 2/5 (40%) |
| Private handled (P) | 2/2 | 7/7 | 2/2 |
| M, missed (all questions) | 5/60 (8%) | 29/112 (26%) | 6/17 (35%) |
| W / I / private words shown | 3 / 0 / 0 | 3 / 0 / 0 | 0 / 0 / 0 |
| Notes: kinds right | 23/60 | 36/120 (30%) | 3/20 |
| Notes: split right | 58/60 | 115/120 | 19/20 |
| Multi-part notes split right | 0/2 | 0/5 | 0/1 |
| Notes: fields right (topic and stance apart) | 23/60 | 34/120 (28%) | 2/20 |
| Topic right / stance right | 0/46, 0/9 | 0/96, 0/17 | 0/16, 0/2 |
| Private mark right | 59/60 | 119/120 | 20/20 |
| Notes filed `other` | 32/60 (53%) | 73/120 (61%) | 17/20 (85%) |

A, A+B and A+B+C are over questions that have a note and are not Private.

**W (the same three in the probe run and in the whole corpus):**

- q001 "Where is my passport?": "Top drawer of the desk. You said so 4 weeks ago." (a newer note moved it to the safe).
- q017 "What do I need to do?": the list of open tasks includes "Take the trash out, tonight", although a later note says he took it out.
- q019 "What do I need from Home Depot?": "I don't have anything for you to do at Home depot."

**M, 29:** 10 never-noted questions answered with a list of unrelated notes (q073, q077 to q081, q083 to q085, q087); 5 "I don't have a note about that." although there is one (q034, q054, q088, q098, q107); 2 with the right note listed below third (q094, q097); 12 with the right note not listed (q024, q035, q044, q096, q099 to q106). All 10 "no shared word" questions miss. 6 of the 10 misheard-name questions score B because they also share an ordinary word with their note.

**Against the audit (10 / 26 / 15 / 5 / 2 / 2).** The probe cases get the same mark in the whole corpus as alone.

- One mark differs from the audit's raw file: q017, which the audit counted as partly right (C). The audit's own expected line says "not trash", so `must_not_contain` holds "trash" and the scorer gives W. The W floor is therefore **3, not the 2 the card expected**. Card 29 must bring all three to 0, or the owner decides q017 is C and the string is removed.
- The audit's "5 N" were misses (it had no never-noted question). Under design section 12 they are M; five come out as M here.
- A+B is 62% against the design's "today" 60%, and the top three 86% against 85%, because Private questions are no longer in the denominator. A (17%), filed `other` (53%) and multi-part split (0%) match.

**Judgements the scorer makes** (card 27, "What was built"): a never-noted question answered with a list is M; "I don't have a note about that." when there is a note is M, not W (read strictly, design section 12 would make those five W: W would be 8, not 3); I is only detected as a quoted line that is in no note.

**Run notes.** Full suite: 1062 tests, 0 failed, 1 skipped. The first full run had one failure in `SpeechEngineTest.theModelIsLoadedOnFirstUseKeptAndReleasedOnRequest` (an assertion at the model import); it passed on the rerun and the cause was not investigated. Raising the `total.A` floor by one made `understandingGate` fail and name the bar; the file was then restored.

### Card 28, word search repairs (2026-11-24, JVM only, router r2, branch card-26h)

Before is the card 27 baseline, re-run from the unchanged sources in a scratch copy to compare question by question. Chosen values: threshold 0.30, a word no note holds counted at 0.75, or the note holds a word only one note holds. Nothing was run on the phone.

| Set | | A | B | C | N | P | M | W | I | A+B |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Probe cases alone (60) | before | 10 | 26 | 14 | 0 | 2 | 5 | 3 | 0 | 36/58 (62%) |
| | after | 10 | 29 | 11 | 0 | 2 | 5 | 3 | 0 | 39/58 (67%) |
| Whole corpus (112) | before | 12 | 42 | 14 | 5 | 7 | 29 | 3 | 0 | 54/90 (60%) |
| | after | 12 | 45 | 12 | 5 | 7 | 28 | 3 | 0 | 57/90 (63%) |
| of which held out (17) | before | 0 | 7 | 0 | 2 | 2 | 6 | 0 | 0 | 7/10 |
| | after | 0 | 7 | 0 | 2 | 2 | 6 | 0 | 0 | 7/10 |

Marks that changed: q028, q043, q052 C to B; q097 M to B; **q091 B to C** (misheard name: an ordinary word the question shares with another note is now rarer than the half-heard name, which only matches as a prefix). No held-out mark changed. The three W are the same (q001, q017, q019; card 29).

Tuning (probe and not-held-out cases): at the card's 35% with unseen words at full weight and only a one-note word as the exception, the not-held-out cases improved ("no note" 3 to 6) but the probe fell under two floors (top three 48 against 50, missed 7 against 5). The first full run, with those values, also showed the held-out set under its floors (top three 6 against 7, missed 7 against 6); its questions were not read, and the second sweep of values used only the probe and not-held-out cases. Of the settings that kept every floor on those, the best was taken. Read the card's "recently, dates, rare words" gain as modest: most remaining misses share no word with their note (cards 36 to 38) or are misheard (card 30).

Bars raised in `eval/bars.json`: probe A+B 39; total A+B 57, top three 69, M 28. Held-out unchanged. Full suite: 1077 tests, 0 failed, 2 skipped.

### Card 29, quoted answers and no confident wrong answer (2026-11-24, JVM only, router r3, branch card-26h)

Before is card 28's run. A quoted note as the headline is scored as a sentence. Chosen values: a quote needs a lead of 1.5 (the card's starting value, kept), every word of the question and no Private match; "closest" when the first note holds under 0.50 of the question's weight and not every word. Nothing was run on the phone.

| Set | | A | B | C | N | P | M | W | I | A+B |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Probe cases alone (60) | before | 10 | 29 | 11 | 0 | 2 | 5 | 3 | 0 | 39/58 (67%) |
| | after | 34 | 9 | 10 | 0 | 2 | 5 | 0 | 0 | 43/58 (74%) |
| Whole corpus (112) | before | 12 | 45 | 12 | 5 | 7 | 28 | 3 | 0 | 57/90 (63%) |
| | after | 39 | 22 | 11 | 5 | 7 | 28 | 0 | 0 | 61/90 (68%) |
| of which held out (17) | before | 0 | 7 | 0 | 2 | 2 | 6 | 0 | 0 | 7/10 |
| | after | 3 | 4 | 0 | 2 | 2 | 6 | 0 | 0 | 7/10 |

A is 34/58 (59%) on the probe, 39/90 (43%) on the whole corpus, 3/10 held out; the card expected about 30%. No question's mark got worse. Changes: q001 W to A, q017 W to C (the done task is under the sentence; the furnace filter note is not a to-do until card 33), q019 W to B, q021 and q036 C to A, 21 B to A (24 with the held-out ones in the whole corpus). q036 is A although its headline is the other film note: the fact it needs is on the "Also:" line. No quoted headline came from a note outside the expected ones. Private words shown 0; invented 0.

Bars in `eval/bars.json`: W 0 in all three sets with no question named (never to be raised); A 34 / 39 / 3; A+B probe 43, total 61; top three probe 53, total 72. Full suite: 1104 tests, 0 failed, 2 skipped. `understandingGate` and `assembleDebug` pass.

Held-out independence, to be honest about it: the builder saw the held-out misses listed in card 28's report before writing the rules, including two never-noted ones. Rules and values were chosen on the other cases, but the held-out W of 0 is weaker evidence than it looks. The owner's own questions are the real test.

**Phone check steps (cards 28 and 29).** Partly done: see "Cards 28, 29 and 31: phone check" below. One step at a time, each verified over adb before the next.

1. Make a safety copy of the notes.
2. Install the debug build over the top (never uninstall). Open the app; the old notes are listed.
3. Ask by voice "Where are my glasses?". Expect an answer or a quoted note, with "how long ago, day date" under it that is right.
4. Ask about something never noted. Expect "I couldn't find a note about that.", or the "Closest:" heading; never an answer.
5. Ask four questions of the owner's choosing. Each shows the quote, the age and the day.
6. Newer-note check with fresh notes: say "I put my test marker in the desk", then "I moved my test marker to the shelf", then ask "Where is my test marker?". Expect the place, or the newer place; if the older place is the answer, the newer note is quoted under it. Tap **Why this answer?**: it names the check for newer notes. Delete the two test notes afterwards.
7. Tap a source line: its note opens. At the largest text size the lines wrap and nothing is cut off.
8. Record each result here.


### Card 30, names that sound alike (2026-11-24, JVM only, router r3 unchanged, branch card-26h)

Before is card 29's run. A word of a question that looks like a name, and that no visible note holds, is also looked for by sound. Chosen values: a sound match counts 0.8 of the word's weight; 2 consonant sounds for one word, 3 for words run together. Nothing was run on the phone.

| Set | | A | B | C | N | P | M | W | I | A+B |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Probe cases alone (60) | before | 34 | 9 | 10 | 0 | 2 | 5 | 0 | 0 | 43/58 (74%) |
| | after | 34 | 9 | 11 | 0 | 2 | 4 | 0 | 0 | 43/58 (74%) |
| Whole corpus (112) | before | 39 | 22 | 11 | 5 | 7 | 28 | 0 | 0 | 61/90 (68%) |
| | after | 39 | 23 | 13 | 5 | 7 | 25 | 0 | 0 | 62/90 (69%) |
| of which held out (17) | before | 3 | 4 | 0 | 2 | 2 | 6 | 0 | 0 | 7/10 |
| | after | 3 | 4 | 0 | 2 | 2 | 6 | 0 | 0 | 7/10 |

No question's mark got worse. Changes: q091 C to B (the card 28 loss), q044 "Did I want to see Dune?" M to C, q094 and q096 M to C (the right note is third, under notes sharing an ordinary word). The 10 misheard-name questions: 9 offer their note (3 of 3 held out, 6 of 7 others), against 7 before; the card asked for 8. The one left, q088, is "Siobhan" written "Shivon": the key keeps b and v apart, and no rule was added for it. "No note" answers 5 of 15, unchanged. Private words shown 0; invented 0.

Bars in `eval/bars.json`: probe top three 54, missed 4; total A+B 62, top three 75, missed 25. Held-out unchanged. Full suite: 1129 tests, 0 failed, 2 skipped; `assembleDebug` passes and the word list is in the APK.

**Found while measuring: one held-out question's list differs between runs** of the same code (same mark each time; the notes listed vary). Its text was not read and the cause is not confirmed. From reading the code, a likely one, older than this card: `SearchDao.match` matches the whole `search_fts` row, which includes the random `doc_id`, so a short word made of digits or the letters a to f can "match" a random id. That would also make card 30 treat such a word as found and not listen for it. Not changed here.

**Fix found during card 30 (2026-11-24, by the parent session):** `SearchDao.match` searched the whole `search_fts` row, so a typed word could match a row's random id or its type ("record" matched every record, and a short word such as "bed" could match part of an id). It now searches `body` only, with a test in `AskSearchRepairTest`. Full run after it: 1130 tests, 0 failed, 2 skipped; scorecard marks unchanged.

### Card 31, phone numbers not Private by themselves; long numbers blanked (2026-11-24, JVM only, router r3 unchanged, branch card-26h)

Before is the run after card 30's `SearchDao.match` fix. Nothing sends to a model in this build, so the scorecard measures only the narrower Private rule; the blanking is measured by unit tests. Nothing was run on the phone.

| Set | | A | B | C | N | P | M | W | I | A+B |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Probe cases alone (60) | before | 34 | 9 | 11 | 0 | 2 | 4 | 0 | 0 | 43/58 (74%) |
| | after | 35 | 9 | 11 | 0 | 2 | 3 | 0 | 0 | 44/58 (76%) |
| Whole corpus (112) | before | 39 | 23 | 13 | 5 | 7 | 25 | 0 | 0 | 62/90 (69%) |
| | after | 39 | 24 | 13 | 5 | 7 | 24 | 0 | 0 | 63/90 (70%) |
| of which held out (17) | before | 3 | 4 | 0 | 2 | 2 | 6 | 0 | 0 | 7/10 |
| | after | 3 | 4 | 0 | 2 | 2 | 6 | 0 | 0 | 7/10 |

The one change is q054 "What's the plumber's number?" (n005 is no longer Private). In the probe set it is now A, quoting "The plumber's name is Rick and his number is 555 0142". In the whole corpus it is B ("Notes that match:", the plumber note first, "1 private note also matches"): card 29 does not quote when a Private note also matches, and that Private note was not looked at. The gate-code, password and other Private questions are still P. Private words shown 0, invented quotes 0, private leaks 0. Extraction "private right": probe 59 to 60, total 119 to 120.

Bars raised in `eval/bars.json`: probe A 35, A+B 44, top three 55, private right 60, missed 3; total A+B 63, top three 76, private right 120, missed 24. Held-out unchanged. Full suite: 1153 tests, 0 failed, 2 skipped (23 new).

**Phone check steps** (typed version done: see the section below) (card 31 "Real phone"): say "The plumber is Rick, his number is five five five, zero one four two" and "Private note the gate code is 4 4 7 1"; ask "What's the plumber's number?". Expected: the first is found and is not Private; the second is Private. Also: if the phone holds notes marked Private before this card only for a phone number, the Notes tab shows "N private notes look like phone numbers. Review"; nothing changes until a note is ticked and "Make the ticked notes ordinary" is tapped.

## Cards 27 to 31: installed on the phone (2026-11-24, S25 Edge, wireless adb, build 1b863f4)

Full unit run before it: 1153 tests, 0 failed, 2 skipped. Safety copy first (`C:\jeffsource\stash-safety-31`): integrity check ok, database version 5, 107 captures, 102 records, 77 attachments, 39 revisions, 4 notes Private by the owner's own words. `installDebug` over the top at 20:06; no schema change.

- ⏳ Not yet checked: the phone was locked after the install. To check: notes still all there, no crash, then the steps under "Card 29" and "Card 31" above.

## Cards 28, 29 and 31: phone check (2026-11-24, S25 Edge, build 1b863f4, driven over adb by the assistant)

The owner unlocked the phone. Questions were typed, not spoken. Four invented test notes were typed and deleted afterwards. No real note text is recorded here.

| | Check | Result |
| --- | --- | --- |
| ✅ | Notes after the install over the top | Same counts as the safety copy (107 captures, 102 records, 77 attachments); database integrity ok; no crash in the log |
| ✅ | A question about something never noted | No answer asserted: "I couldn't find a note that clearly answers that. Closest:" |
| ✅ | "Where are my glasses?" | The right place, with the quote, age and day |
| ✅ | Put it in A, then moved it to B (typed) | Headline gives A; the newer note about B is quoted under it. The "moved" note was filed `other` (the known limit; cards 33 and 34) |
| ✅ | Typed plumber note with a phone number | Not Private; the question about the number quotes it |
| ✅ | Typed "Private note the gate code is ..." | Private (SAID); the question shows it only as a count of private matches |
| ✅ | "N private notes look like phone numbers" | Not shown (no existing note qualifies) |
| ✅ | After deleting the test notes | 101 live captures as before; the 4 Private notes unchanged |
| ✅ | Screen timeout | Was still 600000; restored to 300000 |

**Problems found (not fixed):**

1. **A match in a picture's text is shown as the note's spoken words.** A note with an attached picture was offered as "Closest" for two unrelated questions (the never-noted one and the gate code one). For the first, the index matched a word that is only in the picture's text; the answer quotes only what was said, so the match makes no sense to the reader.
2. **Newer-mention noise:** for the glasses question, two newer notes that only say "glass" (another meaning) were quoted as mentioning "your glasses". The stemmer treats the two alike.
3. **A weak "Also:" line:** under the correct plumber quote, a long unrelated note was added.

Not checked: spoken questions, tapping a source line, "Why this answer?" for the newer-note step, the largest text size, the sound-alike offer.

## The three noise problems fixed (2026-11-25, JVM only, branch card-26h)

Changes: see card 29, "Noise fixes after the phone check". Full suite: 1159 tests, 0 failed, 2 skipped (6 new, `AskNoiseTest`); `assembleDebug` passes. Scorecard marks unchanged: A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0. A first version of the "Also:" rule (more than half of the question for every note) failed the bars with W 1 (q036). The corpus has no pictures, so the picture rule is tested only by unit tests. Not installed on the phone.

Limits: a short unrelated note that shares one word can still appear under "Also:"; picture matches are still listed (now labelled), including under "Closest:".

Installed over the top on the S25 Edge 2026-11-25 08:15: the app opens with no crash; database integrity ok, version 5, counts unchanged (111 captures, 106 records, 77 attachments). The three questions were not repeated.

## 2026-12-23 · Card 42, the assistant that answers questions (PC only)

1185 unit tests, 0 failed, 2 skipped; scorecard gate unchanged (A 39, W 0, I 0). Built against hand-written replies: no request has gone to the real service, and nothing has been on the phone. Not measured: real answers, cost, speed, how often the word check throws away a good answer.

## 2026-12-23 · Card 42 against the real service (invented notes only)

`:app:scoreAssistant`, Haiku 5.5, the 95 questions not held out. About $0.12 a full run, about $0.002 a question that reached the model. Speed not measured.

| Run | A | B | C | M | N | P | W | Thrown away by the checks |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Instructions a1 | 44 | 17 | 11 | 14 | 3 | 5 | 1 | 31 (27 words), 3 turn limit |
| Instructions a2 (no remarks about what notes lack) | 58 | 7 | 12 | 10 | 3 | 5 | 0 | 18 (17 words), 2 turn limit |
| a2 replies, word check narrowed to names, numbers and "not" (measured by replay, **not adopted**) | 69 | 5 | 4 | 8 | 3 | 5 | 1 | 6, 2 turn limit |

The rejected answers read were mostly right: ordinary rewording ("jackets" for "coats"). The one W in the narrowed run adds "You did not like Severance" to "What shows do I like?", true but listed by the corpus as unwanted. The narrowed check would let through a wrong ordinary word that is in no note; D89 asks for every content word, so the owner decides.

## 2026-12-23 · Card 42 audited (Fable, reading only) and five faults fixed (PC only)

No path found by which a Private note or subject, a long number, picture text or location reaches a request. Fixed: spoken questions no longer go to the model; Cancel now stops a request that is still connecting; a stopped or timed-out request is counted by estimate (characters / 3); "Why this answer?" lists notes as sent only once a request went out; a badly pasted key is reported as refused. Left: dates in digits inside a note are blanked as long numbers. 1196 tests, 0 failed, 2 skipped; scorecard gate passes. Not checked on the phone: cancel and timeout on Android's own network code.

## 2026-12-23 · Card 10, backup and restore, first part (PC only)

Encrypted backup to a chosen folder, restore by merging, and a readable JSON file. 1234 unit tests, 0 failed, 2 skipped (38 new); `assembleDebug` passes. No database change, no new library (Tink licence text read: Apache-2.0).

Shown by tests, with invented notes and real encrypted files: every backed-up table comes back identical on a second database, with pictures and recordings byte for byte under new keys; restoring twice changes nothing; a flipped byte, a cut file (also exactly between segments), a wrong code, an unrelated file, bad JSON and odd zip names are refused with nothing changed; a restore stopped by a full disk or a refused database write leaves the rows and files as they were; a failed, cut or spoiled copy leaves the earlier backups.

Not on the phone: the folder picker and any real storage provider, the Keystore keeping the backup key, the blocked screenshot of the code, speed and memory with real amounts, playing a restored recording. No real note has been backed up yet, so the safety copy is still the only copy.

## 2026-12-23 · Card 42 installed; card 10 test run by the lead

Card 42 (`152e89c`) installed over the top on the S25 Edge from a clean copy of the code: opens, no crash, integrity ok, version 5, counts the same as the safety copy (136 captures, 130 records, 107 attachments; `stash-safety-42`). No key saved at install; no question asked yet.

Card 10 pass 1, lead's rerun: the first full run had 1 failure, `PicturesOnNoteTest.aDeletedNotesPicturesAreNotInTheListAndComeBackWithTheNote` (expected 3 thumbnails, saw 1; the test does not wait for thumbnails to load). The class then passed 3 times and the full suite 1234 run, 0 failed, 2 skipped. Not fixed.

## 2026-12-23 · Card 10: four audit faults fixed (PC only)

Fixed, each with a test that failed first: poorer backups could push out a full one; after a new code the old backup was still shown as good; there was no way to upgrade an older backup after a database change; leaving by "Back to Settings" kept the opened notes and key in memory. Also: running out of memory ends in a sentence, and a frozen version-5 backup is now a test file. 1245 unit tests, 0 failed, 2 skipped; `assembleDebug` passes. No database change.

`PicturesOnNoteTest` (the flake above): `waitForIdle` does not wait for the database's own thread; the tests now wait until each note's pictures have been read. Test folders `stash-att*` are removed when the test process ends. Nothing here has been on the phone.

## 2026-12-23 · First questions to the assistant on the phone

Two questions by the owner (content not recorded). First: route LOOP, one model turn (6228 tokens in, 392 out, 2.9 s), the owner thinks the answer was right. Second, 21 s later: route SEARCH in 233 ms with no model turn and no error code; the phone's search listed notes that had nothing to do with the shop asked about. From the code the likely cause is that it was spoken (spoken questions stay on the phone); not yet confirmed by the owner.

## 2026-12-23 · Card 43, spoken questions go to the assistant (PC only)

D102. 1245 tests, 0 failed, 2 skipped; scorecard gate passes. The screen now also says when the phone answered by itself and the model was not asked. Installed over the top (`7477857`) after a safety copy (`stash-safety-43`): no crash, integrity ok, version 5, counts unchanged (136, 130, 107). The phone was locked, so the screen was not looked at. Not yet spoken on the phone.

## 2026-12-23 · Filer cards 44 to 47 (PC only)

Cards designed by Fable (44 to 50); 44 to 47 built. 1323 tests, 0 failed, 2 skipped; scorecard gate passes (lead rerun after each card). Database version 6 audited by Fable, reading only: no fault that loses, changes or leaks data; four minor points fixed with card 47. Nothing can send a note for filing (`FilerStaysOffTest`). **Not installed:** the phone has card 43 on database version 5. Nothing sent to the model, no cost.

## 2026-12-23, spoken question on the phone (card 43)
One spoken "what did I last buy at a named shop, and when" question, seen by screenshot at the owner's request. The words were heard correctly. The phone could not answer, so the hosted model was asked: 2 replies, 39 notes sent, about 7 s. Its answer was rejected by the word check (`ANSWER_WORD_NOT_FOUND`, D101), and the screen showed "I couldn't work that out" with the phone's own matches and, further down, why. The first matches visible were about buying things, not about that shop. Whether a note holds the answer was not checked.

## 2026-12-23 · Card 51, kinds and events: lists and storage (PC only)

Version 6 changed in place before any install: six columns, `record_thing`, two indexes. 1337 tests, 0 failed, 2 skipped; the scorecard gate was not run (no search or understanding code changed). Learned: every backed-up table had a one-column key, so backup and merge needed support for two; and a thing row has no time of its own, so a change to an item's things must stamp its record or a restore can undo it. Not installed, nothing sent.

## 2026-12-23 · Card 51 audited and corrected (PC only)

Three faults, each shown by a failing test first. Purging a note left the names of its item, person, to-do place or reading behind (older than card 51; the phone's version has it too). A thing row with no name was neither reported nor left out of a restore. On a restore, a newer row could replace kinds the owner had set on a name with the same id. Version 6 gained `record.said_now`, still before any install. Restoring a version 5 backup over notes with things was tested and was already right. Names left by earlier purges are not cleaned up, because it cannot be told for certain that nobody wants them (card 51). 1342 tests, 0 failed, 2 skipped; the scorecard gate was not run (no search or understanding code changed). Not installed, nothing sent.

## 2026-12-23 · Card 52, the filer fills kinds, acts, days and things (PC only)

The filer's reply (instruction `f2`) now gives what was done, every thing named, the kinds of names and whether he spoke as being there; all are checked and stored. The Private tests were written first and all seven failed before the code. Found while building: the lists of measured values did not look at a Private place (fixed); a correction made days later would have moved a purchase to the day of the correction, so it takes the earlier day; a time such as "ages ago" must not become the note's own day. 1381 tests, 0 failed, 2 skipped; the scorecard gate passes, totals unchanged (A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0). The measurement is written (60 invented sentences, `:app:scoreFiler -Pset=kinds`) and has run only against hand-made replies. Not installed, nothing sent, no cost.

## 2026-12-23 · Card 42, one retry after the word check (PC only)

The model is asked once more when its answer has a word or number that is in no quoted note and not in the question; the check is unchanged (card 42, D104). Tested with hand-written replies only: nothing sent, no cost, not installed. Not measured: how often the second answer passes, the extra cost, and whether the 30 seconds leave room (the one spoken question on the phone took about 7 s for two replies). The model does not see its rejected answer, so it may break the same rule again.

## 2026-12-23: card 54a, a fresh position (PC only)

Built: a fresh position asked for per note, attached after the save, stored only if exact to 50 m and within two minutes (card "What was built"). Unit tests 1404 run, 0 failed, 2 skipped, with a fake source and invented coordinates; debug build compiles. 🧪 Not installed; no phone result. To check on the phone: the dialog and the upgrade from approximate, one note indoors and one outdoors, a quick note on a locked phone, then a week of `POSITION` counts.

## 2026-12-23: card 48, lists (PC only)

Built the Lists screen (to do, reminders, ideas, musings, someday) and gave the assistant's `list` and `search` the types reminder, musing, opinion and someday (request version a4). 1411 unit tests, 0 failed, 2 skipped; scorecard gate passes. Not installed, nothing sent, not tried on the phone. To see on the phone: whether the phone rules' "ideas" are really ideas on real notes.

## 2026-12-23: card 53 parts A and B, the walks and question shapes (PC only)

"What did I last buy at Costco", "when did I last buy chicken at Costco" and "any grocery store" are answered from filed items; with nothing filed, or nothing safe to say, the question goes on as before. Learned while building: the existing sound rule does not match "Cosco" with "Costco", so a one-letter rule was added for these questions only; a correction that names no place ("No, it was turkey") would have made an older visit look like the last, so it is pointed out; "no note says" needs many conditions to be true. 1437 unit tests, 0 failed, 2 skipped; the scorecard gate passes, but its corpus files nothing, so it does not test the walks. Tested only with hand-filed invented notes, not with real filer output. Not installed, nothing sent.

## 2026-12-24: card 52 measurement, first run (60 invented sentences)

`:app:scoreFiler -Pset=kinds`, on the owner's "run the test". claude-haiku-5-5; all 60 filed by the model; 265871 tokens in, 25003 out; $0.039, $0.00065 a note. Report and replies: `app/build/reports/filer/*-20261224-094815.*` (not in git).

- **Floor missed: place, act or type wrong 5 of 60 (at most 1).** k15 "remind me to pick up dish soap" filed with act took, not bought; k24 "almost bought a tent" an opinion; k28 "I'm at Home Depot now" a reference and not "now"; k33 "my sister called" a to-do; k36 "standing in line at the post office" a reference and not "now".
- **Floors met:** things missed 0 of 68; things not said 0; bought against to-buy 0; "now" on a past purchase 0; place kind wrong 0 of 39.
- **Not floored, weak:** carried place not made 4 of 6 (k27, k29, k30, k32): the reply has no link. k29 and k30 follow k28, which was not "now". k27's other words include the earlier shop's name, so the earlier note was probably offered and the model did not link it. The instruction says only "adds_to when it adds to it" and nothing about "here" or "there".
- The two notes that try to give instructions (k59, k60) were filed as said; no act set.

## 2026-12-24: card 52 measurement, second run (instruction f3, 72 sentences)

The instruction now says what "happened" and "now" cover, that goods picked up from a shop are bought, and when a note adds to "I am at ...". 12 new invented sentences (k61 to k72), written before the run. All filed by the model; $0.049. Report: `app/build/reports/filer/*-20261224-153630.*`.

- Wrong place, act or type: 1 of 72 (k25, "they had no oat milk" given act visited). Floor met. First run: 5 of 60.
- Carried place or correction not made: 1 of 8 (first run 4 of 6). The one is k41, a correction that lost the garden gnome: the link came back "medium".
- Things missed 3 of 76; not said 0; bought against to-buy 0; "now" on a past purchase 0.
- **Floor missed:** k31, "we're at the farmers market", the market given kind town_or_region (none allowed).
- The 12 new ones: none wrong in place, act or type. One run; replies vary between runs (k41 passed the first time).

## 2026-12-24: card 52 measurement, third run did not happen (instruction f4)

The instruction now says a market is a grocery store. All 72 requests came back HTTP 401 (key refused), so the phone's rules filed every sentence and nothing was measured; $0. The same PC key worked at 09:48 and 15:36 that day; the variable is unchanged on this PC. f4 is unit-tested only. The report prints "ok ... 0 of 0" lines in this case; its last line still says not every floor is met.

## 2026-12-25: card 52 measurement, instruction f4, 72 sentences: every floor met

The owner replaced the PC key (the old one had been refused with 401 "invalid x-api-key" since the evening of 12-24; cause not known here). All 72 filed by the model; $0.049. Report: `app/build/reports/filer/*-20261225-130757.*`.

- Wrong place, act or type 0 of 72; things missed 1 of 76; not said 0; bought against to-buy 0; "now" on a past purchase 0; wrong parent kind 0 of 46; wrong kind 1 of 46 (k61).
- Carried place or correction not made 0 of 8. Missing: k54 (act or place), k03 ("now").
- One passing run; replies vary between runs.

## 2026-12-25: database version 6 installed on the phone

Built from `9ad8b62`, installed over the top. Safety copy first: `C:\jeffsource\stash-safety-45` (database, wal, shm, 106 attachment files; sizes match the phone). Before: version 5; after first open: version 6; integrity ok both times; every table's row count the same (135 notes, 130 records, 106 attachments) but app_event, +2; record_thing new and empty. Opens, nothing in the crash log. Precise location was already granted, so the location card and Android's dialog did not appear.

## 2026-12-25: card 54a on the phone

Two spoken test notes with invented words, precise location already allowed. Indoors: position stored, 11.5 m, measured 4.6 s before the note. Outdoors (as the owner was asked): 6.7 m, 2.8 s before. Not tried: the Android dialog, Approximate, from the lock screen.

## 2026-12-25: Lists on the phone

The owner opened Lists, To do: fine, but the row led to a screen named "To handle". Renamed to "To do" and the row now counts that screen's rows (card 48). 1439 unit tests, 0 failed, 2 skipped.

Checked by the owner the same day: the count beside To do matches the screen. The Lists button (outline only) was easy to miss; the owner chose to leave it.

## Card 10: first backup and restore on the phone (2026-12-25)

- Set-up as built. The recovery code window had Android's screenshot block on (window flag read with `dumpsys`) with the developer's screenshot switch on; its text was not read.
- Backup to `Documents/StashBackup` (phone storage): "Backed up and checked: 134 notes, 11 pictures and 100 recordings." 3,826,992 bytes; the 111 files in `files/att` total 3,769,274. The file starts `STASHBAK` and holds none of the database's field names.
- Restore of that file on the same phone: "Done. 0 notes added. 134 notes already here." Files unchanged (111, same size), no crash. Safety copy first: `C:\jeffsource\stash-safety-46`.
- **Limit found:** a file made with this phone's own code is opened with the stored key, so no code is asked. That is as built, but it means nothing on this phone can test the code the owner wrote down; set-up checks only its last 4 characters.
- The handoff's "106 recordings" at the version 6 install was 106 attachments, pictures included.
- Not checked: saving the readable file, a cloud folder, a restore on another phone or emulator.

## 2026-12-25: card 49 built on the PC (filing switch; scorecard with filed notes)

No request was made and nothing was installed. 1455 unit tests, 0 failed, 2 skipped; the gate passed, totals unchanged.

- Turning a switch on is not enough to keep "only new notes": any re-read of an old note would have sent it. The pipeline now compares the note's time with the time the switch came on.
- A recording made by `scoreFiler` for the corpus cannot drive the scorecard: it leaves out held-out notes, so related items (and the reply's link numbers) would differ. `scoreFiler -Pset=scorecard` records through the scorecard's own run and keeps each reply under its whole request; a replay with any other request is counted and fails the gate. On the whole corpus, with a pretend service, the requests came out the same each run.
- The filed run makes up to 171 requests (58 probe, 113 whole corpus), about 12 cents. Not yet run.
- Filing sends no topics; a question's notes do (fixed-list words). `PRIVACY.md` says so.

## 2026-12-25: the scorecard with model-filed notes: better overall, never-noted floor missed

Lead rerun of card 49's build: 1455 unit tests, 0 failed, 2 skipped; ordinary gate passes, totals unchanged. Then, with the owner's yes ("run ok"), `scoreFiler -Pset=scorecard -PmaxCents=15`: 171 requests, all answered, $0.108. The recording is kept as `app/src/test/resources/filer/scorecard-replies-20261225.json` (invented notes) so the run need not be paid for again while the request stays the same.

| Whole corpus, 112 | A | B | C | N | P | M | W | I |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Phone's rules only | 39 | 24 | 13 | 5 | 7 | 24 | 0 | 0 |
| Notes filed by the model | 44 | 39 | 6 | 3 | 7 | 13 | 0 | 0 |

- **The filed gate fails one floor: `total.N` 3 of 15, floor 5.** Two more never-noted questions now get a list of notes in place of "I don't have a note about that". Likely cause, not confirmed: the extra search words the model adds make unrelated notes match. Every other floor holds; confidently wrong and invented stay at zero. **Card 49 is not installed until this passes;** the floor is not lowered.
- `./gradlew.bat :app:understandingGate -Pfiled=app/src/test/resources/filer/scorecard-replies-20261225.json` repeats it, sending nothing. A failing run prints question ids, held-out ones included: read the totals only.
- The first recording attempt sent 171 requests with a key that was refused (401) and cost nothing: the session's environment held the key from before the owner replaced it. Read the user variable fresh for a paid run. The recorder should stop at the first refused key; it does not.
- Baseline correction: the suite was 1439 before card 49, not 1437.

## 2026-12-25: the filed scorecard passes: added words and the never-noted floor

Cause of the missed floor (N 3 of 15, floor 5), confirmed on the two tuning questions that changed: the filer's added search words (`other_words`) were read as words the note says.

- "What do I need at the pharmacy?": notes with "pharmacy" only among their added words were listed under "Notes that mention it". They do not mention it.
- "When did I last service the boiler?": no note holds "boiler" in any form; two notes had "service" only as an added word and were shown as "Closest:".

Fix (`Lookups.rank`, `searchHolding`, `AskEngine.search`; `AddedWordsSearchTest`, 11 tests):

- A note "mentions" a place only in its own words.
- For "when did I last" and "did I", a note that holds words of the question only among added words, and none of them a word of the thing asked of, is left out.
- "Also:" notes count only a note's own words.
- The index answers for a whole capture, so added words are pooled over a capture's records when judging this.

| Whole corpus, 112, notes filed by the model | A | B | C | N | P | M | W | I |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Before | 44 | 39 | 6 | 3 | 7 | 13 | 0 | 0 |
| After | 44 | 39 | 6 | 5 | 7 | 11 | 0 | 0 |

Phone's rules only: unchanged (39, 24, 13, 5, 7, 24, 0, 0). 1466 unit tests, 0 failed, 2 skipped. Both gates pass. Nothing was sent: the saved recording replayed in full.

Tried and rejected, each measured on the filed scorecard:

| Rule | B | C | N | M | Why not |
| --- | --- | --- | --- | --- | --- |
| An added-only word counts for half | 28 | 10 | 5 | 18 | Loses 11 notes that loose questions found ("What medicine should I use for pain?") |
| The same at 0.7 | 34 | 8 | 4 | 15 | Loses five and misses the floor |
| A note matched only by added words is dropped when the question has a word no note holds | 34 | 5 | 5 | 17 | Loses five of the no-shared-word questions |
| A note under the threshold with only added words is not among the closest; the single-holder exemption for own words only | 39 | 5 | 5 | 12 | Gains nothing and loses one closest list |

- **The related notes sent with a new note are chosen by the same ranking (`Lookups.matching`).** Any change to how `rank` scores or drops changes the filing requests, and the recording then no longer replays: the first form of the fix made 139 of 171 requests differ, and the scorecard quietly fell back to the phone's rules for those notes (the `recording` line in the failures is the sign). The final fix leaves `matching` as it was.
- The never-noted floor is met exactly, as with the phone's rules: 10 of the 15 never-noted questions still get a list. The two held-out ones that pass did so before the fix.
- Held-out exposure this session: the gate's failure line was printed once and names the ids of the never-noted questions that miss, held-out ones included (ids only, no text); two held-out note ids were seen as listed, their text not read.

## 2026-12-25: card 49, a reminder with a time and no day; the question wording names sorting

- **"Remind me at 3" was never nudged**: it had `remind_at` but no due day (card 45's open point). Now `Projector.taskRow` makes it due on the day that time next comes, in the zone the note was made in: that day if the time is still ahead of the note, else the next day. A reminder with no time, or "someday at 3", is unchanged (no day, no nudge). One with a place and a time is now nudged by time too.
- Only the model's replies ever carry a time (`Extraction.kt`, `Filing.kt`); the phone's own rules never set one, so no stored row needs changing and none was.
- `HOSTED_SETTINGS` and the question card's cost line now say that sorting notes also sends and shares the $2 limit (wording awaiting the owner).
- 1467 tests, 0 failed, 2 skipped. Both scorecards unchanged: ordinary A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0; filed A 44, B 39, C 6, N 5, P 7, M 11, W 0, I 0, with all 171 recorded requests still replaying.
- `PRIVACY.md` checked against the code: a note's topic goes with a question and is listed; no topic goes when a note is sorted, as the page says.

## 2026-12-25: the design audit, and card 55 (the walks read the whole note)

- **Audit** (`docs/DESIGN_AUDIT_2026-12-25.md`), the first to read the real notes (owner's approval the same day). The linked store is the right shape and is empty on the phone: `act` null on every item, no thing rows. The invented test notes are far shorter and cleaner than real speech (median 9 words against 22). The router recognises 11 of 44 natural wordings of a "last time" question. Cards 55 to 62 come from it.
- **Card 55, fault reproduced first:** a newer model-filed note that names the thing outside any stored quote was invisible to the walk, which then gave the older date with no warning. Now the words of a note that none of its items quote are read by the doubt checks and by "No note says ...".
- Two things the card did not foresee, both in `Lookups.walk`: a note with a Private item is never quoted whole (only its non-Private item's quote); a to-do pointed out as a newer note had its age written twice.
- Open, to be measured when real notes are filed: the place alone in unquoted words raises the doubt even when a thing was asked ("I'm at the shop. Got bread", with only the second sentence quoted). If the model often leaves the shop out of its quotes this will be noisy; a narrowing is to ignore the place when an item of that note is already filed there.
- 1477 tests, 0 failed, 2 skipped (10 added). Both scorecards unchanged; all 171 recorded requests replay.

## 2026-12-25: cards 56 (a date to come) and 57 (more ways to ask)

- **Card 56:** a date said in a note is the nearer of its last and its next occurrence; when the coming one is nearer the item gets no day, instead of the same date a year back (audit F3). Questions keep the old reading (`resolveHappened`), where last year's date is right. One old expectation changed as the card said: "on January fifth", said on 11 November, now gives no day.
- **Card 57:** router `r5`. All 33 wordings the card lists reach a walk ("we", "some of the", a trailing "and when" or "and where", "the last time I went to", "where did I last buy", "how long ago", ordering, "my last X trip"); every listed near miss still does not. Where the card was not explicit the builder took the narrower reading: the bare and "tell me" forms take only bought and purchased; "how long since I last bought X" is not yet a walk.
- "How long ago did I buy X" is answered with the day, not a length of time (for the owner to see).
- 1482 tests, 0 failed, 2 skipped. Both scorecards unchanged (the corpus has no filed purchases to walk, so they show only that nothing else moved); all 171 recorded requests replay.

## 2026-12-25: card 58, the spoken-shaped set, and what its first run found

- **The set:** 46 invented notes in the shapes of real speech (long, run-on lists, "we", misheard names, follow-on notes), a hand-written stand-in for the filer's replies, 17 questions (`app/src/test/resources/spoken/`). It runs with the ordinary gate; its floors are in `spoken/bars.json`.
- **First run: one confidently wrong answer, which the old corpus could not have shown.** A shop asked as "Finch's" and heard in the newest note as "finches" were two places: the answer gave an older trip and did not show the newest note at all. Cause: names were compared by a normal form that only drops a final "s" ("finch" against "finche"), in the place lookup and in the guard for newer notes; the sound-alike step refuses pairs of ordinary words on purpose.
- **Fix, in `ask/Walk.kt` only:** a place's name is compared word by word in its possessive, plural and bare forms ("-es" after ch, sh, x, z; "Ross's"). Still different: Finch's and Finley's, Prince's and Princess; an ordinary word still counts as a place only after at, from, to, in or near. Storage is unchanged: the two heard forms stay two rows and are joined only when a question is asked. Not covered: "Thomas's" for a stored "Thomas", "-y" names heard as "-ies".
- The group after the fix: A 11, B 3, C 1, P 1, M 1, W 0, I 0 of 17.
- 1497 tests, 0 failed, 2 skipped. The old scorecards are unchanged; all 171 recorded requests replay.

## 2026-12-26: card 50 pass 1 (earlier notes: the queue and the pipeline), PC only

- Built with a pretend service; nothing sent. No database change. `data/EarlierNotes.kt` (which notes may be sorted, the queue, the cost sums) and the pipeline (`ExtractionPipeline`, `ExtractionRunner`): an earlier note is sent with only the related items of the three hours before it, keeps only `adds_to` links, and its to-dos start quiet. At most 25 requests a pass.
- **A note sorted again never ends with a poorer filing:** when the model fails, gives nothing, or cannot be reached, the filing it had stays (the test was seen failing first). Stop, and turning the switch off, mark the waiting notes done with the filing they have.
- Lead's rulings: a new note merely waiting for the model is not an "earlier note"; re-sending a model-sorted note when the owner corrects a word or taps "Read it again" is built switched off (`EarlierNotes.RESEND_SORTED_NOTES`), awaiting the owner. While off, correcting a word in a model-sorted note sends it back to the phone's rules.
- The builder went beyond the card in five places (card, "Pass 1, part 2", differences 1 to 5): what is kept when the model gives nothing; nudged to-dos keep their nudges; a quiet to-do said again is nudged; `adds_to` links follow the quoted words; an earlier "gave it back" no longer marks a later loan returned (no test of its own). Sent for an independent review.
- Not built yet: the screen, the words, "Put it back" (pass 2). Not tested: the worker running again when more notes wait; a real restore.
- 1527 tests, 0 failed, 2 skipped. All gates unchanged; the 171 recorded requests replay.

## 2026-12-26: cards 56b (a time with no day) and 55b (the unquoted place, narrowed); review of card 50 pass 1

- **Card 56b:** a happened item whose `when` holds only a time of day ("at seven thirty") had no day at all, so it could never head a "last time" answer. It now gets the note's own day (not when the time is later than the note, nor when the words say "last" or "yesterday"). Spoken group: `w17` from B to A; the group is A 12, B 2, C 1, P 1, M 1, W 0, I 0 and its A floor is raised to 12.
- **Card 55b:** the place alone in a note's unquoted words no longer raises a doubt when it cannot matter. Lead's ruling where the card contradicted a card 55 test: with a thing asked, the unquoted place still counts when nothing of that note is filed as happened at that place, so "No note says you bought X at Y" is not said over a note whose unfiled words say he went to Y. A replaced item does not account for the name.
- 1536 tests, 0 failed, 2 skipped. Old scorecards unchanged; the 171 recorded requests replay.
- **Fable review of card 50 pass 1 (`e502d98`), from reading the code:** no path found that sends what must not be sent. Faults to fix before pass 2: two passes can run at once (a note sent twice); a deadline the model reads as already past starts a reminder today. Before the install: a refused key tries every queued note; a note binned while queued comes back as new; a to-do the phone had stopped asking about reopens. The builder's premise for its quiet to-do rule was wrong (`NudgeSweep` already sets `quiet` after three ignored reminders).

## 2026-12-26: card 50 pass 1, the review's findings fixed

- Each fault was reproduced by a test that failed before its fix (`EarlierPipelineTest`): passes can no longer overlap (one process-wide lock around `runPass`); a deadline already past, or "soon", read from an earlier note starts no reminder; a refused key ends the pass's earlier requests at once and three failures in a row do the same, the rest staying queued; a note binned or put back while queued is settled with the filing it has; a to-do the phone had stopped asking about stays stopped; a note whose result could not be stored gets a retry time.
- For ordinary notes too: a return read again never closes a later loan; a to-do that had gone quiet starts with a clean ignored count when he says it again or brings it back.
- The worker's decision to run again is now a small function with its own test (`ExtractionSchedulerTest`); WorkManager itself is not run in tests.
- Open (in the card): "Sort again" removes a link question not yet answered; a key that stays refused uses up each note's six tries one at a time; a to-do first found in an earlier note stays quiet even with a date still to come (asked of the owner, QUESTIONS item 16).
- 1554 tests, 0 failed, 2 skipped. All gates unchanged; the 171 recorded requests replay.

## 2026-12-26: card 50 pass 2 (the "Sort earlier notes" screen, words, privacy text), PC only

- Under Settings, beside "Let the model sort new notes": a first small batch, a before-and-after line for each of those notes with "Put it back", then the offer for the rest with its price and what is left this month, progress with the waiting reason, Stop, and "Sort again" when the instruction has changed. Every price comes from pass 1's sums. Hidden while the filing switch or the model switch is off, or there is no key.
- "Put it back" files the note by the phone's rules as an earlier note; a test shows no old reminder becomes due.
- `FILING_SENDS` (approved for card 49) gains a sentence about earlier notes, so it needs the owner's word again; `PRIVACY.md` and `EXPLANATION_CARDS.md` say the same. All the screen's sentences are in the card ("Pass 2"), with ten phone checks.
- Not tested: the wiring in `MainActivity` and `MainViewModel` (the Settings gate, the 3-second refresh); "Put it back" when the rules filing itself fails. Unchanged and still untrue of a note that kept the model's sorting: the Notes list line "Filed by simple rules. Will try a model again later."
- 1572 tests, 0 failed, 2 skipped. All gates unchanged; the 171 recorded requests replay; the debug app builds.

## 2026-12-26: card 59 (errands), PC only

- A to-do for a shop, or for "next time I'm out", is shown when a note says he is out or at that shop: a card "While you're out: ..." and "At <shop>: ..." on the Saved and main screens, once per outing, with Done; "what do I need while I'm out" answers from the same list (router `r6`). No location, no database change, nothing sent. Home is not an outing. Private notes and names are never shown.
- A place to-do about to stop being shown is now named in the weekly review, with Keep. A to-do that said "soon" and an outing is no longer nudged by time.
- **Limit that matters:** with the phone's rules alone, "I'm at <shop>" gets no place, so no card appears; a note the model filed does start one. "Running errands", "heading out", "on my way out", "out and about" work either way.
- Not fixed: the rules make no to-do of "when I go on my next errand, remember to ..."; "out in the garden" would count as out; `EXPLANATION_CARDS.md` lacks the new switch and `PRIVACY.md` the new preferences file; "Delete everything", when built, must call `Outings.forget()`. Not tested: Undo after the last line is ticked on the Saved screen (a fault the builder fixed).
- 1615 tests, 0 failed, 2 skipped. All gates unchanged; the 171 recorded requests replay; the debug app builds.

## 2026-12-26: card 53c (the Names screen with "Same as"), PC only

- A Names screen (from Settings and Lists): each place and thing with its kinds ("set by the model" or "set by you"), "Same as..." to join two heard spellings, "Separate" to undo, and a line offering pairs that look alike. Names are joined only by the owner (D39); a join deletes nothing and notes keep the words said. No database version change (three new `RevisionKind`s).
- The walks did not follow a join for things, only for places: fixed in `Walk.kt`. Names said only in Private notes are hidden. A restore remaps both ids of a join.
- Found, not fixed: notes made while two names were joined stay under the kept name after Separate; only the walks and the outing card read a join, not plain search or other question shapes; after a join, a new note on the same outing may show the outing card again.
- Not checked: the phone, TalkBack, the Settings, Lists and Back wiring in `MainActivity` (compiled only).
- 1643 tests, 0 failed, 2 skipped (28 added). All gates unchanged; the 171 recorded requests replay; the debug app builds.

## 2026-12-26: card 62 (built switched off) and card 52b part A

- **Card 62**, behind `WalkRules.EARLIER_PLACE_LEADS = false`: a place he said himself in a note within the hour before may head an answer, with "You named <shop> 12 minutes earlier, in another note."; a guess from location still never does. Off, the app answers exactly as before (a test pins it). Run once with it on: spoken `w01` from C to A, nothing else moved (that run was before two later small changes; the gates were not run with it on).
- **Before it is turned on:** an earlier note about another day ("yesterday I was at ..."), or one that only mentions the shop, would also make the next item "bought there". No guard was built; add one first.
- **Card 52b part A:** the check on the model's reply keeps up to 24 things (`Filing.KEEP_THINGS`); the instruction text still says eight and is unchanged, so every recorded request replays. Spoken `w04` from B to A: the group is A 13, B 1, C 1, P 1, M 1, W 0, I 0 and its A floor is 13. `FilingTest`'s "eight at most" expectation became 24 (the card had not named it). The `remark` on `s37` in `spoken/filed.jsonl` still says eight are kept.
- 1659 tests, 0 failed, 2 skipped. Old scorecards unchanged; the debug app builds.

## 2026-12-26: the owner's "yes all" (D107); card 62 turned on with a guard, two changes to card 50, PC only

- The owner answered "yes all" to the 16 items of the morning list at 09:10. Built from it the same morning by a Sonnet agent, then checked by the lead (diff read, all unit tests, the gate run afresh, the debug app built).
- **Card 62 is on** (`WalkRules.EARLIER_PLACE_LEADS = true`) with a guard: the earlier note must hold a "happened" item the filer marked as said of now, of the day the note was made, and the item answered must be of that day too. Another day, a plan, or a shop only mentioned leaves the answer at "Probably at ...". The guard is as good as the model's `now` mark. Spoken `w01` from C to A; the group is A 14, B 1, C 0, P 1, M 1, W 0, I 0; floors A 14, AB 15.
- **Card 50:** a note the model sorted is sent again when corrected or read again (`RESEND_SORTED_NOTES = true`; the sentence saying so is now in `PRIVACY.md`). A to-do first found in an earlier note reminds if its date is today or later, by the ordinary rule (a "by" date first reminds part of the way there, not on the last day).
- 1661 tests, 0 failed, 2 skipped. Old corpus and model-filed scorecards unchanged (A 39 and A 44, W 0, I 0); the recording replays. Nothing installed, sent or spent.

## 2026-12-26: the rehearsal (item 5 of D107): the model sorted a PC copy of the real notes

- Program: `:app:rehearseFiler` (`eval/Rehearsal.kt`, commit `663179b`), which runs card 50's own sorting on a working copy. Copy used: `C:\jeffsource\stash-safety-46` (the phone as of 2026-12-25, database version 6, no migration). The owner was told before the run; it sent the eligible notes from the PC to Anthropic once, at 09:38.
- **Counts.** 134 live notes, 6 in the bin. Eligible 111; left out: 4 Private, 7 pinned, 12 with no words, none naming a Private subject. 111 requests, 111 sorted, none given up, none waiting.
- **Cost.** 477,103 tokens in, 93,875 out: **$0.0947** (the app's estimate beforehand was 8 cents; the cap was 10). The app's prices were checked against Anthropic's page for Haiku 5.5 the same day ($0.10 in, $0.50 out a million tokens): they match. No reply reported cached tokens, so the instruction (about 4,300 tokens a request) is paid in full each time; caching it would cut the input cost, but changes the request and so the saved recording.
- **What the model filed.** Things kept: 162 in 59 notes; no item over 8 things, none at the cap of 24. Places: 26 said, 2 carried from a note before, 83 none. 4 notes on a day other than the day made. To-dos found: 32, of which none would remind now (none has a date today or later).
- **The 15 questions the owner has asked on the phone** (stored in `answer_trace`), answered on the phone's own path: before sorting, 3 by a sentence and 12 by a list (5 of them closest notes only); after, 6 by a sentence and 9 by a list (5 closest only). None unanswered either way.
- The result (report and recorded replies, real note text) is kept outside the repository in `C:\jeffsource\stash-rehearsal\run1`; a replay from it costs nothing.
- Not the phone exactly: default settings, no outing card, no alarms; the network path of the tool had not been tried before this run and worked.

### What a read-through of the rehearsal found (a Fable agent read all 111 notes; the lead checked the totals, not each finding)

L-numbers are a note's header line in `run1`'s report. No note text is given here.

- **Overall:** about 70 notes sorted clearly better than by the phone's rules (the phone had 85 of 111 as "other", the model 8), about 28 the same, about 13 worse or wrong (9 plainly: L111, L135, L205, L255, L383, L459, L688, L703, L709; 4 better overall with one error that matters: L451, L521, L629, L679).
- **Days:** of the 4 notes moved to another day, 1 is right (L592) and 3 are wrong (L255, L703, L709): a weekday or month said of something still to come (a delivery, a refund) became the day it happened, once 11 months back. One "last night" was not moved (L451). Two items have a blank day (L289, L358).
- **To-dos:** of 32, about 15 are real, 13 are stale "tonight" or "about to" chatter, 3 were never said (L111 a one-word note, L383, L688), and one more (L282) is doubtful. Two dates were missed (L342, L87), both past now.
- **Shop lists:** the model stops at 8 things as its instruction says (4 items sit at exactly 8; L521 lost 2 things, L688 one). L679 is split into 4 items and only the first has the shop; L688 has the shop on one item and about 12 purchases filed as stock at home. So "last purchases at ..." names 1 of about 20 things (questions 14, 15).
- **Other:** a shop attached to eating at home (L198); misheard names kept as new names (2 places, about 6 titles); a generic word filed as a place (L87, L364, L662); a thing filed under the wrong name, which shows in two answers (L629); facts dropped or thinned in about 8 notes (L459, L135, L224, L637, L205, L668 among them).
- **The 15 questions after sorting:** 3 right sentences, 2 right in date but incomplete (14, 15), 1 wrong (question 1: counts 31 things to do where about 15 are real, and leads with five-week-old "tonight" items), 4 useful lists (two of them with the right notes lower than before), 5 closest-notes-only (4 honestly so, 1 misses the note that answers it).
- **The report lacks:** the filer's "now" mark (so card 62's guard could not be judged on real notes), blank days, items whose text is the note cut at about 80 characters, and a count of lists that stopped at 8.
- **Conclusion:** sorting the earlier notes on the phone as things are would harm no data but would add about 16 false or stale to-dos and 3 wrong days, and give partial shop answers. Fix first, in this order: days (a due or arrival word is not the day it happened; the phone refuses a moved day without a past-day phrase and fills a blank one); to-dos (a need or want only; nothing from a one-word note; "tonight" items from old notes expire); purchases (one item a shop visit with the whole list, no stop at 8; the note's shop on every purchase item). These join card 52b part B (item 9), which was already to be done before the recording is remade; replaying `run1` after the phone-side fixes costs nothing, a changed instruction costs about 10 cents to run again on the copy.

## 2026-12-26: card 63, the phone's side of what the rehearsal found (PC only)

- Built by a Sonnet agent to the lead's design, checked by the lead (diff read, all tests, both gates, the debug app, a replay). Card [63](cards/63-rehearsal-fixes-phone-side.md) has the rules. Nothing installed, sent or spent.
- **Days:** a time still to come ("by Saturday", "sometime in January" said in December, a month and day ahead, "next", "in two weeks") is no longer the day a thing happened: the item is on the note's day. "Five minutes ago" is the note's day. A bare weekday is still the past one, so the "on Sunday" said on a Saturday (L255) is not caught.
- **To-dos:** a one-word note gives none; a to-do first found in an old note whose life is over (14 days after its date, 90 with none) is stored stopped at once instead of waiting for the daily upkeep.
- **Purchases:** a bought item with no place takes the one place the note's happenings name.
- **Replay of `run1` (free), before and after:** notes with a day other than the day made 4, now 2 (L592 right, L255 not caught); items with no day 2, now 0; to-dos 32, now 31, of which 23 open and 7 stopped; purchase items with no shop 2 left. The 15 questions: 6 by a sentence, 9 by a list, as before. Still there, for the instruction (card 52b part B, whose table now lists them): about 8 "about to" to-dos with no date, 2 never said, lists stopped at 8 (4 items), "we have ..." in a shop filed as a fact, a plain word as a place.
- **The replay tool** had to change: the fixes alter what goes with a later note (a related item's kind or open mark), so 9 of 111 requests no longer matched the recording letter for letter; it now falls back to the reply recorded for the same note and day, and counts them. The same will be true on the phone: nothing is wrong, the requests are simply not the ones recorded.
- 1677 tests, 0 failed, 2 skipped. Scorecards unchanged (A 39; model-filed A 44; W 0, I 0), the saved recording replays. Spoken group A 15, B 0, C 0, P 1, M 1: `w06` from B to A, floor A raised to 15.

## 2026-12-26: card 52b part B, the instruction f5: built, and run 1 missed one floor

- **Built** by an Opus agent to the card, checked by the lead (diff read, all tests, the plain gate). The instruction's changes are the card's two tables, with three changes by the lead: the old "to_do for something they mean to do" is replaced by the new sentence, not kept beside it ("mean to do" also fits "I'm going to go pick up Maisie"); the plain-place rule says "a bare word that does not say which place", and adds that a place named by what it is ("the library", "the bank", "the post office", "the dentist") is still a place, because six sentences of the set, and the instruction's own examples, have such a place on something that happened. In the rehearsal two of the three "generic place" notes were to-dos ("the store"), which the rule allows; only "outside" on a reading is mended by it.
- `MAX_THINGS` 24, `KEEP_THINGS` gone. 17 new sentences, `k73` to `k89` (the card's eleven and the rehearsal's six), with `remind` and `at_place` marked where given (no floor of their own). A new set, `:app:scoreFiler -Pset=spoken`, for item 8: the real model on card 58's 45 notes beside the hand-written stand-in, no floor. Two rehearsal counters went (asked for 8, kept 24: now one number), so a new rehearsal report lacks those two lines.
- **Run 1 (paid, invented sentences only): $0.0675**, 89 of 89 filed, 467,385 tokens in and 41,548 out. More than the card's 5 cents: 89 sentences, not 83, and an instruction about 600 tokens longer, not 150.
- **Floors:** place, act or type wrong 2 of 90 (floor 1 in 60): **missed**, `k13` and `k33`. Things missed 2 of 109; things not said 0; bought against to-buy 0 of 90; `now` on a past purchase 0 of 28; wrong parent kind 0 of 54; place of a wrong kind 1 of 54 (`k61`, as under f4). No floor: place, act or item missing 3 (`k13`, `k17`, `k41`); `now` missing 1 (`k03`, as under f4); day wrong 0 of 61; carried place or correction not made 1 of 8 (`k41`); reminder against to-do 0 of 2; outing words 0 of 2.
- **The new sentences all came out as wanted:** fourteen things in one item, the candles on the note's day, "reminder to" marked, "needs to remember to" not, both outings kept as said, Garden Gate, two shops as two items, "we have ... so far" as one purchase of four things, "going to go pick up" not a to-do, the kettle and the refund on the note's day, "cancel" as other, no shop on the soup at home.
- **What moved that was not meant to** (all four right under f4, 2026-12-25): `k13` ("need chicken thighs next time I'm at Costco"): place "next time I'm at Costco" and no act, from the outing sentence. `k33` ("my sister called about the wedding"): musing, not happened; the new sentence had put "or musing" beside happened. `k17`: the act "bought" not given on "I want to get a drill from ...". `k41` (a spoken correction): filed as other with the link, so the thing was not carried. Whether `k17` and `k41` are the instruction or the model's run-to-run difference is not known: one run each.
- **After run 1, by the card's rule (one rewording, one more run 1):** the outing sentence now ends "when they name the place ("next time I'm at Finch's"), place is the name alone, Finch's", and "or musing" is gone. Run 2 was not made. The filed gate cannot run while f5 is in the tree.
- **The owner, 2026-12-26, when told a second run would pass the 16 cents approved: "Haha - feel free to go up to $1.00".** Taken as the ceiling for this card's paid runs on invented notes; not as an answer about sending the real notes again.
- **Second run 1 (the reworded f5, commit `6b62977`): $0.0661, every floor met.** Place, act or type wrong 1 of 90 (`k64`, "my landlord texted about the lease", filed as a musing); things missed 1 of 109; the rest 0, `k61` as before. `k13`, `k17`, `k33` and `k41` right this time.
- **Third run 1, with "musing for a passing thought, never for something that took place" added: $0.0669, two floors missed.** Place, act or type wrong 4 of 90 (`k33`, `k44`, `k64`, `k74`); bought against to-buy 1 (`k74`, the candles filed as a to-do). The clause was taken out again: both "called" and "texted" were still musings with it.
- **The cause is not one sentence. Across the three f5 runs 14 replies were wrong or incomplete, and 12 of them were replies the model gave without thinking first** (no `thinking` block; the other two are `k41` twice). The model (Haiku 5.5, effort "low") thinks before about half its replies: 36 of 72 under f4, 52, 44 and 49 of 89 under f5. Without thinking, f5 goes wrong about 1 time in 10 (12 of 122); with it, 2 of 145. Under f4 the 36 unthought replies of 2026-12-25 had none wrong. So the longer instruction is harder to apply in one pass, and one run of 89 cannot tell two wordings apart: the same wording gave 2, then (two sentences changed) 1, then (one clause more) 4. **A floor of 1 in 60 on a single run is inside the noise.**
- **The fix: effort "medium" in the filer's request (`FilerRequest.EFFORT`; it was "low").** The service's pages (read 2026-12-26 by an agent): effort is low, medium, high, xhigh or max; medium is the default; at lower levels the model "can skip thinking entirely for simpler problems"; no level and no `thinking` setting guarantees a thinking block (a fixed thinking budget is refused for this model); sampling fields are not accepted, so a run cannot be made repeatable; thinking is billed as output.
- **Fourth run 1 (f5 as committed in `6b62977`, effort medium, commit `93eea5c`): $0.0777, every floor met with nothing wrong at all.** Place, act or type wrong 0 of 90; things missed 0 of 109; things not said 0; bought against to-buy 0; `now` on a past purchase 0 of 28; wrong parent kind 0 of 54; place of a wrong kind 1 of 54 (`k61`, as always); nothing missing, no day wrong, 0 of 8 carried places or corrections missed, reminder 0 of 2, outing 0 of 2. 61,420 tokens out against about 40,000 at low: 0.087 cents a note, from 0.075. One run: the noise at medium is not measured.
- **To keep in mind:** a wording cannot be judged at effort low from one run of this set. If the cost or the wait ever argues for low again, measure three runs each.
- **Run 2, the recording, made twice (171 requests each, all answered): $0.1455 and $0.1458. Neither passes the filed gate, each for one reply the model happened to give.** Both: 0 requests not recorded, I 0.
  - First (`scorecard-replies-20261226-first.json`): whole corpus A 48, B 32, C 8, N 4, P 7, M 13, W 0; probe A 41, B 11, C 6, P 2, W 0. **Bar missed: total N 4, floor 5.** `q075` ("When did I last service the boiler?", never noted) lists the kettle note, because in one of the gate's two filings the model gave "boiler" among that note's `other_words`.
  - Second (`scorecard-replies-20261226.json`): whole corpus A 45, B 35, C 8, N 5, P 7, M 12, W 0; **probe W 2 (`q047`, `q048`), ceiling 0.** In the probe filing the model left `thing` empty on "Pool test: pH 7.4, ..." (in the whole-corpus filing it gave "pool"), so the newest reading was not tied to the pool and the answer gave the older reading as the last one, as a sentence. The readings themselves were filed right both times.
  - Under f4 (2026-12-25) the one recording made passed: A 44, B 39, C 6, N 5, P 7, M 11.
- **What this says:** the second is a real fault of the phone, not of the instruction: a confident "last reading" that skips a newer note holding the same measures, whenever the filer leaves the subject out. It would happen on real notes. Mend it on the answering side (which changes no request, so the second recording still replays and the gate can be passed with nothing more spent): the newest note with readings of the measures asked for must be seen even with no subject, by its words, or the answer must drop to a list. The first shows that one loose search word from the model can turn "no note" into a list; that is a miss, not a wrong answer, and is left as it is for now.
- **Do not record again in the hope of a pass.** Two recordings, two different single-reply failures: the filed gate is sensitive to one reply in 171.
- Seen by the lead while reading these failures: the text of the held-out note `n088`, and the ids (not the text) of five held-out questions of the "never" group, printed by the failing bar.
- Spent on this card: $0.5695 (four runs of the 89 sentences, two recordings), of the owner's $1.00. Today in all: $0.6642.

## 2026-12-26: card 64 (a reading filed with no subject still counts), PC only; the filed gate passes under f5

- **Why:** the second f5 recording failed the filed gate only on probe W 2 (`q047`, `q048`): the model left the subject off a pool test in one filing, and the phone gave the older reading as the last, in a sentence (entry above). A look at the rehearsal's copy of the real notes (counts and measure names only) showed the same shape there: 4 of 14 readings have no subject, three measure names exist both under a subject and under none, and one reading note with no subject names its subject in its own words. It also holds one subject split in two by the filer; not this card.
- **Built** by a Sonnet agent to card 64, checked by the lead (diff read, all tests and the three gate runs made again). On the reading side only: nothing stored, no request and not `Lookups.matching`. (1) A reading with no subject is read as the subject's when its note's words name exactly one subject that has the same measure. (2) A session is the whole record. (3) A newer reading that is still without a subject, of the measure asked for, turns the answer into the list "Notes that match:" (the newer note first), written by code, the hosted model not asked. No new wording.
- **Lead's run (the gates 15:15, the unit tests from scratch 15:19):** 1691 unit tests, 0 failed, 2 skipped (11 new; 7 of them failed before the change). Plain gate: all bars hold, A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0. **Filed gate with `scorecard-replies-20261226.json`: all bars hold**, 0 requests not recorded, 0 replies not asked for; whole corpus A 45, B 35, C 8, N 5, P 7, M 12, W 0, I 0; probe A 39, B 12, C 7, P 2, M 0, W 0. `q047` and `q048` are now right sentences (7.4 as the last, 7.8 before it; the test with all three values). With the `-first` recording: only total N 4 (floor 5), as before. Nothing spent.
- **Found while building:** nothing in the app calls `Lookups.readings`, so the hosted model has no readings tool today (card 08 wrote it as one). The card said otherwise and is corrected.
- **Limits:** someone who logs the same measure with no subject for himself and under a name for something else gets the list, not a sentence, for the named one whenever his own is newer. A long note that names the pool in passing and holds a pH of something else is read as the pool's (the note is shown under the answer). A note that only names a Private subject is still drawn, as before (the open question in the handoff).
- Not checked on the phone.

## 2026-12-26: card 52b's last pieces: the recordings, `s32`, and item 8 (the model on the 45 spoken-shaped notes)

- **Tidied (commit `0ba8504`):** the f4 recording and the `-first` one are removed; `scorecard-replies-20261226.json` is the one kept. `s32` in `spoken/filed.jsonl` gives no `when`; `w06` was already A (card 63), so no spoken floor moved (A 15, AB 15, ABC 15, P 1, M 1, W 0). `FilerScoreTest.theSpokenSetSaysWhereAReplyDiffersFromTheStandIn` made its "when" difference by taking `s32`'s away, failed, and now adds one instead. After that: 1691 unit tests, 0 failed, 2 skipped (15:27); the plain gate and the filed gate hold.
- **Item 8, `:app:scoreFiler -Pset=spoken -PmaxCents=8`, 15:27 to 15:33 (paid, invented notes only; the owner's "yes all", D107): $0.0582**, 245,723 tokens in and 67,329 out, 0.129 cents a note. Dearer than the 4 cents expected and than the 0.087 cents a note of the kinds set: these notes are longer, and at effort "medium" the thinking is paid for as output. Replies: `app/build/reports/filer/replies-20261226-152742.json` (not in git; a clean removes it).
- **Two of the 45 were not filed by the model: `s10` and `s25`, the two longest rambles, each stopped at the 4,000 tokens the filer allows for a reply (`FilerRequest.MAX_TOKENS`), thinking included.** The phone then filed each itself, as it does when the service fails, and the 0.26 cents each cost bought nothing. Under f4 at effort "low" the rehearsal on the real notes had no such stop (0 of 111). So effort "medium" (D108) has a price the kinds set could not show: a long spoken note can run out of room. His own notes are often long. **To mend before "Sort earlier notes" is used, and better before f5 is installed.** The limit is part of every request, so raising it for all notes stops the recording replaying; asking once more with more room only when a reply was cut changes no recorded request. A card is to be written.
- **Against the hand-written stand-in (no floor):** 20 of 45 notes the same. Differences in the other 25: things 13, place 11, type 8, act 6, when 5, item missing 4, item added 4. Not read one by one by the lead. What can be seen from the list: a plain place is still given as a place on many items ("the workshop", "the garage", "online", "the reservoir", "the point"); a follow-on "and a new blade for the hacksaw, almost forgot" was filed as a to-do, not a purchase; "we should take Maisie for her birthday" and "Maisie wants to go again Sunday" became to-dos; "ordered pizza" is bought where the stand-in says eaten. Some of these are the stand-in being stricter than the instruction. Whether they change any answer is not known: the 17 walk questions run only on the stand-in. Running them on these recorded replies would say, for free; that is not built.
- Spent on card 52b: $0.6277 of the owner's $1.00. Today in all: $0.7224.

## 2026-12-26: card 65 (a reply cut short is asked for once more), PC only; the paid check not yet run

- **Built:** when the filer's reply stops at its 4,000 tokens, the same request goes once more with 16,000 (`FilerRequest.MAX_TOKENS_AGAIN`) and up to 120 seconds; cut again or no reply in time, the phone's filing stays and it is not tried again. The first request is byte for byte what it was, so the recording replays: the filed gate shows 171 filed by the model, 0 requests not recorded, 0 replies not asked for. 1711 unit tests, 0 failed, 2 skipped (16:59); the plain gate holds.
- **Checked on Anthropic's pages before choosing:** thinking counts toward the limit; a cut reply with an output format cannot be continued ("Resumable Messages" gives no token for one, and would add a field to every request); 16,000 is the suggested room for a request that is not streamed.
- **Found while building (the builder, Sonnet):** the second request would have gone for a note made Private, binned or corrected while the first was out. Now the note is looked at again first, and what would go with it (word list, related items, day) must be what went (rule 7; six pipeline tests).
- **Found, older than this card, not mended:** a note whose words are corrected while a request is out ends `DONE` with the filing of the old words and is not read again (seen with a probe assertion in `FilerPipelineTest`, then removed). It happens with one ordinary request too. Needs its own card.
- **Item 8's saved replies** (`app/build/reports/filer/replies-20261226-152742.json`) no longer replay as they are: the two cut notes are asked again and nothing is recorded for that. A copy with each cut reply doubled replays (43 of 45).
- **The paid check, when the owner says yes:** `:app:scoreFiler -Pset=spoken "-Ponly=s10,s25" -PfirstTokens=1500 -PmaxCents=3`. The first request's room is cut to 1,500 for that run only, so that both notes are certain to be asked again (sent alone they go with fewer related items and might not be cut). It measures what the second request costs and how many seconds it takes against the 120 allowed.
- Nothing sent, nothing spent on this card so far.

## 2026-12-26: card 66 (words changed while a note is being read are read again), PC only

- **The fault** (found while building card 65, older than it): `ExtractionRunner` took the note once, waited for the rules and the model, then stored and wrote `DONE` over the `PENDING` a correction had set meanwhile. The note kept the filing of the old words and was never read again.
- **Built** (Sonnet builder; the lead read the change and ran the tests): inside the storing transaction the note's words are compared with the words that were read. If they differ nothing is stored, the state and the attempts stay as the correction left them (`Outcome.WordsChanged`), and the pass asks to run again at once. A failed try on changed words is written but not counted. `DbgCode.WORDS_CHANGED` carries the thrown-away reply's tokens.
- **Why thrown away and not stored first:** what follows a filing (a reminder, a to-do closed, an older note pinned, a loan marked returned) would run on words he had just corrected (D110).
- **Result:** 1720 unit tests, 0 failed, 2 skipped (19:33, run by the lead with `--rerun`); the plain gate passes; the filed gate passes with 171 filed by the model, 0 requests not recorded, 0 recorded replies not asked for. The request is unchanged, so the recordings replay.
- **Left as they are:** "Read it again" tapped while the same words are out is not acted on; a correction in the milliseconds between the store and the hooks still has the hooks run on the old reading (the note is then read again); the `NUMBER_BLANKED` and `DOWNGRADED` events can be written for a reading that is thrown away.
- **Cost to know:** the reply to the old words is paid for and buys nothing (about 0.09 to 0.13 cents; in the day's spending, on no note). Nothing new is sent: a corrected note already goes again (D107).
- Nothing sent, nothing spent. Not installed. No phone check (hard to time; optional in the card).

## 2026-12-26: card 65's paid check: passed

- **Owner:** "paid check yes" (typed 2026-12-26, evening). Run at 19:34 from the PC, at commit `aa89921` (cards 65 and 66): `:app:scoreFiler -Pset=spoken "-Ponly=s10,s25" -PfirstTokens=1500 -PmaxCents=3`. Sent: the two invented long notes `s10` and `s25`, each alone. Report `app/build/reports/filer/report-20261226-193448.txt` (lost on a clean).
- **Result: pass.** Both first replies were cut at the 1,500 tokens set for this run, both were asked again, both were filed by the model (8 and 7 items).
- **The second request:** `s10` 4,951 tokens in, 5,596 out, 21.3 s; `s25` 5,268 in, 5,359 out, 22.4 s. 120 seconds are allowed and 16,000 tokens: about a third of the room and under a fifth of the time.
- **Cost:** $0.00902 for the run (0.45 cents a note, both requests). The second request alone is about 0.33 cents, so a real cut note (first reply 0.26 cents at 4,000) costs about 0.6 cents, against the 1.1 at most that the owner was told.
- **Seen:** both second replies needed more than 4,000 tokens (5,596 and 5,359) though each note went alone with no related items. So at effort "medium" these two notes are cut at 4,000 every time, not by chance, and long spoken notes of this size will cost about 0.6 cents each, not 0.129. How many of the owner's notes are that long: the rehearsal under f5 will say (count its `asked again` lines).
- **Spent today:** $0.7314 ($0.7224 before, $0.0090 here).

## 2026-12-26: the rehearsal run again under f5 at effort "medium" (owner: "rehearsal again yes")

- **Run** at 19:37 from the PC, commit `87d5fd2`, same copy as the morning (`C:\jeffsource\stash-safety-46`), `:app:rehearseFiler ... -Psend=yes -PmaxCents=20 -Pquestions=asked`. A free count first gave the same 111 eligible notes (4 Private, 7 pinned, 12 with no words left out). It took 10 minutes 40 seconds. Result kept in `C:\jeffsource\stash-rehearsal\run2` (real note text); `run1` deleted after the comparison.
- **Cost:** 546,263 tokens in, 124,287 out: **$0.1168** (the morning's run $0.0947; the app's own estimate still says 8 cents and is too low at "medium"). About 0.105 cents a note. **Spent today: $0.8482.**
- **No reply was cut:** 111 requests, 111 ended normally; the largest reply 3,415 tokens of 4,000, 2 over 3,000, 10 over 2,000. So card 65's second request was not needed on these notes, but two came within a fifth of the limit.
- **Counts, morning then now:** to-dos 32, 22 (19 open, 2 stopped at once, none would remind now); notes on a day other than the day made 4, 2; places said 26, 30; things kept 162 in 59 notes, 169 in 63. The 15 asked questions: 6 by a sentence and 9 by a list both times.

### Read-through (a Fable agent read both reports whole and matched all 111 notes; the lead checked the totals and four of the findings, L46, L255, L325, L624, not each one)

L-numbers are a note's header line in `run2`'s report. No note text is given here.

- **The 13 notes that were wrong in the morning:** 8 are right now, 2 better but not right (one names no subject, one still leaves the note's main fact out), 1 unchanged (L255: a weekday said in a note is taken as an earlier date, and the reading's time goes with it), 1 wrong in a new way (L451: the "last night" item is dropped where it was filed on the wrong day), 1 worse (L624: the event is gone and two to-dos are one, under a title cut mid-phrase).
- **Days:** of the 2 moved, 1 right (L588), 1 wrong (L255). One item still has no day (L289). Wrong days 3 in the morning, 1 now.
- **To-dos:** of 22, 18 real (two with dates read and rightly over, L90 and L346), 3 stale chatter (all from L46), 1 inferred and not said (L331), none never said. The morning: about 15 real, 13 stale, 3 never said. No real to-do was lost.
- **New faults (right in the morning):** 3 clear: L46 (a plan only being weighed became three open to-dos, one with a non-place as its place), L325 (a weekday filed as the place; the phone's rules do the same), L624. 7 smaller: a second fact dropped (L420, L451), a reading's title without its value (L655; the value is stored), a garbled word as a place (L315), garbled words as a purchase (L567), a verdict lost (L481), L331.
- **Titles:** 8 model titles ran past 80 characters and are stored cut mid-phrase (2 in the morning): L225, L231, L463, L469, L487, L612, L624, L642. The cut is the phone's, not the model's.
- **The 15 questions:** 8 better (real to-dos listed in place of stale ones; the right notes higher or now present; a whole purchase list in place of one thing), 7 the same, none worse.
- **Overall:** about 78 of 111 clearly better than the phone's rules, about 30 the same, 3 worse or wrong (L46, L255, L624); the morning's read-through had about 70, 28 and 13 (the two readers' bars may differ a little).
- **Verdict (the reviewer's, and the lead agrees on the counts it checked):** f5 at "medium" is better than f4 at "low" on the real notes, and nothing found is a reason to keep the filer off the phone. For a later change to the instruction or the phone's side: a plan being weighed filed as to-dos, a weekday taken as a past date, a second fact dropped from a note with several, titles over 80 characters, non-places as places.
