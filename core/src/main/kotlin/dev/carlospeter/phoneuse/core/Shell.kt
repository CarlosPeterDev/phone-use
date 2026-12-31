package dev.carlospeter.phoneuse.core

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream

/** ADB's shell protocol, version 2: packets of one id byte, a little-endian length and the data. */
object ShellProtocol {
    private const val STDOUT = 1
    private const val STDERR = 2
    private const val EXIT = 3

    /** Reads until the exit packet. Returns the exit code, or null when the stream ended without one. */
    fun read(input: InputStream, out: (ByteArray) -> Unit, err: (ByteArray) -> Unit): Int? {
        val data = DataInputStream(input)
        while (true) {
            val id = data.read()
            if (id < 0) return null
            try {
                val length = Integer.reverseBytes(data.readInt())
                require(length in 0..(4 shl 20)) { "Bad shell packet" }
                val payload = ByteArray(length).also(data::readFully)
                when (id) {
                    STDOUT -> out(payload)
                    STDERR -> err(payload)
                    EXIT -> return payload.firstOrNull()?.toInt()?.and(0xFF)
                }
            } catch (e: EOFException) {
                return null
            }
        }
    }
}

/**
 * Checks on a free shell command. These stop mistakes and the obvious ways round Phone Use's own rules; they
 * cannot stop a determined script, which is why the owner has to switch the shell on and approves commands.
 */
object ShellPolicy {
    /** Short enough that the whole command is always shown on the approval card. */
    const val MAX_LENGTH = 500

    /** The start of a command: the line's start, or after a separator, subshell or quote. */
    private const val START = "(?:^|[;&|({`\\n'\"]|\\bthen\\b|\\bdo\\b|\\belse\\b)\\s*(?:(?:exec|eval|command|xargs|nice|nohup|setsid|timeout\\s+\\S+|env)\\s+)*(?:/system/bin/|toybox\\s+)?"

    private val input = Regex("$START(?:cmd\\s+input|input|sendevent|uinput|monkey)(?=\\s|$)")
    private val destructive = Regex(
        "$START(?:rm|rmdir|unlink|mkdir|touch|cp|ln|chmod|chown|chgrp|tee|install|dd|truncate|shred|mkfs\\S*|wipe|format|reboot|mv|setprop|svc|kill|killall|pkill)(?=\\s|$)" +
            "|\\bsed\\s+(?:\\S+\\s+)*-i|\\bam\\s+(?:force-stop|kill|kill-all)\\b|\\bpm\\s+(?:install|grant|enable|uninstall|clear|disable|disable-user|hide|suspend|revoke|reset-permissions)\\b" +
            "|\\b(?:cmd\\s+package)\\s+(?:uninstall|clear|disable)\\b|\\bsettings\\s+(?:put|delete|reset)\\b" +
            "|\\bfind\\b.*\\s-(?:delete|exec)\\b|(?<!>)>>?(?![>&]|\\s*/dev/null)" +
            // Ways to change the phone through a service, and scripts whose content cannot be read here.
            "|\\bcontent\\s+(?:insert|update|delete)\\b|\\b(?:cmd\\s+)?appops\\s+(?:set|reset)\\b|\\bdevice_config\\s+(?:put|delete|reset)\\b" +
            "|\\bservice\\s+call\\b|\\bwm\\s+(?:size|density)\\s+(?:\\d|reset)|\\bime\\s+(?:enable|disable|set|reset)\\b" +
            "|$START(?:sh|bash|source|\\.)\\s+(?!-c\\b)[^-\\s]|\\|\\s*(?:sh|bash)\\b"
    )

    private val removes = Regex("$START(?:rm|rmdir|unlink|shred|truncate|mv|dd)(?=\\s|$)|\\bfind\\b.*\\s-(?:delete|exec)\\b" +
        // Editing a file in place rewrites it.
        "|$START(?:sed|perl)\\s+(?:[^;&|\\n]*\\s)?(?:-[a-zA-Z]*i|--in-place)")

    private const val SHARED = "[\"']?/(?:sdcard|storage)"

    /** A whole word that is a path into storage, which may be quoted and so hold spaces. */
    private const val SHARED_WORD = "(?:\"/(?:sdcard|storage)[^\"]*\"|'/(?:sdcard|storage)[^']*'|/(?:sdcard|storage))" +
        "(?:\"[^\"]*\"|'[^']*'|[^\\s;&|\"'<>)}])*"

    /** A file in storage emptied or replaced: a redirect into it, or a copy, link or tee whose target it is. */
    private val overwrites = Regex(
        "(?<![>&])>\\|?\\s*$SHARED|$START(?:cp|install|ln|rsync)\\s[^;&|\\n]*\\s$SHARED_WORD" +
            // Nothing but the command's own output redirections may follow the target.
            "(?:\\s*\\d*>{1,2}\\s*(?:&\\d|/dev/null))*\\s*(?=$|[;&|\\n)}])" +
            "|$START(?:cp|install|ln)\\s[^;&|\\n]*(?<=\\s)(?:-[a-zA-Z]*t\\s*|--target-directory(?:=|\\s+))$SHARED_WORD" +
            "|$START(?:tee)\\s+(?!-a\\b)(?:-\\S+\\s+)*$SHARED"
    )
    private val writesAnywhere = Regex("(?<![>&])>(?![>&]|\\s*/dev/null)|$START(?:cp|install|ln|rsync|tee)(?=\\s|$)")

    /**
     * Whether a command in the phone's Linux looks as if it removes or overwrites things in the phone's own
     * storage, so the owner's rule for deleting applies to it too.
     */
    fun deletesShared(command: String): Boolean {
        val text = command.replace("\\\n", "").replace("\\ ", "_").replace("\\", "")
        if ("/sdcard" !in text && "/storage" !in text) return false
        // After moving there, a plain file name is in the phone's storage too.
        val inside = Regex("\\bcd\\s+[\"']?/(sdcard|storage)").containsMatchIn(text)
        return removes.containsMatchIn(text) || overwrites.containsMatchIn(text) ||
            (inside && writesAnywhere.containsMatchIn(text))
    }

    /** Null when [command] may be offered to the owner, else why not. */
    fun refusal(command: String): String? {
        val text = command.replace("\\\n", "").replace("\\", "")
        return when {
            command.isBlank() -> "The command is empty."
            command.length > MAX_LENGTH -> "Commands are limited to $MAX_LENGTH characters."
            command.any { it == '\u0000' } -> "The command has characters that are not allowed."
            "locksettings" in text || "lock_settings" in text || "dismiss-keyguard" in text -> "Phone Use never touches the screen lock."
            "phoneuse" in text.lowercase() -> "Commands may not touch Phone Use itself or its permissions."
            "accessibility_enabled" in text || "enabled_accessibility_services" in text -> "Only the owner switches accessibility services."
            input.containsMatchIn(text) -> "Injecting touches or keys through the shell is not allowed. Use tap, swipe, type and press_key, which respect the lock and the owner's approvals."
            else -> null
        }
    }

    /** Whether the command looks as if it deletes, stops or changes something, so it is asked about separately. */
    fun destructive(command: String): Boolean =
        // The shell joins a continued line and drops escaping backslashes before it reads the name.
        destructive.containsMatchIn(command.replace("\\\n", "").replace("\\", ""))
}
