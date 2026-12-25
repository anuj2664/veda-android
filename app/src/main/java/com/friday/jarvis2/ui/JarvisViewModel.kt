package com.friday.jarvis2.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.friday.jarvis2.ai.GeminiHelper
import com.friday.jarvis2.data.CallLogDatabase
import com.friday.jarvis2.data.CallLogEntity
import com.friday.jarvis2.data.JarvisPreferences
import com.friday.jarvis2.service.JarvisCoreService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardUiState(
    val apiKeyConfigured: Boolean = false,
    val geminiConnected: Boolean = false,
    val verifyingKey: Boolean = false,
    val statusMessage: String = "Ready",
    val voiceControl: Boolean = true,
    val autoAnswerCalls: Boolean = false,
    val whatsappReply: Boolean = true,
    val autoAnswerDelaySec: Int = 5,
    val preferredLanguage: String = "Hinglish",
    val orbState: OrbState = OrbState.IDLE,
    val lastAssistantReply: String = "Hello sir, Jarvis 2.0 is ready."
)

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = JarvisPreferences(application)
    private val gemini = GeminiHelper(application)
    private val callLogDao = CallLogDatabase.getInstance(application).callLogDao()

    private val _uiState = MutableStateFlow(
        DashboardUiState(
            apiKeyConfigured = prefs.geminiApiKey.isNotBlank(),
            geminiConnected = prefs.geminiApiKey.isNotBlank(),
            voiceControl = prefs.voiceControlEnabled,
            autoAnswerCalls = prefs.autoAnswerCallsEnabled,
            whatsappReply = prefs.whatsappSmartReplyEnabled,
            autoAnswerDelaySec = prefs.autoAnswerDelaySeconds,
            preferredLanguage = prefs.preferredLanguage
        )
    )
    val uiState: StateFlow<DashboardUiState> = _uiState

    val callLogs: StateFlow<List<CallLogEntity>> = callLogDao.observeAllLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isCoreRunning: StateFlow<Boolean> = JarvisCoreService.isServiceRunning

    fun hasCompletedOnboarding(): Boolean = prefs.onboardingCompleted

    fun getSavedApiKey(): String = prefs.geminiApiKey

    fun verifyAndSaveApiKey(key: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(verifyingKey = true, statusMessage = "Testing Gemini API...")
            val result = gemini.verifyApiKey(key)
            result.onSuccess {
                prefs.geminiApiKey = key.trim()
                _uiState.value = _uiState.value.copy(
                    verifyingKey = false,
                    apiKeyConfigured = true,
                    geminiConnected = true,
                    statusMessage = "Gemini AI Connected"
                )
                onSuccess()
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    verifyingKey = false,
                    geminiConnected = false,
                    statusMessage = err.localizedMessage ?: "Verification failed."
                )
            }
        }
    }

    fun completeOnboarding() {
        prefs.onboardingCompleted = true
        startCoreService()
    }

    fun startCoreService() {
        val ctx = getApplication<Application>()
        try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, JarvisCoreService::class.java))
        } catch (_: Exception) {
        }
    }

    fun toggleVoiceControl(enabled: Boolean) {
        prefs.voiceControlEnabled = enabled
        _uiState.value = _uiState.value.copy(voiceControl = enabled)
    }

    fun toggleAutoAnswer(enabled: Boolean) {
        prefs.autoAnswerCallsEnabled = enabled
        _uiState.value = _uiState.value.copy(autoAnswerCalls = enabled)
    }

    fun toggleWhatsappReply(enabled: Boolean) {
        prefs.whatsappSmartReplyEnabled = enabled
        _uiState.value = _uiState.value.copy(whatsappReply = enabled)
    }

    fun updateDelaySeconds(sec: Int) {
        prefs.autoAnswerDelaySeconds = sec
        _uiState.value = _uiState.value.copy(autoAnswerDelaySec = sec)
    }

    fun sendCommand(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(orbState = OrbState.THINKING)
            val response = gemini.askJarvis(
                apiKey = prefs.geminiApiKey,
                userMessage = text,
                language = prefs.preferredLanguage,
                isPhoneCallMode = false
            )
            _uiState.value = _uiState.value.copy(
                orbState = OrbState.IDLE,
                lastAssistantReply = response.text,
                geminiConnected = response.error == null
            )
        }
    }

    fun clearCallLogs() {
        viewModelScope.launch {
            callLogDao.clearAll()
        }
    }
}
