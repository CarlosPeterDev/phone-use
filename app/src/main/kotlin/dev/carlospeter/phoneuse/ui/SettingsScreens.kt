package dev.carlospeter.phoneuse.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.BuildConfig
import dev.carlospeter.phoneuse.PhoneUseApp
import dev.carlospeter.phoneuse.UpdateWorker
import dev.carlospeter.phoneuse.Updater
import dev.carlospeter.phoneuse.core.*
import dev.carlospeter.phoneuse.device.ScreenService
import dev.carlospeter.phoneuse.device.adb.AdbLink
import dev.carlospeter.phoneuse.device.adb.PairingService
import dev.carlospeter.phoneuse.device.installedApps
import kotlinx.coroutines.launch

/** Opens a system screen, or says nothing happens on a phone that lacks it. */
internal fun Context.openScreen(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Changes on every return to the app, so system switches are read again. */
@Composable
private fun resumes(): Int {
    var count by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { count++; onPauseOrDispose {} }
    return count
}

@Composable
fun SettingsHub(go: (Page) -> Unit) = Body {
    Page.entries.filter { it.summary.isNotEmpty() }.forEach { page ->
        Panel(onClick = { go(page) }) {
            Text(page.title, style = MaterialTheme.typography.titleMedium)
            Note(page.summary)
        }
    }
}

@Composable
fun Permissions(app: PhoneUseApp) {
    val settings by app.settings.permissions.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val apps = remember { installedApps(context).filter { it.packageName != context.packageName } }
    var showApps by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    Body {
        Panel {
            Text("Profile", style = MaterialTheme.typography.titleMedium)
            Choices(Profile.entries, settings.active, { it.label }) { p -> app.settings.permissions { it.copy(active = p) } }
            Note(settings.active.summary)
        }
        Note("Never wins over every profile and stays when you switch. PhoneUse's own screens and Android's permission and install dialogs are always off limits.")
        ActionKind.entries.forEach { kind ->
            val never = kind in settings.neverActions
            Panel {
                Text(kind.label, style = MaterialTheme.typography.titleMedium)
                Note(kind.detail)
                Choices(Decision.entries, if (never) Decision.NEVER else settings.rule(settings.active, kind),
                    { when (it) { Decision.ALLOW -> "Allow"; Decision.ASK -> "Ask"; Decision.NEVER -> "Never" } }) { choice ->
                    app.settings.permissions { s ->
                        if (choice == Decision.NEVER) s.copy(neverActions = s.neverActions + kind)
                        else s.copy(
                            neverActions = s.neverActions - kind,
                            custom = s.custom + (s.active to (s.custom[s.active].orEmpty() + (kind to choice)))
                        )
                    }
                }
            }
        }
        OutlinedButton({ app.settings.permissions { it.copy(custom = it.custom - it.active) } }) { Text("Reset this profile") }
        OutlinedButton({ showApps = !showApps }) { Text("Rules for single apps (${settings.neverApps.size + settings.askApps.size})") }
        if (showApps) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search apps") }, singleLine = true)
            apps.filter { it.label.contains(query, true) }
                .sortedByDescending { it.packageName in settings.neverApps || it.packageName in settings.askApps }
                .take(30).forEach { info ->
                    Panel {
                        Text(info.label, style = MaterialTheme.typography.titleMedium)
                        val current = when (info.packageName) { in settings.neverApps -> "Never"; in settings.askApps -> "Always ask"; else -> "Profile" }
                        Choices(listOf("Profile", "Always ask", "Never"), current, { it }) { choice ->
                            app.settings.permissions { s ->
                                s.copy(
                                    neverApps = if (choice == "Never") s.neverApps + info.packageName else s.neverApps - info.packageName,
                                    askApps = if (choice == "Always ask") s.askApps + info.packageName else s.askApps - info.packageName
                                )
                            }
                        }
                    }
                }
        }
    }
}

@Composable
fun DeviceControl(app: PhoneUseApp) {
    val context = LocalContext.current
    val screen by ScreenService.running.collectAsStateWithLifecycle()
    var folders by remember { mutableStateOf(app.tasks.files.roots()) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) { app.tasks.files.add(uri); folders = app.tasks.files.roots() }
    }
    Body {
        Panel {
            Text("Screen control: ${if (screen != null) "on" else "off"}", style = MaterialTheme.typography.titleMedium)
            Note("Uses Android's accessibility service to read the screen, tap, type and take screenshots while a task runs. " +
                "What it reads goes to your AI provider. Password fields are never read or filled.")
            Note("On Android 13 or later, an APK installed from a file may need \"Allow restricted settings\" first: open App info, then the ⋮ menu.")
            Button({ context.openScreen(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Accessibility settings") }
            TextButton({ context.openScreen(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }) { Text("App info") }
        }
        Panel {
            Text("Shared folders", style = MaterialTheme.typography.titleMedium)
            Note("File tools work only inside folders you add here. Android does not allow sharing the whole storage or the top of Download on some versions; pick a subfolder then.")
            folders.forEach { (name, uri) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f))
                    TextButton({ app.tasks.files.remove(uri); folders = app.tasks.files.roots() }) { Text("Remove") }
                }
            }
            OutlinedButton({ pick.launch(null) }) { Text("Add a folder") }
        }
    }
}

@Composable
fun DisplayMode(app: PhoneUseApp) {
    val context = LocalContext.current
    val ui by app.settings.ui.collectAsStateWithLifecycle()
    val frame by app.tasks.virtual.frames.collectAsStateWithLifecycle()
    val tick = resumes()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    val paired = remember(tick, refresh) { AdbLink.paired(context) }
    val developer = remember(tick) { AdbLink.developerOptions(context) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { PairingService.start(context) }

    Body {
        Panel {
            Text("Where tasks run", style = MaterialTheme.typography.titleMedium)
            Choices(Mode.entries, ui.mode, { it.label }) { m -> app.settings.ui { it.copy(mode = m) } }
            Note(if (ui.mode == Mode.REAL) "The agent works on the screen you see." else
                "The agent opens apps on a private display inside PhoneUse, so your screen stays yours. Some apps and phones refuse this.")
        }
        if (Build.VERSION.SDK_INT < AdbLink.MIN_SDK) Panel { Note("Virtual display needs Android 12 or later.") }
        else {
            Panel {
                Text("Wireless debugging: ${if (paired) "paired" else "not paired"}", style = MaterialTheme.typography.titleMedium)
                Note("No root and no Shizuku. PhoneUse pairs with this phone's own Wireless debugging, on Wi-Fi, and uses it only to start its display helper. " +
                    "The pairing key can give shell access, so it is stored encrypted and can be deleted here.")
                if (!developer) Note("1. Turn on Developer options: About phone, then tap Build number seven times.")
                Note("Turn on Wireless debugging, tap \"Pair device with pairing code\", then type the code into PhoneUse's notification.")
                Button({
                    if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS) else PairingService.start(context)
                }) { Text("Start pairing") }
                OutlinedButton({ context.openScreen(Intent(AndroidSettings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }) { Text("Developer options") }
                if (paired) TextButton({ AdbLink.forget(context); refresh++ }) { Text("Delete the pairing key") }
                AdbLink.problem?.let { Note(it.message) }
            }
            if (paired) Panel {
                Text("Virtual display", style = MaterialTheme.typography.titleMedium)
                val shown = frame
                if (shown == null) Note("Nothing is running on it. It appears when a virtual display task opens an app.")
                else {
                    Note("Tap or swipe here to take over.")
                    Image(shown.asImageBitmap(), "Virtual display", Modifier.fillMaxWidth().aspectRatio(shown.width.toFloat() / shown.height)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                down.consume()
                                var last: Offset = down.position
                                while (true) {
                                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                    last = change.position
                                    change.consume()
                                    if (!change.pressed) break
                                }
                                fun x(o: Offset) = (o.x * 1000 / size.width).toInt().coerceIn(0, 1000)
                                fun y(o: Offset) = (o.y * 1000 / size.height).toInt().coerceIn(0, 1000)
                                val end = last
                                scope.launch {
                                    message = runCatching { app.tasks.virtual.userGesture(x(down.position), y(down.position), x(end), y(end)) }
                                        .exceptionOrNull()?.message ?: ""
                                }
                            }
                        })
                    OutlinedButton({ scope.launch { runCatching { app.tasks.virtual.key(Key.BACK) } } }) { Text("Back") }
                    TextButton({ scope.launch { app.tasks.virtual.close() } }) { Text("Close display") }
                }
                if (message.isNotBlank()) Note(message)
            }
        }
    }
}

@Composable
fun Background() {
    val context = LocalContext.current
    val tick = resumes()
    val exempt = remember(tick) { context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    Body {
        Panel {
            Text("How tasks keep running", style = MaterialTheme.typography.titleMedium)
            Note("A running task has a foreground service and a notification with Stop. If Android ends the process anyway, " +
                "the task is saved as paused and waits for you to resume it. Nothing runs for ever, and nothing restarts on its own.")
            Note("Real screen tasks need the screen on and unlocked.")
        }
        Panel {
            Text("Notifications", style = MaterialTheme.typography.titleMedium)
            Note("Needed to approve actions while you are in another app.")
            if (Build.VERSION.SDK_INT >= 33) Button({ notify.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Allow notifications") }
            OutlinedButton({ context.openScreen(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)) }) { Text("Notification settings") }
        }
        Panel {
            Text("Battery optimisation: ${if (exempt) "not restricted" else "restricted"}", style = MaterialTheme.typography.titleMedium)
            Note("Some manufacturers stop background apps early. If long tasks are cut off, set PhoneUse to unrestricted.")
            OutlinedButton({ context.openScreen(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }) { Text("Battery settings") }
        }
    }
}

@Composable
fun About(app: PhoneUseApp) {
    val context = LocalContext.current
    val ui by app.settings.ui.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var update by remember { mutableStateOf<Update?>(null) }
    var message by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf<Float?>(null) }
    val releases = "https://github.com/${BuildConfig.UPDATE_REPO}/releases"
    Body {
        Panel {
            Text("PhoneUse ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleLarge)
            Note("Open source under the MIT License. No analytics and no PhoneUse server: requests go only to the AI provider you set up, and update checks go to GitHub.")
            TextButton({ context.openScreen(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${BuildConfig.UPDATE_REPO}"))) }) { Text("Source code and licences") }
        }
        Panel {
            Text("Updates", style = MaterialTheme.typography.titleMedium)
            SwitchRow("Check once a day", "Looks at the official GitHub releases", ui.checkUpdates) { on ->
                app.settings.ui { it.copy(checkUpdates = on) }
                UpdateWorker.schedule(context, on)
            }
            Button({
                message = "Checking…"
                scope.launch {
                    message = runCatching { Updater.check() }.fold(
                        { update = it; if (it == null) "No newer release found." else "${it.tag} is available." },
                        { "Could not check: ${it.message}" })
                }
            }, enabled = progress == null) { Text("Check now") }
            if (message.isNotBlank()) Note(message)
            update?.let { found ->
                Text(found.notes.take(2000).ifBlank { "No release notes." })
                progress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth()) }
                Note("Android will ask you to confirm the installation, and may first ask you to allow installs from PhoneUse.")
                Button({
                    progress = 0f
                    scope.launch {
                        runCatching { Updater.download(context, found) { progress = it } }
                            .onSuccess { Updater.install(context, it); message = "Downloaded and checked." }
                            .onFailure { message = it.message ?: "Download failed." }
                        progress = null
                    }
                }, enabled = progress == null) { Text("Download and install") }
            }
            TextButton({ context.openScreen(Intent(Intent.ACTION_VIEW, Uri.parse(releases))) }) { Text("Open the releases page") }
        }
    }
}

@Composable
fun Advanced(app: PhoneUseApp) {
    val ui by app.settings.ui.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    Body {
        Panel {
            Text("Theme", style = MaterialTheme.typography.titleMedium)
            Choices(listOf("system", "light", "dark"), ui.theme, { it.replaceFirstChar(Char::uppercase) }) { t -> app.settings.ui { it.copy(theme = t) } }
        }
        Panel {
            Text("Stored data", style = MaterialTheme.typography.titleMedium)
            Note("History holds your requests, the actions taken and the screen text the model saw. Screenshots are not saved.")
            OutlinedButton({ confirm = "Delete all task history?" to app.tasks::clearHistory }) { Text("Clear history") }
            OutlinedButton({ confirm = "Delete all providers and API keys?" to app.settings::clearCredentials }) { Text("Clear providers and keys") }
        }
        OutlinedButton({ app.settings.ui { it.copy(onboarded = false) } }) { Text("Show the introduction again") }
    }
    confirm?.let { (question, action) ->
        AlertDialog({ confirm = null }, confirmButton = { TextButton({ action(); confirm = null }) { Text("Delete") } },
            dismissButton = { TextButton({ confirm = null }) { Text("Cancel") } }, title = { Text(question) })
    }
}
