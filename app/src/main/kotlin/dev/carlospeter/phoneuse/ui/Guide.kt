package dev.carlospeter.phoneuse.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.carlospeter.phoneuse.tr

internal val good = listOf(
    "An AI client you already use can read your screen and tap, type, swipe and open apps.",
    "With full control it can also manage your files and use a Linux system.",
    "Free: no domain, account or computer needed. No Termux.",
    "You see when a session runs, can stop it at once, and get a sound when a task finishes."
)

internal val limits = listOf(
    "The address is not permanent. It changes when the session stops, the app is killed or the phone restarts. You then delete the old connector in your AI app and add a new one. This is expected, not a bug.",
    "The free Cloudflare tunnel has no uptime guarantee, and some work or public networks block it.",
    "It needs Android's Accessibility service and a visible, ongoing session.",
    "It cannot run forever: Android or your phone's battery manager can stop it.",
        "Each AI app has its own rules: Claude allows one custom connector even on the free plan, ChatGPT may not offer custom servers on every free account, Gemini is limited to the US. ChatGPT and Gemini are added on their websites.",
    "Without root it cannot reach other apps' private data or change protected system parts.",
    "Actions such as send, pay, delete or install ask you on the phone first, unless your rules say otherwise. The check reads button labels and can miss some, so watch important tasks.",
    "It is distributed outside Google Play, so Android may warn you while installing. Keep Play Protect on."
)

internal val newAddress = listOf(
    "You press Stop and then Start.",
    "The app is killed: swiped away on some phones, force stopped, or closed by the battery saver or low memory.",
    "The phone restarts, switches off or the battery dies. The session does not start by itself.",
    "Phone Use is updated or reinstalled. Reinstalling or clearing data also removes your password.",
    "The tunnel program stops or Cloudflare drops the tunnel. The app retries and gets a new address."
)

internal val sameAddress = listOf(
    "Internet lost, or switching between Wi-Fi and mobile data: the tunnel reconnects by itself. Nothing works until it does. If Test still fails with internet back, press Stop, Start and add a new connector.",
    "Screen off or phone locked: the session goes on, unless the battery saver closes it.",
    "Pause, or Android switching screen control off: resume, or switch it on again."
)

internal val newConnector = listOf(
    "Open Phone Use. If it shows Stopped, tap Start session.",
    "On Connect, wait for the address and copy it.",
    "In your AI app, delete the old Phone Use connector.",
    "Add a new one with the new address and type your password.",
    "Tap Test, then ask your AI what is on the screen."
)

internal val capabilities = listOf(
    "Lock" to "lock the screen, ask you to unlock, then resume",
    "Notifications, sound, brightness" to "only after you grant each one",
    "Screen" to "read it, screenshot, tap, swipe, type, system keys",
    "Apps" to "list, open, open links and settings pages",
    "Task memory" to "keeps the goal and the steps done, and reports what was only partly done",
    "Second screen" to "work on a virtual display while you use the phone (paired Wireless debugging)",
    "Wireless debugging" to "fixed file and app queries Android hides from apps",
    "Files (full control)" to "list, search, read, write, move, copy, delete, open",
    "Install (full control)" to "install or uninstall an app through Android's own screens",
    "Linux (full control)" to "run commands, add programs, run scripts that drive the phone",
    "Report" to "tells you the task ended"
)

@Composable
internal fun Bullets(items: List<String>) = items.forEach { Note("•  ${tr(it)}") }

/** Shown once, before anything else, and skippable. [done] takes the page to open next. */
@Composable
internal fun Intro(resumes: Int, done: (String) -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    Page(listOf("Phone Use", "What works well", "What to allow", "Set up", "Ready")[page]) {
        when (page) {
            0 -> Panel {
                Note("Phone Use lets an AI app, such as Gemini on the web, operate this phone when you ask it to.")
                Note("It is not a chatbot and has no AI of its own. It gives your AI client a set of actions, over a standard called MCP, within what you allow.")
                Note("It is not hidden remote control: a session is always visible and stops when you say.")
            }
            1 -> {
                Panel("Real limitations") { Bullets(limits) }
                Panel("What works well") { Bullets(good) }
            }
            2 -> {
                Note("Only screen control is required. Allow the recommended ones now or later from Home.")
                PermissionList(resumes) { done("adb") }
            }
            3 -> Panel {
                Note("1.  Set a connection password.")
                Note("2.  Turn on screen control in Accessibility settings. The app shows how, including the \"restricted settings\" step.")
                Note("3.  Allow notifications, so you hear when a task is done.")
                Note("4.  Start a session and copy the address.")
                Note("5.  Add it as a custom connector in your AI app, then type the password.")
            }
            else -> Panel { Note("The Home screen walks through each step. You can read all of this again in Settings, Help and guides.") }
        }
        Primary(if (page == 4) "Start setup" else "Next") { if (page == 4) done("home") else page++ }
        if (page < 4) TextButton({ done("home") }, Modifier.fillMaxWidth()) { Text(tr("Skip")) }
    }
}
