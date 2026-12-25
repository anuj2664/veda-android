package com.friday.jarvis2.ai

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.friday.jarvis2.data.JarvisPreferences
import com.friday.jarvis2.service.JarvisAccessibilityService

data class DiagnosticItem(
    val id: String,
    val title: String,
    val passed: Boolean,
    val detail: String
)

object JarvisDiagnostics {

    fun runAllChecks(context: Context): List<DiagnosticItem> {
        val prefs = JarvisPreferences(context)
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager

        fun hasPerm(p: String): Boolean =
            ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

        val enabledListeners = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()

        return listOf(
            DiagnosticItem(
                id = "api_key",
                title = "Gemini API Key",
                passed = prefs.geminiApiKey.isNotBlank(),
                detail = if (prefs.geminiApiKey.isNotBlank()) "Saved in EncryptedSharedPreferences" else "Missing — enter key in Setup"
            ),
            DiagnosticItem(
                id = "mic",
                title = "Microphone Access",
                passed = hasPerm(Manifest.permission.RECORD_AUDIO),
                detail = if (hasPerm(Manifest.permission.RECORD_AUDIO)) "Granted" else "Grant RECORD_AUDIO"
            ),
            DiagnosticItem(
                id = "phone",
                title = "Phone & Auto-Answer",
                passed = hasPerm(Manifest.permission.ANSWER_PHONE_CALLS) && hasPerm(Manifest.permission.READ_PHONE_STATE),
                detail = if (hasPerm(Manifest.permission.ANSWER_PHONE_CALLS)) "Granted" else "Grant Phone permissions"
            ),
            DiagnosticItem(
                id = "overlay",
                title = "Overlay Display",
                passed = Settings.canDrawOverlays(context),
                detail = if (Settings.canDrawOverlays(context)) "Allowed" else "Enable Display over other apps"
            ),
            DiagnosticItem(
                id = "accessibility",
                title = "Accessibility Service",
                passed = JarvisAccessibilityService.isConnected(),
                detail = if (JarvisAccessibilityService.isConnected()) "Connected" else "Enable in Accessibility Settings"
            ),
            DiagnosticItem(
                id = "notification",
                title = "Notification Listener",
                passed = enabledListeners.contains(context.packageName),
                detail = if (enabledListeners.contains(context.packageName)) "Connected" else "Enable Notification Access"
            ),
            DiagnosticItem(
                id = "write_settings",
                title = "Modify System Settings",
                passed = Settings.System.canWrite(context),
                detail = if (Settings.System.canWrite(context)) "Allowed" else "Grant WRITE_SETTINGS"
            ),
            DiagnosticItem(
                id = "battery",
                title = "Battery Exemption",
                passed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    pm.isIgnoringBatteryOptimizations(context.packageName)
                } else {
                    true
                },
                detail = "Keeps Jarvis 2.0 running smoothly 24/7"
            )
        )
    }
}
