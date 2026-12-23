# 10 · Encrypted backup and restore, export in open formats, delete everything

Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

## Goal

A lost or replaced phone does not mean lost notes; the owner can take his data out in formats any tool can read; and "delete everything" really does.

## Depends on

01. Best done after 07 so that every table has real content. **It comes before encryption (card 14) and before the switch to a release build**: both are moments at which a mistake loses the notes, and this card is the safety net.

## Context

Everything lives in one database on the phone (encrypted from card 14 on, with a key that cannot leave the phone). Android's own backup is switched off (`allowBackup="false"`) and must stay off: it would copy a database the new phone could not open, into Google's cloud. So the app makes its own backup.

Design, kept from the first version of the project:

- The backup is a **JSON export inside an encrypted container**, not a copy of the database file. Restoring is an import, so a backup from an older version restores into a newer app and onto a phone with a different database key.
- The container is encrypted **in the app** with a random 256-bit backup key. The key is shown once as a **recovery code** to print or put in a password manager. Whoever has the file and the code can read everything; without the code nobody can, including the owner.
- The file is written through Android's Storage Access Framework to a folder he picks (a cloud-drive folder, or a local folder that a sync app copies elsewhere). The app needs no network code for this.

Library: Tink (`com.google.crypto.tink:tink-android`) for streaming authenticated encryption (AES-256-GCM-HKDF, 1 MB segments). Do not hand-roll cryptography.

`docs/PRIVACY.md` describes this in plain words; keep the in-app wording consistent with it.

**Build it in two passes.** Pass 1: the snapshot, the encrypted backup with a recovery code, "Back up now", restore, JSON export, delete everything. Pass 2: the scheduled backup, QR code, test restore, Markdown and CSV, the in-app privacy page.

## Scope

### A. Export model (`backup/ExportModel.kt`, pure)

1. `Snapshot`: schema version, app version, created-at, and every table **except** `search_fts`, `nudge_log` and `miss_log`: `capture`, `extraction`, `record`, `task`, `reading`, `metric`, `whereabouts`, `subject`, `place_location`, `revision`, `tombstone`, `vocab_word`, `correction`, and whichever feature tables exist when this is built or are added later (`attachment`, `trip`, `trip_stop`, `checklist_item`, `watch`, `watch_seen`; not `answer_trace`, `app_event` or `watch_run`, which are history, not memory). The list is driven by one registry so a new table cannot be forgotten: a unit test fails if a Room entity is in neither the "backed up" nor the "deliberately not" list. Plus settings (not the API key, not the database key, not the backup key).
2. `toJson` / `fromJson` with a `format` number. `import(snapshot)`: upsert by id inside one transaction, then rebuild the search index and run the consistency check. Importing into a non-empty database **merges**: a row with the same id is replaced only if the snapshot's `updated_at` is newer; tombstones in either side win over rows, so a note deleted on the phone does not return from an older backup, and a note deleted before the backup stays deleted. Older `format` numbers are upgraded in code before import, with a test per step.

### B. Backup (`backup/`)

3. Set-up flow (behind the app gate): explain in three sentences; generate the backup key; show the recovery code as grouped characters (base32, groups of four) and as a QR code; require typing back the last group; pick a folder (`ACTION_OPEN_DOCUMENT_TREE`, persist the permission). The key is stored wrapped by a Keystore key like the database key.
4. `BackupWriter`: zip (entry `stash.json`, plus from card 16 one entry per picture, `att/<attachment id>`, holding the decrypted picture bytes; the container encrypts them again) → Tink streaming AEAD → file `stash-YYYYMMDD-HHMM.stashbak` with a small plain header (magic, format version). Keep the newest 5; delete older ones in that folder that match the name pattern.
5. `BackupWorker` (WorkManager): weekly, and after every 25 new captures; also "Back up now". Records the last success and last failure for Settings. A failure three times running shows a line on the main screen ("Backups aren't working: …").
6. `Restore`: from Settings or the first-run screen of a fresh install: pick a file, enter or scan the recovery code, decrypt, show what it contains (dates, counts), import. A wrong code fails cleanly with a plain message. After a restore on a new phone, the entered code becomes this phone's backup key.
7. "Show my recovery code" (behind the gate, with a fresh biometric prompt regardless of grace period). "Make a new code" re-keys future backups and says old files still need the old code.
8. **Test restore:** a button that decrypts the newest backup with the stored key and reports the counts without importing, so he can know backups work.

### C. Export (behind the gate, through the system share sheet or "save to")

9. **Everything, as JSON:** the snapshot, unencrypted, with a warning that the file is readable by anyone who gets it.
10. **Notes, as Markdown:** one file, newest first: date and time, the words as corrected, then each record as a bullet (kind, title, key fields), and for readings a small table. Sensitive notes are included and marked.
11. **Readings, as CSV** (card 07's export, for all subjects). **Tasks, as CSV** (title, state, due words, due dates, created, closed).
12. Replace the prototype's "Export notes as text" with these.

### D. Delete everything

13. Settings → "Delete everything": explains what goes (all notes, the word list, settings, the API key, the backup key) and what does not (backup files in his folder, which he must delete himself; text already sent to the hosted model, which the provider deletes on its own schedule: point to the privacy page). Requires a fresh biometric prompt and typing DELETE.
14. Closes the database, deletes the database files and any leftover plain copies, the wrapped keys, the Keystore entries, preferences, picture files, saved diagnostic token tables, the debug dump folder, and cancels scheduled work and alarms. The app restarts as a fresh install.

### E. In-app privacy page

*(Card 23 item 7, 2026-11-24: this page is replaced by a link to Settings → "What leaves my phone" (built by card 23) plus the "short version" text of `docs/PRIVACY.md`. Card 23 did not put the short version in the app, because several of its sentences are not true of the build yet (it says the prototype keeps no sound, and names watches and product lookup); bring that text up to date when this item is built. Card 23 also shows a stopgap line on its screen about "Export notes as text", which hands every note, Private ones and places included, to the app he picks; remove that line when this card replaces the export.)*

15. Settings → "What is stored and what is sent": a short screen in the words of `docs/PRIVACY.md` "The short version", plus live facts: hosted model on or off; number of notes marked private; this month's requests and estimated cost; last backup; whether old unencrypted copies still exist.

## Out of scope

Live sync between devices. Uploading to a server or to Home Assistant directly. Sharing with other people. The sealed inbox.

## Acceptance checks

- **Unit:** snapshot round-trip for a database with every table populated: export, wipe, import → identical rows (compare table by table), search works, consistency check is clean.
- **Unit:** merge import: the same id is not duplicated; the newer `updated_at` wins; a tombstoned row is not restored; a backup made before a table existed imports cleanly.
- **Unit:** the registry test (every entity is listed one way or the other).
- **Unit:** container round-trip with a known key; one flipped byte fails authentication; a wrong key fails; the header is recognised and an unrelated file is rejected.
- **Unit:** recovery-code encode and decode, including with spaces, lower case and a look-alike substitution (0/O, 1/I) handled or rejected plainly.
- **Unit:** retention keeps exactly the newest 5.
- **Unit:** Markdown and CSV exports for a seeded database equal stored expected files.
- **Unit:** delete-everything leaves no file in a temp app directory and no key in a fake Keystore.
- **Real phone, S25 Edge:** set up backup to a cloud-drive folder; "Back up now"; the file appears and is not readable as text. "Test restore" reports the right counts. Note the capture count; uninstall the app; reinstall; restore from the file with the code: every note, task, reading and the word list is back, and a question about an old note works. Log it.
- **Real phone:** leave the phone unopened for a week: a scheduled backup was written (check the folder's dates). If not, record why (battery management, folder permission lost).
- **Real phone:** "Delete everything", then reopen: the app is empty and asks for set-up; `adb shell run-as app.stash ls -R` shows no database.

## Notes and risks

- Some storage providers revoke persisted folder permission or refuse background writes; a week of scheduled backups is the only real test.
- The recovery code screen must not be capturable (`FLAG_SECURE`) and must never be logged.
- Until this card is done, an uninstall destroys the notes. Say so in the hand-backs of earlier cards whenever an uninstall is suggested.

## What was built, and what differs (2026-12-23)

Built and tested on the PC only: section A (items 1, 2), section B pass 1 (items 3, 4, "Back up now" of 5, 6, "Make a new code" of 7) and item 9. **Nothing has been on the phone.** Database version unchanged (5). No new library: Tink came with card 16a.

**Where:** `data/BackupTables.kt` (the registry, and reading and writing the tables as plain rows), `data/SettingsBackup.kt`, `backup/` (`ExportModel`, `SnapshotReader`, `Merge`, `RecoveryCode`, `BackupContainer`, `BackupArchive`, `Restorer`, `BackupFolder`, `BackupService`), `ui/backup/`, words in `domain/BackupWords.kt`. Settings has a button "Back up and restore" near the top.

**In the backup:** 15 tables: the card's list plus `attachment` and `transcription`. **Not:** `search_fts` (rebuilt), `nudge_log`, `miss_log`, `app_event`, `answer_trace`. Settings except keys. One file entry per picture and recording; restored files get new names and keys. Tests fail if a table, column, enum or setting is on no list.

**How data is kept safe**
- Backup: the file is made inside the app, encrypted; opened again and read to its end; copied to the folder as a new file; read back and compared; only then are old ones deleted. A copy that was cut off is removed by the next backup.
- Restore: the whole file is authenticated before the owner is asked; pictures and recordings are written as new files; then one database transaction makes every change. A stop before its end changes nothing. An unused file is removed at once, or by the daily sweep if the app was killed.
- The reader refuses what the app could not live with: unknown columns or enum names, wrong types, a row too big for Android's 2 MB window, odd zip names.

**Changed after the audit (2026-12-23)**
- **Which old backups go.** The newest 5 good ones stay. An older one is deleted only if a newer one that is kept holds at least as many notes, pictures and recordings, has no more files missing, and has recordings if the old one does. So the last full backup stays when later ones have a file missing. What each file holds is remembered on the phone; a file not remembered is read once. A file that can't be opened is left alone and not counted. The folder grows by one file for each time the notes shrink or a file is lost, until a newer backup holds as much again. Counts are compared, not the notes themselves.
- **A new code** no longer shows the old "Last backup". If a folder is set, a backup with the new code starts at once.
- "Last backup" also says how many files could not be read.
- **Older backups after a database change:** every new database version adds a step to `backup/SnapshotUpgrades.kt`; a test fails without it. The frozen file `app/src/test/resources/backup/v5.stashbak` (invented notes, test key 1 to 32) must restore on every later version. Never make that file again.
- Closing the screen in any way drops an opened backup, its key and a shown code. Work that has started goes on.
- Running out of memory ends with a sentence.

**Differs from the card**
- **Merging follows the note, not each row.** Row by row, an old backup would put back the records of a note that was read again since, beside its new ones. Records the owner acted on are kept from both sides; revisions and earlier readings are added up.
- **A note on this phone that was deleted for good before the backup was made goes to the bin**, not away, and only if it was not changed after that. The card says the marker wins; this leaves 30 days to undo. A note taken out of the bin beats its own old marker.
- A picture that is a note's only content is never removed by a restore.
- Two names for the same thing (a few notes made before restoring) become one, by the app's own naming rule, unless only one is Private.
- **Settings are restored only on a phone with no notes.** Always-private words are always added. A restore can switch the hosted model off, never on.
- **Only backups made with this phone's own code are ever deleted**. The file has 8 plain bytes that name the key (a one-way mark), which also tell a wrong code from a damaged file.
- An empty Stash is not backed up, so it cannot push out good backups.
- The code is 56 characters, 14 groups of 4 (32 key bytes and a 3-byte check), with no I, L, O or U; I, L and O are read as 1, 1 and 0.
- `stash.json` is the last entry in the zip, so it can say which files could not be read.
- The JSON export has no pictures or sound (26j item 14) and cannot be used to restore. It goes through Android's "save as" screen, so no readable copy is made inside the app.
- The code is shown and typed only in a window of its own that is always `FLAG_SECURE`, because the developer's screenshot switch (on, on the owner's phone) clears the main window's flag.
- The prototype's "Export notes as text" stays until items 10 and 11.

**Not built:** items 5 (weekly), 7 ("Show my recovery code"), 8, 10 to 15, the QR code, a restore button on a first-run screen (there is no such screen; it is in Settings). The screen says the code will not be shown again.

**Limits**
- Words and corrections have no dates: one removed here comes back from an older backup. For a correction both sides have, this phone's is kept.
- Leaving the screen does not stop a backup or restore, but Android may kill the app in the background; then it has to be done again.
- Which cloud drives let an app pick a folder is not known; Android's own Download folder is refused.

**Phone checks to do, one step at a time:** set up and pick a folder; back up; the file is there and not readable; a screenshot of the code screen fails with the developer's switch on; restore the file on the same phone (nothing doubles, counts the same); the readable file saves; the same with a cloud folder. A restore on another phone, or on an emulator with invented notes, before anyone relies on it. **Do not uninstall Stash to test this.**

### New wording for the owner to approve

- Back up and restore
- Back to Settings
- If the phone is lost, your notes are not. Stash makes one locked file with all your notes, pictures and recordings, and puts it in a folder you choose.
- Stash itself sends nothing. If the folder belongs to a cloud drive or a sync app, that app moves the file. Whoever stores it sees its size and date and nothing else.
- Only your recovery code opens the file. Without the code nobody can open it, including you.
- A folder that is only on this phone is lost with the phone. Copy the backup file somewhere else too.
- Set up backup
- Choose a folder
- Choose another folder
- Next, choose a folder for the backups.
- Back up now
- Include recordings in backups
- Off: the words of your voice notes are backed up, but not the sound.
- Stash keeps the newest 5 backups in the folder and deletes older ones made with the same code. An older one that holds more than the newer ones stays. *(changed after the audit)*
- Make a new recovery code
- Use this if you lost the code or someone saw it. Older backups still need the older code.
- No backup yet.
- No backup opens with this code yet. *(new after the audit)*
- Your recovery code
- Write this down, or type it into your password manager. Keep it away from the phone. Stash will not show it again.
- I have written it down
- Check your code
- Type the last 4 characters of the code.
- That is not the last group. Look at what you wrote down.
- Show the code again
- Continue
- Cancel
- Your recovery code is set.
- Get notes back
- Adds the notes from a backup file to this phone. Notes already here stay, and a newer note is never replaced by an older one.
- Restore from a backup file
- Recovery code
- Type the code that belongs to this backup. Spaces and small letters are fine.
- Open the backup
- Restore this backup?
- Restore
- It was made without recordings. Voice notes come back as words only.
- Notes already on this phone stay.
- Take your notes out
- Save everything as a readable file
- Anyone can read this file
- The file is not locked. It holds all your notes, Private ones and places included. Anyone who gets it can read them. Pictures and recordings are not in it. It cannot be used to restore.
- Save it anyway
- Saved. Remember that anyone who gets the file can read it.
- Backing up. Keep Stash open.
- Opening the backup.
- Restoring. Keep Stash open.
- Saving the file.
- Stash can't use that folder. Choose another one.
- Backups are different: Stash puts one locked file in the folder you choose. It holds all your notes, pictures and recordings, Private ones included. If that folder belongs to a cloud drive, the drive's app sends the file on.
- "Save everything as a readable file" saves all your notes, Private ones and places included, where you choose, not locked.
- Folder: (name) / Folder: chosen
- Last backup: 23 Dec 2026, 10:15. *(after the audit, when it applies:)* 1 picture or recording could not be read and is not in it.
- Your recovery code is set. *(after the audit, when a folder is set, followed by the "Backed up and checked" line or the reason it failed)*
- This phone ran out of memory. Nothing was changed. Close other apps and try again. *(new after the audit)*
- The backup on 23 Dec 2026, 10:15 did not work. (then one of the sentences below)
- Made on 23 Dec 2026, 10:15. It holds 3 notes, 1 picture and 2 recordings.
- Backed up and checked: 3 notes, 1 picture and 2 recordings.
- 1 picture or recording could not be read and is not in it. / 2 pictures or recordings could not be read and are not in it.
- Done. 3 notes added. (then, when it applies:) 1 note updated from the backup. 2 notes already here. 1 note you deleted here was not brought back. 1 note here was deleted because you had deleted it before the backup. Your settings here were not changed.

When something goes wrong:

- Stash is still busy with another backup or restore. Try again soon.
- There is no recovery code on this phone. Set up backup again.
- Choose a folder first.
- Stash can't reach the folder. Choose it again.
- There are no notes to back up yet.
- The file could not be written. There may not be enough space. Earlier backups are still there.
- Stash checked the new backup and it was not right, so it was not kept. Earlier backups are still there.
- This is not a Stash backup file.
- This backup was made by a newer Stash. Update Stash first.
- This code does not open this backup. Each backup needs the code it was made with.
- This backup file is damaged or not complete. Nothing was changed. Try an older backup.
- Stash can't use what is in this file. Nothing was changed. Try an older backup.
- The file could not be read. Nothing was changed. Try again.
- The file changed while it was being read. Nothing was changed. Try again.
- There is not enough space on this phone. Nothing was changed.
- The notes could not be saved. Nothing was changed. Try again.
- The code should have 56 characters: 14 groups of 4.
- The code has only letters and digits, and never the letter U.
- One of the characters is wrong. Check the code against what you wrote down.
- This phone could not store the code. Nothing was changed. Try again.
