package dev.carlospeter.phoneuse.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.carlospeter.phoneuse.*
import dev.carlospeter.phoneuse.adb.AdbLink

/** Everything Android can grant, with its state now and the page that grants it. */
internal class Grant(val title: String, val detail: String, val granted: Boolean, val required: Boolean, val open: Context.() -> Unit)

internal fun permissions(context: Context): List<Grant> {
    val can = Capabilities(context)
    val pkg = Uri.parse("package:${context.packageName}")
    val list = mutableListOf(
        Grant("Screen control", "Reads the screen and taps (Accessibility)", can.accessibility, true) {
            open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        },
        Grant("Notifications", "Tells you when the AI has finished", can.notifications, false) {
            open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        },
        Grant("Unrestricted battery", "Keeps the session alive with the screen off", can.battery, false) {
            open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg))
        },
        Grant("All files", "For file actions and Linux", can.storage, false) {
            if (Build.VERSION.SDK_INT >= 30) open(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg)) else details()
        },
        Grant("Installing apps", "For install_app", context.packageManager.canRequestPackageInstalls(), false) {
            open(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkg))
        },
        Grant("Notification access", "Lets the AI read and answer notifications", PhoneNotifications.allowed(context), false) {
            open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        },
        Grant("Change brightness", "Android calls it \"Modify system settings\"", Settings.System.canWrite(context), false) {
            open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkg))
        }
    )
    return list
}

@Composable
internal fun PermissionsScreen(resumes: Int, go: (String) -> Unit) {
    val context = LocalContext.current
    var changes by remember { mutableIntStateOf(0) }
    val all = remember(resumes, changes) { permissions(context) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { changes++ }
    val askStorage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { changes++ }
    Page("Permissions") {
        Note("Only screen control is required. Allow the others when you want what they do.")
        Panel {
            all.forEach { grant ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(tr(grant.title) + if (grant.required) " *" else "")
                        Note(grant.detail)
                    }
                    if (grant.granted) Text(tr("Allowed"), color = Good) else OutlinedButton({
                        if (grant.title == "Notifications" && Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        if (grant.title == "All files" && Build.VERSION.SDK_INT < 30) askStorage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        else grant.open(context)
                    }) { Text(tr("Allow")) }
                }
            }
            val paired = remember(resumes) { AdbLink.paired(context) }
            Link("Wireless debugging", if (paired) "Paired" else "Not paired") { go("adb") }
        }
        Secondary("Open App info") { context.details() }
    }
}

/** A setting as the list and the search see it. [words] are extra things someone might type. */
private class Entry(val group: String, val title: String, val detail: String, val screen: String, val words: String = "", val hidden: Boolean = false)

private val entries = listOf(
    Entry("AI", "AI and screen", "Which screen it uses, screenshots, full control", "ai"),
    Entry("AI", "Approvals", "Allow, Ask or Never for each action", "rules", "risky delete send pay install"),
    Entry("AI", "Wireless debugging", "Pair once to get the virtual screen", "adb", "adb developer pairing"),
    Entry("AI", "Virtual screen", "Watch it, touch it, open apps on it", "virtual", "second display background"),
    Entry("Phone", "Permissions", "Everything Android has to allow, in one place", "permissions", "accessibility battery files notification brightness install"),
    Entry("Phone", "Connection password", "Asked once when you link an AI client", "password", "change password unlink"),
    Entry("Phone", "Lock recovery", "What happens when the phone is locked", "lock", "unlock pin"),
    Entry("App", "Notifications and voice", "What you hear when a task finishes", "finish", "sound speech spoken task finished idle"),
    Entry("App", "Look and language", "Theme and language", "look", "dark light arabic english العربية"),
    Entry("App", "Updates", "New versions and what changed", "updates", "release check automatically"),
    Entry("App", "Help and guides", "How to connect each AI, troubleshooting", "help", "tutorial faq claude gemini chatgpt"),
    Entry("", "Screen the AI works on", "AI and screen", "ai", "virtual phone choice", hidden = true),
    Entry("", "Floating window", "AI and screen", "ai", "popup pop-up overlay", hidden = true),
    Entry("", "Screenshots", "AI and screen", "ai", "picture", hidden = true),
    Entry("", "Full control", "AI and screen", "ai", "linux files install", hidden = true),
    Entry("", "Theme", "Look and language", "look", "dark light mode color", hidden = true),
    Entry("", "Language", "Look and language", "look", "arabic english", hidden = true)
)

private fun Entry.matches(query: String) = listOf(title, tr(title), detail, tr(detail), words).any { it.contains(query, ignoreCase = true) }

@Composable
internal fun SettingsScreen(go: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    Page("Settings") {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text(tr("Search settings")) }, singleLine = true,
            trailingIcon = { if (query.isNotEmpty()) TextButton({ query = "" }) { Text("✕") } })
        val wanted = query.trim()
        if (wanted.isEmpty()) {
            entries.filter { !it.hidden }.groupBy { it.group }.forEach { (group, rows) ->
                Panel(group) { rows.forEach { row -> Link(row.title, row.detail) { go(row.screen) } } }
            }
        } else {
            val found = entries.filter { it.matches(wanted) }
            if (found.isEmpty()) Panel { Note("No setting matches.") }
            else Panel { found.forEach { row -> Link(row.title, row.detail) { go(row.screen) } } }
        }
        Note(tr("Phone Use %s · open source (MIT)", BuildConfig.VERSION_NAME))
    }
}

@Composable
internal fun AiScreen(resumes: Int, go: (String) -> Unit) {
    val context = LocalContext.current
    val config = App.instance.config
    var choice by remember { mutableStateOf(config.screenChoice) }
    var floating by remember { mutableStateOf(config.floatingWindow) }
    var shots by remember(resumes) { mutableStateOf(config.screenshots) }
    var full by remember { mutableStateOf(config.fullControl) }
    var ask by remember { mutableStateOf(config.askFirst) }
    Page("AI and screen") {
        Panel("Screen the AI works on") {
            Choice(listOf("ai" to "Let the AI choose", "virtual" to "Virtual screen only", "phone" to "My screen only"), choice) {
                choice = it
                config.screenChoice = it
            }
            if (choice == "virtual" && remember(resumes) { App.instance.virtual.unavailableReason() } != null) {
                Note("The virtual screen is not set up, so the AI cannot work on any screen until it is.", Warn)
                Secondary("Set up Wireless debugging") { go("adb") }
            }
        }
        Panel("Virtual screen") {
            Toggle("Floating window", "Shows the virtual screen on top of other apps while it is in use. Closing it does not stop the AI.", floating) {
                floating = it
                config.floatingWindow = it
                if (it) App.instance.virtual.windowHidden.value = false
                FloatingScreen.shown.value++
            }
            Link("Watch or control it", "Open apps on it yourself too") { go("virtual") }
        }
        Panel("What the AI may do") {
            Toggle("Allow screenshots", "Lets the AI see the screen as a picture. Stays on until you switch it off.", shots) {
                shots = it
                config.screenshots = it
            }
            Toggle("Full control", "Your files, installing apps, a Linux system that runs commands, and screenshots.", full) {
                full = it
                config.fullControl = it
            }
            if (full) Note("Commands in Linux can change or delete files in your storage without asking. Text the AI reads could try to trick it, so watch what it does.", Warn)
            Toggle("Ask me before risky actions", "Send, pay, delete, install and system settings wait for your answer. It does not cover what a Linux command does.", ask) {
                ask = it
                config.askFirst = it
            }
            if (!ask) Note("Kinds of action you set to Never or Ask still follow your rule.", Warn)
            Link("Approvals", "Allow, Ask or Never for each action") { go("rules") }
        }
    }
}

@Composable
internal fun FinishScreen() {
    val config = App.instance.config
    var sound by remember { mutableStateOf(config.sound) }
    var speech by remember { mutableStateOf(config.speech) }
    var voice by remember { mutableStateOf("") }
    var idle by remember { mutableIntStateOf(config.idleSeconds) }
    Page("Notifications and voice") {
        Panel("When a task finishes") {
            Toggle("Sound", "A notification sound. Do Not Disturb silences it.", sound) { sound = it; config.sound = it }
            Toggle("Spoken", "Says \"Task finished\" or \"Task failed\" at media volume. Never reads the AI's words.", speech) {
                speech = it
                config.speech = it
            }
            if (speech) Secondary("Hear it now") { voice = App.instance.testSpeech() }
            if (voice.isNotEmpty()) Note(voice)
            Note(tr("For AI clients that do not report the end: wait %ds after the last action.", idle))
            Slider(idle.toFloat(), { idle = it.toInt() }, onValueChangeFinished = { config.idleSeconds = idle }, valueRange = 5f..120f)
        }
    }
}

@Composable
internal fun PasswordScreen() {
    var saved by remember { mutableStateOf(false) }
    Page("Connection password") {
        Panel {
            Note("Saving a new password unlinks every AI client.")
            PasswordFields { saved = true; App.instance.oauth.revokeAll() }
            if (saved) Note("Saved. Linked clients must connect again.", Good)
        }
    }
}

@Composable
internal fun LookScreen() {
    val context = LocalContext.current
    val config = App.instance.config
    fun apply() = Ui.load(context)
    Page("Look and language") {
        Panel("Theme") {
            Choice(listOf("system" to "Same as the phone", "dark" to "Dark", "light" to "Light"), Ui.theme) { config.theme = it; apply() }
        }
        Panel("Language") {
            var language by remember { mutableStateOf(config.language) }
            Choice(listOf("system" to "Same as the phone", "en" to "English", "ar" to "العربية"), language) {
                language = it
                config.language = it
                apply()
            }
        }
    }
}
