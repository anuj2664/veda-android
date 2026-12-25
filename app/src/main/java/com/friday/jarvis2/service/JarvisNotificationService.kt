package com.friday.jarvis2.service

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap

class JarvisNotificationService : NotificationListenerService() {

    data class ReplyHandle(
        val pendingIntent: PendingIntent,
        val remoteInput: RemoteInput,
        val sender: String,
        val lastMessage: String
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName.orEmpty()
        if (pkg != WHATSAPP_PACKAGE && pkg != WHATSAPP_BUSINESS_PACKAGE) return

        val extras = notification.extras ?: return
        val title = extras.getString(Notification.EXTRA_TITLE).orEmpty().trim()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isEmpty()) return

        notification.actions?.forEach { action ->
            val remoteInput = action.remoteInputs?.firstOrNull() ?: return@forEach
            val pendingIntent = action.actionIntent ?: return@forEach
            activeWhatsAppReplies[title.lowercase()] = ReplyHandle(
                pendingIntent = pendingIntent,
                remoteInput = remoteInput,
                sender = title,
                lastMessage = text
            )
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val title = sbn?.notification?.extras?.getString(Notification.EXTRA_TITLE)?.lowercase() ?: return
        activeWhatsAppReplies.remove(title)
    }

    companion object {
        private const val WHATSAPP_PACKAGE = "com.whatsapp"
        private const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"
        private val activeWhatsAppReplies = ConcurrentHashMap<String, ReplyHandle>()

        fun sendWhatsAppReply(senderName: String, replyMessage: String): Boolean {
            val key = senderName.trim().lowercase()
            val handle = activeWhatsAppReplies[key]
                ?: activeWhatsAppReplies.entries.firstOrNull { it.key.contains(key) }?.value
                ?: return false

            return try {
                val replyIntent = Intent()
                val bundle = Bundle().apply {
                    putCharSequence(handle.remoteInput.resultKey, replyMessage)
                }
                RemoteInput.addResultsToIntent(arrayOf(handle.remoteInput), replyIntent, bundle)
                handle.pendingIntent.send(null, 0, replyIntent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
