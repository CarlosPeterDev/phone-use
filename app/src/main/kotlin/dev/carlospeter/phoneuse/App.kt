package dev.carlospeter.phoneuse

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import dev.carlospeter.phoneuse.core.LockGate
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
    /** Work waiting for the owner to unlock the phone. */
    lateinit var gate: LockGate
        private set
    val tasks = MutableStateFlow<List<dev.carlospeter.phoneuse.core.Task>>(emptyList())
    private lateinit var announcer: Announcer
    /** Shell commands, kept apart from the request that started them. */
    lateinit var jobs: dev.carlospeter.phoneuse.core.Jobs
        private set
    /** The second screen, shared by the AI's actions and the screen that shows it. */
    val virtual by lazy { VirtualScreen(this) }

    override fun onCreate() {
        super.onCreate()
        instance = this
        config = Config(this)
        jobs = dev.carlospeter.phoneuse.core.Jobs(saved = config.jobHistory, save = { config.jobHistory = it })
        Ui.load(this)
        channels()
        announcer = Announcer(this)
        val restored = TaskTracker.decode(config.taskHistory)
            // A task cut off by process death never gets a result of its own.
            .map { if (it.status == null) it.copy(status = "stopped", ended = it.started) else it }
        tasks.value = restored
        gate = LockGate({ Lock.locked(this) }, { Lock.tellOwner(this, it) })
        tracker = TaskTracker(
            idleSeconds = { config.idleSeconds },
            announce = announcer::announce,
            changed = { tasks.value = it; config.taskHistory = TaskTracker.encode(it) },
            restored = restored,
            holding = { gate.pending().isNotEmpty() }
        )
        oauth = OAuth(object : Store {
            override fun load() = config.oauthState
            override fun save(text: String) { config.oauthState = text }
        }, { config.passwordHash }, log = config::log)
        Updater.schedule(this, config.checkUpdates)
        // Some phones switch Wireless debugging off again when nothing connects, so this does not wait for a session.
        dev.carlospeter.phoneuse.adb.AdbLink.keep(this)
        // Once each time the app comes to the front, whether it was just opened or had stayed in the background.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (config.checkUpdates) UpdateCheck.run(this@App)
            }
        })
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // The phone's language may have changed while Phone Use follows it.
        Ui.load(this)
    }

    /** Speaks the finished message now, and says why nothing would be heard. */
    fun testSpeech(): String = announcer.test()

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
