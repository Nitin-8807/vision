package com.vision.ai.control

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.vision.ai.core.NotificationEntry
import com.vision.ai.core.VisionPrefs
import com.vision.ai.core.VisionStateHub
import java.util.concurrent.ConcurrentHashMap

/**
 * Reads incoming notifications in real time, keeps a rolling buffer in VisionStateHub,
 * notifies ProactiveTriggerEngine of urgent messages, and supports inline replies.
 */
class VisionNotificationService : NotificationListenerService() {

    companion object {
        @Volatile
        var instance: VisionNotificationService? = null

        private val replyActions = ConcurrentHashMap<String, Pair<PendingIntent, RemoteInput>>()
        private val URGENT_REGEX = Regex("(?i)\\b(urgent|emergency|call me|asap|mom|dad|otp|hospital|important)\\b")
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        instance = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        sbn ?: return
        if (sbn.packageName == packageName || sbn.packageName == "android") return

        val extras = sbn.notification.extras
        val title = extras.getString(Notification.EXTRA_TITLE)?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return

        val appName = try {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(sbn.packageName, 0)
            ).toString()
        } catch (_: Exception) {
            sbn.packageName.substringAfterLast('.')
        }

        // Capture RemoteInput inline reply action if available
        var canReply = false
        val actions = sbn.notification.actions
        if (actions != null) {
            for (action in actions) {
                val remoteInputs = action.remoteInputs ?: continue
                val ri = remoteInputs.firstOrNull { it.allowFreeFormInput }
                if (ri != null && action.actionIntent != null) {
                    replyActions[sbn.key] = action.actionIntent to ri
                    canReply = true
                    break
                }
            }
        }

        val entry = NotificationEntry(
            id = sbn.id.toString(),
            key = sbn.key,
            packageName = sbn.packageName,
            appName = appName,
            title = title,
            text = text,
            timestamp = sbn.postTime,
            canReply = canReply
        )
        VisionStateHub.pushNotification(entry)

        if (VisionPrefs.isProactiveNotifEnabled(this) &&
            (URGENT_REGEX.containsMatchIn(title) || URGENT_REGEX.containsMatchIn(text))
        ) {
            VisionStateHub.pushProactiveAlert("Urgent notification from $appName: $title")
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        sbn ?: return
        replyActions.remove(sbn.key)
        VisionStateHub.removeNotificationByKey(sbn.key)
    }

    fun getSummaryText(limit: Int = 6): String {
        val list = VisionStateHub.notifications.value
        if (list.isEmpty()) return "Koi unread notification buffer mein nahi hai."
        return list.take(limit).joinToString("\n") {
            val replyTag = if (it.canReply) " [replyable]" else ""
            "• ${it.appName} — ${it.title}: ${it.text}$replyTag"
        }
    }

    fun replyToNotification(queryOrSender: String, replyMessage: String): Pair<Boolean, String> {
        val q = queryOrSender.trim()
        val list = VisionStateHub.notifications.value
        val target = list.firstOrNull {
            it.canReply && (it.title.contains(q, ignoreCase = true) ||
                it.appName.contains(q, ignoreCase = true) ||
                it.key == q)
        } ?: list.firstOrNull { it.canReply && q.isEmpty() }

        if (target == null) {
            return false to "No replyable notification found matching '$queryOrSender'."
        }
        val pair = replyActions[target.key] ?: return false to "Inline reply action expired for ${target.title}."

        return try {
            val intent = Intent()
            val bundle = Bundle().apply { putCharSequence(pair.second.resultKey, replyMessage) }
            RemoteInput.addResultsToIntent(arrayOf(pair.second), intent, bundle)
            pair.first.send(this, 0, intent)
            true to "Replied to ${target.title} (${target.appName}): $replyMessage"
        } catch (e: Exception) {
            false to "Inline reply failed: ${e.message}"
        }
    }
}
