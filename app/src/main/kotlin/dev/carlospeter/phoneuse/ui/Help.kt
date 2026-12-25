package dev.carlospeter.phoneuse.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.carlospeter.phoneuse.ScreenService
import dev.carlospeter.phoneuse.tr

/** A card whose heading opens and closes it. */
@Composable
internal fun Expandable(title: String, open: Boolean, toggle: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = toggle).heightIn(min = 56.dp).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(tr(title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, tr(if (open) "Collapse" else "Expand"))
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

private class Category(val title: String, val content: @Composable ColumnScope.((String) -> Unit) -> Unit)

@Composable
private fun Guides(go: (String) -> Unit, vararg ids: String) = ids.forEach { id ->
    Secondary(tutorialTitle(id)) { go("guide:$id") }
}

@Composable
private fun Answer(question: String, answer: String) {
    Text(tr(question), fontWeight = FontWeight.SemiBold)
    Note(answer)
}

private val categories = listOf(
    Category("Getting Started") { go ->
        Note("Phone Use lets an AI app you already use operate this phone when you ask it to. It has no AI of its own.")
        Guides(go, "start")
        Text(tr("What works well"))
        Bullets(good)
        Text(tr("Real limitations"))
        Bullets(limits)
    },
    Category("Connecting Your AI") { go ->
        Guides(go, "claude", "gemini", "chatgpt", "composio", "address")
        Text(tr("Adding a new connector"))
        newConnector.forEachIndexed { i, step -> Note("${i + 1}.  ${tr(step)}") }
        Primary("Open Connect") { go("connect") }
    },
    Category("Permissions & Full Access") { go ->
        Note("Screen control reads and taps. Everything else (files, apps, Linux, notifications, brightness) is off until you allow it.")
        Guides(go, "full", "notify")
    },
    Category("Virtual Display & Background Tasks") { go ->
        Note("A virtual display is a second screen only Phone Use draws. The AI can work there while you keep using your phone. " +
            "It needs Android 12 or later and paired Wireless debugging.")
        Bullets(listOf(
            "While it is in use a small floating window shows it, even with Phone Use closed. Closing the window does not stop the AI.",
            "Settings, AI and screen chooses whether the AI picks the screen, or uses only one.",
            "An app can be on one screen at a time, so opening it there may move it off your screen.",
            "Some phones move the keyboard or focus while the AI types there, and typing there uses the clipboard.",
            "Banking and protected apps may show a black picture. Links and the Home key work only on your own screen.",
            "Without it, the AI still does files, notifications, volume and Linux work without taking over your screen."
        ))
        Secondary("Watch or control the virtual screen") { go("virtual") }
    },
    Category("Wireless Debugging") { go ->
        Note("Optional. Android's own developer feature, paired once with a six-digit code. It adds the virtual display and lets the AI list folders Android hides from apps.")
        Bullets(listOf(
            "Needs Android 11 or later, Developer options and Wi-Fi.",
            "Android switches Wireless debugging off after a restart or a network change. Switch it on again; pairing is kept.",
            "Anyone holding a paired key has wide control of a phone. Phone Use keeps its key encrypted, offers the AI only fixed commands, and you can delete it with Forget."
        ))
        Guides(go, "wireless")
        Primary("Set up Wireless debugging") { go("adb") }
    },
    Category("Using Phone Use") { go ->
        Note("Keep using your phone while the AI helps. It works with the app in front, and stops a touch aimed at a screen that changed under it.")
        Note("Only one of you can use the same screen at a time. Pause on Home stops the AI at once.")
        Note("For easy, known controls the AI can send several taps and swipes at once, each with its own wait. It stops if another app comes to the front.")
        Note("When the AI says a task is done, the phone notifies and says \"Task finished\", with Phone Use open or closed, while a session is running.")
        Guides(go, "lock")
    },
    Category("AI Capabilities") { _ ->
        Note("Your AI app sees one tool, \"Phone Use\". It picks the action inside it.")
        capabilities.forEach { Answer(it.first, it.second) }
    },
    Category("Approvals & Security") { go ->
        Guides(go, "approve")
        Note("Settings, Approvals sets Allow, Ask or Never for each kind of action.")
        Text(tr("Installing safely"))
        Note("Download only from github.com/CarlosPeterDev/phone-use releases and compare the SHA-256 in SHA256SUMS.txt. Never turn off Play Protect. If it flags the app, report it in the repository's issues.")
    },
    Category("Troubleshooting") { go ->
        Guides(go, "help")
        Text(tr("Check screen control without an AI"))
        fun key(action: Int) { ScreenService.running.value?.performGlobalAction(action) }
        Buttons(
            "Press Home" to { key(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME) },
            "Notifications" to { key(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) },
            "Recent apps" to { key(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS) }
        )
        Text(tr("You need a new connector when"))
        Bullets(newAddress)
        Text(tr("You keep the same connector when"))
        Bullets(sameAddress)
    },
    Category("FAQ") { _ ->
        Answer("Is it free?", "Yes. No account, domain or computer is needed, and the code is open (MIT).")
        Answer("Can it unlock my phone?", "No. It asks you to unlock, and never sees or types your PIN.")
        Answer("Can it read my passwords?", "No. Password fields are not read or typed into.")
        Answer("Does it need root?", "No. Without root it cannot reach other apps' private data.")
        Answer("Why did the address change?", "The free tunnel gives a new one for every session.")
    }
)

@Composable
internal fun Help(go: (String) -> Unit) = Page("Help & Guides") {
    var open by rememberSaveable { mutableStateOf("") }
    categories.forEach { c ->
        Expandable(c.title, open == c.title, { open = if (open == c.title) "" else c.title }) { c.content(this, go) }
    }
}
