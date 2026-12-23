package app.stash.domain

import app.stash.backup.BackupContents
import app.stash.backup.BackupFailure.Why
import app.stash.backup.RestoreResult
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Every sentence of the "Back up and restore" screen (docs/cards/10). OWNER REVIEW: all of it is new wording. */
object BackupWords {
    const val TITLE = "Back up and restore"
    const val BACK = "Back to Settings"

    const val WHAT = "If the phone is lost, your notes are not. Stash makes one locked file with all your notes, pictures and recordings, and puts it in a folder you choose."
    const val SENDS = "Stash itself sends nothing. If the folder belongs to a cloud drive or a sync app, that app moves the file. Whoever stores it sees its size and date and nothing else."
    const val CODE_NEEDED = "Only your recovery code opens the file. Without the code nobody can open it, including you."
    const val FOLDER_ON_PHONE = "A folder that is only on this phone is lost with the phone. Copy the backup file somewhere else too."

    const val SET_UP = "Set up backup"
    const val CHOOSE_FOLDER = "Choose a folder"
    const val CHANGE_FOLDER = "Choose another folder"
    const val NEED_FOLDER = "Next, choose a folder for the backups."
    const val BACK_UP_NOW = "Back up now"
    const val INCLUDE_RECORDINGS = "Include recordings in backups"
    const val INCLUDE_RECORDINGS_OFF = "Off: the words of your voice notes are backed up, but not the sound."
    const val KEEPS = "Stash keeps the newest 5 backups in the folder and deletes older ones made with the same code. An older one that holds more than the newer ones stays."
    const val NEW_CODE = "Make a new recovery code"
    const val NEW_CODE_NOTE = "Use this if you lost the code or someone saw it. Older backups still need the older code."
    const val NEVER = "No backup yet."
    const val NONE_WITH_THIS_CODE = "No backup opens with this code yet."

    fun folder(name: String?) = if (name.isNullOrBlank()) "Folder: chosen" else "Folder: $name"
    fun lastBackup(at: Long, missingFiles: Int, zone: ZoneId) = "Last backup: ${day(at, zone)}." + missing(missingFiles)
    fun lastFailed(at: Long, why: Why?, zone: ZoneId) = "The backup on ${day(at, zone)} did not work. " + (why?.let(::failure) ?: "")

    const val CODE_TITLE = "Your recovery code"
    const val CODE_WRITE = "Write this down, or type it into your password manager. Keep it away from the phone. Stash will not show it again."
    const val CODE_WRITTEN = "I have written it down"
    const val CODE_CHECK_TITLE = "Check your code"
    const val CODE_CHECK = "Type the last 4 characters of the code."
    const val CODE_CHECK_WRONG = "That is not the last group. Look at what you wrote down."
    const val CODE_SHOW_AGAIN = "Show the code again"
    const val CONTINUE = "Continue"
    const val CANCEL = "Cancel"
    const val CODE_KEPT = "Your recovery code is set."

    const val RESTORE_HEADING = "Get notes back"
    const val RESTORE_NOTE = "Adds the notes from a backup file to this phone. Notes already here stay, and a newer note is never replaced by an older one."
    const val RESTORE = "Restore from a backup file"
    const val ENTER_CODE_TITLE = "Recovery code"
    const val ENTER_CODE = "Type the code that belongs to this backup. Spaces and small letters are fine."
    const val OPEN_FILE = "Open the backup"
    const val CONFIRM_TITLE = "Restore this backup?"
    const val CONFIRM_BUTTON = "Restore"

    fun contents(c: BackupContents, zone: ZoneId) =
        "Made on ${day(c.createdAt, zone)}. It holds ${n(c.notes, "note")}, ${n(c.pictures, "picture")} and ${n(c.recordings, "recording")}." +
            missing(c.missingFiles)

    const val RECORDINGS_LEFT_OUT = "It was made without recordings. Voice notes come back as words only."
    const val CONFIRM_KEEPS = "Notes already on this phone stay."

    fun restored(r: RestoreResult): String {
        val c = r.counts
        val parts = mutableListOf("Done. ${n(c.notesAdded, "note")} added.")
        if (c.notesUpdated > 0) parts += "${n(c.notesUpdated, "note")} updated from the backup."
        if (c.notesKept > 0) parts += "${n(c.notesKept, "note")} already here."
        if (c.notesStayDeleted > 0) parts += "${n(c.notesStayDeleted, "note")} you deleted here ${if (c.notesStayDeleted == 1) "was" else "were"} not brought back."
        if (c.notesBinned > 0) parts += "${n(c.notesBinned, "note")} here ${if (c.notesBinned == 1) "was" else "were"} deleted because you had deleted ${if (c.notesBinned == 1) "it" else "them"} before the backup."
        if (!r.firstNotes) parts += "Your settings here were not changed."
        return parts.joinToString(" ") + missing(r.missingFiles)
    }

    fun backedUp(c: BackupContents) =
        "Backed up and checked: ${n(c.notes, "note")}, ${n(c.pictures, "picture")} and ${n(c.recordings, "recording")}." + missing(c.missingFiles)

    private fun missing(n: Int) = if (n == 0) "" else " ${n(n, "picture or recording", "pictures or recordings")} could not be read and ${if (n == 1) "is" else "are"} not in it."

    const val EXPORT_HEADING = "Take your notes out"
    const val EXPORT_BUTTON = "Save everything as a readable file"
    const val EXPORT_TITLE = "Anyone can read this file"
    const val EXPORT_WARNING = "The file is not locked. It holds all your notes, Private ones and places included. Anyone who gets it can read them. Pictures and recordings are not in it. It cannot be used to restore."
    const val EXPORT_CONFIRM = "Save it anyway"
    const val EXPORTED = "Saved. Remember that anyone who gets the file can read it."

    const val WORKING_BACKUP = "Backing up. Keep Stash open."
    const val WORKING_CHECK = "Opening the backup."
    const val WORKING_RESTORE = "Restoring. Keep Stash open."
    const val WORKING_EXPORT = "Saving the file."
    const val FOLDER_REFUSED = "Stash can't use that folder. Choose another one."

    /** "What leaves my phone". */
    const val LEAVES_NOTE = "Backups are different: Stash puts one locked file in the folder you choose. It holds all your notes, pictures and recordings, Private ones included. If that folder belongs to a cloud drive, the drive's app sends the file on."
    const val LEAVES_EXPORT = "\"$EXPORT_BUTTON\" saves all your notes, Private ones and places included, where you choose, not locked."

    fun failure(w: Why): String = when (w) {
        Why.BUSY -> "Stash is still busy with another backup or restore. Try again soon."
        Why.NO_CODE -> "There is no recovery code on this phone. Set up backup again."
        Why.NO_FOLDER -> "Choose a folder first."
        Why.FOLDER_GONE -> "Stash can't reach the folder. Choose it again."
        Why.NOTHING_TO_BACK_UP -> "There are no notes to back up yet."
        Why.WRITE_FAILED -> "The file could not be written. There may not be enough space. Earlier backups are still there."
        Why.CHECK_FAILED -> "Stash checked the new backup and it was not right, so it was not kept. Earlier backups are still there."
        Why.NOT_A_BACKUP -> "This is not a Stash backup file."
        Why.NEWER_VERSION -> "This backup was made by a newer Stash. Update Stash first."
        Why.WRONG_CODE -> "This code does not open this backup. Each backup needs the code it was made with."
        Why.DAMAGED -> "This backup file is damaged or not complete. Nothing was changed. Try an older backup."
        Why.BAD_CONTENT -> "Stash can't use what is in this file. Nothing was changed. Try an older backup."
        Why.CANNOT_READ -> "The file could not be read. Nothing was changed. Try again."
        Why.FILE_CHANGED -> "The file changed while it was being read. Nothing was changed. Try again."
        Why.NO_SPACE -> "There is not enough space on this phone. Nothing was changed."
        Why.SAVE_FAILED -> "The notes could not be saved. Nothing was changed. Try again."
        Why.NO_MEMORY -> "This phone ran out of memory. Nothing was changed. Close other apps and try again."
        Why.CODE_LENGTH -> "The code should have 56 characters: 14 groups of 4."
        Why.CODE_CHARACTER -> "The code has only letters and digits, and never the letter U."
        Why.CODE_TYPO -> "One of the characters is wrong. Check the code against what you wrote down."
        Why.KEY_NOT_KEPT -> "This phone could not store the code. Nothing was changed. Try again."
    }

    private fun n(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"
    private fun day(at: Long, zone: ZoneId) = DateTimeFormatter.ofPattern("d MMM yyyy, H:mm", Locale.UK).format(Instant.ofEpochMilli(at).atZone(zone))
}
