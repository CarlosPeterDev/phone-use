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
        if (intent.hasExtra("approve")) tasks.decide(intent.getBooleanExtra("approve", false))
        if (intent.hasExtra("status")) Log.i("PhoneUseTest", "status=" + tasks.tasks.value.firstOrNull()?.let {
            "${it.status} waiting=${tasks.waiting.value != null} ${it.error} | ${it.steps.joinToString(" / ") { s -> s.text.take(60) }}"
        })
    }
}
