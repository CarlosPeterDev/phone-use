package dev.carlospeter.phoneuse.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.carlospeter.phoneuse.*
import dev.carlospeter.phoneuse.core.Markdown
import dev.carlospeter.phoneuse.core.Update
import dev.carlospeter.phoneuse.core.Updates
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private fun releaseDate(update: Update): String = runCatching {
    val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    DateFormat.getDateInstance(DateFormat.LONG).format(parser.parse(update.published) as Date)
}.getOrDefault("")

private fun size(update: Update) = if (update.size > 0) "%.0f MB".format(Locale.US, update.size / 1_000_000.0) else ""

private const val NO_NOTES = "This release has no description."

/** Offers a newer release once; "Later" puts off that release only. */
@Composable
internal fun UpdatePrompt(screen: String, go: (String) -> Unit) {
    val context = LocalContext.current
    val check by UpdateCheck.state.collectAsStateWithLifecycle()
    var answered by remember { mutableStateOf<String?>(null) }
    val update = check.update ?: return
    if (screen == "updates" || answered == update.tag) return
    if (!Updates.shouldPrompt(update, Updater.dismissed(context)) || Updater.pending(context) != null) return
    fun later() { Updater.dismiss(context, update.tag); answered = update.tag }
    AlertDialog(
        onDismissRequest = ::later,
        title = { Text("Phone Use ${update.tag} is available") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                releaseDate(update).takeIf { it.isNotEmpty() }?.let { Note("Released $it") }
                Text(Markdown.preview(update.notes).ifBlank { NO_NOTES })
                TextButton({ answered = update.tag; go("updates") }) { Text("See everything that's new") }
            }
        },
        confirmButton = { Button({ Updater.download(context); answered = update.tag; go("updates") }) { Text("Download update") } },
        dismissButton = { TextButton(::later) { Text("Later") } }
    )
}

@Composable
internal fun UpdateCenter(resumes: Int, go: (String) -> Unit) {
    val context = LocalContext.current
    val check by UpdateCheck.state.collectAsStateWithLifecycle()
    var changes by remember { mutableIntStateOf(0) }
    val work by remember { WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow("download") }.collectAsStateWithLifecycle(emptyList())
    val info = work.firstOrNull()
    val pending = remember(resumes, changes, info?.state) { Updater.pending(context) }
    LaunchedEffect(Unit) { if (!check.checked) UpdateCheck.run(context) }
    Page("What's new") {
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
        check.error?.let { Note(it, Warn) }
        val update = check.update
        when {
            update != null -> Panel("Phone Use ${update.tag}") {
                Note(listOf(releaseDate(update), size(update)).filter { it.isNotEmpty() }.joinToString(" · "))
                if (update.notes.isBlank()) Note(NO_NOTES) else MarkdownText(update.notes)
                if (pending == null) Primary("Download update") { Updater.download(context) }
                Secondary("Later") { Updater.dismiss(context, update.tag); go("home") }
            }
            check.checking -> Row { CircularProgressIndicator(Modifier.size(20.dp)); Spacer(Modifier.width(12.dp)); Note("Checking…") }
            check.checked && check.error == null -> Panel { Text("You have the newest release.", color = Good) }
        }
        update?.skipped?.forEach { older ->
            var open by remember(older.tag) { mutableStateOf(false) }
            Expandable("Also new in ${older.tag}", open, { open = !open }) {
                if (older.notes.isBlank()) Note(NO_NOTES) else MarkdownText(older.notes)
            }
        }
        Secondary(if (check.checking) "Checking…" else "Check again") { UpdateCheck.run(context) }
    }
}
