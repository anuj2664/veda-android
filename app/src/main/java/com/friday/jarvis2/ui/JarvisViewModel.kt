package com.friday.jarvis2.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.friday.jarvis2.ai.AcousticVoiceprint
import com.friday.jarvis2.ai.GeminiHelper
import com.friday.jarvis2.ai.PendingAction
import com.friday.jarvis2.ai.SelfImprovementEngine
import com.friday.jarvis2.ai.SpeakerVerifier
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
    val selectedModel: String = JarvisPreferences.DEFAULT_MODEL,
    val availableModels: List<String> = GeminiHelper.SUPPORTED_MODELS,
    val loadingModels: Boolean = false,
    val pendingAction: PendingAction? = null,
    val accuracyPercent: Int? = null,
    val learnedRulesCount: Int = 0,
    val orbState: OrbState = OrbState.IDLE,
    val lastAssistantReply: String = "Yes sir, Veda is ready 24/7.",
    val ownerVoiceLockEnabled: Boolean = true,
    val ownerVoiceThreshold: Int = 72,
    val ownerVoiceEnrolled: Boolean = false,
    val ownerEnrollProgress: Int = 0,
    val ownerVoiceBusy: Boolean = false,
    val ownerVoiceStatus: String = ""
)

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = JarvisPreferences(application)
    private val gemini = GeminiHelper(application)
    private val selfImprove = SelfImprovementEngine(application)
    private val speakerVerifier = SpeakerVerifier(application)
    private val enrollBuffer = mutableListOf<AcousticVoiceprint>()
    private val callLogDao = CallLogDatabase.getInstance(application).callLogDao()

    private val _uiState = MutableStateFlow(
        DashboardUiState(
            apiKeyConfigured = prefs.geminiApiKey.isNotBlank(),
            geminiConnected = prefs.geminiApiKey.isNotBlank(),
            voiceControl = prefs.voiceControlEnabled,
            autoAnswerCalls = prefs.autoAnswerCallsEnabled,
            whatsappReply = prefs.whatsappSmartReplyEnabled,
            autoAnswerDelaySec = prefs.autoAnswerDelaySeconds,
            preferredLanguage = prefs.preferredLanguage,
            selectedModel = prefs.selectedModel,
            availableModels = GeminiHelper.SUPPORTED_MODELS,
            accuracyPercent = selfImprove.getAccuracyPercent(),
            learnedRulesCount = selfImprove.getLearnedRules().size,
            ownerVoiceLockEnabled = prefs.ownerVoiceLockEnabled,
            ownerVoiceThreshold = prefs.ownerVoiceThreshold,
            ownerVoiceEnrolled = speakerVerifier.isEnrolled()
        )
    )
    val uiState: StateFlow<DashboardUiState> = _uiState

    val callLogs: StateFlow<List<CallLogEntity>> = callLogDao.observeAllLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isCoreRunning: StateFlow<Boolean> = JarvisCoreService.isServiceRunning

    fun hasCompletedOnboarding(): Boolean = prefs.onboardingCompleted

    fun getSavedApiKey(): String = prefs.geminiApiKey

    fun selectModel(modelId: String) {
        val clean = modelId.trim().removePrefix("models/")
        if (clean.isEmpty()) return
        prefs.selectedModel = clean
        val updatedList = (listOf(clean) + _uiState.value.availableModels).distinct()
        _uiState.value = _uiState.value.copy(
            selectedModel = clean,
            availableModels = updatedList,
            statusMessage = "Active model set to $clean"
        )
    }

    fun refreshModels(apiKey: String = prefs.geminiApiKey) {
        if (apiKey.isBlank()) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(loadingModels = true)
            val res = gemini.listAvailableModels(apiKey)
            res.onSuccess { list ->
                _uiState.value = _uiState.value.copy(
                    loadingModels = false,
                    availableModels = list,
                    statusMessage = "Loaded ${list.size} Gemini 2.5+ models"
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    loadingModels = false,
                    statusMessage = err.localizedMessage ?: "Unable to fetch models."
                )
            }
        }
    }

    fun verifyAndSaveApiKey(key: String, preferredModel: String = prefs.selectedModel, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(verifyingKey = true, statusMessage = "Testing Gemini 2.5+ models...")
            val result = gemini.verifyApiKey(key, preferredModel)
            result.onSuccess { info ->
                prefs.geminiApiKey = key.trim()
                prefs.selectedModel = info.activeModel
                _uiState.value = _uiState.value.copy(
                    verifyingKey = false,
                    apiKeyConfigured = true,
                    geminiConnected = true,
                    selectedModel = info.activeModel,
                    availableModels = info.availableModels,
                    statusMessage = "Connected using ${info.activeModel}"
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

    fun toggleOwnerVoiceLock(enabled: Boolean) {
        prefs.ownerVoiceLockEnabled = enabled
        _uiState.value = _uiState.value.copy(ownerVoiceLockEnabled = enabled)
    }

    fun updateOwnerVoiceThreshold(pct: Int) {
        val safe = pct.coerceIn(55, 90)
        prefs.ownerVoiceThreshold = safe
        _uiState.value = _uiState.value.copy(ownerVoiceThreshold = safe)
    }

    fun enrollOwnerVoiceSample() {
        if (_uiState.value.ownerVoiceBusy) return
        _uiState.value = _uiState.value.copy(
            ownerVoiceBusy = true,
            ownerVoiceStatus = "Listening... Boliye: 'Veda, ye meri awaaz hai'"
        )
        viewModelScope.launch {
            val res = speakerVerifier.recordEnrollmentSample(2500L)
            res.onSuccess { sample ->
                enrollBuffer.add(sample)
                if (enrollBuffer.size >= 3) {
                    speakerVerifier.finalizeEnrollment(enrollBuffer)
                    enrollBuffer.clear()
                    _uiState.value = _uiState.value.copy(
                        ownerVoiceBusy = false,
                        ownerVoiceEnrolled = true,
                        ownerVoiceLockEnabled = true,
                        ownerEnrollProgress = 0,
                        ownerVoiceStatus = "Voiceprint saved! Ab Veda sirf aapki awaaz pehchan kar sunegi."
                    )
                } else {
                    val count = enrollBuffer.size
                    _uiState.value = _uiState.value.copy(
                        ownerVoiceBusy = false,
                        ownerEnrollProgress = count,
                        ownerVoiceStatus = "Sample $count/3 saved. ${3 - count} aur sample record karein."
                    )
                }
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    ownerVoiceBusy = false,
                    ownerVoiceStatus = err.message ?: "Voice sample capture failed."
                )
            }
        }
    }

    fun testOwnerVoice() {
        if (_uiState.value.ownerVoiceBusy) return
        _uiState.value = _uiState.value.copy(
            ownerVoiceBusy = true,
            ownerVoiceStatus = "Testing voice... 2 second boliye."
        )
        viewModelScope.launch {
            val result = speakerVerifier.testCurrentVoice(2000L)
            _uiState.value = _uiState.value.copy(
                ownerVoiceBusy = false,
                ownerVoiceStatus = result.message
            )
        }
    }

    fun resetOwnerVoiceprint() {
        speakerVerifier.clearVoiceprint()
        enrollBuffer.clear()
        _uiState.value = _uiState.value.copy(
            ownerVoiceEnrolled = false,
            ownerEnrollProgress = 0,
            ownerVoiceStatus = "Voiceprint cleared. Naya sample record karein."
        )
    }

    fun sendCommand(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        val lower = trimmed.lowercase()

        val activePending = _uiState.value.pendingAction
        if (activePending != null) {
            if (listOf("yes", "haan", "ha", "ok", "confirm", "kar do", "bhej do", "call karo", "send").any { lower.contains(it) }) {
                confirmPendingAction()
                return
            }
            if (listOf("no", "nahi", "cancel", "ruko", "mat karo").any { lower.contains(it) }) {
                cancelPendingAction()
                return
            }
        }

        if (lower in listOf("veda", "hey veda", "hi veda", "hello veda", "ok veda")) {
            _uiState.value = _uiState.value.copy(
                orbState = OrbState.IDLE,
                lastAssistantReply = "Yes sir!"
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(orbState = OrbState.THINKING)
            val response = gemini.askJarvis(
                apiKey = prefs.geminiApiKey,
                userMessage = trimmed,
                language = prefs.preferredLanguage,
                isPhoneCallMode = false,
                preferredModel = prefs.selectedModel
            )
            val used = response.modelUsed.ifBlank { prefs.selectedModel }
            _uiState.value = _uiState.value.copy(
                orbState = OrbState.IDLE,
                lastAssistantReply = response.text,
                selectedModel = used,
                pendingAction = response.pendingAction,
                geminiConnected = response.error == null
            )
        }
    }

    fun confirmPendingAction() {
        val action = _uiState.value.pendingAction ?: return
        val result = gemini.executeConfirmedAction(action)
        _uiState.value = _uiState.value.copy(
            pendingAction = null,
            lastAssistantReply = result
        )
    }

    fun cancelPendingAction() {
        _uiState.value = _uiState.value.copy(
            pendingAction = null,
            lastAssistantReply = "Ji sir, cancel kar diya."
        )
    }

    fun recordGoodFeedback() {
        selfImprove.recordFeedback(isGood = true)
        _uiState.value = _uiState.value.copy(
            accuracyPercent = selfImprove.getAccuracyPercent(),
            learnedRulesCount = selfImprove.getLearnedRules().size,
            statusMessage = "Shukriya sir! Feedback saved."
        )
    }

    fun teachCorrectionRule(note: String) {
        val clean = note.trim()
        if (clean.isEmpty()) return
        selfImprove.recordFeedback(isGood = false, correctionNote = clean)
        _uiState.value = _uiState.value.copy(
            accuracyPercent = selfImprove.getAccuracyPercent(),
            learnedRulesCount = selfImprove.getLearnedRules().size,
            statusMessage = "Seekh liya sir! Veda improved.",
            lastAssistantReply = "Ji sir, maine yaad rakh liya: $clean"
        )
    }

    fun clearCallLogs() {
        viewModelScope.launch {
            callLogDao.clearAll()
        }
    }
}
