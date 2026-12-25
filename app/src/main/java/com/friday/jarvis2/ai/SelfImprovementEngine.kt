package com.friday.jarvis2.ai

import android.content.Context
import org.json.JSONArray

class SelfImprovementEngine(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("veda_self_improve", Context.MODE_PRIVATE)

    fun recordFeedback(isGood: Boolean, correctionNote: String? = null) {
        val key = if (isGood) KEY_GOOD else KEY_BAD
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
        if (!isGood && !correctionNote.isNullOrBlank()) {
            addLearnedRule(correctionNote.trim())
        }
    }

    fun addLearnedRule(rule: String) {
        val clean = rule.trim().take(200)
        if (clean.isEmpty()) return
        val rules = getLearnedRules().toMutableList()
        if (rules.none { it.equals(clean, ignoreCase = true) }) {
            rules.add(0, clean)
        }
        val arr = JSONArray()
        rules.take(15).forEach { arr.put(it) }
        prefs.edit().putString(KEY_RULES, arr.toString()).apply()
    }

    fun getLearnedRules(): List<String> {
        return try {
            val raw = prefs.getString(KEY_RULES, "[]") ?: "[]"
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun buildPromptBlock(): String {
        val rules = getLearnedRules()
        if (rules.isEmpty()) return ""
        return "Learned Rules from Past Corrections:\n" + rules.mapIndexed { i, r -> "${i + 1}. $r" }.joinToString("\n")
    }

    fun getAccuracyPercent(): Int? {
        val good = prefs.getInt(KEY_GOOD, 0)
        val bad = prefs.getInt(KEY_BAD, 0)
        val total = good + bad
        return if (total == 0) null else (good * 100) / total
    }

    companion object {
        private const val KEY_GOOD = "good_count"
        private const val KEY_BAD = "bad_count"
        private const val KEY_RULES = "learned_rules_json"
    }
}
