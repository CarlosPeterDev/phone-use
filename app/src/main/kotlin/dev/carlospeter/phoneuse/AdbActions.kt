package dev.carlospeter.phoneuse

import android.os.Build
import dev.carlospeter.phoneuse.adb.AdbLink
import dev.carlospeter.phoneuse.core.AdbCommands
import dev.carlospeter.phoneuse.core.Output
import dev.carlospeter.phoneuse.core.Param
import dev.carlospeter.phoneuse.core.Tool
import dev.carlospeter.phoneuse.core.ToolException
import dev.carlospeter.phoneuse.core.Type

/** What Wireless debugging can do here, for the AI and the settings screen. */
internal fun DeviceTools.adbStatus(): String = when {
    Build.VERSION.SDK_INT < 30 -> "not supported before Android 11"
    !app.config.adbAccess -> "not allowed by the owner"
    !AdbLink.paired(context) -> "not paired"
    AdbLink.wirelessSwitch(context) == false -> "paired, but Wireless debugging is off"
    else -> "paired"
}

internal fun DeviceTools.adbReady() = adbStatus() == "paired"

/** Runs one fixed command as the shell, asking first where it reaches further than the phone's ordinary storage. */
internal fun DeviceTools.adbRead(what: AdbCommands.Read, target: String): String {
    paused()
    if (!adbReady()) throw ToolException("adb_unavailable", "Wireless debugging is ${adbStatus()}.")
    val command = command { AdbCommands.read(what, target, android.os.Process.myUid() / 100_000) }
    if (what in listOf(AdbCommands.Read.LIST, AdbCommands.Read.FOLDER_SIZES, AdbCommands.Read.STAT, AdbCommands.Read.CAT) &&
        AdbCommands.path(target, true).startsWith("/sdcard/Android")
    ) ask(ScreenService.running.value, "Look inside other apps' folders:\n${target.take(150)}", "adb-appdata", "reading other apps' folders over Wireless debugging")
    if (what != AdbCommands.Read.CAT) return AdbLink.shell(context, command, what)
    // A file is taken byte for byte, so that its size is judged in bytes and no character is split.
    val out = java.io.ByteArrayOutputStream()
    val errors = java.io.ByteArrayOutputStream()
    val code = AdbLink.exec(context, command, 25, { out.write(it) }, { if (errors.size() < 2000) errors.write(it) }, {})
    if (out.size() > 200_000) throw ToolException("too_large", "Only text files up to 200 KB")
    if (code != 0) {
        val (kind, message) = AdbCommands.failure(what, code ?: -1, errors.toString())
        throw ToolException(kind, message)
    }
    return out.toString("UTF-8")
}

private fun command(build: () -> String): String = try {
    build()
} catch (e: IllegalArgumentException) {
    throw ToolException("bad_arguments", e.message ?: "Not allowed")
}

internal fun DeviceTools.adbTools(): List<Tool> = listOf(
    Tool("adb", "Fixed file and app queries through Wireless debugging, for what the other actions cannot reach, " +
        "such as folders under Android/data. There is no free shell. op=status says whether it can be used.",
        listOf(
            Param("op", Type.STRING, "What to do", required = true, choices = listOf(
                "status", "list", "folder_sizes", "stat", "free_space", "packages", "package_info", "make_folder", "copy", "move", "delete")),
            Param("path", Type.STRING, "File or folder in shared storage, such as Download/a.txt"),
            Param("to", Type.STRING, "Destination path"),
            Param("app", Type.STRING, "Name or package")
        ), timeoutSeconds = 60) { a ->
        val op = a.string("op")
        if (op == "status") return@Tool Output("Wireless debugging: ${adbStatus()}. Connection: ${AdbLink.linkText()}")
        full()
        fun absolute(p: String) = if (p.startsWith("/")) p else "/sdcard/$p".trimEnd('/')
        val read = AdbCommands.Read.entries.firstOrNull { it.name.equals(op, true) }
        if (read != null) {
            val target = if (read == AdbCommands.Read.PACKAGE_INFO) a.string("app") else absolute(a.string("path"))
            Output(adbRead(read, target).take(50_000))
        } else {
            paused()
            if (!adbReady()) throw ToolException("adb_unavailable", "Wireless debugging is ${adbStatus()}.")
            val change = AdbCommands.Change.valueOf(op.uppercase())
            val line = command { AdbCommands.change(change, absolute(a.string("path")), a.string("to").let { if (it.isEmpty()) it else absolute(it) }) }
            val delete = change == AdbCommands.Change.DELETE
            ask(ScreenService.running.value, "${op.replace('_', ' ').replaceFirstChar { it.uppercase() }} over Wireless debugging:\n${a.string("path").take(150)}",
                if (delete) "delete" else "adb-change", if (delete) "deleting files and folders" else "changing files over Wireless debugging")
            // The command itself checks that the change happened and fails otherwise.
            Output(AdbLink.shell(context, line))
        }
    }
)
