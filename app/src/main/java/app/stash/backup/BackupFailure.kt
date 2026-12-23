package app.stash.backup

/** Why a backup or a restore stopped. The message is the reason's name, never any content or the code. */
class BackupFailure(val why: Why) : Exception(why.name) {
    /** [code] is what the event log gets. The sentences are in `domain/BackupWords.kt`. */
    enum class Why(val code: Int) {
        BUSY(1), NO_CODE(2), NO_FOLDER(3), FOLDER_GONE(4), NOTHING_TO_BACK_UP(5), WRITE_FAILED(6), CHECK_FAILED(7),
        NOT_A_BACKUP(10), NEWER_VERSION(11), WRONG_CODE(12), DAMAGED(13), BAD_CONTENT(14), CANNOT_READ(15), FILE_CHANGED(16),
        NO_SPACE(17), SAVE_FAILED(18), NO_MEMORY(19),
        CODE_LENGTH(20), CODE_CHARACTER(21), CODE_TYPO(22), KEY_NOT_KEPT(23),
    }
}

internal fun fail(why: BackupFailure.Why): Nothing = throw BackupFailure(why)
