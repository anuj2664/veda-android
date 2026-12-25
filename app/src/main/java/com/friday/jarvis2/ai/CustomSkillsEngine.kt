package com.friday.jarvis2.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class SkillRule(
    val id: String,
    val name: String,
    val triggers: String,
    val actionType: String,
    val actionValue: String,
    val enabled: Boolean = true
)

class CustomSkillsEngine(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("veda_custom_skills", Context.MODE_PRIVATE)

    fun saveSkill(skill: SkillRule) {
        val list = getSkills().filterNot { it.id == skill.id }.toMutableList()
        list.add(0, skill)
        val arr = JSONArray()
        list.take(30).forEach {
            arr.put(
                JSONObject().apply {
                    put("id", it.id)
                    put("name", it.name.take(60))
                    put("triggers", it.triggers.take(200))
                    put("actionType", it.actionType)
                    put("actionValue", it.actionValue.take(320))
                    put("enabled", it.enabled)
                }
            )
        }
        prefs.edit().putString(KEY_SKILLS, arr.toString()).apply()
    }

    fun match(input: String): SkillRule? {
        val lower = input.lowercase().trim()
        if (lower.isEmpty()) return null
        return getSkills().firstOrNull { skill ->
            skill.enabled && skill.triggers.split(",")
                .map { it.trim().lowercase() }
                .any { it.length >= 2 && lower.contains(it) }
        }
    }

    fun getSkills(): List<SkillRule> {
        val raw = prefs.getString(KEY_SKILLS, "[]") ?: "[]"
        val arr = JSONArray(raw)
        val out = mutableListOf<SkillRule>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                SkillRule(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    triggers = o.optString("triggers"),
                    actionType = o.optString("actionType"),
                    actionValue = o.optString("actionValue"),
                    enabled = o.optBoolean("enabled", true)
                )
            )
        }
        return out
    }

    companion object {
        private const val KEY_SKILLS = "skills_json"
    }
}
