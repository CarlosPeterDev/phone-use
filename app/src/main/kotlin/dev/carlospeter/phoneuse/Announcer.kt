package dev.carlospeter.phoneuse

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import dev.carlospeter.phoneuse.core.Task
import java.util.Locale

/** Tells the owner that a task ended. Only the state is shown or spoken, never anything the AI wrote. */
class Announcer(private val context: Context) {
    private var speech: TextToSpeech? = null

    fun announce(task: Task) {
        val config = (context.applicationContext as App).config
        val title = when (task.status) {
            "completed", "finished" -> "Task finished"
            "failed" -> "Task failed"
            "blocked" -> "Task blocked"
            else -> return
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        config.log("$title (${if (task.reported) "reported by the client" else "no more calls"})")
        manager.notify(
            2, Notification.Builder(context, if (config.sound) App.DONE_SOUND else App.DONE_QUIET)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText("${task.calls.size} actions. Tap to review what was done.")
                .setContentIntent(openApp(context, "activity"))
                .setAutoCancel(true).build()
        )
        // Speech is not covered by Do Not Disturb on its own, so it is checked here. It plays at media volume.
        if (config.speech && manager.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) speak(title)
    }

    @Synchronized
    private fun speak(text: String) {
        val ready = speech
        if (ready != null) {
            ready.speak(text, TextToSpeech.QUEUE_FLUSH, null, "done")
            return
        }
        speech = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                speech?.language = Locale.US
                speech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "done")
            } else {
                speech = null
            }
        }
    }
}

fun openApp(context: Context, screen: String): PendingIntent = PendingIntent.getActivity(
    context, screen.hashCode(),
    Intent(context, MainActivity::class.java).putExtra("screen", screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
)
