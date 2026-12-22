package dev.carlospeter.phoneuse

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dev.carlospeter.phoneuse.core.Secrets
import kotlinx.coroutines.flow.update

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
        if (intent.hasExtra("screenshots")) BridgeService.state.update { it.copy(screenshots = true) }
        val s = BridgeService.state.value
        Log.i("PhoneUseTest", "status=running:${s.running} port:${s.port} url:${s.url} token:${config.token} a11y:${ScreenService.running.value != null} reached:${s.reachableAt > 0}")
        Log.i("PhoneUseTest", "locktest=${LockRecovery.state.value.step}")
    }
}
