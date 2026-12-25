package dev.carlospeter.phoneuse.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.carlospeter.phoneuse.R
import dev.carlospeter.phoneuse.tr

/** One step: what to do, and a picture of it when there is one. */
private class Step(val text: String, val picture: Int? = null)

private class Tutorial(val id: String, val title: String, val about: String, val steps: List<Step>)

private val tutorials get() = listOf(
    Tutorial("start", "First setup", "Password, screen control, first session", listOf(
        Step("On Home, set a connection password of 8 characters or more. The eye shows what you typed."),
        Step("Tap Open Accessibility settings and choose Phone Use. It may be under \"Downloaded apps\" or \"Installed apps\".", R.drawable.tut_accessibility),
        Step("Switch it on.", R.drawable.tut_switch),
        Step("Read Android's warning and allow it. If the switch is greyed out: App info, ⋮, Allow restricted settings, then try again.", R.drawable.tut_confirm),
        Step("Allow notifications, then tap Start session.", R.drawable.tut_home)
    )),
    Tutorial("claude", "Connect Claude", "Website or phone app, free plan too", listOf(
        Step("Start a session, open Connect and wait until Test passes.", R.drawable.tut_connect),
        Step("Tap Open Claude. Your address is copied and the Connectors page opens."),
        Step("Tap \"Add custom connector\" (it may be under \"+\"). Name it Phone Use and paste the address ending in /mcp as the MCP server URL."),
        Step("Choose: Authentication \"Sign in now\", OAuth client \"Register automatically\". Do not choose \"Claude's published identity\" or \"No sign-in\". If you see one screen with \"Advanced settings\", leave those empty. Leave Transport as it is. Tap Add."),
        Step("On the Phone Use page, type your connection password and tap Allow.", R.drawable.tut_password),
        Step("In a chat, turn Phone Use on under Connectors and ask: \"What is on my phone screen?\" When Claude asks to use the tool, you can allow it always."),
        Step("You can add it on claude.ai or inside the Claude phone app (adding from the phone is in beta). ChatGPT and Gemini must be added on their websites."),
        Step("On Team or Enterprise, an Owner adds the connector first.")
    )),
    Tutorial("gemini", "Connect Gemini", "US accounts only for now", listOf(
        Step("Add it on the website, not in the Gemini app. Google's rules: age 18+, in the US, a personal Google account, History on, English. Work and school accounts cannot add custom apps."),
        Step("Start a session, open Connect and wait until Test passes.", R.drawable.tut_connect),
        Step("Tap Open Gemini. Your address is copied and Connected Apps opens. If you do not see it: Settings, Personal Intelligence, Connected Apps."),
        Step("Under Custom apps choose Add a custom app, paste the address ending in /mcp and tap Next. Choose nothing else: do not open \"Show more\" or type a client ID or secret. On a phone you may need \"Desktop site\"."),
        Step("On the Phone Use page, type your connection password and tap Allow.", R.drawable.tut_password),
        Step("In a new chat ask: \"Use Phone Use to tell me what is on my screen.\"")
    )),
    Tutorial("chatgpt", "Connect ChatGPT", "Set up on the website", listOf(
        Step("Add it on chatgpt.com in a browser, not in the ChatGPT app. It may work on a free account. OpenAI's own pages list paid plans, so some accounts may not have it, or may only read."),
        Step("If you do not see \"Add custom MCP server\" in the next steps, turn on Developer mode: Settings, Security and sign-in."),
        Step("Start a session, open Connect and wait until Test passes.", R.drawable.tut_connect),
        Step("Tap Open ChatGPT. Your address is copied and Plugins opens."),
        Step("Tap \"+\", then \"Add custom MCP server\". Give it the name Phone Use and paste the address ending in /mcp as the Server URL."),
        Step("Authentication: choose OAuth, not \"No authentication\". Leave client ID and secret empty; if asked how to register, choose Dynamic Client Registration (DCR). Accept the risk notice, then \"Create as a plugin\"."),
        Step("Type your connection password on the Phone Use page and tap Allow.", R.drawable.tut_password),
        Step("Install the plugin, then use it in a chat. ChatGPT asks you to confirm actions; you can remember the answer for that chat.")
    )),
    Tutorial("composio", "ChatGPT through Composio", "Change the address without touching ChatGPT", listOf(
        Step("ChatGPT keeps a deleted custom server's name, so a new address is awkward there. With Composio in between, ChatGPT is connected once and only Composio changes. This route is new: we have not tested it with Phone Use."),
        Step("Composio is another company's service. While linked, it sees what passes between ChatGPT and your phone, including screen contents. Use it only if you accept that."),
        Step("In ChatGPT on the web add a custom MCP server with the address https://connect.composio.dev/mcp, choose OAuth and sign in to Composio. You do this once."),
        Step("Start a session in Phone Use and copy your address."),
        Step("On composio.dev open your dashboard, go to Apps, choose \"Add Custom MCP\", paste the address ending in /mcp, then type your Phone Use password when asked."),
        Step("When your address changes, remove the old server in Composio and add the new one. ChatGPT stays as it is."),
        Step("Ask ChatGPT what is on your screen. Pictures from screenshots may not arrive through Composio; if so, ask it to read the screen instead.")
    )),
    Tutorial("wireless", "Wireless debugging", "A second screen for the AI", listOf(
        Step("Open About phone and tap \"Build number\" seven times, until Android says you are a developer. On Samsung it is under Software information; other phones may name it a little differently."),
        Step("Connect to Wi-Fi. Open Developer options (often under System), switch on \"Wireless debugging\" and allow it for this network."),
        Step("In Phone Use tap Start pairing."),
        Step("In Wireless debugging tap \"Pair device with pairing code\". The \"IP address & port\" line on the main page is not for pairing.", R.drawable.tut_wireless),
        Step("Leave that box open, pull down the notifications, tap Enter code on Phone Use and type the six digits. You do not type any address or port."),
        Step("Back in Phone Use tap Test connection, then switch on Let the AI use it."),
        Step("After a restart or a Wi-Fi change (on some phones after a while) Android switches Wireless debugging off. Switch it on again when you want the virtual screen. You do not pair again.")
    )),
    Tutorial("address", "When the connector stops working", "New connector or same one?",
        listOf(Step(tr("You need a new connector when:") + "\n\n" + newAddress.joinToString("\n\n") { "•  ${tr(it)}" }),
            Step(tr("You keep the same connector when:") + "\n\n" + sameAddress.joinToString("\n\n") { "•  ${tr(it)}" })) +
        newConnector.map { Step(it) }
    ),
    Tutorial("approve", "Allow, Ask or Never", "You stay in charge", listOf(
        Step("Before sending, paying, deleting, installing and the like, a card appears. No answer in 15 seconds means no.", R.drawable.tut_approval),
        Step("Allow once: only this time. Always allow: do not ask again for that kind of action. Deny: stop this one. Never allow: refuse that kind of action from now on."),
        Step("Change your mind in Settings, Approvals: pick Allow, Ask or Never next to any item.", R.drawable.tut_settings),
        Step("The check reads button labels, so it can miss some, and commands in Linux are not asked about. Watch important tasks.")
    )),
    Tutorial("full", "Files, apps and Linux", "Full control, only if you want it", listOf(
        Step("In Settings, AI and screen, switch on Full control."),
        Step("In Settings, Permissions, allow All files.", R.drawable.tut_files),
        Step("Ask things like \"Sort my Download folder by file type\" or \"Find the biggest files on my phone\"."),
        Step("The AI also has its own Alpine Linux that sees your files at /sdcard: \"Use Linux to zip my DCIM folder\"."),
        Step("Keep a backup of anything you cannot lose.")
    )),
    Tutorial("notify", "Notifications, sound and brightness", "Extra permissions", listOf(
        Step("In Settings, Permissions, allow Notification access so the AI can read and answer notifications.", R.drawable.tut_notifications),
        Step("Allow Change brightness if you want the AI to set it. Volume needs nothing."),
        Step("Ask: \"Read my new notifications and tell me what matters.\" One-time codes are hidden.")
    )),
    Tutorial("lock", "Locked phone", "Unlock yourself, then it continues", listOf(
        Step("If the AI needs the screen while the phone is locked, you get an \"Unlock your phone\" notification."),
        Step("Unlock as usual. Phone Use never sees or types your PIN. Then the held action runs."),
        Step("Try it in Settings, Lock recovery.", R.drawable.tut_lock)
    )),
    Tutorial("help", "When something fails", "Quick fixes", listOf(
        Step("Connector stopped working: after a new session the address changes. Delete the old connector and add the new one."),
        Step("\"Screen control is off\": Android switched Accessibility off. Turn it on again."),
        Step("Session stops by itself: set Phone Use to unrestricted battery use."),
        Step("To see what happened, open Activity and Diagnostics.", R.drawable.tut_activity),
        Step("Updates: Settings, Updates. Releases are on github.com/CarlosPeterDev/phone-use.")
    ))
)

internal fun tutorialTitle(id: String) = tutorials.firstOrNull { it.id == id }?.title?.substringAfter(". ") ?: id

@Composable
internal fun TutorialScreen(id: String, go: (String) -> Unit) {
    val context = LocalContext.current
    val t = tutorials.firstOrNull { it.id == id } ?: tutorials.first()
    Page(t.title.substringAfter(". ")) {
        t.steps.forEachIndexed { i, step ->
            Panel(tr("Step %d", i + 1)) {
                Text(tr(step.text))
                step.picture?.let {
                    Image(painterResource(it), null, Modifier.fillMaxWidth().heightIn(max = 440.dp), contentScale = ContentScale.Fit)
                }
            }
        }
        if (t.id == "chatgpt") Secondary("ChatGPT through Composio") { go("guide:composio") }
        if (t.id == "composio") {
            Buttons(
                "Copy Composio address" to { context.copy("Composio", "https://connect.composio.dev/mcp") },
                "Open Composio" to { context.browse("https://composio.dev") }
            )
        }
        if (t.id == "wireless") Primary("Set up Wireless debugging") { go("adb") }
        assistants.firstOrNull { it.id == t.id }?.let { ai -> Primary(tr("Open %s", ai.name)) { context.browse(ai.page) } }
        Note("Pictures are from an Android 14 test device. Your phone may look a little different.")
        Secondary("All guides") { go("help") }
    }
}
