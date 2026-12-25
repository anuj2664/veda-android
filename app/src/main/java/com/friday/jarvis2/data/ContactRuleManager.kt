package com.friday.jarvis2.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

enum class CallerAction { VIP_RING, AI_ANSWER, SPAM_DECLINE }

data class ContactRuleItem(
    val name: String,
    val phoneNumber: String,
    val action: CallerAction
)

class ContactRuleManager(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("jarvis_contact_rules", Context.MODE_PRIVATE)

    fun saveRules(rules: List<ContactRuleItem>) {
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(JSONObject().apply {
                put("name", r.name)
                put("phoneNumber", r.phoneNumber)
                put("action", r.action.name)
            })
        }
        prefs.edit().putString(KEY_RULES, arr.toString()).apply()
    }

    fun getRules(): List<ContactRuleItem> {
        val raw = prefs.getString(KEY_RULES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                ContactRuleItem(
                    name = obj.optString("name"),
                    phoneNumber = obj.optString("phoneNumber"),
                    action = runCatching { CallerAction.valueOf(obj.optString("action")) }
                        .getOrDefault(CallerAction.AI_ANSWER)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun resolveActionForNumber(incomingNumber: String): CallerAction {
        val digits = incomingNumber.filter { it.isDigit() }
        if (digits.isEmpty()) return CallerAction.AI_ANSWER
        val match = getRules().firstOrNull { rule ->
            val ruleDigits = rule.phoneNumber.filter { it.isDigit() }
            ruleDigits.isNotEmpty() && (digits.endsWith(ruleDigits) || ruleDigits.endsWith(digits))
        }
        return match?.action ?: CallerAction.AI_ANSWER
    }

    companion object {
        private const val KEY_RULES = "rules_json"
    }
}
