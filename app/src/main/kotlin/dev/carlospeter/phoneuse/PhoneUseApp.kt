package dev.carlospeter.phoneuse

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager

class PhoneUseApp : Application() {
    lateinit var settings: Settings
        private set
    lateinit var tasks: TaskController
        private set

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            NotificationChannel(CHANNEL_TASK, "Running task", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CHANNEL_ATTENTION, "Approvals and results", NotificationManager.IMPORTANCE_HIGH)
        ))
        settings = Settings(this)
        tasks = TaskController(this, settings)
        UpdateWorker.schedule(this, settings.ui.value.checkUpdates)
    }

    companion object {
        const val CHANNEL_TASK = "task"
        const val CHANNEL_ATTENTION = "attention"
    }
}
