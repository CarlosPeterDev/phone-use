package dev.carlospeter.phoneuse

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import dev.carlospeter.phoneuse.core.OAuth
import dev.carlospeter.phoneuse.core.Store
import dev.carlospeter.phoneuse.core.TaskTracker
import kotlinx.coroutines.flow.MutableStateFlow

class App : Application() {
    lateinit var config: Config
        private set
    lateinit var tracker: TaskTracker
        private set
    lateinit var oauth: OAuth
        private set
    val tasks = MutableStateFlow<List<dev.carlospeter.phoneuse.core.Task>>(emptyList())
    private lateinit var announcer: Announcer

    override fun onCreate() {
        super.onCreate()
        instance = this
        config = Config(this)
        channels()
        announcer = Announcer(this)
        val restored = TaskTracker.decode(config.taskHistory)
            // A task cut off by process death never gets a result of its own.
            .map { if (it.status == null) it.copy(status = "stopped", ended = it.started) else it }
        tasks.value = restored
        tracker = TaskTracker(
            idleSeconds = { config.idleSeconds },
            announce = announcer::announce,
            changed = { tasks.value = it; config.taskHistory = TaskTracker.encode(it) },
            restored = restored
        )
        oauth = OAuth(object : Store {
            override fun load() = config.oauthState
            override fun save(text: String) { config.oauthState = text }
        }, { config.passwordHash }, log = config::log)
        Updater.schedule(this, config.checkUpdates)
    }

    private fun channels() {
        val manager = getSystemService(NotificationManager::class.java)
        fun channel(id: String, name: String, importance: Int, sound: Boolean = true) =
            NotificationChannel(id, name, importance).apply { if (!sound) setSound(null, null) }
        manager.createNotificationChannels(listOf(
            channel(SESSION, "Running session", NotificationManager.IMPORTANCE_LOW),
            channel(DONE_SOUND, "Task finished (with sound)", NotificationManager.IMPORTANCE_HIGH),
            channel(DONE_QUIET, "Task finished (quiet)", NotificationManager.IMPORTANCE_DEFAULT, sound = false),
            channel(ALERTS, "Address changes, problems and updates", NotificationManager.IMPORTANCE_HIGH)
        ))
    }

    companion object {
        const val SESSION = "session"
        const val DONE_SOUND = "done_sound"
        const val DONE_QUIET = "done_quiet"
        const val ALERTS = "alerts"
        lateinit var instance: App
            private set
    }
}
