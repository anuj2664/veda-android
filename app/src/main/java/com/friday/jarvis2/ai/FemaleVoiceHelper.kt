package com.friday.jarvis2.ai

import android.content.Context
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale

class FemaleVoiceHelper(
    context: Context,
    private val onReady: (String) -> Unit = {}
) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var ready = false
    var activeVoiceName: String = "Default"
        private set

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val engine = tts ?: return
        ready = true

        engine.setPitch(1.05f)
        engine.setSpeechRate(1.06f)

        val chosenVoice = pickNaturalFemaleVoice(engine)
        if (chosenVoice != null) {
            engine.voice = chosenVoice
            activeVoiceName = chosenVoice.name
        } else {
            engine.language = Locale("hi", "IN")
            activeVoiceName = "hi-IN default"
        }
        onReady(activeVoiceName)
    }

    private fun pickNaturalFemaleVoice(engine: TextToSpeech): Voice? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return null
        val available = try {
            engine.voices?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        if (available.isEmpty()) return null

        val preferredHints = listOf(
            "swara", "neerja", "aditi", "heera", "kalpana",
            "hie", "hid", "ene", "sfg", "female", "aria", "jenny"
        )

        return available
            .filter { v ->
                val lang = v.locale.toString().lowercase(Locale.ROOT)
                lang.startsWith("hi") || lang.contains("en_in") || lang.contains("en-in") || lang.startsWith("en")
            }
            .sortedByDescending { v ->
                var score = 0
                val name = v.name.lowercase(Locale.ROOT)
                if (v.quality >= Voice.QUALITY_HIGH) score += 40
                if (v.quality >= Voice.QUALITY_NORMAL) score += 15
                if (!v.isNetworkConnectionRequired) score += 10
                if (preferredHints.any { hint -> name.contains(hint) }) score += 50
                if (v.locale.language == "hi") score += 20
                score
            }
            .firstOrNull()
    }

    fun speak(text: String, flush: Boolean = true) {
        if (!ready || text.isBlank()) return
        try {
            val mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            tts?.speak(text, mode, null, "jarvis_female_${System.currentTimeMillis()}")
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
    }
}
