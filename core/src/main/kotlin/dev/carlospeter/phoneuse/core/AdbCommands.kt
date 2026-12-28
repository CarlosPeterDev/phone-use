package dev.carlospeter.phoneuse.core

/**
 * The only things PhoneUse can ask of a shell over Android debugging. Each builds one fixed command from
 * checked arguments; there is no way to pass a command through.
 */
object AdbCommands {
    enum class Read { LIST, FOLDER_SIZES, STAT, FREE_SPACE, PACKAGES, PACKAGE_INFO, CAT }
    enum class Change { MAKE_FOLDER, COPY, MOVE, DELETE }

    private val packageName = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
    private const val SHARED = "/sdcard"

    fun path(value: String, allowTop: Boolean = false): String {
        val p = value.replace(Regex("^/storage/emulated/0(?=/|$)"), SHARED).trimEnd('/')
        require(p == SHARED && allowTop || p.startsWith("$SHARED/")) { "Only shared storage (/sdcard/…) is allowed." }
        require(p.length <= 1000 && p.none { it.isISOControl() }) { "That path has characters that are not allowed." }
        require(p.split('/').none { it == "." || it == ".." } && "//" !in p) { "Paths cannot contain . or .." }
        return p
    }

    /** The app whose folder under Android/data, obb or media this is, or null. */
    fun appOf(path: String): String? =
        Regex("^$SHARED/Android/(?:data|obb|media)/([^/]+)", RegexOption.IGNORE_CASE).find(path(path, true))?.groupValues?.get(1)

    private fun quote(value: String) = "'" + value.replace("'", "'\\''") + "'"

    /** [user] is the Android user Phone Use runs as: shell may not look into other users, such as a work profile. */
    fun read(what: Read, target: String, user: Int = 0): String = when (what) {
        Read.LIST -> "ls -lA ${quote(path(target, true))}"
        // One byte past the limit, so a longer file is noticed.
        Read.CAT -> "head -c 200001 ${quote(path(target))}"
        Read.FOLDER_SIZES -> "du -k -d 1 ${quote(path(target, true))}"
        Read.STAT -> "stat -c '%n|%s bytes|%y' ${quote(path(target, true))}"
        Read.FREE_SPACE -> "df -h /data $SHARED"
        Read.PACKAGES -> "pm list packages -3 --user $user"
        Read.PACKAGE_INFO -> {
            require(packageName.matches(target)) { "That is not a package name." }
            "dumpsys package ${quote(target)} | grep -E 'versionName|versionCode|firstInstallTime|lastUpdateTime|dataDir|DEBUGGABLE|targetSdk'"
        }
    }

    /** A code and a message for a command that failed, so that "may not" is never read as "there is nothing". */
    fun failure(what: Read?, exit: Int, output: String): Pair<String, String> {
        val text = output.trim().take(500)
        return when {
            listOf("SecurityException", "Permission denied", "Operation not permitted", "does not have permission").any { it in text } ->
                "permission_denied" to "Android does not let the shell do that. $text".trim()
            "No such file or directory" in text -> "not_found" to "No such file or folder. $text".trim()
            what == Read.PACKAGE_INFO && exit == 1 && text.isEmpty() -> "not_found" to "No app with that package name is installed for this user."
            else -> "adb_failed" to "The command failed (exit $exit). $text".trim()
        }
    }

    fun change(action: Change, from: String, to: String): String {
        val source = path(from)
        // The standard folders at the top of storage are never changed as a whole.
        require(action == Change.MAKE_FOLDER || source.removePrefix("$SHARED/").let { '/' in it && !Regex("(?i)Android(/(data|obb|media)(/[^/]+)?)?").matches(it) }) {
            "A top-level or app folder cannot be changed as a whole."
        }
        return when (action) {
            Change.MAKE_FOLDER -> "mkdir ${quote(source)}"
            // No -f and no -r: nothing is overwritten and no folder tree is removed.
            Change.COPY -> path(to).let { "[ ! -e ${quote(it)} ] && cp ${quote(source)} ${quote(it)} && cmp ${quote(source)} ${quote(it)}" }
            Change.MOVE -> path(to).let { "[ ! -e ${quote(it)} ] && mv -n ${quote(source)} ${quote(it)} && [ -e ${quote(it)} ] && [ ! -e ${quote(source)} ]" }
            Change.DELETE -> "[ -f ${quote(source)} ] && rm ${quote(source)} && [ ! -e ${quote(source)} ]"
        }
    }
}

