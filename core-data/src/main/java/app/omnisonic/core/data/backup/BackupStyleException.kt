package app.omnisonic.core.data.backup

/**
 * The style a caller asked a backup to carry cannot be represented or names a
 * derivation base this build does not ship (D-85). It is thrown before the
 * container is opened, so a refused style writes nothing — not even a truncated
 * empty ZIP over the user's chosen file.
 */
class BackupStyleException(message: String, cause: Throwable? = null) : Exception(message, cause)
