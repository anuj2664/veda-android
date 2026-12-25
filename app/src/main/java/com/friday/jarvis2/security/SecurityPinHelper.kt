package com.friday.jarvis2.security

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class SecurityPinHelper(context: Context) {
    private val prefs: SharedPreferences = createEncryptedPrefs(context.applicationContext)

    private fun createEncryptedPrefs(appCtx: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(appCtx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appCtx,
                "jarvis_security_pin_enc",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            appCtx.getSharedPreferences("jarvis_security_pin_fallback", Context.MODE_PRIVATE)
        }
    }

    fun isPinConfigured(): Boolean = prefs.getString(KEY_HASH, null) != null

    fun isLockedOut(): Boolean = System.currentTimeMillis() < prefs.getLong(KEY_LOCK_UNTIL, 0L)

    fun setPin(pin: String) {
        val clean = pin.trim()
        if (clean.length < 4) return
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val derived = deriveKey(clean, salt)
        prefs.edit()
            .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_HASH, Base64.encodeToString(derived, Base64.NO_WRAP))
            .putInt(KEY_ATTEMPTS, 0)
            .putLong(KEY_LOCK_UNTIL, 0L)
            .apply()
    }

    fun verifyPin(candidate: String): Boolean {
        if (isLockedOut()) return false
        val storedHashB64 = prefs.getString(KEY_HASH, null) ?: return false
        val storedSaltB64 = prefs.getString(KEY_SALT, null) ?: return false
        val salt = Base64.decode(storedSaltB64, Base64.NO_WRAP)
        val expected = Base64.decode(storedHashB64, Base64.NO_WRAP)
        val actual = deriveKey(candidate.trim(), salt)

        val matched = MessageDigest.isEqual(expected, actual)
        if (matched) {
            prefs.edit().putInt(KEY_ATTEMPTS, 0).putLong(KEY_LOCK_UNTIL, 0L).apply()
            return true
        }

        val attempts = prefs.getInt(KEY_ATTEMPTS, 0) + 1
        if (attempts >= MAX_ATTEMPTS) {
            prefs.edit()
                .putInt(KEY_ATTEMPTS, 0)
                .putLong(KEY_LOCK_UNTIL, System.currentTimeMillis() + LOCKOUT_MS)
                .apply()
        } else {
            prefs.edit().putInt(KEY_ATTEMPTS, attempts).apply()
        }
        return false
    }

    private fun deriveKey(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    companion object {
        private const val KEY_HASH = "pin_pbkdf2_hash"
        private const val KEY_SALT = "pin_pbkdf2_salt"
        private const val KEY_ATTEMPTS = "pin_failed_attempts"
        private const val KEY_LOCK_UNTIL = "pin_lock_until"
        private const val ITERATIONS = 120_000
        private const val KEY_LENGTH_BITS = 256
        private const val MAX_ATTEMPTS = 5
        private const val LOCKOUT_MS = 30_000L
    }
}
