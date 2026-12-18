package dev.carlospeter.phoneuse.ui

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.PhoneUseApp
import dev.carlospeter.phoneuse.core.*
import dev.carlospeter.phoneuse.device.AppUsage
import dev.carlospeter.phoneuse.device.adb.AdbLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.runInterruptible
import androidx.compose.foundation.text.selection.SelectionContainer
import java.text.DateFormat
import java.util.Date

private enum class Tool(val label: String) { BROWSE("Browse"), SEARCH("Search"), LARGE("Large files"), DUPLICATES("Duplicates"), APPS("App storage"), HISTORY("History"), TRASH("Trash") }

@Composable
fun FilesScreen(app: PhoneUseApp) {
    val context = LocalContext.current
    val ui by app.settings.ui.collectAsStateWithLifecycle()
    val files = app.tasks.files
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose {} }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) { app.tasks.saf.add(uri); tick++ } }
    val mediaAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }

    var tool by rememberSaveable { mutableStateOf(Tool.BROWSE) }
    var path by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<Job?>(null) }
    var showTech by rememberSaveable { mutableStateOf(false) }

    val roots = remember(tick, ui) { files.roots() }
    val allFilesOn = Environment.isExternalStorageManager()
    val adbPaired = AdbLink.paired(context)

    /** Work runs off the main thread and can be stopped; its result is shown below. */
    fun work(block: () -> String) {
        busy?.cancel()
        output = "Working…"
        busy = scope.launch {
            output = try { runInterruptible(Dispatchers.IO) { block() } }
            catch (e: kotlinx.coroutines.CancellationException) { "Stopped." }
            catch (e: Exception) { e.message ?: "Failed." }
            tick++
        }
    }

    Body {
        Panel {
            Text("Access", style = MaterialTheme.typography.titleMedium)
            Note("Everything here is off until you turn it on. The agent can only reach what is listed below, and every change is checked and logged.")
            SwitchRow("Standard storage access", "Folders you pick and your photos, videos and audio (read-only). Needs no broad permission.", ui.files) { v -> app.settings.ui { it.copy(files = v) } }
            if (ui.files) {
                OutlinedButton({ pick.launch(null) }) { Text("Add a folder") }
                OutlinedButton({ mediaAsk.launch(app.tasks.media.permissions()) }) { Text("Allow photos, videos and audio") }
                app.tasks.saf.trees().forEach { (name, uri) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f))
                        TextButton({ app.tasks.saf.remove(uri); tick++ }) { Text("Remove") }
                    }
                }
            }
            SwitchRow("Advanced file management", "Android's All files access: all shared storage, including what other apps saved. Android asks you separately.", ui.advancedFiles) { v ->
                app.settings.ui { it.copy(advancedFiles = v) }
                if (v && !allFilesOn) context.openScreen(Intent(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")))
            }
            if (ui.advancedFiles && !allFilesOn) Note("Switched on here, but Android has not granted All files access yet, so it does nothing.")
            SwitchRow("ADB shell for storage", "Fixed storage commands over Wireless debugging, for example reading /sdcard/Android folders. Pair under Display mode first.", ui.adbFiles) { v -> app.settings.ui { it.copy(adbFiles = v) } }
            if (ui.adbFiles) Note(if (adbPaired) "ADB: paired. It connects only when a task uses it." else "ADB: not paired. Pair under Display mode.")
        }

        Panel {
            Text("Storage overview", style = MaterialTheme.typography.titleMedium)
            if (roots.isEmpty()) Note("Nothing is available. Turn on an access method above.")
            roots.forEach { r ->
                val space = files.space(r)
                Text(r, style = MaterialTheme.typography.titleSmall)
                Note(files.access(r) + if (files.writable(r)) "" else " · read-only")
                if (space != null) {
                    val used = space.total - space.free
                    LinearProgressIndicator(progress = { if (space.total == 0L) 0f else used.toFloat() / space.total }, Modifier.fillMaxWidth())
                    Note("${sizeText(used)} used, ${sizeText(space.free)} free of ${sizeText(space.total)}")
                }
            }
        }

        if (roots.isNotEmpty() || tool == Tool.APPS || tool == Tool.HISTORY) {
            Choices(Tool.entries, tool, { it.label }) { tool = it; output = "" }
            when (tool) {
                Tool.BROWSE -> {
                    OutlinedTextField(path, { path = it }, Modifier.fillMaxWidth(), label = { Text("Folder, e.g. ${roots.firstOrNull() ?: "Storage"}/Download") }, singleLine = true)
                    Button({ work { if (path.isBlank()) roots.joinToString("\n") else files.list(path).joinToString("\n") { if (it.folder) "${it.name}/" else "${it.name}  ${sizeText(it.size)}" }.ifEmpty { "(empty)" } } }) { Text("List") }
                }
                Tool.SEARCH -> {
                    OutlinedTextField(path, { path = it }, Modifier.fillMaxWidth(), label = { Text("Folder (empty = everything)") }, singleLine = true)
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Words in the name or path") }, singleLine = true)
                    Button({ work { val (f, n) = files.search(path, Query(query)); files.describe(f) + n } }) { Text("Search") }
                }
                Tool.LARGE -> {
                    OutlinedTextField(path, { path = it }, Modifier.fillMaxWidth(), label = { Text("Folder (empty = everything)") }, singleLine = true)
                    Button({ work { files.report(path) } }) { Text("What uses the space") }
                    OutlinedButton({ work { val (f, n) = files.search(path, Query(minBytes = 50L shl 20)); files.describe(f) + n } }) { Text("Files over 50 MB") }
                }
                Tool.DUPLICATES -> {
                    OutlinedTextField(path, { path = it }, Modifier.fillMaxWidth(), label = { Text("Folder") }, singleLine = true)
                    Note("Compared by SHA-256, only among files of equal size. Nothing is deleted here; ask the agent to move extra copies to the trash.")
                    Button({
                        work {
                            val (groups, notes) = files.duplicates(path)
                            if (groups.isEmpty()) "No identical files found.$notes"
                            else "Extra copies take ${sizeText(groups.sumOf { it[0].size * (it.size - 1) })}\n\n" +
                                groups.take(50).joinToString("\n\n") { g -> "${sizeText(g[0].size)} each:\n" + g.joinToString("\n") { it.path } } + notes
                        }
                    }) { Text("Find duplicates") }
                }
                Tool.APPS -> {
                    Note("Sizes only. Android does not let PhoneUse open another app's private data.")
                    if (!AppUsage.hasAccess(context)) Button({ context.openScreen(Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS)) }) { Text("Allow usage access") }
                    Button({ work { AppUsage.report(context) } }) { Text("Show app storage") }
                }
                Tool.HISTORY -> {
                    val ops = remember(tick) { files.log.all().asReversed() }
                    val format = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
                    if (ops.isEmpty()) Note("No file operations yet.")
                    ops.take(100).forEach { op ->
                        Panel {
                            Text("${op.kind} · ${op.status.name.lowercase()}", style = MaterialTheme.typography.titleSmall)
                            Note(listOf(op.from, op.to).filter { it.isNotEmpty() }.joinToString(" → ") + "\n${sizeText(op.bytes)} · ${format.format(Date(op.time))}" + if (op.note.isEmpty()) "" else "\n${op.note}")
                        }
                    }
                    OutlinedButton({ files.log.clear(); tick++ }) { Text("Clear history") }
                }
                Tool.TRASH -> {
                    val items = remember(tick) { files.trashed() }
                    Note("Deleted files wait here and can be restored. Space is freed only when the trash is emptied.")
                    if (items.isEmpty()) Note("The trash is empty.")
                    items.forEach { op ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text(op.from.substringAfterLast('/')); Note("${op.from.substringBeforeLast('/')} · ${sizeText(op.bytes)}") }
                            TextButton({ work { "Restored to ${files.restore(op.id)}." } }) { Text("Restore") }
                        }
                    }
                    if (items.isNotEmpty()) {
                        var confirm by remember { mutableStateOf(false) }
                        if (confirm) {
                            AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Delete ${items.size} files for good?") },
                                text = { Text("This cannot be undone.") },
                                confirmButton = { TextButton({ confirm = false; work { files.emptyTrash() } }) { Text("Delete for good") } },
                                dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
                        }
                        OutlinedButton({ confirm = true }) { Text("Empty trash") }
                    }
                }
            }
            if (busy?.isActive == true) OutlinedButton({ busy?.cancel() }) { Text("Stop") }
            if (output.isNotEmpty()) Panel { SelectionContainer { Text(output, style = MaterialTheme.typography.bodySmall) } }
        }

        Panel(onClick = { showTech = !showTech }) {
            Text("Technical details ${if (showTech) "▲" else "▼"}", style = MaterialTheme.typography.titleSmall)
            if (showTech) {
                Note("Folders you pick use Android's Storage Access Framework. Photos, videos and audio use MediaStore, read-only. All files access reads and writes shared storage directly.")
                Note("Copies are written under a temporary name, compared by SHA-256 and only then renamed. Nothing is ever overwritten. Deleting moves a file to a hidden .phoneuse-trash folder on the same storage. Large searches stop at 20,000 files.")
                Note("ADB runs only fixed commands for shared storage (/sdcard), each built from checked arguments. It cannot open other apps' private data: Android blocks that for the shell user, and PhoneUse does not use root or run-as.")
                Note("Changes to another app's folder under Android/data, obb or media are always asked about, whatever the profile says.")
            }
        }
    }
}
