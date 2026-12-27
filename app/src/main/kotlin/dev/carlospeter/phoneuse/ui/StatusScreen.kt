package dev.carlospeter.phoneuse.ui

import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.*
import dev.carlospeter.phoneuse.adb.AdbLink

/** One capability: what it is, whether it works now, and where to change that. */
private class Item(val title: String, val state: String, val ok: Boolean, val screen: String)

private fun rows(context: Context): List<Item> {
    val config = App.instance.config
    val can = Capabilities(context)
    val adb = when {
        Build.VERSION.SDK_INT < 30 -> "Needs Android 11"
        !config.adbAccess -> "Switched off"
        !AdbLink.paired(context) -> "Not paired"
        AdbLink.wirelessSwitch(context) == false -> "Wireless debugging is off"
        else -> "Ready"
    }
    fun on(value: Boolean) = if (value) "Ready" else "Switched off"
    return listOf(
        Item("Screen control", on(can.accessibility), can.accessibility, "permissions"),
        Item("Screenshots", if (Build.VERSION.SDK_INT < 30) "Needs Android 11" else on(config.screenshots || can.full),
            Build.VERSION.SDK_INT >= 30 && (config.screenshots || can.full) && can.accessibility, "home"),
        Item("Full control", on(can.full), can.full, "ai"),
        Item("All files access", on(can.storage), can.storage, "permissions"),
        Item("Wireless debugging", adb, adb == "Ready", "adb"),
        Item("Free shell commands", on(config.adbShell), config.adbShell && can.full && adb == "Ready", "adb"),
        Item("Notification access", on(PhoneNotifications.allowed(context)), PhoneNotifications.allowed(context), "permissions")
    )
}

@Composable
internal fun StatusScreen(resumes: Int, go: (String) -> Unit) {
    val context = LocalContext.current
    val session by BridgeService.state.collectAsStateWithLifecycle()
    var changes by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val rows = remember(resumes, changes) { rows(context) }
    val folders = remember(resumes, changes) { Places.list(context) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) failed = runCatching { Places.add(context, tree) }.isFailure
        changes++
    }
    val jobs = remember(resumes) { App.instance.jobs.list() }

    Page("Phone status") {
        Panel("Connection") {
            Note(if (!session.running) "The session is stopped." else if (session.paused) "The session is paused." else "The session is running.")
            Note(if (session.reachableAt > 0) "The public address answers." else "No public address is answering now.")
            val unfinished = jobs.count { !it.finished }
            val interrupted = jobs.count { it.status.name == "INTERRUPTED" }
            Note(tr("Shell commands: %d running or waiting, %d interrupted", unfinished, interrupted))
            Link("Activity", "Tasks, commands and diagnostics") { go("activity") }
        }
        Panel("What the AI can use") {
            rows.forEach { row -> Link(row.title, row.state, warn = !row.ok) { go(row.screen) } }
        }
        Panel("Folders you picked") {
            Note("With Full control on, the AI can read and change files in these folders. It asks before replacing or deleting, unless you allowed that.")
            folders.forEach { folder ->
                Text(folder.name)
                Secondary("Remove this folder") { Places.remove(context, folder.uri); changes++ }
            }
            if (failed) Note("Android did not let Phone Use keep access to that folder.", Warn)
            Primary("Add a folder") { picker.launch(null) }
        }
    }
}
