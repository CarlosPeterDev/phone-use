package dev.carlospeter.phoneuse

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import android.util.Base64
import dev.carlospeter.phoneuse.adb.AdbLink
import dev.carlospeter.phoneuse.core.Decision
import dev.carlospeter.phoneuse.core.Secrets
import dev.carlospeter.phoneuse.core.Update
import dev.carlospeter.phoneuse.core.Version
import kotlin.concurrent.thread

class TestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val config = (context.applicationContext as App).config
        intent.getStringExtra("password")?.let { config.passwordHash = Secrets.hashPassword(it) }
        if (intent.hasExtra("onboarded")) config.introSeen = intent.getStringExtra("onboarded") == "yes"
        when (intent.getStringExtra("session")) {
            "start" -> BridgeService.start(context)
            "stop" -> BridgeService.stop(context)
        }
        if (intent.hasExtra("full")) config.fullControl = intent.getStringExtra("full") == "yes"
        if (intent.hasExtra("ask")) config.askFirst = intent.getStringExtra("ask") == "yes"
        if (intent.hasExtra("locktest")) LockRecovery.start(context)
        if (intent.hasExtra("adb")) config.adbAccess = intent.getStringExtra("adb") == "yes"
        if (intent.hasExtra("shell")) config.adbShell = intent.getStringExtra("shell") == "yes"
        // Stands in for pairing on the emulator: the test runs this command as shell, as the paired connection would.
        if (intent.hasExtra("helper")) Log.i("PhoneUseTest", "helper=${AdbLink.expectHelper(context)}")
        // The id may hold ':' itself, so the decision is what follows the last one.
        intent.getStringExtra("rule")?.let { rule ->
            val id = rule.substringBeforeLast(':')
            config.setRule(id, id, Decision.entries.firstOrNull { it.name == rule.substringAfterLast(':') })
        }
        // The real pairing and connection, against the emulator's own Wireless debugging.
        intent.getStringExtra("pair")?.let { code ->
            val port = intent.getIntExtra("pairport", 0).takeIf { it > 0 }
            AdbLink.pair(context, code, port) { Log.i("PhoneUseTest", "paired=$it") }
        }
        if (intent.hasExtra("adbtest")) AdbLink.test(context) { result ->
            Log.i("PhoneUseTest", "adbtest=$result")
            thread { Log.i("PhoneUseTest", "adbshell=" + runCatching { AdbLink.shell(context, "id -u") }.getOrElse { it.message }) }
        }
        if (intent.hasExtra("scan")) thread { Log.i("PhoneUseTest", "scan=" + AdbLink.openPorts().joinToString(",")) }
        if (intent.hasExtra("connect")) AdbLink.connect(context) {
            Log.i("PhoneUseTest", "connect=" + if (it != null) "helper running" else "${AdbLink.problem?.message} ${AdbLink.detail}")
        }
        intent.getStringExtra("release")?.let { encoded ->
            val body = String(Base64.decode(encoded, Base64.DEFAULT))
            UpdateCheck.show(Update(Version(99, 0, 0), "v99.0.0", body, "", 12_000_000, "", "2027-01-02T03:04:05Z"))
        }
        if (intent.hasExtra("screenshots")) config.screenshots = true
        intent.getStringExtra("choice")?.let { config.screenChoice = it }
        intent.getStringExtra("theme")?.let { config.theme = it; Ui.load(context) }
        intent.getStringExtra("language")?.let { config.language = it; Ui.load(context) }
        if (intent.hasExtra("float")) Log.i("PhoneUseTest", "float=" + (ScreenService.running.value?.floatingBounds()?.joinToString(",") ?: "none"))
        val s = BridgeService.state.value
        Log.i("PhoneUseTest", "status=running:${s.running} port:${s.port} url:${s.url} token:${config.token} a11y:${ScreenService.running.value != null} reached:${s.reachableAt > 0}")
        Log.i("PhoneUseTest", "locktest=${LockRecovery.state.value.step}")
    }
}
