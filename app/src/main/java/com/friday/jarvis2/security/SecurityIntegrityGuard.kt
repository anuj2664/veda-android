package com.friday.jarvis2.security

import android.content.Context
import android.net.Uri
import android.os.Build
import java.io.File

object SecurityIntegrityGuard {
    data class IntegrityReport(
        val deviceEncryptedLock: Boolean,
        val suspectedRoot: Boolean,
        val safeForSensitiveActions: Boolean
    )

    fun evaluate(context: Context): IntegrityReport {
        val hasLock = BiometricAuthHelper.isDeviceLockSecure(context)
        val rooted = hasRootBinary() || (Build.TAGS != null && Build.TAGS.contains("test-keys"))
        return IntegrityReport(
            deviceEncryptedLock = hasLock,
            suspectedRoot = rooted,
            safeForSensitiveActions = hasLock && !rooted
        )
    }

    fun isSafeHttpsUrl(rawUrl: String): Boolean {
        return try {
            val uri = Uri.parse(rawUrl.trim())
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    private fun hasRootBinary(): Boolean {
        val paths = listOf(
            "/system/app/Superuser.apk",
            "/sbin/su",
            "/system/bin/su",
            "/system/xbin/su",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/system/sd/xbin/su"
        )
        return paths.any { path ->
            try {
                File(path).exists()
            } catch (_: Exception) {
                false
            }
        }
    }
}
