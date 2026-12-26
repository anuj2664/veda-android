package com.friday.jarvis2.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class JarvisPreferences(context: Context) {

    private val prefs: SharedPreferences = createSecurePrefs(context.applicationContext)

    private fun createSecurePrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            context.getSharedPreferences(FALLBACK_FILE_NAME, Context.MODE_PRIVATE)
        }
    }

    var geminiApiKey: String
        get() = prefs.getString(KEY_GEMINI_API, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_GEMINI_API, value.trim()).apply()

    var onboardingCompleted: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()

    var voiceControlEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOICE_CONTROL, true)
        set(value) = prefs.edit().putBoolean(KEY_VOICE_CONTROL, value).apply()

    var autoAnswerCallsEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_ANSWER, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_ANSWER, value).apply()

    var whatsappSmartReplyEnabled: Boolean
        get() = prefs.getBoolean(KEY_WHATSAPP_REPLY, true)
        set(value) = prefs.edit().putBoolean(KEY_WHATSAPP_REPLY, value).apply()

    var autoAnswerDelaySeconds: Int
        get() = prefs.getInt(KEY_ANSWER_DELAY, 5).coerceIn(1, 20)
        set(value) = prefs.edit().putInt(KEY_ANSWER_DELAY, value.coerceIn(1, 20)).apply()

    var preferredLanguage: String
        get() = prefs.getString(KEY_LANGUAGE, "Hinglish").orEmpty().ifBlank { "Hinglish" }
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value).apply()

    var selectedModel: String
        get() = prefs.getString(KEY_SELECTED_MODEL, DEFAULT_MODEL).orEmpty().ifBlank { DEFAULT_MODEL }
        set(value) = prefs.edit().putString(KEY_SELECTED_MODEL, value.trim().removePrefix("models/").ifBlank { DEFAULT_MODEL }).apply()

    var ownerVoiceLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_OWNER_VOICE_LOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_OWNER_VOICE_LOCK, value).apply()

    var ownerVoiceThreshold: Int
        get() = prefs.getInt(KEY_OWNER_VOICE_THRESHOLD, 72).coerceIn(55, 90)
        set(value) = prefs.edit().putInt(KEY_OWNER_VOICE_THRESHOLD, value.coerceIn(55, 90)).apply()

    var ownerVoiceprintJson: String
        get() = prefs.getString(KEY_OWNER_VOICEPRINT, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_OWNER_VOICEPRINT, value).apply()

    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        private const val FILE_NAME = "jarvis_secure_prefs"
        private const val FALLBACK_FILE_NAME = "jarvis_prefs_fallback"
        private const val KEY_GEMINI_API = "gemini_api_key"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_VOICE_CONTROL = "voice_control"
        private const val KEY_AUTO_ANSWER = "auto_answer_calls"
        private const val KEY_WHATSAPP_REPLY = "whatsapp_smart_reply"
        private const val KEY_ANSWER_DELAY = "auto_answer_delay_sec"
        private const val KEY_LANGUAGE = "preferred_language"
        private const val KEY_SELECTED_MODEL = "selected_gemini_model"
        private const val KEY_OWNER_VOICE_LOCK = "owner_voice_lock_enabled"
        private const val KEY_OWNER_VOICE_THRESHOLD = "owner_voice_threshold"
        private const val KEY_OWNER_VOICEPRINT = "owner_voiceprint_json"
    }
}
