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
import com.friday.jarvis2.ai.QuickReplyEngine
import com.friday.jarvis2.data.JarvisPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Locale

class JarvisCoreService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var prefs: JarvisPreferences
    private lateinit var gemini: GeminiHelper
    private var speechRecognizer: SpeechRecognizer? = null
    private var femaleVoice: FemaleVoiceHelper? = null
    private var isAwaitingCommand = false

    override fun onCreate() {
        super.onCreate()
        prefs = JarvisPreferences(this)
        gemini = GeminiHelper(this)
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
        val notification = buildStickyNotification("Jarvis 2.0 is active and listening...")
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
            .setContentTitle("Jarvis 2.0 Active")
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
            scheduleNextListen(800L)
            return
        }
        val lower = heard.lowercase(Locale.ROOT)
        val wakeWordHit = lower.contains("jarvis") || lower.contains("hey friday")

        if (isAwaitingCommand || wakeWordHit) {
            val command = lower
                .replace("hey jarvis", "")
                .replace("jarvis", "")
                .replace("hey friday", "")
                .trim()

            if (command.isEmpty()) {
                isAwaitingCommand = true
                speak("Ji sir, main sun rahi hoon.")
                scheduleNextListen(1800L)
                return
            }

            isAwaitingCommand = false

            // Sub-200ms instant reply path for common commands/greetings
            val instant = QuickReplyEngine.matchInstantReply(command, isPhoneCall = false)
            if (instant != null) {
                speak(instant)
                scheduleNextListen(1800L)
                return
            }

            scope.launch {
                val reply = gemini.askJarvis(
                    apiKey = prefs.geminiApiKey,
                    userMessage = command,
                    language = prefs.preferredLanguage,
                    isPhoneCallMode = false
                )
                speak(reply.text)
                scheduleNextListen(2200L)
            }
        } else {
            scheduleNextListen(800L)
        }
    }

    private fun speak(text: String) {
        femaleVoice?.speak(text)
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
