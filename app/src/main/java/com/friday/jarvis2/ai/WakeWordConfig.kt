package com.friday.jarvis2.ai

object WakeWordConfig {
    enum class EngineMode { OFFLINE_LOW_POWER, CONTINUOUS_CLOUD }

    var engineMode: EngineMode = EngineMode.OFFLINE_LOW_POWER
    var sensitivityPercent: Int = 70
    var phrases: List<String> = listOf("jarvis", "hey friday")

    private var consecutiveErrors = 0

    fun nextRetryDelayMs(errorOccurred: Boolean): Long {
        if (!errorOccurred) {
            consecutiveErrors = 0
            return if (engineMode == EngineMode.OFFLINE_LOW_POWER) 1400L else 700L
        }
        consecutiveErrors = (consecutiveErrors + 1).coerceAtMost(6)
        val base = if (engineMode == EngineMode.OFFLINE_LOW_POWER) 1800L else 1000L
        return (base * consecutiveErrors).coerceAtMost(12_000L)
    }

    fun matchesWakePhrase(transcript: String): Boolean {
        val normalized = transcript.trim().lowercase()
        return phrases.any { phrase -> normalized.contains(phrase) }
    }
}
