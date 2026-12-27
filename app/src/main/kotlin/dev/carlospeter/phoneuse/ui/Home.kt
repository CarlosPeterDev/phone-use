package dev.carlospeter.phoneuse.ui

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.*
import kotlinx.coroutines.flow.update

@Composable
internal fun Home(resumes: Int, go: (String) -> Unit) {
    val context = LocalContext.current
    val session by BridgeService.state.collectAsStateWithLifecycle()
    val screenService by ScreenService.running.collectAsStateWithLifecycle()
    val virtualOpen by App.instance.virtual.live.collectAsStateWithLifecycle()
    var changes by remember { mutableIntStateOf(0) }
    val can = remember(resumes, changes, screenService) { Capabilities(context) }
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
            Text(tr(title), color = color, style = MaterialTheme.typography.titleLarge)
            session.problem?.let { Note(it, Warn) }
            if (session.running) {
                session.url?.let { Note("$it/mcp") }
                Primary("Connect an AI client") { go("connect") }
                Buttons(
                    (if (session.paused) "Resume" else "Pause") to {
                        // Pausing also drops anything waiting for an unlock.
                        if (!session.paused) { App.instance.gate.cancel(); App.instance.jobs.cancelAll() }
                        BridgeService.state.update { it.copy(paused = !it.paused) }
                    },
                    "Stop" to { BridgeService.stop(context) }
                )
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

        Panel {
            var shots by remember(resumes) { mutableStateOf(App.instance.config.screenshots) }
            Toggle("Allow screenshots", "Stays on until you switch it off", shots) { shots = it; App.instance.config.screenshots = it }
            val missing = remember(resumes, changes, screenService) { permissions(context).count { !it.granted && it.level != Level.OPTIONAL } }
            if (missing > 0) Primary(tr("Recommended permissions (%d left)", missing)) { go("permissions") }
            else Link("Permissions", "The recommended ones are allowed") { go("permissions") }
            val why = remember(resumes, virtualOpen) { App.instance.virtual.unavailableReason() }
            Link("Phone status", "What works now, and folders you picked") { go("status") }
            Link("Virtual screen", when {
                virtualOpen -> "In use now. Watch it or take over."
                why == null -> "Ready: a second screen for the AI and you"
                else -> "Needs Wireless debugging. Tap to set it up."
            }) { go(if (why == null || virtualOpen) "virtual" else "adb") }
        }
    }
}
