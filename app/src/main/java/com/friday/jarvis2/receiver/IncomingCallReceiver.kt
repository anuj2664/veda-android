package com.friday.jarvis2.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.friday.jarvis2.data.JarvisPreferences
import com.friday.jarvis2.service.JarvisCallService

class IncomingCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val prefs = JarvisPreferences(context)
        if (!prefs.autoAnswerCallsEnabled) return

        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val incomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER).orEmpty()

        try {
            when (state) {
                TelephonyManager.EXTRA_STATE_RINGING -> {
                    val callIntent = Intent(context, JarvisCallService::class.java).apply {
                        action = JarvisCallService.ACTION_HANDLE_INCOMING
                        putExtra(JarvisCallService.EXTRA_CALLER_NUMBER, incomingNumber.ifBlank { "Unknown" })
                    }
                    ContextCompat.startForegroundService(context, callIntent)
                }
                TelephonyManager.EXTRA_STATE_IDLE -> {
                    val endIntent = Intent(context, JarvisCallService::class.java).apply {
                        action = JarvisCallService.ACTION_END_CALL
                    }
                    context.startService(endIntent)
                }
            }
        } catch (_: Exception) {
        }
    }
}
