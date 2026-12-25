package com.friday.jarvis2.voice

import android.media.AudioManager
import android.media.ToneGenerator

class SoundFeedbackHelper(private var enabled: Boolean = true) {
    private val toneGen by lazy { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 28) }

    fun setEnabled(value: Boolean) {
        enabled = value
    }

    fun playStartupChime() {
        if (!enabled) return
        toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 160)
    }

    fun playListenTick() {
        if (!enabled) return
        toneGen.startTone(ToneGenerator.TONE_PROP_BEEP, 80)
    }

    fun playSuccessChime() {
        if (!enabled) return
        toneGen.startTone(ToneGenerator.TONE_PROP_ACK, 130)
    }

    fun playConfirmPromptTone() {
        if (!enabled) return
        toneGen.startTone(ToneGenerator.TONE_SUP_PIP, 140)
    }
}
