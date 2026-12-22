package dev.carlospeter.phoneuse

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager

/** Reads the lock state and asks the owner to unlock. Phone Use never unlocks and never sees a PIN. */
object Lock {
    private const val NOTIFICATION = 6

    fun locked(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !context.getSystemService(PowerManager::class.java).isInteractive

    fun secure(context: Context): Boolean = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    fun tellOwner(context: Context, show: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!show) return manager.cancel(NOTIFICATION)
        val cancel = PendingIntent.getBroadcast(context, 0, Intent(context, CancelHeldWork::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(
            NOTIFICATION, Notification.Builder(context, App.ALERTS).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Unlock your phone to continue")
                .setContentText("Use your normal lock screen. The AI's task is waiting.")
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(Notification.Action.Builder(null, "Cancel task", cancel).build())
                .build()
        )
    }
}

class CancelHeldWork : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as App
        app.gate.cancel()
        app.config.log("The owner cancelled the task that waited for an unlock")
    }
}
