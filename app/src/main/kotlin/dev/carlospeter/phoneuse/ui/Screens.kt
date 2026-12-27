package dev.carlospeter.phoneuse.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.*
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

internal fun Context.copy(label: String, text: String) =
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
    var advanced by remember { mutableStateOf(false) }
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
                Buttons(
                    "Copy" to { context.copy("Phone Use", "$url/mcp") },
                    "Share" to {
                        context.open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "$url/mcp"), "Share"))
                    },
                    "Test" to {
                        result = tr("Testing…")
                        scope.launch { result = withContext(Dispatchers.IO) { test(url) } }
                    }
                )
                if (result.isNotEmpty()) Note(result, if (result.startsWith("Passed")) Good else Warn)
            }
            Link("When does it change?", "New connector or the same one") { go("guide:address") }
        }
        Panel("Add it to your AI app") {
            Note("Open copies your address and opens that app's connector page in the browser. The rules differ, so read the steps the first time.")
            assistants.forEach { ai ->
                Text(ai.name, style = MaterialTheme.typography.titleMedium)
                Note(ai.who)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({
                        context.copy("Phone Use", "$url/mcp")
                        context.browse(ai.page)
                    }, Modifier.weight(1f), enabled = url != null) { Text(tr("Open %s", ai.name)) }
                    OutlinedButton({ go("guide:${ai.id}") }, Modifier.weight(1f)) { Text(tr("Steps")) }
                }
            }
            Link("ChatGPT through Composio", "If your address changes often") { go("guide:composio") }
            if (linked.isNotEmpty()) Note(tr("Linked: %s", linked.joinToString()), Good)
        }
        Expandable("Other clients (bearer token)", advanced, { advanced = !advanced }) {
            Note("For tools that let you set a header: Authorization: Bearer <token>. Treat the token like a password.")
            Text(if (shown) token else "••••••••••••••••••••••••")
            Buttons(
                (if (shown) "Hide" else "Show") to { shown = !shown },
                "Copy token" to { context.copy("Phone Use token", token) }
            )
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
    val context = LocalContext.current
    val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM)
    Page("Activity") {
        Commands()
        if (tasks.isEmpty()) Panel { Note("Nothing yet. Each AI task will be listed here with what it did and how it ended.") }
        tasks.asReversed().forEach { t ->
            var open by remember(t.id) { mutableStateOf(false) }
            Panel {
                val (label, color) = when (t.status) {
                    null -> "Running" to Muted
                    "completed" -> "Completed" to Good
                    "finished" -> "Finished (no report from the AI)" to Good
                    "partial" -> "Partly done" to Warn
                    "failed" -> "Failed" to MaterialTheme.colorScheme.error
                    "blocked" -> "Blocked" to Warn
                    else -> "Stopped" to Warn
                }
                Text(tr(label), color = color, style = MaterialTheme.typography.titleMedium)
                Note(tr("%s · %d actions", time.format(Date(t.started)), t.calls.size))
                if (t.summary.isNotEmpty()) Note(tr("The AI's note: %s", t.summary))
                TextButton({ open = !open }) { Text(tr(if (open) "Hide actions" else "Show actions")) }
                if (open) t.calls.forEach { Note("${it.tool} · ${it.outcome} · ${it.durationMs} ms") }
            }
        }
        Secondary(if (diagnostics) "Hide diagnostics" else "Diagnostics") { diagnostics = !diagnostics }
        if (diagnostics) Panel("Diagnostics") {
            Note("Tunnel engine: bundled cloudflared. Tokens and screen contents are never logged.")
            Secondary("Copy diagnostic report") { copyReport(context) }
            App.instance.config.logLines().takeLast(80).asReversed().forEach { Note(it) }
        }
    }
}

/** Shell commands of this run of the app, with a way to stop the ones still going. */
@Composable
private fun Commands() {
    var jobs by remember { mutableStateOf(App.instance.jobs.list()) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            jobs = App.instance.jobs.list()
            tick++
            kotlinx.coroutines.delay(1000)
        }
    }
    if (jobs.isEmpty()) return
    Panel("Shell commands") {
        jobs.asReversed().take(10).forEach { job ->
            // Reading tick makes the status redraw while a command runs.
            val status = remember(job.id, tick) { job.status }
            Note("#${job.id} · ${tr(status.name.lowercase().replace('_', ' '))}")
            Text(dev.carlospeter.phoneuse.core.Redact.text(job.command).take(300), style = MaterialTheme.typography.bodySmall)
            if (!job.finished) Secondary("Stop command") { App.instance.jobs.cancel(job.id) }
        }
    }
}

/** A report with no screen contents, command output or secrets in it. */
private fun copyReport(context: Context) {
    val config = App.instance.config
    val session = BridgeService.state.value
    val report = listOf(
        "Phone Use ${BuildConfig.VERSION_NAME}",
        "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})",
        "Session: running=${session.running} paused=${session.paused} online=${session.online} reachable=${session.reachableAt > 0} problem=${session.problem}",
        "Screen control=${ScreenService.running.value != null} full control=${config.fullControl} adb access=${config.adbAccess} free shell=${config.adbShell}",
        "Commands: " + App.instance.jobs.list().groupingBy { it.status.name.lowercase() }.eachCount(),
        "Errors: " + App.instance.tasks.value.flatMap { it.calls }.filter { it.outcome != "ok" }.groupingBy { it.outcome }.eachCount()
    ) + config.logLines().takeLast(100)
    context.getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("Phone Use report", dev.carlospeter.phoneuse.core.Redact.text(report.joinToString("\n"))))
}
