package dev.carlospeter.phoneuse.ui

import android.content.Intent
import android.net.Uri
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
import dev.carlospeter.phoneuse.core.ReleaseSections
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

private const val NO_NOTES = "Release notes are unavailable for this version."

/** The two sections of a description the app shows; the rest of it is never rendered. */
@Composable
private fun Notes(body: String) {
    val sections = remember(body) { ReleaseSections.parse(body) }
    if (sections.isEmpty) { Note(NO_NOTES); return }
    for ((title, text) in listOf("What's New" to sections.whatsNew, "Fixed" to sections.fixed)) {
        Text(tr(title), style = MaterialTheme.typography.titleMedium)
        if (text.isEmpty()) Note("Nothing listed for this version.") else MarkdownText(text)
    }
}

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
        title = { Text(tr("Phone Use %s is available", update.tag)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                releaseDate(update).takeIf { it.isNotEmpty() }?.let { Note(tr("Released %s", it)) }
                val sections = remember(update.notes) { ReleaseSections.parse(update.notes) }
                if (sections.isEmpty) Text(tr(NO_NOTES))
                for ((title, text) in listOf("What's New" to sections.whatsNew, "Fixed" to sections.fixed)) {
                    if (text.isEmpty()) continue
                    Text(tr(title), style = MaterialTheme.typography.titleSmall)
                    Text(Markdown.preview(text))
                }
                TextButton({ answered = update.tag; go("updates") }) { Text(tr("See everything that's new")) }
            }
        },
        confirmButton = { Button({ Updater.download(context); answered = update.tag; go("updates") }) { Text(tr("Download update")) } },
        dismissButton = { TextButton(::later) { Text(tr("Later")) } }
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
    var automatic by remember { mutableStateOf(App.instance.config.checkUpdates) }
    Page("Updates") {
        Note(tr("Installed: %s", BuildConfig.VERSION_NAME))
        Panel {
            Toggle("Check automatically", "When you open the app, and twice a day, from the official GitHub releases.", automatic) {
                automatic = it
                App.instance.config.checkUpdates = it
                Updater.schedule(context, it)
            }
        }
        val downloading = info?.state == WorkInfo.State.RUNNING || info?.state == WorkInfo.State.ENQUEUED
        val pendingVersion = remember(pending, info?.state, changes, resumes) { if (pending == null) null else Updater.pendingVersion(context) }
        if (Updater.installing(context) == BuildConfig.VERSION_NAME) Note(tr("Update installed: you are on %s.", BuildConfig.VERSION_NAME), Good)
        if (pending != null) Panel("Ready to install") {
            Note(tr("Version %s is downloaded and verified. It stays here until you install or delete it.", pendingVersion ?: ""))
            if (!context.packageManager.canRequestPackageInstalls()) Note("Android first needs your permission to install apps from Phone Use. The button below opens that page.", Warn)
            else if (Updater.installing(context) == pendingVersion) Note("Not installed yet. If you cancelled Android's installer, you can install it any time.")
            Primary("Install update") { Updater.install(context) }
            // Not while a newer one is downloading into the same place.
            if (info?.state != WorkInfo.State.RUNNING && info?.state != WorkInfo.State.ENQUEUED) Secondary("Delete download") { Updater.delete(context); changes++ }
        }
        if (info != null && downloading) Panel("Downloading") {
            val percent = info.progress.getInt("percent", 0)
            LinearProgressIndicator({ percent / 100f }, Modifier.fillMaxWidth())
            Note(if (info.state == WorkInfo.State.ENQUEUED) "Paused: waiting for a network. It carries on where it stopped." else "$percent%")
        }
        if (info?.state == WorkInfo.State.FAILED) {
            val refused = info.outputData.getBoolean("refused", false)
            Note(tr(if (refused) "Verification failed: %s" else "Download failed: %s", info.outputData.getString("error") ?: "unknown error"), Warn)
        }
        check.error?.let { Note(it, Warn) }
        val update = check.update
        when {
            update != null -> Panel("Phone Use ${update.tag}") {
                Note(listOf(releaseDate(update), size(update)).filter { it.isNotEmpty() }.joinToString(" · "))
                Notes(update.notes)
                if (!downloading && pendingVersion != update.tag.removePrefix("v")) Primary("Download update") { Updater.download(context) }
                Secondary("Later") { Updater.dismiss(context, update.tag); go("home") }
                if (update.page.startsWith("https://github.com/")) TextButton({ context.open(Intent(Intent.ACTION_VIEW, Uri.parse(update.page))) }) {
                    Text(tr("Open the release page on GitHub"))
                }
            }
            check.checking -> Row { CircularProgressIndicator(Modifier.size(20.dp)); Spacer(Modifier.width(12.dp)); Note("Checking…") }
            check.checked && check.error == null -> Panel { Text(tr("You have the newest release."), color = Good) }
        }
        update?.skipped?.forEach { older ->
            var open by remember(older.tag) { mutableStateOf(false) }
            Expandable(tr("Also new in %s", older.tag), open, { open = !open }) {
                Notes(older.notes)
            }
        }
        Secondary(if (check.checking) "Checking…" else "Check again") { UpdateCheck.run(context) }
    }
}
