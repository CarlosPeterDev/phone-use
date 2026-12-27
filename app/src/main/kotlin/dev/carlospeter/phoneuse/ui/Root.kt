package dev.carlospeter.phoneuse.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import dev.carlospeter.phoneuse.core.BackStack
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.*
import dev.carlospeter.phoneuse.R
import dev.carlospeter.phoneuse.core.Secrets

private val tabs = listOf("home" to "Home", "activity" to "Activity", "settings" to "Settings")

val TABS = tabs.map { it.first }.toSet()

@Composable
fun Root(pages: List<String>, resumes: Int, go: (String) -> Unit, back: () -> Unit) = PhoneUseTheme {
    val screen = pages.last()
    // Keeps each page's scroll position and open sections for when Back returns to it.
    val kept = rememberSaveableStateHolder()
    val app = App.instance
    var introSeen by remember(resumes, screen) { mutableStateOf(app.config.introSeen) }
    if (!introSeen) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.safeDrawingPadding()) { Intro(resumes) { next ->
                app.config.introSeen = true
                introSeen = true
                go("home")
                if (next != "home") go(next)
            } }
        }
        return@PhoneUseTheme
    }
    BackHandler(pages.size > 1) { back() }
    UpdatePrompt(screen, go)
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    fun icon(id: String) = when (id) {
        "home" -> Icons.Filled.Home
        "activity" -> Icons.Filled.DateRange
        else -> Icons.Filled.Settings
    }
    Scaffold(bottomBar = {
        if (!wide) NavigationBar {
            tabs.forEach { (id, label) ->
                NavigationBarItem(BackStack.tab(pages, TABS) == id, { go(id) }, { Icon(icon(id), null) }, label = { Text(tr(label)) })
            }
        }
    }) { padding ->
        Row(Modifier.padding(padding).fillMaxSize()) {
            if (wide) NavigationRail {
                tabs.forEach { (id, label) ->
                    NavigationRailItem(BackStack.tab(pages, TABS) == id, { go(id) }, { Icon(icon(id), null) }, label = { Text(tr(label)) })
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
            kept.SaveableStateProvider(screen) { when (screen) {
                "connect" -> Connect(resumes, go)
                "activity" -> Activity()
                "settings" -> SettingsScreen(go)
                "ai" -> AiScreen(resumes, go)
                "permissions" -> PermissionsScreen(resumes, go)
                "finish" -> FinishScreen()
                "password" -> PasswordScreen()
                "look" -> LookScreen()
                "help", "tutorials" -> Help(go)
                "updates" -> UpdateCenter(resumes, go)
                "adb" -> WirelessScreen(resumes, go)
                "virtual" -> VirtualViewer(go)
                "rules" -> RulesScreen(go)
                "status" -> StatusScreen(resumes, go)
                "lock" -> LockRecoveryScreen(resumes)
                else -> if (screen.startsWith("guide:")) TutorialScreen(screen.removePrefix("guide:"), go) else Home(resumes, go)
            } }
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

internal fun Context.details() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

@Composable
internal fun PasswordFields(onSaved: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val ok = password.length >= 8
    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text(tr("Password, at least 8 characters")) },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(), singleLine = true,
        trailingIcon = {
            IconButton({ visible = !visible }) {
                Icon(painterResource(if (visible) R.drawable.ic_eye_off else R.drawable.ic_eye), tr(if (visible) "Hide password" else "Show password"))
            }
        })
    Primary("Save password", ok) {
        App.instance.config.passwordHash = Secrets.hashPassword(password)
        password = ""
        onSaved()
    }
}

