package dev.carlospeter.phoneuse.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.*
import dev.carlospeter.phoneuse.adb.AdbLink
import dev.carlospeter.phoneuse.adb.PairingService
import dev.carlospeter.phoneuse.core.Decision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pairing with this phone's own Wireless debugging, and what the AI may do with it. */
@Composable
internal fun WirelessScreen(resumes: Int, go: (String) -> Unit) {
    val context = LocalContext.current
    val config = App.instance.config
    var changes by remember { mutableIntStateOf(0) }
    var access by remember { mutableStateOf(config.adbAccess) }
    var shell by remember { mutableStateOf(config.adbShell) }
    var result by remember { mutableStateOf("") }
    val paired = remember(resumes, changes) { AdbLink.paired(context) }
    val wireless = remember(resumes, changes) { AdbLink.wirelessSwitch(context) }
    val developer = remember(resumes, changes) { AdbLink.developerOptions(context) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // The code is typed into a notification, so without them there is nothing to type into.
        if (granted) PairingService.start(context)
        else result = tr("Allow notifications for Phone Use in Android's settings, then tap Start pairing again.")
    }

    Page("Wireless debugging") {
        if (Build.VERSION.SDK_INT < 30) {
            Panel { Note("Needs Android 11 or later.", Warn) }
            return@Page
        }
        Note("It gives the AI a second, virtual screen. Do the steps in order; each one shows when it is done.")
        Secondary("Step by step, with pictures") { go("guide:wireless") }
        Panel("1. Developer options") {
            if (developer) Note("Done", Good) else {
                Note("Open About phone and tap \"Build number\" seven times. On Samsung it is under Software information.")
                Secondary("Open About phone") { context.open(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }
            }
        }
        Panel("2. Wireless debugging") {
            if (wireless == true) Note("Done", Good) else {
                Note("Connect to Wi-Fi, then in Developer options switch on \"Wireless debugging\" and allow it for this network.")
                Secondary("Open Developer options") { context.open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            }
        }
        Panel("3. Pair with a code") {
            if (paired) Note("Done", Good)
            Note("Tap Start pairing. Then in Wireless debugging tap \"Pair device with pairing code\" (the address on the main page is not enough) and type the 6 digits into Phone Use's notification.")
            Primary(if (paired) "Pair again" else "Start pairing") {
                if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS) else PairingService.start(context)
            }
            Secondary("Open Developer options") { context.open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
        }
        Panel("4. Check") {
            val addresses = remember(resumes, changes) { AdbLink.ownAddresses() }
            Note(tr("This phone's address: %s. You never need to type it or the port.", addresses.joinToString().ifEmpty { tr("no network") }))
            if (result.isNotEmpty()) Note(result)
            if (paired) Note(tr("Connection: %s", AdbLink.linkText()))
            if (paired) Secondary("Test connection") {
                result = tr("Testing…")
                AdbLink.test(context) { result = it; changes++ }
            }
            Note("After a restart or a Wi-Fi change Android switches Wireless debugging off. Switch it on again; pairing is kept.")
        }
        Panel("What the AI may do") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Let the AI use it"), Modifier.weight(1f))
                Switch(access, { access = it; config.adbAccess = it; if (!it) { AdbLink.revoke(); App.instance.jobs.cancelAll(); Thread { App.instance.virtual.close() }.start() } })
            }
            Note(tr("Phone Use stays connected while Wireless debugging is on. The AI uses it only when this is switched on."))
            Note("A virtual display, and fixed file and app queries (those also need Full control). Reading other apps' folders asks you first.", Warn)
            Toggle("Free shell commands", "The AI writes its own ADB commands. You are asked before they run.", shell) {
                shell = it
                config.adbShell = it
                if (!it) App.instance.jobs.cancelAll()
            }
            if (shell) Note("A shell can do almost anything you can do with a computer connected to this phone, including things your other rules stop. Read each command before you allow it, and think twice about Always allow.", Warn)
            Secondary("Watch or control the virtual screen") { go("virtual") }
        }
        if (paired) Secondary("Forget pairing and delete the key") {
            Thread { App.instance.virtual.close() }.start()
            AdbLink.revoke()
            AdbLink.forget(context)
            access = false
            config.adbAccess = false
            config.adbShell = false
            shell = false
            App.instance.jobs.cancelAll()
            result = "To remove it from Android too, open Wireless debugging and forget Phone Use."
            changes++
        }
    }
}

/** The second screen: what the AI is doing there, and the owner's own use of it. */
@Composable
internal fun VirtualViewer(go: (String) -> Unit) {
    val context = LocalContext.current
    val screen = App.instance.virtual
    val frame by screen.frames.collectAsStateWithLifecycle()
    val open by screen.live.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val why = remember(open) { screen.unavailableReason() }
    fun act(work: () -> Unit) {
        scope.launch(Dispatchers.IO) {
            busy = true
            problem = runCatching(work).exceptionOrNull()?.message.orEmpty()
            busy = false
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(tr("Virtual screen"), style = MaterialTheme.typography.titleLarge)
        if (problem.isNotEmpty()) Note(problem, Warn)
        val shown = frame
        if (shown == null) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Note(if (busy) "Starting…" else why ?: "Nothing is open there. Open an app, or let the AI use it.")
            }
        } else {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                // The picture is never mirrored, whatever the language.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Image(shown.asImageBitmap(), tr("Virtual screen"), Modifier.aspectRatio(screen.width.toFloat() / screen.height)
                        .pointerInput(Unit) {
                            detectTapGestures { at ->
                                val x = at.x * screen.width / size.width
                                val y = at.y * screen.height / size.height
                                act { screen.touch(x, y, x, y) }
                            }
                        }
                        .pointerInput(Unit) {
                            var from = Offset.Zero
                            var to = Offset.Zero
                            detectDragGestures(onDragStart = { from = it; to = it }, onDragEnd = {
                                val sx = screen.width.toFloat() / size.width
                                val sy = screen.height.toFloat() / size.height
                                val a = from
                                val b = to
                                act { screen.touch(a.x * sx, a.y * sy, b.x * sx, b.y * sy) }
                            }) { change, _ -> to = change.position }
                        }, contentScale = ContentScale.FillBounds)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(text, { text = it }, Modifier.weight(1f), label = { Text(tr("Type into the focused field")) }, singleLine = true)
                OutlinedButton({ val value = text; text = ""; act { screen.type(value) } }, enabled = text.isNotEmpty()) { Text(tr("Send")) }
            }
        }
        if (why == null || open) {
            Buttons(*listOfNotNull<Pair<String, () -> Unit>>(
                "Open an app" to { picking = true },
                ("Back" to { act { screen.press(android.view.KeyEvent.KEYCODE_BACK) } }).takeIf { open },
                ("Close screen" to { act { screen.close() } }).takeIf { open }
            ).toTypedArray())
            if (open && App.instance.config.floatingWindow) Secondary("Show floating window") {
                screen.windowHidden.value = false
                FloatingScreen.shown.value++
            }
        } else {
            Primary("Set up Wireless debugging") { go("adb") }
        }
    }
    if (picking) {
        val apps = remember {
            context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.loadLabel(context.packageManager).toString() to it.activityInfo.packageName }
                .filter { it.second != context.packageName }.distinctBy { it.second }.sortedBy { it.first.lowercase() }
        }
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(tr("Open an app")) },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(apps) { (name, pkg) ->
                        Text(name, Modifier.fillMaxWidth().clickable { picking = false; act { screen.launch(pkg) } }.padding(vertical = 14.dp))
                    }
                }
            },
            confirmButton = { TextButton({ picking = false }) { Text(tr("Cancel")) } }
        )
    }
}

/** The kinds of action the owner can rule on before the AI ever tries them. */
private val known = listOf(
    Triple("delete", "deleting files and folders", Decision.ASK),
    Triple("replace", "replacing files", Decision.ASK),
    Triple("install", "installing app files", Decision.ASK),
    Triple("uninstall", "uninstalling apps", Decision.ASK),
    Triple("share", "sharing text and files", Decision.ASK),
    Triple("reply", "replying from notifications", Decision.ASK),
    Triple("notification-button", "risky notification buttons", Decision.ASK),
    Triple("adb-appdata", "reading other apps' folders over Wireless debugging", Decision.ASK),
    Triple("adb-change", "changing files over Wireless debugging", Decision.ASK),
    Triple("linux", "Linux commands", Decision.ALLOW)
)

@Composable
internal fun RulesScreen(go: (String) -> Unit) {
    val config = App.instance.config
    var changes by remember { mutableIntStateOf(0) }
    val saved = remember(changes) { config.rules }
    val all = known + saved.filterKeys { id -> known.none { it.first == id } }.map { Triple(it.key, it.value.second, Decision.ASK) }
    Page("Approvals") {
        Note("Ask shows a card on the phone. No answer in 15 seconds means no.")
        all.forEach { (id, title, fallback) ->
            Panel {
                Text(tr(title).replaceFirstChar { it.uppercase() })
                val current = saved[id]?.first ?: if (fallback == Decision.ASK && !config.askFirst) Decision.ALLOW else fallback
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Decision.ALLOW to "Allow", Decision.ASK to "Ask", Decision.NEVER to "Never").forEach { (decision, label) ->
                        FilterChip(current == decision, { config.setRule(id, title, decision); changes++ }, label = { Text(tr(label)) })
                    }
                }
            }
        }
        Secondary("Reset to defaults") { config.resetRules(); changes++ }
    }
}
