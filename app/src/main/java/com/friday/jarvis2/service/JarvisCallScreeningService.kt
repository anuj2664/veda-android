package com.friday.jarvis2.service

import android.content.Intent
import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.core.content.ContextCompat
import com.friday.jarvis2.data.JarvisPreferences

class JarvisCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        val number = callDetails.handle?.schemeSpecificPart.orEmpty().ifBlank { "Unknown" }
        val prefs = JarvisPreferences(this)

        if (prefs.autoAnswerCallsEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val intent = Intent(this, JarvisCallService::class.java).apply {
                action = JarvisCallService.ACTION_HANDLE_INCOMING
                putExtra(JarvisCallService.EXTRA_CALLER_NUMBER, number)
            }
            try {
                ContextCompat.startForegroundService(this, intent)
            } catch (_: Exception) {
            }
        }

        val response = CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSilenceCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build()
        respondToCall(callDetails, response)
    }
}
