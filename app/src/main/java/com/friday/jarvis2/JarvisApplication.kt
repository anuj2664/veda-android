package com.friday.jarvis2

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class JarvisApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return

            val coreChannel = NotificationChannel(
                CHANNEL_CORE_SERVICE,
                "Jarvis 2.0 Core Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Jarvis 2.0 active for voice wake word and device automation."
                setShowBadge(false)
            }

            val callChannel = NotificationChannel(
                CHANNEL_CALL_SUMMARY,
                "Jarvis Call Summaries",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts you with AI summaries after auto-answered calls."
            }

            manager.createNotificationChannel(coreChannel)
            manager.createNotificationChannel(callChannel)
        }
    }

    companion object {
        const val CHANNEL_CORE_SERVICE = "jarvis_core_channel"
        const val CHANNEL_CALL_SUMMARY = "jarvis_call_summary_channel"
    }
}
