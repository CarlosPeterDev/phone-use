package dev.carlospeter.phoneuse

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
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
            "partial" -> "Task partly finished"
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

    fun test(): String {
        speak("Task finished")
        val manager = context.getSystemService(NotificationManager::class.java)
        return when {
            context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC) == 0 ->
                "Media volume is at zero, so nothing can be heard. Turn it up."
            manager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL ->
                "Do Not Disturb is on: real tasks stay silent."
            else -> "Speaking. If you hear nothing, install or enable a text-to-speech engine in Android settings."
        }
    }

    private var ready = false
    private var waiting = ""

    @Synchronized
    private fun speak(text: String) {
        waiting = text
        val engine = speech
        if (engine != null) {
            // While the engine is still starting, its start speaks the newest text.
            if (ready && engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "done") == TextToSpeech.ERROR) {
                // The engine can be killed while the app sits in the background.
                engine.shutdown()
                speech = null
                ready = false
                speak(text)
            }
            return
        }
        speech = TextToSpeech(context.applicationContext) { status -> started(status) }
    }

    @Synchronized
    private fun started(status: Int) {
        val engine = speech
        if (status != TextToSpeech.SUCCESS || engine == null) {
            (context.applicationContext as App).config.log("No text-to-speech engine answered")
            speech = null
            return
        }
        ready = true
        // Without English voice data the engine stays silent, so fall back to its own language.
        if (engine.setLanguage(Locale.US) < TextToSpeech.LANG_AVAILABLE) engine.setLanguage(Locale.getDefault())
        engine.speak(waiting, TextToSpeech.QUEUE_FLUSH, null, "done")
    }
}

fun openApp(context: Context, screen: String): PendingIntent = PendingIntent.getActivity(
    context, screen.hashCode(),
    Intent(context, MainActivity::class.java).putExtra("screen", screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
)
