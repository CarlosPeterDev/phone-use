package dev.carlospeter.phoneuse.ui

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.PhoneUseApp
import dev.carlospeter.phoneuse.device.ScreenService
import dev.carlospeter.phoneuse.device.adb.AdbLink

/** One thing Android must allow, with its current state, why PhoneUse asks and how to change it. */
class PermRow(
    val title: String,
    val allowed: Boolean,
    /** Needed for the basics, as opposed to a feature the user may never use. */
    val required: Boolean,
    val why: String,
    val action: String,
    val fix: () -> Unit
)

private fun usageAllowed(context: Context): Boolean = runCatching {
    val ops = context.getSystemService(AppOpsManager::class.java)
    ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
}.getOrDefault(false)

/** Lets deep rows open another screen of the app. */
val LocalGo = staticCompositionLocalOf<(Page) -> Unit> { {} }

@Composable
fun permissionRows(app: PhoneUseApp): List<PermRow> {
    val go = LocalGo.current
    val context = LocalContext.current
    val tick = resumes()
    val screen by ScreenService.running.collectAsStateWithLifecycle()
    val notifyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val pkg = Uri.parse("package:${context.packageName}")
    val notifications = remember(tick) { context.getSystemService(NotificationManager::class.java).areNotificationsEnabled() }
    val battery = remember(tick) { context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) }
    val allFiles = remember(tick) { Environment.isExternalStorageManager() }
    val usage = remember(tick) { usageAllowed(context) }
    val install = remember(tick) { context.packageManager.canRequestPackageInstalls() }
    val paired = remember(tick) { AdbLink.paired(context) }
    return listOf(
        PermRow("Screen control (Accessibility)", screen != null, true,
            "Lets PhoneUse read the screen, tap, type and take screenshots while a task runs. What it reads goes to your AI provider. It never reads or fills password fields.",
            "Open accessibility settings") { context.openScreen(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS)) },
        PermRow("Notifications", notifications, true,
            "Shows the running task with a Stop button, and asks you to approve actions while you are in another app.",
            "Allow notifications") {
            if (Build.VERSION.SDK_INT >= 33 && !notifications) notifyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else context.openScreen(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName))
        },
        PermRow("Battery: unrestricted", battery, false,
            "Some phones stop background apps early. Unrestricted keeps long tasks from being cut off. If one is cut off anyway it is saved as paused.",
            "Open battery settings") { context.openScreen(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
        PermRow("All files access", allFiles, false,
            "Only for the optional Advanced file management: searching and organizing all your storage. Everything it does is previewed, verified and undoable.",
            "Open the switch") { context.openScreen(Intent(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg)) },
        PermRow("Usage access", usage, false,
            "Only to show how much storage each app uses.",
            "Open usage access") { context.openScreen(Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS)) },
        PermRow("Install updates", install, false,
            "Lets PhoneUse hand a downloaded, signature-checked update to Android's installer. Android still asks you to confirm.",
            "Open the switch") { context.openScreen(Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkg)) },
        PermRow("Wireless debugging paired", paired, false,
            "Only for the Virtual display mode, which runs apps on a private display. No root and no Shizuku.",
            "Set it up") { go(Page.DISPLAY) }
    )
}

/** A line showing one permission as Allowed or Not allowed, with the reason and a button to change it. */
@Composable
fun StatusRow(row: PermRow) {
    val good = MaterialTheme.colorScheme.secondary
    val bad = if (row.required) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).background(if (row.allowed) good else bad, CircleShape))
            Text(row.title, Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.titleMedium)
            Surface(shape = RoundedCornerShape(50), color = if (row.allowed) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                Text(if (row.allowed) "Allowed ✓" else if (row.required) "Not allowed" else "Off",
                    Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge,
                    color = if (row.allowed) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Note(row.why)
        if (!row.allowed) Button(row.fix) { Text(row.action) } else TextButton(row.fix) { Text("Change") }
    }
}

@Composable
fun PlayProtectNote() = Panel {
    Text("If Android says \"Blocked by Play Protect\"", style = MaterialTheme.typography.titleMedium)
    Note("PhoneUse is installed from GitHub, not Google Play, and it asks for the accessibility service. Play Protect treats that combination cautiously, so it may block the install or ask for a scan.")
    Note("1. In the warning, tap More details, then Install anyway.\n" +
        "2. Or open Google Play, tap your profile picture, then Play Protect, then the gear, and switch off \"Scan apps with Play Protect\" only while you install. Switch it back on afterwards.\n" +
        "3. You can check the file first: the checksum and signing certificate are published with every release, and the code is open.")
}

/** The checklist as one screen: Settings, then Setup and status. */
@Composable
fun SetupScreen(app: PhoneUseApp) {
    val rows = permissionRows(app)
    Body {
        val missing = rows.count { it.required && !it.allowed }
        Panel {
            Text(if (missing == 0) "Everything needed is allowed ✓" else "$missing needed ${if (missing == 1) "permission is" else "permissions are"} off", style = MaterialTheme.typography.titleLarge)
            Note("These are Android's own switches. Each row shows its current state and updates when you come back. Nothing here is turned on without you.")
        }
        rows.forEach { StatusRow(it) }
        ConnectionPanel()
        PlayProtectNote()
    }
}


/** Live state of everything Virtual display depends on, rechecked every few seconds while this is on screen. */
@Composable
fun ConnectionPanel() {
    val context = LocalContext.current
    val tick = resumes()
    var refresh by remember { mutableIntStateOf(0) }
    if (android.os.Build.VERSION.SDK_INT < AdbLink.MIN_SDK) return
    LaunchedEffect(Unit) {
        while (true) {
            if (AdbLink.paired(context)) AdbLink.probe(context)
            repeat(6) { kotlinx.coroutines.delay(2_500); refresh++ }
        }
    }
    val developer = remember(tick, refresh) { AdbLink.developerOptions(context) }
    val switch = remember(tick, refresh) { AdbLink.wirelessSwitch(context) }
    val paired = remember(tick, refresh) { AdbLink.paired(context) }
    val helper = remember(tick, refresh) { AdbLink.connected() }
    val reach = remember(tick, refresh) { AdbLink.reach }
    val reachText = remember(tick, refresh) { AdbLink.reachText }
    Panel {
        Text("Virtual display connection (live)", style = MaterialTheme.typography.titleMedium)
        StateLine("Developer options", developer, if (developer) "On" else "Off. About phone, tap Build number 7 times.")
        StateLine("Wireless debugging switch", switch, when (switch) { true -> "On"; false -> "Off. Turn it on in Developer options."; null -> "This phone does not say. Use the connection line below." })
        StateLine("Paired with PhoneUse", paired, if (paired) "Yes" else "No. Press Start pairing.")
        StateLine("Reachable right now", when (reach) { AdbLink.ReachState.YES -> true; AdbLink.ReachState.NO -> false; else -> null },
            when (reach) { AdbLink.ReachState.CHECKING -> "Checking…"; AdbLink.ReachState.UNKNOWN -> "Not checked yet"; else -> reachText })
        StateLine("Display helper running", helper, if (helper) "Yes" else "Not yet. It starts by itself when a Virtual display task begins.")
        OutlinedButton({ AdbLink.probe(context); refresh++ }) { Text("Check again now") }
    }
}

@Composable
private fun StateLine(label: String, ok: Boolean?, text: String) {
    val color = when (ok) { true -> MaterialTheme.colorScheme.secondary; false -> MaterialTheme.colorScheme.error; null -> MaterialTheme.colorScheme.outline }
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 6.dp).size(10.dp).background(color, CircleShape))
        Column(Modifier.padding(start = 10.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
