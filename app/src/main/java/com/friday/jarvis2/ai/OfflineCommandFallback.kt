package com.friday.jarvis2.ai

import android.content.Context
import android.content.Intent
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object OfflineCommandFallback {
    fun handleOfflineCommand(context: Context, rawText: String): String? {
        val text = rawText.trim().lowercase()
        return when {
            text.contains("time") || text.contains("samay") -> {
                val now = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
                "Abhi samay $now hua hai."
            }
            text.contains("wifi") -> {
                openPanel(context, Settings.Panel.ACTION_WIFI)
                "Wi-Fi settings panel khol diya hai."
            }
            text.contains("bluetooth") -> {
                openPanel(context, Settings.ACTION_BLUETOOTH_SETTINGS)
                "Bluetooth settings khol diya hai."
            }
            text.contains("sound") || text.contains("volume") -> {
                openPanel(context, Settings.Panel.ACTION_VOLUME)
                "Volume control panel khol diya hai."
            }
            text.contains("dnd") || text.contains("silent") -> {
                openPanel(context, Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)
                "Do Not Disturb settings khol diya hai."
            }
            else -> null
        }
    }

    private fun openPanel(context: Context, action: String) {
        try {
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }
}
