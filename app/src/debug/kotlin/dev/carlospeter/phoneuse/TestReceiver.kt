package dev.carlospeter.phoneuse

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Debug builds only. */
class TestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val tasks = (context.applicationContext as PhoneUseApp).tasks
        intent.getStringExtra("request")?.let { Log.i("PhoneUseTest", "started=${tasks.start(it)}") }
        if (intent.hasExtra("engineprobe")) Thread {
            // Proves the on-device engine's native library loads on this CPU: a missing model must fail cleanly, not with a link error.
            val result = try {
                com.google.ai.edge.litertlm.Engine(com.google.ai.edge.litertlm.EngineConfig(modelPath = "/nonexistent.litertlm", backend = com.google.ai.edge.litertlm.Backend.CPU())).initialize()
                "initialized (unexpected)"
            } catch (t: Throwable) { t.javaClass.simpleName }
            Log.i("PhoneUseTest", "engineprobe=$result")
        }.start()
        if (intent.hasExtra("approve")) tasks.decide(intent.getBooleanExtra("approve", false))
        if (intent.hasExtra("status")) Log.i("PhoneUseTest", "status=" + tasks.tasks.value.firstOrNull()?.let {
            "${it.status} waiting=${tasks.waiting.value != null} ${it.error} | ${it.steps.joinToString(" / ") { s -> s.text.take(60) }}"
        })
    }
}
