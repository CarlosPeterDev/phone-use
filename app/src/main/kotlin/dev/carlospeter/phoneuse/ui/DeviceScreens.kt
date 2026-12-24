package dev.carlospeter.phoneuse.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
    var result by remember { mutableStateOf("") }
    val paired = remember(resumes, changes) { AdbLink.paired(context) }
    val wireless = remember(resumes, changes) { AdbLink.wirelessSwitch(context) }
    val developer = remember(resumes, changes) { AdbLink.developerOptions(context) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { PairingService.start(context) }

    Page("Wireless debugging") {
        if (Build.VERSION.SDK_INT < 30) {
            Panel { Note("Needs Android 11 or later.", Warn) }
            return@Page
        }
        Panel("Status") {
            Text(if (paired) "Paired" else "Not paired", color = if (paired) Good else Warn)
            Note("Developer options: ${if (developer) "on" else "off"} · Wireless debugging: ${when (wireless) { true -> "on"; false -> "off"; null -> "unknown" }}")
            if (result.isNotEmpty()) Note(result)
            if (paired) Secondary("Test connection") {
                result = "Testing…"
                AdbLink.test(context) { result = it; changes++ }
            }
        }
        Panel(if (paired) "Pair again" else "Pair") {
            Note("1.  In Developer options switch on Wireless debugging.\n2.  Tap Start pairing here.\n3.  In Wireless debugging tap \"Pair device with pairing code\" and type the code into Phone Use's notification.")
            if (!developer) Note("Developer options are off: in About phone, tap Build number seven times.", Warn)
            Secondary("Open Developer options") { context.open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            Primary("Start pairing") {
                if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS) else PairingService.start(context)
            }
        }
        Panel("What the AI may do") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Let the AI use it", Modifier.weight(1f))
                Switch(access, { access = it; config.adbAccess = it; if (!it) Thread { App.instance.virtual.close() }.start() })
            }
            Note("A virtual display, and fixed file and app queries (those also need Full control). No free shell. Reading other apps' folders asks you first.", Warn)
            Secondary("Watch the virtual display") { go("virtual") }
        }
        if (paired) Secondary("Forget pairing and delete the key") {
            Thread { App.instance.virtual.close() }.start()
            AdbLink.forget(context)
            access = false
            config.adbAccess = false
            result = "To remove it from Android too, open Wireless debugging and forget Phone Use."
            changes++
        }
    }
}

/** What the AI is doing on the second screen; the owner can touch it too. */
@Composable
internal fun VirtualViewer() {
    val screen = App.instance.virtual
    val frame by screen.frames.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    fun act(work: () -> Unit) {
        scope.launch(Dispatchers.IO) { runCatching(work) }
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Virtual display", style = MaterialTheme.typography.titleLarge)
        val shown = frame
        if (shown == null) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Note("Nothing is open there. It appears when the AI uses it.") }
        } else {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Image(shown.asImageBitmap(), "The virtual display", Modifier.aspectRatio(screen.width.toFloat() / screen.height)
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ act { screen.press(android.view.KeyEvent.KEYCODE_BACK) } }) { Text("Back") }
                OutlinedButton({ act { screen.close() } }) { Text("Close display") }
            }
        }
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
                Text(title.replaceFirstChar { it.uppercase() })
                val current = saved[id]?.first ?: if (fallback == Decision.ASK && !config.askFirst) Decision.ALLOW else fallback
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Decision.ALLOW to "Allow", Decision.ASK to "Ask", Decision.NEVER to "Never").forEach { (decision, label) ->
                        FilterChip(current == decision, { config.setRule(id, title, decision); changes++ }, label = { Text(label) })
                    }
                }
            }
        }
        Secondary("Reset to defaults") { config.resetRules(); changes++ }
    }
}
