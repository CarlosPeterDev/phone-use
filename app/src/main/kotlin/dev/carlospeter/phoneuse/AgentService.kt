package dev.carlospeter.phoneuse

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine

private const val ONGOING = 1
private const val ATTENTION = 2
private const val ACTION_APPROVE = "approve"
private const val ACTION_REJECT = "reject"
private const val ACTION_STOP = "stop"
private const val EXTRA_TASK = "task"

/** Keeps the process alive while a task runs, with a notification to watch, approve and stop it. */
class AgentService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val controller get() = (application as PhoneUseApp).tasks
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        foreground(ongoing("Starting…", null))
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "phoneuse:task")
            .apply { acquire(15 * 60_000L) }
        scope.launch {
            var last: String? = null
            combine(controller.tasks, controller.running, controller.waiting) { tasks, running, waiting ->
                Triple(tasks.firstOrNull { it.id == (running ?: last) }, running, waiting)
            }.collect { (task, running, waiting) ->
                if (running != null) {
                    last = running
                    notifications.notify(ONGOING, ongoing(task?.steps?.lastOrNull()?.text ?: "Working…", running))
                    attention(waiting)
                } else {
                    notifications.cancel(ATTENTION)
                    if (task != null) notifications.notify(ATTENTION, base(PhoneUseApp.CHANNEL_ATTENTION, task.status.label)
                        .setContentText(task.result.ifBlank { task.error }.take(200)).setAutoCancel(true).build())
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val task = intent?.getStringExtra(EXTRA_TASK)
        when (intent?.action) {
            ACTION_APPROVE -> controller.decide(true, task)
            ACTION_REJECT -> controller.decide(false, task)
            ACTION_STOP -> task?.let(controller::stop)
        }
        // Not restarted by Android: an interrupted task is paused and waits for the user.
        return START_NOT_STICKY
    }

    private fun attention(waiting: Waiting?) {
        val builder = when (waiting) {
            is Waiting.Approve -> base(PhoneUseApp.CHANNEL_ATTENTION, "Allow this?")
                .setContentText(waiting.request.title)
                .setStyle(Notification.BigTextStyle().bigText("${waiting.request.title}\n${waiting.request.detail}"))
                .addAction(action("Approve", ACTION_APPROVE, waiting.request.taskId))
                .addAction(action("Reject", ACTION_REJECT, waiting.request.taskId))
            is Waiting.Question -> base(PhoneUseApp.CHANNEL_ATTENTION, "PhoneUse has a question").setContentText(waiting.question)
            null -> return notifications.cancel(ATTENTION)
        }
        notifications.notify(ATTENTION, builder.build())
    }

    private fun base(channel: String, title: String) = Notification.Builder(this, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(title)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))

    private fun action(label: String, action: String, task: String): Notification.Action {
        val intent = Intent(this, AgentService::class.java).setAction(action).putExtra(EXTRA_TASK, task)
        val pending = PendingIntent.getService(this, action.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val builder = Notification.Action.Builder(null, label, pending)
        // On a locked phone, unlock before approving.
        if (Build.VERSION.SDK_INT >= 31 && action == ACTION_APPROVE) builder.setAuthenticationRequired(true)
        return builder.build()
    }

    private fun ongoing(text: String, task: String?) = base(PhoneUseApp.CHANNEL_TASK, "PhoneUse is working")
        .setContentText(text.take(120)).setOngoing(true).setOnlyAlertOnce(true)
        .apply { if (task != null) addAction(action("Stop", ACTION_STOP, task)) }
        .build()

    private fun foreground(n: Notification) {
        if (Build.VERSION.SDK_INT >= 34) startForeground(ONGOING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(ONGOING, n)
    }

    override fun onDestroy() {
        scope.cancel()
        wake?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) { context.startForegroundService(Intent(context, AgentService::class.java)) }
    }
}
