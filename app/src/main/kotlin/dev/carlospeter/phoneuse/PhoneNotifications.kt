package dev.carlospeter.phoneuse

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import dev.carlospeter.phoneuse.core.ToolException

/** Reads notifications, only once the owner grants Android's "Notification access". Nothing is stored or logged. */
class PhoneNotifications : NotificationListenerService() {
    override fun onListenerConnected() { running = this }
    override fun onListenerDisconnected() { running = null }

    companion object {
        @Volatile private var running: PhoneNotifications? = null
        private var listed = emptyList<String>()

        fun allowed(context: Context) = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

        private fun service(context: Context): PhoneNotifications {
            if (!allowed(context)) throw ToolException("no_notification_access", "Use action request_access with access=notification_access.")
            return running ?: throw ToolException("no_notification_access", "Android has not connected notification access yet. Ask the owner to switch it off and on.")
        }

        private val code = Regex("(?i)\\b(otp|code|passcode|pin|verification)\\b|رمز|كود")

        /** One-time codes are not handed to a cloud AI. */
        private fun hide(text: String) = if (code.containsMatchIn(text)) text.replace(Regex("\\d[\\d -]{2,9}\\d"), "[code hidden]") else text

        private fun current(context: Context): List<StatusBarNotification> =
            service(context).activeNotifications.orEmpty()
                .filter { it.packageName != context.packageName }
                .sortedByDescending { it.postTime }.take(40)

        @Synchronized
        fun list(context: Context, appName: (String) -> String): String {
            val all = current(context)
            listed = all.map { it.key }
            if (all.isEmpty()) return "No notifications."
            return all.mapIndexed { i, n ->
                val x = n.notification.extras
                val title = x.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                val text = (x.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: x.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
                val buttons = n.notification.actions.orEmpty()
                    .joinToString(", ") { it.title.toString() + if (it.remoteInputs.isNullOrEmpty()) "" else " (reply)" }
                "${i + 1}. ${appName(n.packageName)}: ${hide("$title — $text").replace('\n', ' ').take(300)}" +
                    if (buttons.isEmpty()) "" else " [buttons: $buttons]"
            }.joinToString("\n")
        }

        /** [ask] gets a description, a rule id and its title, and throws if the owner says no. */
        @Synchronized
        fun act(context: Context, id: Int, op: String, button: String, reply: String, ask: (String, String, String) -> Unit, sensitive: (String) -> Boolean): String {
            val key = listed.getOrNull(id - 1) ?: throw ToolException("stale_notification", "Call get_notifications again")
            val n = current(context).firstOrNull { it.key == key } ?: throw ToolException("stale_notification", "That notification is gone")
            when (op) {
                "dismiss" -> service(context).cancelNotification(key)
                "open" -> send(context, n.notification.contentIntent ?: throw ToolException("failed", "It cannot be opened"), null)
                else -> {
                    val action = n.notification.actions.orEmpty().firstOrNull { it.title.toString().equals(button, true) }
                        ?: throw ToolException("not_found", "No button called $button")
                    if (op == "reply") {
                        val input = action.remoteInputs?.firstOrNull() ?: throw ToolException("unsupported", "That button takes no reply")
                        if (reply.isBlank()) throw ToolException("bad_arguments", "Give text to reply with")
                        ask("Send this reply from a notification:\n${reply.take(200)}", "reply", "replying from notifications")
                        val fill = Intent()
                        RemoteInput.addResultsToIntent(action.remoteInputs, fill, Bundle().apply { putCharSequence(input.resultKey, reply) })
                        send(context, action.actionIntent, fill)
                    } else {
                        if (sensitive(button)) ask("Press \"$button\" on a notification", "notification-button", "risky notification buttons")
                        send(context, action.actionIntent, null)
                    }
                }
            }
            return "Done."
        }

        private fun send(context: Context, intent: PendingIntent, fill: Intent?) {
            val options = if (Build.VERSION.SDK_INT >= 34) ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null
            val from = ScreenService.running.value ?: context
            intent.send(from, 0, fill, null, null, null, options)
        }
    }
}
