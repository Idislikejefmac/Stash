# 26h · On a note: listen, fix the words, write it out again, remove the recording

*Status 2026-11-24:* Installed and checked on the phone in part (2026-11-24); see the log. (An older status line below is as of its own date.)

Read [00-READ-FIRST.md](00-READ-FIRST.md) first. Part of the card 26 split ([index](26-voice-notes-with-audio.md), D77, D80, D82).

## Goal

A note that has a recording can be heard. While hearing it he can put the words right, ask for it to be written out again, see what was written before, and remove the recording while keeping the words. This is the owner's reason for the whole feature: a wrong transcription no longer has to become "the fact".

## Depends on

26b (the stored formats; its `AudioDecoder` only as the playback fallback in "Notes and risks"), 26c (`RecordingInfo`, `transcriptions`, `recordings.remove`), 26f (`askAgain`, offers), 26g (notes with recordings exist; its row status lines). 16d for the pattern it copies (one composable draws stored media; `FLAG_SECURE`; the Private stopgap). If 16d is not built yet, this card sets `FLAG_SECURE` on `MainActivity` itself, exactly as 16d item 1 and D80 say, including the debug-only toggle.

## Context

Read first: `ui/MainActivity.kt` (the Notes list: each note is a row with its text, "Read it again", "Correct a word", the Private switch and delete; there is **no page for one note**, do not build one), `ui/MainViewModel.kt`, `ui/PrivateLabel.kt`, `domain/Corrector.kt` (`CorrectionLearner.learn` and `replaceWord`), `Repository.correctWord`.

**One honest fact shapes this screen.** The engine is deterministic: the same model on the same recording writes the same words. "Write it out again" therefore helps only when something has changed: a different model pack is installed, the first attempt failed, or the note was written out by an older engine. Otherwise the useful thing is to **listen and fix the words by hand**, and the screen must say so instead of offering a button that does nothing.

Rules kept from the decisions:

- A recording is played **only inside `MainActivity`**, the one reading activity, never from a notification, a widget, the capture screen, or a spoken answer. There is no media notification, no lock-screen control and nothing sent to a car or watch display.
- A recording on a Private note is behind the second unlock (card 02's `PrivateContent { }`; until card 02 exists, the same tap-to-show stopgap 16d uses).
- Nothing decrypted is written to disk. A recording is small (a three-minute note is about half a megabyte), so it is decrypted into memory to play.

## Scope

### A. Playing (`ui/audio/`, `audio/NotePlayback.kt`)

1. `NotePlayback`: given an attachment id, reads the bytes through `Repository.attachments.openBytes` on a background dispatcher, wraps them in a `MediaDataSource`, and plays with `MediaPlayer` (speech content type, media usage, audio focus requested and honoured). `play`, `pause`, `seekBy(-5 s)`, `position`, `duration`, `stop`. One recording plays at a time. The bytes are dropped on `stop`.
2. It stops at once when: `MainActivity` stops; the app locks (`AppLock.lockNow()`, when card 02 exists); the screen turns off; audio focus is lost; the note is deleted or its recording removed. It never creates a `MediaSession`.
3. `NoteRecording(captureId)`, **the only composable that plays stored sound**, under the note's text: **Listen · 0:12** (Play/Pause, at least 56 dp), a position bar, **Back 5 s**. A recording that cannot be opened shows "Recording missing" and no crash. A soft-deleted note shows nothing.
4. Private notes: until card 02, the control is replaced by "Private recording · Show" and appears after the tap, until the app leaves the foreground; with card 02, wrap it in `PrivateContent { }` and delete the stopgap. Nothing else decides whether a private recording can be played.

### B. Looks wrong (the fix panel)

5. Each recorded note's row gains **Looks wrong**. It opens a panel over the list (a composable, not a new activity) with:
   - the player from item 3;
   - the note's words in an editable field, and **Save**: this is the existing text-correction path (`captures.updateText`, a `TEXT_CORRECTED` revision, the note is read again). Before saving, show the single-word changes found by `CorrectionLearner.learn(before, after)` as ticked lines, "Remember: Cabot → Cavit", so that each becomes a correction rule and a word in the word list as "Correct a word" does today. He can untick one;
   - a line saying how it was written out: "Written out by Stash (Moonshine base) on 12 Nov";
   - **Earlier versions**: `transcriptions.history`, collapsed: the first writing-out (`raw_text`) and any later ones, each with its date and model. Read-only.
6. **Write it out again** is shown in the panel only when it can change something:
   - the note is in `GAVE_UP` (label: **Try again**);
   - or the installed model's id differs from the one that wrote the current words (a different or newer pack);
   - or two packs are installed (label: **Try the other model**).
   Otherwise the panel shows the sentence: "The same model would write the same words. Listen and fix them here."
7. It calls `transcriptions.askAgain` and shows "Writing it out…". When the offer arrives (26c `OFFERED`): "New: … / Now: …" with **Use the new words** (`transcriptions.use`: the words change, the note is read again, `raw_text` and every earlier version stay) and **Keep mine** (`keepMine`). If the same words came out: "The same words came out."
8. **Remove the recording**, at the bottom of the panel. It asks first: "Remove this recording? The words stay. It can't be brought back." with Remove and Keep. Remove calls `recordings.remove` (the row, the key and the file go at once). If the note has **no words**, the question is "This note is only this recording. Remove the note?" and Remove calls the existing `Repository.deleteCapture` (the 30-day bin, like any note).
9. Opening the panel marks nothing and sends nothing. Closing it without a change leaves the note exactly as it was.

### C. States on the row

10. Replace 26g's minimal status lines with the full set: "Writing it out…" (a pass is running), "Not written out yet · Listen", "I couldn't write this one out · Listen · Try again", "No words heard · Listen · Remove". A note whose recording was removed looks like any other note, with one small line in the panel's history: "Recording removed on 3 Dec".

## Out of scope

A page for one note; card 09's capture page will later show the same panel (see the index's list of lines to change). Playing recordings from search results or answers (they open the note's row). Sharing or saving a recording out of the app (the app contains nothing that exports sound; the index lists this as a question for the owner). Trimming or editing sound. Playback speed. The doubtful-words mark (26i). Storage totals and deleting many recordings (26j).

## Acceptance checks

**Unit tests (Robolectric with a seeded database, a fake `NotePlayback`, a fake transcriber)**

- A note with a recording draws the Listen control; one without draws none; a picture attachment is not offered as a recording.
- A `sensitive` note draws "Private recording · Show" and no control; after Show it draws it; after the activity stops and starts it is hidden again.
- Playback is stopped by activity stop and by removal; `MainActivity`'s window has `FLAG_SECURE`.
- Fix and Save: `text` changes, `raw_text` does not, one `TEXT_CORRECTED` revision, a ticked single-word change becomes a correction rule and an unticked one does not, the note goes back to be read.
- "Write it out again" is absent when the current writing-out came from the installed model and only one pack exists, and the explanatory sentence is shown; it is present for `GAVE_UP`, for a different model id, and for two packs.
- Offer, then Use: words replaced, history has both. Offer, then Keep mine: words unchanged, history has both.
- Remove on a note with words: recording gone, words and history stay, the confirmation was required. Remove on a wordless note: the capture is soft-deleted, never left empty.
- A fake playback that fails to open gives "Recording missing".

**Real phone (S25 Edge); experiment log, "Card 26"**

- Record "Total Wine has the Cavit Pinot Grigio for eleven ninety nine". In Stash, listen to it. Fix "Cabot" to "Cavit" in the panel with the rule ticked. Record the sentence again: the new note says Cavit.
- Listen on the speaker, then with the phone to the ear or on headphones: note which output Android chose and whether that is what he expected.
- While it plays: press Home (it stops); turn the screen off (it stops); open recent apps (the Stash card shows nothing); try a screenshot (refused).
- Mark the note Private: the control is hidden until Show (or the second unlock).
- Import the tiny pack beside base: **Try the other model** appears; use it; both versions are in the history.
- Remove the recording: the words stay; `adb shell run-as app.stash ls files/att | wc -l` drops by one.
- At 200% font size and with TalkBack: Listen, Back 5 s, Save and Remove are reachable and named.

## Notes and risks

- Whoever is nearby hears a recording played on the speaker. There is no warning for ordinary notes (it is his own voice saying what the screen already shows); a Private note has already asked for the second unlock.
- `MediaPlayer` with a `MediaDataSource` and Ogg Opus: medium to high confidence. If it refuses the stored format, decode with 26b's `AudioDecoder` and play the samples through `AudioTrack`; say which was used.
- Before card 02, anyone holding the unlocked phone can open Stash and listen to every recording that is not Private, just as they can read every note today. That is the stated condition until the hardening block (D77 accepted it).
- Do not pass sound or decrypted bytes through an `Intent` or saved state; hand around ids only.

**Suggested builder: Sonnet.** Compose wiring over repository calls that 26c and 26f already tested; the two destructive actions are single, confirmed calls. Give it to Opus instead if 16d has not been built, because then this card also sets the window flag and the debug toggle.


## What was built, and what differs

Built 2026-11-16 on the PC (JVM and Robolectric tests only; nothing installed, no phone check run).

**Files added**
- `audio/NotePlayback.kt` (the interface, `PlaybackState`, `PlayStatus`; no Android import), `audio/MediaNotePlayback.kt` (the real player).
- `domain/ListenFix.kt` (pure Kotlin: `ListenWords`, `AgainRules`, `RemoveRules`, `RememberRules`, `HowWritten`, `HistoryRules`, `RecordedRowRules`).
- `ui/audio/ListenFixHost.kt` (the interface the composables use, and `RepositoryListenFixHost`), `ListenSession.kt` (which Private recordings are shown, which panel is open), `NoteRecording.kt` (the one composable that plays stored sound), `ListenFixController.kt` (the panel's behaviour), `LooksWrongPanel.kt`, `RecordedNoteRow.kt`.
- Tests: `ListenFixRulesTest` (13, JVM) and `ListenAndFixTest` (21, Robolectric with real Room and encrypted files, a fake player and a fake model id).

**Files changed**
- `data/Container.kt`: `Container.notePlayback`; `Repository.saveFixedWords` and `Repository.recordingRemovedAt`; the "remember a correction" part of `correctWord` is now one private function used by both.
- `ui/MainViewModel.kt` (`listen`, `listenHost`; `deleteNote` stops playback), `ui/MainActivity.kt` (`onStop` calls `vm.listen.onStop()`; the row; the panel overlay), `capture/SavedNote.kt` (`WordsLater.GAVE_UP_LINE`), `audio/AudioDecoder.kt` (`BytesSource` is `internal` so the player shares it).
- Docs: this file, `EXPERIMENT_LOG.md`, the index (build status), and the lines the index lists for 26h in `02-app-gate.md` (item 3a and the unit check), `09-attention-and-repair.md` (item 5) and `00-READ-FIRST.md` (the `audio/` line).

**Playback route chosen: `MediaPlayer` over an in-memory `MediaDataSource`, with the card's fallback built behind the same interface.** `MediaPlayer` first (speech content type, media usage, audio focus requested; a refusal to prepare, or a length it cannot learn, falls through). Fallback: `AudioDecoder` to 16 kHz samples, played through a static `AudioTrack`. Which one ran is in the event `AUDIO STARTED` (n2: 1 `MediaPlayer`, 2 `AudioTrack`); a failure is `AUDIO FAILED` n1 301 (cannot be read), 302 (cannot be decoded), 303 (out of memory). **Neither route has run on a phone yet**: the JVM cannot play sound, so the real player is only compiled, not exercised. The card's confidence ("medium to high") for Ogg Opus from a `MediaDataSource` is therefore unchanged.

**Where it differs from the card, and why**
- **`openRecording`, not `openBytes`.** `openBytes` refuses recordings at run time (26c). The player calls `AttachmentRepository.openRecording` and lives in `audio/`, where the source-scan test allows it. The UI hands ids to it. The scan test is not loosened.
- **The player is given the recording's mime** (`play(attachmentId, mime)`), because the decode fallback needs it; the control has it from `RecordingInfo`.
- **"Recording missing" shows when Listen is tapped and the recording cannot be opened**, not while the row is drawn: opening every recording to check it would decrypt all of them and defeat the Private "Show" rule.
- **The panel is drawn inside `MainActivity`'s window, not in a dialog**, so it has `FLAG_SECURE`. Both questions ("Remove this recording?") are inline for the same reason. A test scans the panel for dialogs.
- **"Looks wrong" is shown only for a note that has words** and is not being written out. A note with no words has Listen and its one way out (Try again after "I couldn't write this one out"; Remove after "No words heard"), as item 10 lists. Letting him type words into a note that is still waiting to be written out could be overwritten by the first writing-out; that is why.
- **The row keeps 26g's lines** ("Voice note, 0:12 · Writing it out…" and its siblings) and adds the buttons after them, instead of rewording them ("Not written out yet · Listen" is the line plus the Listen control).
- **"Try the other model" is offered when two packs are installed, but the engine still chooses a pack by its own order (base first, memory permitting, `PackChoice`).** So with both packs installed the button runs the same model unless memory forces tiny. Making it use the other pack needs a way to name a pack in a request (`TranscribeOptions` and the pass), which is card 26d/26f territory and was not done. The panel then says "The same words came out." Until that is built the button is honest about the result but not about the model; say so to the owner when checking the "Real phone" step for it.
- **Several single-word changes in one Save**: `CorrectionLearner.learn` finds one stretch (up to three words) per edit, so one "Remember" line at most is shown. Two separate fixes in one save learn one rule; the other change is kept in the words only.
- **A rule that "Correct a word" would refuse is refused here too** (an everyday word such as "for", or a change that makes a number): the line is shown ticked but the rule is not made. This is the 2026-11-13 owner decision applied to both paths.
- **Closing the panel stops the sound**, and so does deleting a note (any note). Playing is not stopped when a row scrolls out of the list.
- **Audio focus: a loss or a transient loss stops the sound; a request to duck does not.** Ducking is ignored so that a notification chirp does not end a recording.
- **No `AppLock`** exists (card 02), so `ListenSession.onLock()` is written and tested but nothing calls it yet; card 02's text now says to.
- **`WordsLater.GAVE_UP_LINE` is back to the card's wording**: "Saved. I couldn't write this one out; you can listen to it in Stash."

**Not done**
- No real-phone check of any kind (list in the experiment log, "Card 26h").
- The decode fallback and the screen-off receiver are untested on a phone. The position bar's 250 ms ticker is untested on a long note.
- The doubtful-words mark (26i), storage totals (26j), a page for one note: out of scope, as the card says.
