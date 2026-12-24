package dev.carlospeter.phoneuse.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.*
import dev.carlospeter.phoneuse.R
import dev.carlospeter.phoneuse.core.Secrets
import kotlinx.coroutines.flow.update

private val tabs = listOf("home" to "Home", "connect" to "Connect", "activity" to "Activity", "help" to "Help", "settings" to "Settings")

@Composable
fun Root(screen: String, resumes: Int, go: (String) -> Unit) = PhoneUseTheme {
    val app = App.instance
    var introSeen by remember(resumes, screen) { mutableStateOf(app.config.introSeen) }
    if (!introSeen) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.safeDrawingPadding()) { Intro { app.config.introSeen = true; introSeen = true; go("home") } }
        }
        return@PhoneUseTheme
    }
    BackHandler(screen != "home") {
        go(when (screen) { "updates", "lock", "adb", "rules" -> "settings"; "virtual" -> "adb"; else -> if (screen.startsWith("guide:")) "help" else "home" })
    }
    UpdatePrompt(screen, go)
    Scaffold(bottomBar = {
        NavigationBar {
            tabs.forEach { (id, label) ->
                val icon = when (id) {
                    "home" -> Icons.Filled.Home
                    "connect" -> Icons.Filled.Share
                    "activity" -> Icons.Filled.DateRange
                    "help" -> Icons.Filled.Info
                    else -> Icons.Filled.Settings
                }
                NavigationBarItem(screen == id, { go(id) }, { Icon(icon, null) }, label = { Text(label) })
            }
        }
    }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (screen) {
                "connect" -> Connect(resumes, go)
                "activity" -> Activity()
                "settings" -> SettingsScreen(resumes, go)
                "help", "tutorials" -> Help(go)
                "updates" -> UpdateCenter(resumes, go)
                "adb" -> WirelessScreen(resumes, go)
                "virtual" -> VirtualViewer()
                "rules" -> RulesScreen(go)
                "lock" -> LockRecoveryScreen(resumes)
                else -> if (screen.startsWith("guide:")) TutorialScreen(screen.removePrefix("guide:"), go) else Home(resumes, go)
            }
        }
    }
}

internal class Capabilities(context: Context) {
    val accessibility = ScreenService.running.value != null
    val accessibilityListed = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?.contains("${context.packageName}/") == true
    val notifications = NotificationManagerCompat.from(context).areNotificationsEnabled()
    val battery = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    val password = App.instance.config.passwordHash != null
    val full = App.instance.config.fullControl
    val storage = Storage.allowed(context)
}

internal fun Context.open(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun Context.details() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

@Composable
internal fun PasswordFields(onSaved: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val ok = password.length >= 8
    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password, at least 8 characters") },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(), singleLine = true,
        trailingIcon = {
            IconButton({ visible = !visible }) {
                Icon(painterResource(if (visible) R.drawable.ic_eye_off else R.drawable.ic_eye), if (visible) "Hide password" else "Show password")
            }
        })
    Primary("Save password", ok) {
        App.instance.config.passwordHash = Secrets.hashPassword(password)
        password = ""
        onSaved()
    }
}

@Composable
internal fun Home(resumes: Int, go: (String) -> Unit) {
    val context = LocalContext.current
    val session by BridgeService.state.collectAsStateWithLifecycle()
    val screenService by ScreenService.running.collectAsStateWithLifecycle()
    var changes by remember { mutableIntStateOf(0) }
    val can = remember(resumes, changes, screenService) { Capabilities(context) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { changes++ }
    val ready = can.accessibility && can.password

    Page("Phone Use") {
        Panel {
            val (title, color) = when {
                !session.running && !ready -> "Setup needed" to Warn
                !session.running -> "Stopped" to Muted
                session.paused -> "Paused" to Warn
                !can.accessibility -> "Degraded: screen control is off" to Warn
                !session.online -> "Degraded: no network" to Warn
                session.url == null -> "Connecting the tunnel…" to Warn
                session.reachableAt == 0L -> "Checking the address…" to Warn
                else -> "Online" to Good
            }
            Text(title, color = color, style = MaterialTheme.typography.titleLarge)
            session.problem?.let { Note(it, Warn) }
            if (session.running) {
                session.url?.let { Note("$it/mcp") }
                Primary("Connect an AI client") { go("connect") }
                Secondary(if (session.paused) "Resume" else "Pause") {
                    // Pausing also drops anything waiting for an unlock.
                    if (!session.paused) App.instance.gate.cancel()
                    BridgeService.state.update { it.copy(paused = !it.paused) }
                }
                Secondary("Stop") { BridgeService.stop(context) }
                var shots by remember(resumes) { mutableStateOf(App.instance.config.screenshots) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Allow screenshots")
                        Note("Stays on until you switch it off")
                    }
                    Switch(shots, { shots = it; App.instance.config.screenshots = it })
                }
            } else {
                Primary("Start session", ready) { BridgeService.start(context) }
                if (!ready) Note("Finish the required steps below to start.")
            }
        }

        if (!can.password) Panel("1. Set a connection password  (required)") {
            Note("You type this once in the browser when you link your AI client. It stops anyone else who finds the address.")
            PasswordFields { changes++ }
        }
        if (!can.accessibility) Panel("2. Turn on screen control  (required)") {
            if (App.instance.config.accessibilityWasOn) Note("It was on before and Android switched it off. Turn it on again.", Warn)
            Note("It reads the screen and taps for you. Choose Phone Use in Accessibility settings and switch it on.")
            if (can.accessibilityListed) Note("Android lists it as on but has not connected it. Switch it off and on again.", Warn)
            Primary("Open Accessibility settings") { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            if (Build.VERSION.SDK_INT >= 33) {
                Note("Switch greyed out? In App info tap ⋮, choose \"Allow restricted settings\", then try again.")
                Secondary("Open App info") { context.details() }
            }
        }
        if (!can.notifications) Panel("Notifications  (recommended)") {
            Note("Tells you when the AI has finished, and shows the running session.")
            Secondary("Allow notifications") {
                if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                context.open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
        }
        if (!can.battery) Panel("Keep running  (recommended)") {
            Note("Keeps the session alive with the screen off, using more battery.")
            Secondary("Ask Android") {
                context.open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
            }
            Secondary("Open App info") { context.details() }
        }
        if (!can.full || !can.storage) Panel("Full control  (optional)") {
            Note("Files, app installs and a Linux system.")
            Secondary("Open Settings") { go("settings") }
        }
        Panel("What the AI can do here") {
            fun line(on: Boolean, text: String) = (if (on) "✓  " else "—  ") + text
            Note(line(can.accessibility, "Read the screen, tap, swipe, type, open apps"))
            Note(line(can.accessibility && Build.VERSION.SDK_INT >= 30, "Screenshots, when you allow them for a session"))
            Note(line(can.full && can.storage, "Organise and edit your files"))
            Note(line(can.full, "Run commands in its own Linux, install apps"))
            Note(line(App.instance.virtual.unavailableReason() == null, "Work on a virtual display while you use the phone"))
            Note(if (App.instance.config.askFirst) "It asks before sending, paying, deleting and installing. The check reads button labels and cannot see inside Linux commands, so watch important tasks." else "Asking before risky actions is switched off.",
                if (App.instance.config.askFirst) Muted else Warn)
        }
        Panel("Without an AI") {
            Note("Controls you can use yourself to check that screen control works.")
            fun key(action: Int) { ScreenService.running.value?.performGlobalAction(action) }
            Secondary("Press Home") { key(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME) }
            Secondary("Open notifications") { key(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) }
            Secondary("Show recent apps") { key(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS) }
        }
    }
}
