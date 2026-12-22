package dev.carlospeter.phoneuse.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.carlospeter.phoneuse.*
import dev.carlospeter.phoneuse.core.Update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Where each AI app adds custom connectors, and who can, as their own documentation said in December 2026. */
internal class Assistant(val id: String, val name: String, val page: String, val who: String)

internal val assistants = listOf(
    Assistant("claude", "Claude", "https://claude.ai/customize/connectors", "Website or phone app (beta). Free plan allows one custom connector."),
    Assistant("gemini", "Gemini", "https://gemini.google.com/apps", "Website only. Personal account, age 18+, in the US, History on, English."),
    Assistant("chatgpt", "ChatGPT", "https://chatgpt.com/plugins", "Website only. May work on a free account; OpenAI lists paid plans, so yours may differ.")
)

/** Opens a web page in a browser, not in an app that claims the link. */
internal fun Context.browse(address: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(address))
    intent.selector = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
    open(intent)
}

private fun Context.copy(label: String, text: String) =
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))

/** A real request through the public address, the same way an AI client would make it. */
private fun test(url: String): String = runCatching {
    val code = Probe.status(
        "$url/mcp", "POST",
        mapOf("Authorization" to "Bearer ${App.instance.config.token}", "Content-Type" to "application/json", "Accept" to "application/json, text/event-stream"),
        """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25","clientInfo":{"name":"In-app test"}}}"""
    )
    if (code == 200) "Passed: the server answered through the public address." else "Failed: the address answered $code."
}.getOrElse { "Failed: ${it.message}. A brand-new address can take a minute; try again." }

@Composable
internal fun Connect(resumes: Int, go: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by BridgeService.state.collectAsStateWithLifecycle()
    var changes by remember { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    val token = remember(changes) { App.instance.config.token }
    val linked = remember(resumes, changes) { App.instance.oauth.linkedClients() }
    val url = session.url

    Page("Connect") {
        Panel("Your connector address") {
            if (url == null) Note(if (session.running) "Waiting for the tunnel…" else "Start a session on Home first.", Warn)
            else {
                Text("$url/mcp", style = MaterialTheme.typography.titleMedium)
                Note("This address is temporary. If the session stops, the app is killed or the phone restarts, you get a new one and must add the connector again.", Warn)
                Secondary("When does it change?") { go("guide:address") }
                Primary("Copy address") { context.copy("Phone Use", "$url/mcp") }
                Secondary("Share") {
                    context.open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "$url/mcp"), "Share"))
                }
                Secondary("Test connection") {
                    result = "Testing…"
                    scope.launch { result = withContext(Dispatchers.IO) { test(url) } }
                }
                if (result.isNotEmpty()) Note(result, if (result.startsWith("Passed")) Good else Warn)
            }
        }
        Panel("Add it to your AI app") {
            Note("Each button copies your address and opens that app's connector page in the browser. The rules differ, so read the steps the first time.")
            assistants.forEach { ai ->
                Text(ai.name, style = MaterialTheme.typography.titleMedium)
                Note(ai.who)
                Primary("Open ${ai.name}", url != null) {
                    context.copy("Phone Use", "$url/mcp")
                    context.browse(ai.page)
                }
                Secondary("${ai.name} steps") { go("guide:${ai.id}") }
            }
            if (linked.isNotEmpty()) Note("Linked: ${linked.joinToString()}", Good)
        }
        Panel("Clients that take a bearer token") {
            Note("For tools that let you set a header: Authorization: Bearer <token>. Treat the token like a password.")
            Text(if (shown) token else "••••••••••••••••••••••••")
            Secondary(if (shown) "Hide" else "Show") { shown = !shown }
            Secondary("Copy token") { context.copy("Phone Use token", token) }
            Secondary("New token and unlink all clients") {
                App.instance.config.rotateToken()
                App.instance.oauth.revokeAll()
                changes++
            }
        }
    }
}

@Composable
internal fun Activity() {
    val tasks by App.instance.tasks.collectAsStateWithLifecycle()
    var diagnostics by remember { mutableStateOf(false) }
    val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM)
    Page("Activity") {
        if (tasks.isEmpty()) Panel { Note("Nothing yet. Each AI task will be listed here with what it did and how it ended.") }
        tasks.asReversed().forEach { t ->
            var open by remember(t.id) { mutableStateOf(false) }
            Panel {
                val (label, color) = when (t.status) {
                    null -> "Running" to Muted
                    "completed" -> "Completed" to Good
                    "finished" -> "Finished (no report from the AI)" to Good
                    "failed" -> "Failed" to MaterialTheme.colorScheme.error
                    "blocked" -> "Blocked" to Warn
                    else -> "Stopped" to Warn
                }
                Text(label, color = color, style = MaterialTheme.typography.titleMedium)
                Note("${time.format(Date(t.started))} · ${t.calls.size} actions")
                if (t.summary.isNotEmpty()) Note("The AI's note: ${t.summary}")
                TextButton({ open = !open }) { Text(if (open) "Hide actions" else "Show actions") }
                if (open) t.calls.forEach { Note("${it.tool} · ${it.outcome} · ${it.durationMs} ms") }
            }
        }
        Secondary(if (diagnostics) "Hide diagnostics" else "Diagnostics") { diagnostics = !diagnostics }
        if (diagnostics) Panel("Diagnostics") {
            Note("Tunnel engine: bundled cloudflared. Tokens and screen contents are never logged.")
            App.instance.config.logLines().takeLast(80).asReversed().forEach { Note(it) }
        }
    }
}

@Composable
private fun Toggle(title: String, detail: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title)
            Note(detail)
        }
        Switch(on, set)
    }
}

/** A permission with its current state; the button goes away once it is granted. */
@Composable
private fun Permission(title: String, detail: String, granted: Boolean, request: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title)
            Note(detail)
        }
        if (granted) Text("Allowed", color = Good) else OutlinedButton(request) { Text("Allow") }
    }
}

@Composable
internal fun SettingsScreen(resumes: Int, go: (String) -> Unit) {
    val context = LocalContext.current
    val config = App.instance.config
    var sound by remember { mutableStateOf(config.sound) }
    var speech by remember { mutableStateOf(config.speech) }
    var idle by remember { mutableIntStateOf(config.idleSeconds) }
    var updates by remember { mutableStateOf(config.checkUpdates) }
    var full by remember { mutableStateOf(config.fullControl) }
    var ask by remember { mutableStateOf(config.askFirst) }
    val storage = remember(resumes) { Storage.allowed(context) }
    val askStorage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var saved by remember { mutableStateOf(false) }
    var rules by remember { mutableIntStateOf(0) }
    Page("Settings") {
        Panel("When a task finishes") {
            Toggle("Sound", "A notification sound. Do Not Disturb silences it.", sound) { sound = it; config.sound = it }
            Toggle("Spoken", "Says \"Task finished\" or \"Task failed\" at media volume. Never reads the AI's words.", speech) { speech = it; config.speech = it }
            Note("For AI clients that do not report the end: wait ${idle}s after the last action.")
            Slider(idle.toFloat(), { idle = it.toInt() }, onValueChangeFinished = { config.idleSeconds = idle }, valueRange = 5f..120f)
        }
        Panel("Full control") {
            Toggle("Full control", "Your files, installing apps, a Linux system that runs commands, and screenshots without asking each session.", full) {
                full = it; config.fullControl = it
            }
            if (full) {
                Note("Commands in Linux can change or delete files in your storage without asking. Text the AI reads could try to trick it, so watch what it does.", Warn)
            }
        }
        Panel("Approvals") {
            Toggle("Ask me before risky actions", "Send, pay, delete, install and system settings wait for your answer. It does not cover Linux commands.", ask) {
                ask = it; config.askFirst = it
            }
            val allowed = remember(resumes, rules) { config.alwaysAllowed }
            if (allowed.isEmpty()) Note("Nothing is always allowed. When you pick \"Always allow\" on an approval, it appears here.")
            else {
                Text("Always allowed")
                allowed.toList().sortedBy { it.second }.forEach { (id, title) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Note(title.replaceFirstChar { it.uppercase() }, Good)
                        Spacer(Modifier.weight(1f))
                        TextButton({ config.askAgain(id); rules++ }) { Text("Ask again") }
                    }
                }
                Secondary("Ask again for everything") { config.askAgain(null); rules++ }
            }
        }
        Panel("Permissions") {
            val pkg = Uri.parse("package:${context.packageName}")
            Permission("All files", "For file actions and Linux", storage) {
                if (android.os.Build.VERSION.SDK_INT >= 30) context.open(Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg))
                else askStorage.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
            Permission("Installing apps", "For install_app", remember(resumes) { context.packageManager.canRequestPackageInstalls() }) {
                context.open(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkg))
            }
            Permission("Notification access", "Lets the AI read and answer notifications", remember(resumes) { PhoneNotifications.allowed(context) }) {
                context.open(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            Permission("Change brightness", "Android calls it \"Modify system settings\"", remember(resumes) { android.provider.Settings.System.canWrite(context) }) {
                context.open(Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, pkg))
            }
        }
        Panel("Connection password") {
            PasswordFields { saved = true; App.instance.oauth.revokeAll() }
            if (saved) Note("Saved. Linked clients must connect again.", Good)
        }
        Panel("Updates") {
            Toggle("Check automatically", "Twice a day, from the official GitHub releases.", updates) {
                updates = it; config.checkUpdates = it; Updater.schedule(context, it)
            }
            Secondary("Update center") { go("updates") }
        }
        Secondary("Tutorials") { go("tutorials") }
        Secondary("Lock recovery") { go("lock") }
        Secondary("Help and limitations") { go("help") }
        Note("Phone Use ${BuildConfig.VERSION_NAME} · open source (MIT)")
    }
}

@Composable
internal fun Updates(resumes: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var update by remember { mutableStateOf<Update?>(null) }
    var changes by remember { mutableIntStateOf(0) }
    val work by remember { WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow("download") }.collectAsStateWithLifecycle(emptyList())
    val info = work.firstOrNull()
    val pending = remember(resumes, changes, info?.state) { Updater.pending(context) }
    Page("Update center") {
        Note("Installed: ${BuildConfig.VERSION_NAME}")
        if (pending != null) Panel("Ready to install") {
            Note("Downloaded and verified. Android will ask you to confirm. It stays here until you install or delete it.")
            Primary("Install update") { Updater.install(context) }
            Secondary("Delete download") { Updater.delete(context); changes++ }
        }
        if (info?.state == WorkInfo.State.RUNNING || info?.state == WorkInfo.State.ENQUEUED) Panel("Downloading") {
            val percent = info.progress.getInt("percent", 0)
            LinearProgressIndicator({ percent / 100f }, Modifier.fillMaxWidth())
            Note(if (info.state == WorkInfo.State.ENQUEUED) "Waiting for a network" else "$percent%")
        }
        if (info?.state == WorkInfo.State.FAILED) Note("Download failed: ${info.outputData.getString("error") ?: "unknown error"}", Warn)
        Primary("Check for updates") {
            status = "Checking…"
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { Updater.check(context) } }
                    .onSuccess { update = it; status = if (it == null) "You have the newest release." else "" }
                    .onFailure { status = it.message ?: "Could not check" }
            }
        }
        if (status.isNotEmpty()) Note(status)
        update?.let { u ->
            Panel("Phone Use ${u.tag}") {
                Note(u.notes.take(4000).ifBlank { "No release notes." })
                if (pending == null) Primary("Download now") { Updater.download(context) }
                Secondary("Later") { update = null }
            }
        }
    }
}
