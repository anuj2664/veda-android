package com.friday.jarvis2.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SmartReplyHelper {
    suspend fun suggestThreeReplies(
        context: Context,
        apiKey: String,
        sender: String,
        message: String,
        language: String = "Hinglish"
    ): List<String> = withContext(Dispatchers.IO) {
        val prompt = """
            Generate exactly 3 ultra-short polite replies (each under 10 words, separated by newline, no bullets) in $language.
            Sender: $sender
            Message: "$message"
        """.trimIndent()

        val resp = GeminiHelper(context).askJarvis(
            apiKey = apiKey,
            userMessage = prompt,
            language = language,
            isPhoneCallMode = false
        )
        resp.text
            .lines()
            .map { it.trim().removePrefix("-").removePrefix("•").trim() }
            .filter { it.isNotBlank() }
            .take(3)
    }
}
