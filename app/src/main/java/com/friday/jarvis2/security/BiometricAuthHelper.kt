package com.friday.jarvis2.security

import android.app.KeyguardManager
import android.content.Context
import android.os.Build

object BiometricAuthHelper {
    fun isDeviceLockSecure(context: Context): Boolean {
        return try {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                km.isDeviceSecure
            } else {
                @Suppress("DEPRECATION")
                km.isKeyguardSecure
            }
        } catch (_: Exception) {
            false
        }
    }

    fun requireAuthorization(
        context: Context,
        pinCandidate: String?,
        pinHelper: SecurityPinHelper
    ): Boolean {
        if (!pinHelper.isPinConfigured()) return true
        if (pinHelper.isLockedOut()) return false
        if (pinCandidate.isNullOrBlank()) return false
        return pinHelper.verifyPin(pinCandidate)
    }
}
