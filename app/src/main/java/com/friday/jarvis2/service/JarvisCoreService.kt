package com.friday.jarvis2.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import com.friday.jarvis2.JarvisApplication
import com.friday.jarvis2.MainActivity
import com.friday.jarvis2.ai.FemaleVoiceHelper
import com.friday.jarvis2.ai.GeminiHelper
import com.friday.jarvis2.ai.PendingAction
import com.friday.jarvis2.ai.QuickReplyEngine
import com.friday.jarvis2.ai.SpeakerVerifier
import com.friday.jarvis2.data.JarvisPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class JarvisCoreService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var prefs: JarvisPreferences
    private lateinit var gemini: GeminiHelper
    private lateinit var speakerVerifier: SpeakerVerifier
    private var speechRecognizer: SpeechRecognizer? = null
    private var femaleVoice: FemaleVoiceHelper? = null
    private var isAwaitingCommand = false
    private var pendingAction: PendingAction? = null
    private var ownerVerifiedUntilMs: Long = 0L
    private var isGateRunning = false

    override fun onCreate() {
        super.onCreate()
        prefs = JarvisPreferences(this)
        gemini = GeminiHelper(this)
        speakerVerifier = SpeakerVerifier(this)
        femaleVoice = FemaleVoiceHelper(this)

        startForegroundSafely()
        _isServiceRunning.value = true

        if (prefs.voiceControlEnabled) {
            initWakeWordListener()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_LISTENING -> {
                isAwaitingCommand = true
                startSpeechCycle()
            }
        }
        return START_STICKY
    }

    private fun startForegroundSafely() {
        val notification = buildStickyNotification("Say 'Veda' anytime — 24/7 active, sir.")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildStickyNotification(statusText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, JarvisApplication.CHANNEL_CORE_SERVICE)
            .setContentTitle("Veda Active 24/7")
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setContentIntent(pendingOpen)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun initWakeWordListener() {
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) return
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}

                    override fun onError(error: Int) {
                        scheduleNextListen(1200L)
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val heard = matches?.firstOrNull().orEmpty().trim()
                        handleSpokenText(heard)
                    }
                })
            }
            startSpeechCycle()
        } catch (_: Exception) {
            scheduleNextListen(2500L)
        }
    }

    private fun startSpeechCycle() {
        if (!prefs.voiceControlEnabled) return

        // When Owner Voice Lock is ON and enrolled, verify speaker identity BEFORE waking SpeechRecognizer.
        // Background noise and other people's voices are completely ignored right here.
        val lockActive = prefs.ownerVoiceLockEnabled && speakerVerifier.isEnrolled()
        val now = System.currentTimeMillis()
        if (lockActive && now >= ownerVerifiedUntilMs && !isAwaitingCommand) {
            if (isGateRunning) return
            isGateRunning = true
            scope.launch {
                val check = withContext(Dispatchers.IO) {
                    speakerVerifier.checkLiveWindowForOwner(windowMs = 1600L)
                }
                isGateRunning = false
                if (!prefs.voiceControlEnabled) return@launch
                if (check.confirmed) {
                    ownerVerifiedUntilMs = System.currentTimeMillis() + 9000L
                    launchSpeechRecognizer()
                } else {
                    // Outside voice or room noise ignored silently — re-check gate
                    scheduleNextListen(220L)
                }
            }
            return
        }

        launchSpeechRecognizer()
    }

    private fun launchSpeechRecognizer() {
        mainHandler.post {
            try {
                val recognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                }
                speechRecognizer?.startListening(recognizerIntent)
            } catch (_: Exception) {
                scheduleNextListen(2200L)
            }
        }
    }

    private fun scheduleNextListen(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({ startSpeechCycle() }, delayMs)
    }

    private fun handleSpokenText(heard: String) {
        if (heard.isBlank()) {
            scheduleNextListen(700L)
            return
        }
        val lower = heard.lowercase(Locale.ROOT).trim()

        // Handle pending voice confirmation (call / WhatsApp / email / system setting)
        val activePending = pendingAction
        if (activePending != null) {
            val isConfirm = listOf("yes", "haan", "ha", "han", "ok", "okay", "confirm", "kar do", "bhej do", "call karo", "send", "bilkul").any { lower.contains(it) }
            val isCancel = listOf("no", "nahi", "na", "cancel", "stop", "ruko", "mat karo").any { lower.contains(it) }
            if (isConfirm) {
                pendingAction = null
                val result = gemini.executeConfirmedAction(activePending)
                speak(result)
                scheduleNextListen(1600L)
                return
            }
            if (isCancel) {
                pendingAction = null
                speak("Ji sir, cancel kar diya.")
                scheduleNextListen(1400L)
                return
            }
        }

        val wakeWordHit = lower.contains("veda") || lower.contains("वेदा") || lower.contains("hey veda")

        if (isAwaitingCommand || wakeWordHit) {
            val command = lower
                .replace("hey veda", "")
                .replace("hello veda", "")
                .replace("ok veda", "")
                .replace("hi veda", "")
                .replace("veda", "")
                .replace("वेदा", "")
                .trim()

            if (command.isEmpty()) {
                isAwaitingCommand = true
                speak("Yes sir")
                scheduleNextListen(1200L)
                return
            }

            isAwaitingCommand = false

            // Instant reply for simple greetings
            val instant = QuickReplyEngine.matchInstantReply(command, isPhoneCall = false)
            if (instant != null) {
                speak(instant)
                scheduleNextListen(1500L)
                return
            }

            scope.launch {
                val reply = gemini.askJarvis(
                    apiKey = prefs.geminiApiKey,
                    userMessage = command,
                    language = prefs.preferredLanguage,
                    isPhoneCallMode = false,
                    preferredModel = prefs.selectedModel
                )
                if (reply.pendingAction != null) {
                    pendingAction = reply.pendingAction
                }
                speak(reply.text)
                scheduleNextListen(1800L)
            }
        } else {
            scheduleNextListen(600L)
        }
    }

    private fun speak(text: String) {
        femaleVoice?.speak(text)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        try {
            val restartIntent = Intent(applicationContext, JarvisCoreService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                applicationContext.startForegroundService(restartIntent)
            } else {
                applicationContext.startService(restartIntent)
            }
        } catch (_: Exception) {
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        _isServiceRunning.value = false
        mainHandler.removeCallbacksAndMessages(null)
        try {
            speechRecognizer?.destroy()
            femaleVoice?.shutdown()
        } catch (_: Exception) {
        }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val NOTIFICATION_ID = 2001
        const val ACTION_START_LISTENING = "com.friday.jarvis2.START_LISTENING"
        const val ACTION_STOP = "com.friday.jarvis2.STOP_CORE"

        private val _isServiceRunning = MutableStateFlow(false)
        val isServiceRunning: StateFlow<Boolean> = _isServiceRunning
    }
}
