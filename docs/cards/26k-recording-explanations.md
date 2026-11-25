# 26k · Recordings: the explanation card and what the "What leaves my phone" screen says

*Status 2026-11-24:* Installed and checked on the phone in part (2026-11-24). (An older status line below is as of its own date.)

Read [00-READ-FIRST.md](00-READ-FIRST.md) first. Part of the card 26 split ([index](26-voice-notes-with-audio.md), D67, D82).

## Goal

The switch that keeps recordings explains itself in the same five lines as every other switch, and the screen that lists what can leave the phone says, truthfully, that recordings cannot.

## Depends on

**23** (the `ExplanationCard` composable, `ExplanationTexts`, the "What leaves my phone" screen) and 26g (the `VOICE_RECORDING` capability). Until card 23 is built, the capability's one-line without-it sentence (26g) and the one-time line on the capture screen are what he sees.

## Context

The wording is written already, in `docs/EXPLANATION_CARDS.md` ("Voice notes", "Keep the recording", and the note under them). Copy it; do not rewrite it while building. If a sentence is false for the code as built, stop and say so in the hand-back (card 23's rule).

Nothing in cards 26a to 26j opens a network connection, so the outbound register gains **no row**. A model download would be a row; it is card 26l and not scheduled.

## Scope

1. `ExplanationTexts`: a `CardText` for `Capability.VOICE_RECORDING` from "Keep the recording", with live slots for the measured size per minute (from 26b's default format), the totals (26j), and the model's name and size (26d).
2. Change the `CardText` for `VOICE_CAPTURE` to the revised "Voice notes" text, whose "What it sends" line now depends on whether recording is on.
3. The card is shown in Settings → "What Stash may use", and, through card 23's first-use rule, the first time a recording would be made. "Not now" turns the switch off (the quick note is used) and is remembered as card 23 says. This replaces 26g's one-time line.
4. "What leaves my phone": no new row. The fixed paragraph "Never sent, whatever is switched on" reads "your voice and any recording of it". Under 26f's J2 or J3 nothing changes here (when a recording is written out is not something that leaves the phone).
5. The live state line on the card: "On · 214 recordings, 34 MB · Moonshine base" or "On, but no speech model is added: voice notes are written down by the phone and nothing is recorded" or "Off".
6. If check C2 was blocked, the card's "What it costs" gains the sentence about the locked phone that `docs/EXPLANATION_CARDS.md` gives for that case.

## Out of scope

New capabilities. A download card (26l). Changing what is recorded or kept.

## Acceptance checks

**Unit tests**

- Card 23's test still passes: every `Capability`, including `VOICE_RECORDING`, has a `CardText` with five non-empty lines; no `Outbound` kind was added by cards 26a to 26j.
- The three state lines are produced for the three seeded situations.
- With every sending capability off, the header still reads "Nothing leaves your phone", with recording on and a model installed.

**Real phone (S25 Edge)**

- Read both cards at 200% font size: nothing is cut off. Ask the owner whether any sentence is unclear or untrue and write his words in the experiment log.
- Aeroplane mode for a day with recording on: everything works (the claim "nothing leaves your phone" is checkable this way, and `docs/PRIVACY.md` says so).

## Notes and risks

- Two cards mention the microphone ("Voice notes" and "Keep the recording"). That is one capability doing one thing each: taking a note by voice, and keeping its sound. Keep them two cards of five lines; do not merge them into one of eight.

**Suggested builder: Sonnet.** Copying fixed text into an existing structure, with a test that already exists.

## What was built, and what differs

Built 2026-11-24 on the PC (JVM and Robolectric tests only; nothing installed, no phone check run). No new dependency, no schema change, no new `Outbound` kind, no new preferences file.

**Files changed**
- `domain/ExplanationTexts.kt`: `CardLive` gains `modelName`, `modelReady`, `lockedMicBlocked`, `lockedAskUnlock`, `writtenOutOnlyOpenOrCharging` and `CardLive.kbPerMinute`. The `VOICE_RECORDING` card adds the locked-phone sentence or the screen-off sentence to "What it costs" only when true. New `RecordingCard`: the state line, the variant sentences, and the first-use rule `askBeforeRecording`.
- `ui/SpeechModelSettings.kt`: 26j's `VoiceRecordingSwitchRow` is replaced by `VoiceRecordingCard`, an `ExplanationCard` with the state line. Turning it on without the Microphone permission asks for it; refused, the line says so and the switch stays off. 26j's other Voice notes items are unchanged.
- `ui/MainViewModel.kt`: `cardLive()` fills the new slots (the model's name from the installed pack, `speechModelReady`, the locked-microphone setting and choice, check C1's outcome).
- `capture/CaptureActivity.kt`: a new phase, `EXPLAIN`. When a note would be recorded and the card is due, the card is shown with **Turn on** / **Not now** before anything listens. Turn on records this note and is remembered for good. Not now turns the switch off, takes this note as a quick note, and is remembered for a month (card 23's `FirstUseStore`). 26g's one-time line after the first recorded note is removed (`WordsLater.FIRST_TIME_LINE` deleted).
- `capture/SavedNote.kt`, `ui/MainActivity.kt` (comments only), tests: `RecordingExplanationTest` (11, new), `VoiceRouteTest` (the assertion on the removed line dropped).

**Where it differs from the card**
- Item 3: the card is drawn in Settings → **Voice notes**, where card 26j moved the switch, not in "What Stash may use". It is not drawn twice.
- Item 3, first use: the card is shown only if no recording has been made yet. The flag 26g set when its one-time line was shown (`recording_notice_shown`) now means "a recording has been made". It is set by either answer on the card and after every recorded note. So **the owner, who has had recordings since 2026-11-13, will not see the first-use card**; he reads it in Settings. Because "Not now" also sets the flag, the card is not shown again a month later either: after "Not now" the switch is off, and turning it back on happens in Settings, where the card is. Without this, he would be asked whether to keep recordings on his next note, after 26g had already turned them on.
- Item 3, first use: the card on the capture screen leaves out the counts (there are none before the first recording, and the screen may be over the lock screen). It shows the size a minute and the model's size.
- Item 4: nothing to do. Card 23 already wrote "your voice and any recording of it" in "Never sent". No row was added.
- Item 5: the no-model state line does not carry an "Add the speech model" button. The speech model line directly above the card in Voice notes already has that button.
- Item 6: check C2 passed on the S25 Edge, but a phone can be found to block the locked microphone at run time (26g). The locked sentence follows that remembered fact, so it appears on any phone where recording was blocked while locked. The screen-off sentence follows check C1's outcome constant: it is shown only for J3 (written out only while Stash is open or the phone is charging). It is not shown when locked notes are not recorded at all, because no note is then recorded while locked.

**Sentences not from `docs/EXPLANATION_CARDS.md` (OWNER REVIEW, marked in the code)**
1. When the locked microphone is blocked **and** "When the phone is locked" is "Ask me to unlock first", the page's sentence ("From a locked phone, a note is written down by the phone as you speak and is not recorded.") is untrue: Stash asks to unlock. In its place: "From a locked phone, Stash asks you to unlock first to keep a recording. A quick note instead is written down by the phone and not recorded."
2. State line with no recordings yet: "On · no recordings yet · <model>" (the card gives only the form with a count).
3. Card 23's permission state lines are reused for this card ("Not working yet: the Microphone permission is not allowed." and "The Microphone permission was not allowed, so this stays off.").

**Sentences kept as written but worth the owner's eye** (true of the build as far as the code shows, but loosely worded):
- "kept until you delete the note or the recording": a deleted note's recording stays in the bin (counted in Settings) until the purge, up to 30 days later.
- "They are never sent to a model … Stash's own speech model writes them out on the phone": "sent" means leaving the phone; the on-phone speech model does read them.
- Voice notes card: "The microphone is used only while the "Listening" or "Recording" screen is showing." Leaving the screen while recording keeps the microphone open for up to 0.8 s before the note is saved (26g's grace period).
