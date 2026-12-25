package com.friday.jarvis2.ai

import java.util.Locale

object QuickReplyEngine {

    /**
     * Returns an instant (< 10ms) natural female reply for common short prompts
     * so callers and WhatsApp senders never wait for a network round-trip.
     * Returns null when full Gemini AI reasoning is needed.
     */
    fun matchInstantReply(input: String, isPhoneCall: Boolean): String? {
        val text = input.trim().lowercase(Locale.ROOT)
        if (text.isEmpty()) return null

        if (isPhoneCall) {
            return when {
                text in listOf("hi", "hello", "hey", "namaste", "hello?") ->
                    "Namaste! Main unka AI assistant Veda bol rahi hoon. Batayein, kya message note karoon?"
                text.contains("who are you") || text.contains("kaun bol raha") || text.contains("kaun ho") ->
                    "Main unka personal AI assistant Veda bol rahi hoon. Woh abhi busy hain."
                text.contains("call back") || text.contains("wapas call") ->
                    "Ji, maine note kar liya hai. Woh aapko jaldi hi call back karenge. Dhanyavaad!"
                text.contains("urgent") || text.contains("zaroori") ->
                    "Samajh gayi! Maine isse high priority mark karke turant unko alert bhej diya hai."
                else -> null
            }
        }

        return when {
            text in listOf("veda", "hey veda", "hi veda", "hello veda", "ok veda") ->
                "Yes sir!"
            text in listOf("hi", "hello") ->
                "Yes sir, main sun rahi hoon."
            text.contains("thank you") || text.contains("thanks") || text.contains("shukriya") ->
                "Welcome sir! Koi aur kaam ho to bataiye."
            text.contains("are you ready") || text.contains("status") ->
                "Bilkul ready hoon sir! Saari services 24/7 active hain."
            else -> null
        }
    }
}
