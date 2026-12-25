package com.friday.jarvis2.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class GeminiResponse(
    val text: String,
    val executedActions: List<String> = emptyList(),
    val error: String? = null
)

class GeminiHelper(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val modelName = "gemini-2.5-flash"

    suspend fun verifyApiKey(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("API Key cannot be empty."))
        }
        try {
            val payload = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", "Reply with exactly: ONLINE"))
                        })
                    })
                })
            }
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$cleanKey"
            val request = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errMsg = parseErrorMessage(raw) ?: "HTTP ${response.code}"
                    return@withContext Result.failure(IllegalStateException(errMsg))
                }
                val text = extractText(raw).ifBlank { "ONLINE" }
                Result.success(text)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun askJarvis(
        apiKey: String,
        userMessage: String,
        language: String = "Hinglish",
        isPhoneCallMode: Boolean = false
    ): GeminiResponse = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext GeminiResponse(
                text = "Gemini API Key is missing. Please configure it in Settings.",
                error = "Missing API Key"
            )
        }

        val systemInstruction = if (isPhoneCallMode) {
            """
            You are Jarvis 2.0, the personal AI assistant of the phone owner.
            Speak naturally and briefly (1-2 sentences suitable for Text-to-Speech) in the caller's language ($language / Hindi / English / Hinglish).
            HONESTY RULE: Never pretend to be the human owner. Always state clearly: "Main unka AI assistant Jarvis 2.0 bol raha hoon."
            """.trimIndent()
        } else {
            """
            You are Jarvis 2.0, created by Friday and powered by Google Cloud.
            Speak naturally and briefly in the user's language ($language / Hindi / English / Hinglish).
            HONESTY & SAFETY RULE: Never pretend to be human. Never claim an action succeeded if the tool returned an error. Always ask confirmation before deleting data, sending sensitive emails, or making payments.
            """.trimIndent()
        }

        try {
            val contents = JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", userMessage))
                    })
                })
            }

            val payload = JSONObject().apply {
                put("system_instruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                })
                put("contents", contents)
                if (!isPhoneCallMode) {
                    put("tools", buildToolsDeclaration())
                }
            }

            val firstRaw = executeGenerateContent(apiKey, payload)
                ?: return@withContext GeminiResponse(text = "Network error communicating with Gemini API.", error = "Empty response")

            val root = JSONObject(firstRaw)
            val candidateContent = root.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")

            val parts = candidateContent?.optJSONArray("parts") ?: JSONArray()
            val executedActions = mutableListOf<String>()
            val functionResponseParts = JSONArray()

            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                val functionCall = part.optJSONObject("functionCall") ?: continue
                val name = functionCall.optString("name")
                val args = functionCall.optJSONObject("args") ?: JSONObject()

                val toolResult = executeTool(name, args)
                executedActions.add("$name: $toolResult")

                functionResponseParts.put(JSONObject().apply {
                    put("functionResponse", JSONObject().apply {
                        put("name", name)
                        put("response", JSONObject().put("result", toolResult))
                    })
                })
            }

            if (functionResponseParts.length() > 0 && candidateContent != null) {
                contents.put(candidateContent)
                contents.put(JSONObject().apply {
                    put("role", "user")
                    put("parts", functionResponseParts)
                })
                payload.put("contents", contents)
                val secondRaw = executeGenerateContent(apiKey, payload)
                val finalText = secondRaw?.let { extractText(it) }.orEmpty()
                    .ifBlank { executedActions.joinToString("\n") }
                return@withContext GeminiResponse(text = finalText, executedActions = executedActions)
            }

            val directText = extractText(firstRaw).ifBlank { "I heard you, sir. Could you repeat that?" }
            GeminiResponse(text = directText, executedActions = executedActions)
        } catch (e: Exception) {
            GeminiResponse(
                text = "Sorry, I encountered a connection error: ${e.localizedMessage}",
                error = e.localizedMessage
            )
        }
    }

    private fun executeTool(name: String, args: JSONObject): String {
        val result = when (name) {
            "openApp" -> DeviceActionExecutor.openApp(context, args.optString("appName"))
            "changeSetting" -> DeviceActionExecutor.changeSetting(
                context,
                args.optString("setting"),
                args.optString("value")
            )
            "replyToWhatsApp" -> DeviceActionExecutor.replyToWhatsApp(
                args.optString("sender"),
                args.optString("message")
            )
            "sendEmail" -> DeviceActionExecutor.sendEmail(
                context,
                args.optString("to"),
                args.optString("subject"),
                args.optString("body")
            )
            else -> Result.failure(IllegalArgumentException("Unknown tool: $name"))
        }
        return result.getOrElse { "FAILED: ${it.localizedMessage}" }
    }

    private fun executeGenerateContent(apiKey: String, payload: JSONObject): String? {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string()
            if (!response.isSuccessful) {
                throw IllegalStateException(parseErrorMessage(body.orEmpty()) ?: "HTTP ${response.code}")
            }
            return body
        }
    }

    private fun buildToolsDeclaration(): JSONArray {
        val declarations = JSONArray()

        declarations.put(JSONObject().apply {
            put("name", "openApp")
            put("description", "Opens any installed Android application by name.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("appName", JSONObject().put("type", "STRING").put("description", "App name like WhatsApp or YouTube"))
                })
                put("required", JSONArray().put("appName"))
            })
        })

        declarations.put(JSONObject().apply {
            put("name", "changeSetting")
            put("description", "Toggles Wi-Fi, Bluetooth, Flashlight, Brightness, Volume, Alarm, or DND.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("setting", JSONObject().put("type", "STRING").put("description", "wifi, bluetooth, flashlight, brightness, volume, alarm, or dnd"))
                    put("value", JSONObject().put("type", "STRING").put("description", "on, off, percentage, or HH:mm"))
                })
                put("required", JSONArray().put("setting").put("value"))
            })
        })

        declarations.put(JSONObject().apply {
            put("name", "replyToWhatsApp")
            put("description", "Sends a hands-free direct reply to an active WhatsApp notification.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("sender", JSONObject().put("type", "STRING"))
                    put("message", JSONObject().put("type", "STRING"))
                })
                put("required", JSONArray().put("sender").put("message"))
            })
        })

        declarations.put(JSONObject().apply {
            put("name", "sendEmail")
            put("description", "Opens Gmail intent to send an email after confirming sensitive details.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("to", JSONObject().put("type", "STRING"))
                    put("subject", JSONObject().put("type", "STRING"))
                    put("body", JSONObject().put("type", "STRING"))
                })
                put("required", JSONArray().put("to").put("subject").put("body"))
            })
        })

        return JSONArray().put(JSONObject().put("functionDeclarations", declarations))
    }

    private fun extractText(rawJson: String): String {
        return try {
            val parts = JSONObject(rawJson)
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts") ?: return ""
            buildString {
                for (i in 0 until parts.length()) {
                    val t = parts.optJSONObject(i)?.optString("text").orEmpty()
                    if (t.isNotEmpty()) append(t)
                }
            }.trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun parseErrorMessage(rawJson: String): String? {
        return try {
            JSONObject(rawJson).optJSONObject("error")?.optString("message")
        } catch (_: Exception) {
            null
        }
    }
}
