package com.friday.jarvis2.service

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.telecom.TelecomManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.friday.jarvis2.JarvisApplication
import com.friday.jarvis2.ai.GeminiHelper
import com.friday.jarvis2.data.CallLogDatabase
import com.friday.jarvis2.data.CallLogEntity
import com.friday.jarvis2.data.JarvisPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

class JarvisCallService : Service(), TextToSpeech.OnInitListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var prefs: JarvisPreferences
    private lateinit var gemini: GeminiHelper
    private lateinit var callLogDao: com.friday.jarvis2.data.CallLogDao

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null

    private var callerNumber = "Unknown"
    private var startedAt = 0L
    private val transcriptLines = mutableListOf<String>()
    private var conversationActive = false

    override fun onCreate() {
        super.onCreate()
        prefs = JarvisPreferences(this)
        gemini = GeminiHelper(this)
        callLogDao = CallLogDatabase.getInstance(this).callLogDao()
        tts = TextToSpeech(this, this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        callerNumber = intent?.getStringExtra(EXTRA_CALLER_NUMBER).orEmpty().ifBlank { "Unknown" }
        val action = intent?.action

        startCallForeground()

        when (action) {
            ACTION_HANDLE_INCOMING -> handleIncomingCall()
            ACTION_END_CALL -> finishAndLogCall()
        }
        return START_NOT_STICKY
    }

    private fun startCallForeground() {
        val notification: Notification = NotificationCompat.Builder(this, JarvisApplication.CHANNEL_CORE_SERVICE)
            .setContentTitle("Jarvis 2.0 Call Assistant")
            .setContentText("Handling incoming call from $callerNumber")
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setOngoing(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    CALL_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(CALL_NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            startForeground(CALL_NOTIFICATION_ID, notification)
        }
    }

    private fun handleIncomingCall() {
        if (!prefs.autoAnswerCallsEnabled || conversationActive) return
        conversationActive = true
        startedAt = System.currentTimeMillis()

        scope.launch {
            delay(prefs.autoAnswerDelaySeconds * 1000L)
            val answered = answerCallSafely()
            if (answered) {
                routeAudioToSpeaker()
                val greeting = "Namaste, main unka AI assistant Jarvis 2.0 bol raha hoon. Unka phone abhi busy hai — kya main aapka message note kar loon?"
                transcriptLines.add("Jarvis 2.0: $greeting")
                speak(greeting)
                delay(4500L)
                listenToCaller()
            } else {
                conversationActive = false
                stopSelf()
            }
        }
    }

    private fun answerCallSafely(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val granted = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.ANSWER_PHONE_CALLS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return false
                val telecom = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                @Suppress("DEPRECATION")
                telecom.acceptRingingCall()
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun routeAudioToSpeaker() {
        try {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = true
        } catch (_: Exception) {
        }
    }

    private fun listenToCaller() {
        if (!conversationActive || !SpeechRecognizer.isRecognitionAvailable(this)) return
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}

                    override fun onError(error: Int) {
                        if (conversationActive) {
                            scope.launch {
                                delay(1200L)
                                listenToCaller()
                            }
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val callerText = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                            .trim()
                        if (callerText.isNotEmpty()) {
                            transcriptLines.add("Caller: $callerText")
                            respondToCaller(callerText)
                        } else if (conversationActive) {
                            listenToCaller()
                        }
                    }
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            }
            recognizer?.startListening(intent)
        } catch (_: Exception) {
        }
    }

    private fun respondToCaller(callerSpeech: String) {
        scope.launch {
            val response = gemini.askJarvis(
                apiKey = prefs.geminiApiKey,
                userMessage = "Caller says: $callerSpeech",
                language = prefs.preferredLanguage,
                isPhoneCallMode = true
            )
            transcriptLines.add("Jarvis 2.0: ${response.text}")
            speak(response.text)
            delay(4000L)
            if (conversationActive) listenToCaller()
        }
    }

    private fun finishAndLogCall() {
        if (!conversationActive && transcriptLines.isEmpty()) {
            stopSelf()
            return
        }
        conversationActive = false
        val durationSec = ((System.currentTimeMillis() - startedAt) / 1000L).toInt().coerceAtLeast(1)
        val transcript = transcriptLines.joinToString("\n")

        scope.launch(Dispatchers.IO) {
            val summaryText = if (prefs.geminiApiKey.isNotBlank() && transcript.isNotBlank()) {
                gemini.askJarvis(
                    apiKey = prefs.geminiApiKey,
                    userMessage = "Summarize this phone call in 1-2 short sentences for the owner:\n$transcript",
                    language = prefs.preferredLanguage,
                    isPhoneCallMode = false
                ).text
            } else {
                "Auto-answered call from $callerNumber ($durationSec s)."
            }

            callLogDao.insertLog(
                CallLogEntity(
                    callerName = callerNumber,
                    phoneNumber = callerNumber,
                    timestampMillis = System.currentTimeMillis(),
                    durationSeconds = durationSec,
                    summary = summaryText,
                    fullTranscript = transcript,
                    urgency = if (transcript.lowercase().contains("urgent")) "High" else "Medium",
                    autoAnswered = true
                )
            )
            showSummaryNotification(summaryText)
            stopSelf()
        }
    }

    private fun showSummaryNotification(summary: String) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notif = NotificationCompat.Builder(this, JarvisApplication.CHANNEL_CALL_SUMMARY)
                .setSmallIcon(android.R.drawable.sym_call_missed)
                .setContentTitle("Call Summary: $callerNumber")
                .setContentText(summary)
                .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
                .setAutoCancel(true)
                .build()
            nm.notify((System.currentTimeMillis() % 10000).toInt(), notif)
        } catch (_: Exception) {
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("hi", "IN")
            ttsReady = true
        }
    }

    private fun speak(text: String) {
        if (!ttsReady) return
        try {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "call_tts_${System.currentTimeMillis()}")
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        conversationActive = false
        try {
            recognizer?.destroy()
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CALL_NOTIFICATION_ID = 2002
        const val ACTION_HANDLE_INCOMING = "com.friday.jarvis2.HANDLE_INCOMING"
        const val ACTION_END_CALL = "com.friday.jarvis2.END_CALL"
        const val EXTRA_CALLER_NUMBER = "extra_caller_number"
    }
}
