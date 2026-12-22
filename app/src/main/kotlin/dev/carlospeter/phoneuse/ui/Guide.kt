package dev.carlospeter.phoneuse.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val good = listOf(
    "An AI client you already use can read your screen and tap, type, swipe and open apps.",
    "With full control it can also manage your files and use a Linux system.",
    "Free: no domain, account or computer needed. No Termux.",
    "You see when a session runs, can stop it at once, and get a sound when a task finishes."
)

private val limits = listOf(
    "The address is not permanent. It changes when the session stops, the app is killed or the phone restarts. You then delete the old connector in your AI app and add a new one. This is expected, not a bug.",
    "The free Cloudflare tunnel has no uptime guarantee, and some work or public networks block it.",
    "It needs Android's Accessibility service and a visible, ongoing session.",
    "It cannot run forever: Android or your phone's battery manager can stop it.",
    "Screenshots must be allowed again for every session, unless full control is on.",
    "Each AI app has its own rules: Claude allows one custom connector even on the free plan, ChatGPT may not offer custom servers on every free account, Gemini is limited to the US. ChatGPT and Gemini are added on their websites.",
    "Without root it cannot reach other apps' private data or change protected system parts.",
    "Actions such as send, pay, delete or install ask you on the phone first, unless you chose Always allow. The check reads button labels and can miss some, so watch important tasks.",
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
    "Internet lost, or switching between Wi-Fi and mobile data: the tunnel reconnects by itself. Nothing works until it does. If Test connection still fails with internet back, press Stop, Start and add a new connector.",
    "Screen off or phone locked: the session goes on, unless the battery saver closes it.",
    "Pause, or Android switching screen control off: resume, or switch it on again."
)

internal val newConnector = listOf(
    "Open Phone Use. If it shows Stopped, tap Start session.",
    "On Connect, wait for the address and copy it.",
    "In your AI app, delete the old Phone Use connector.",
    "Add a new one with the new address and type your password.",
    "Run Test connection, then ask your AI what is on the screen."
)

private val tools = listOf(
    "Lock" to "lock the screen, ask you to unlock, then resume",
    "Notifications, sound, brightness" to "only after you grant each one",
    "Screen" to "read it, screenshot, tap, swipe, type, system keys",
    "Apps" to "list, open, open links and settings pages",
    "Files (full control)" to "list, search, read, write, move, copy, delete, open",
    "Install (full control)" to "install or uninstall an app through Android's own screens",
    "Linux (full control)" to "run commands, add programs, run scripts that drive the phone",
    "Report" to "tells you the task ended"
)

@Composable
private fun Bullets(items: List<String>) = items.forEach { Note("•  $it") }

/** Shown once, before anything else, and skippable. */
@Composable
internal fun Intro(done: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    Page(listOf("Phone Use", "What works well", "Set up", "Ready")[page]) {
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
            2 -> Panel {
                Note("1.  Set a connection password.")
                Note("2.  Turn on screen control in Accessibility settings. The app shows how, including the \"restricted settings\" step.")
                Note("3.  Allow notifications, so you hear when a task is done.")
                Note("4.  Start a session and copy the address.")
                Note("5.  Add it as a custom connector in your AI app, then type the password.")
            }
            else -> Panel { Note("The Home screen walks through each step. You can read all of this again under Settings, Help.") }
        }
        Primary(if (page == 3) "Start setup" else "Next") { if (page == 3) done() else page++ }
        if (page < 3) TextButton(done, Modifier.fillMaxWidth()) { Text("Skip") }
    }
}

@Composable
internal fun Help(toConnect: () -> Unit) = Page("Help") {
    Panel("You need a new connector when") { Bullets(newAddress) }
    Panel("You keep the same connector when") { Bullets(sameAddress) }
    Panel("Add the new connector") {
        newConnector.forEachIndexed { i, step -> Note("${i + 1}.  $step") }
        Primary("Open Connect") { toConnect() }
    }
    Panel("Real limitations") { Bullets(limits) }
    Panel("What works well") { Bullets(good) }
    Panel("What the one \"phone\" tool can do") { tools.forEach { Note("${it.first} — ${it.second}") } }
    Panel("Installing safely") {
        Note("Download only from github.com/CarlosPeterDev/phone-use releases and compare the SHA-256 in SHA256SUMS.txt. Never turn off Play Protect. If it flags the app, report it in the repository's issues.")
    }
}
