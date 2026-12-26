package com.friday.jarvis2.ai

import android.content.Context
import com.friday.jarvis2.data.JarvisPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class PendingAction(
    val toolName: String,
    val argsJson: String,
    val promptText: String
)

data class GeminiResponse(
    val text: String,
    val executedActions: List<String> = emptyList(),
    val error: String? = null,
    val modelUsed: String = "",
    val pendingAction: PendingAction? = null
)

data class KeyVerificationResult(
    val activeModel: String,
    val reply: String,
    val availableModels: List<String>
)

class GeminiHelper(private val context: Context) {

    private val prefs by lazy { JarvisPreferences(context.applicationContext) }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun normalizeModelId(raw: String): String =
        raw.trim().removePrefix("models/").ifBlank { DEFAULT_MODEL }

    private fun isSupportedGemini25Plus(modelId: String): Boolean {
        val id = modelId.lowercase()
        if (!id.startsWith("gemini-")) return false
        if (id.startsWith("gemini-1.") || id.startsWith("gemini-2.0") || id == "gemini-pro") return false
        if (id.contains("embedding") || id.contains("imagen") || id.contains("veo") ||
            id.contains("tts") || id.contains("transcribe") || id.contains("image") ||
            id.contains("live-translate") || id.contains("audio-only")
        ) return false
        return id.startsWith("gemini-2.5") ||
            id.startsWith("gemini-3") ||
            id.startsWith("gemini-4") ||
            id.startsWith("gemini-5") ||
            id.startsWith("gemini-helium") ||
            id.startsWith("gemini-flash-latest") ||
            id.startsWith("gemini-pro-latest")
    }

    private fun isModelUnavailableError(code: Int, message: String): Boolean {
        val lower = message.lowercase()
        return code == 404 ||
            lower.contains("no longer available") ||
            lower.contains("not found") ||
            lower.contains("not supported for generatecontent") ||
            lower.contains("deprecated") ||
            lower.contains("unknown model")
    }

    suspend fun listAvailableModels(apiKey: String): Result<List<String>> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("API Key cannot be empty."))
        }
        try {
            val url = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100&key=$cleanKey"
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errMsg = parseErrorMessage(raw) ?: "HTTP ${response.code}"
                    return@withContext Result.failure(IllegalStateException(errMsg))
                }
                val arr = JSONObject(raw).optJSONArray("models") ?: JSONArray()
                val found = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val methods = obj.optJSONArray("supportedGenerationMethods")
                    var supportsGenerate = false
                    if (methods != null) {
                        for (j in 0 until methods.length()) {
                            if (methods.optString(j) == "generateContent") {
                                supportsGenerate = true
                                break
                            }
                        }
                    }
                    if (!supportsGenerate) continue
                    val id = obj.optString("name").removePrefix("models/").trim()
                    if (isSupportedGemini25Plus(id)) {
                        found.add(id)
                    }
                }
                val merged = (found + SUPPORTED_MODELS).distinct()
                Result.success(merged)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verifyApiKey(
        apiKey: String,
        preferredModel: String = prefs.selectedModel
    ): Result<KeyVerificationResult> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("API Key cannot be empty."))
        }
        try {
            val liveModels = listAvailableModels(cleanKey).getOrNull().orEmpty()
            val chosen = normalizeModelId(preferredModel)
            val candidates = (listOf(chosen, DEFAULT_MODEL) + SUPPORTED_MODELS + liveModels).distinct()

            val payload = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", "Reply with exactly: ONLINE"))
                        })
                    })
                })
            }

            var lastError = "No compatible Gemini 2.5+ model responded."
            for (modelId in candidates.take(8)) {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$cleanKey"
                val request = Request.Builder()
                    .url(url)
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()

                client.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        val text = extractText(raw).ifBlank { "ONLINE" }
                        prefs.selectedModel = modelId
                        val available = if (liveModels.isNotEmpty()) liveModels else SUPPORTED_MODELS
                        return@withContext Result.success(
                            KeyVerificationResult(
                                activeModel = modelId,
                                reply = text,
                                availableModels = available
                            )
                        )
                    }
                    val errMsg = parseErrorMessage(raw) ?: "HTTP ${response.code}"
                    lastError = errMsg
                    if (!isModelUnavailableError(response.code, errMsg)) {
                        return@withContext Result.failure(IllegalStateException(errMsg))
                    }
                }
            }
            Result.failure(IllegalStateException(lastError))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun askJarvis(
        apiKey: String,
        userMessage: String,
        language: String = "Hinglish",
        isPhoneCallMode: Boolean = false,
        preferredModel: String = prefs.selectedModel,
        confirmSensitive: Boolean = false
    ): GeminiResponse = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext GeminiResponse(
                text = "Gemini API Key is missing. Please configure it in Settings.",
                error = "Missing API Key"
            )
        }

        val learnedBlock = try {
            SelfImprovementEngine(context.applicationContext).buildPromptBlock()
        } catch (_: Exception) {
            ""
        }

        val activeSkillsBlock = try {
            SkillIndexManager.buildPromptBlock(
                context = context.applicationContext,
                query = userMessage,
                channel = if (isPhoneCallMode) "call" else "chat",
                maxCount = if (isPhoneCallMode) 4 else 5
            )
        } catch (_: Exception) {
            ""
        }

        val baseInstruction = if (isPhoneCallMode) {
            """
            You are Veda, the personal AI assistant of the phone owner.
            Speak naturally, warmly, and briefly (1-2 sentences suitable for Text-to-Speech) in the caller's language ($language / Hindi / English / Hinglish).
            HONESTY RULE: Never pretend to be the human owner. Always state clearly: "Main unka AI assistant Veda bol rahi hoon."
            """.trimIndent()
        } else {
            """
            You are Veda, a respectful, warm, loyal personal AI assistant created by Friday and powered by Google Cloud.
            Rules:
            1. Always address the user respectfully ("sir" / "ji") and match their exact mood (calm, happy, focused, caring, or urgent) and language ($language / Hindi / English / Hinglish).
            2. Small everyday tasks (opening apps, flashlight, alarm, volume, Q&A) should be done immediately without unnecessary questions.
            3. For important actions (calling someone, replying on WhatsApp, sending email, or changing system settings like Wi-Fi, Bluetooth, DND, or brightness), politely ask confirmation once before executing (e.g., "Sir, kya main confirm karun ki...").
            4. Keep spoken replies crisp, natural, and honest — never fake success if a tool requires confirmation or fails.
            5. Learn continuously from past mistakes listed below and never repeat them.
            """.trimIndent()
        }
        val systemInstruction = listOf(baseInstruction, activeSkillsBlock, learnedBlock)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")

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

            val (firstRaw, activeModel) = executeGenerateContentWithFallback(apiKey, payload, preferredModel)
            val root = JSONObject(firstRaw)
            val candidateContent = root.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")

            val parts = candidateContent?.optJSONArray("parts") ?: JSONArray()
            val executedActions = mutableListOf<String>()
            val functionResponseParts = JSONArray()
            var pendingAction: PendingAction? = null

            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                val functionCall = part.optJSONObject("functionCall") ?: continue
                val name = functionCall.optString("name")
                val args = functionCall.optJSONObject("args") ?: JSONObject()

                if (!confirmSensitive && requiresConfirmation(name, args)) {
                    val prompt = buildConfirmationPrompt(name, args)
                    pendingAction = PendingAction(
                        toolName = name,
                        argsJson = args.toString(),
                        promptText = prompt
                    )
                    executedActions.add("PENDING_CONFIRM: $prompt")
                    return@withContext GeminiResponse(
                        text = prompt,
                        executedActions = executedActions,
                        modelUsed = activeModel,
                        pendingAction = pendingAction
                    )
                }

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
                val (secondRaw, _) = executeGenerateContentWithFallback(apiKey, payload, activeModel)
                val finalText = extractText(secondRaw).ifBlank { executedActions.joinToString("\n") }
                return@withContext GeminiResponse(text = finalText, executedActions = executedActions, modelUsed = activeModel)
            }

            val directText = extractText(firstRaw).ifBlank { "Yes sir, boliye main kaise madad karoon?" }
            GeminiResponse(text = directText, executedActions = executedActions, modelUsed = activeModel)
        } catch (e: Exception) {
            GeminiResponse(
                text = "Sorry sir, connection error: ${e.localizedMessage}",
                error = e.localizedMessage
            )
        }
    }

    fun executeConfirmedAction(action: PendingAction): String {
        return try {
            val args = JSONObject(action.argsJson)
            executeTool(action.toolName, args)
        } catch (e: Exception) {
            "FAILED: ${e.localizedMessage}"
        }
    }

    private fun requiresConfirmation(name: String, args: JSONObject): Boolean {
        if (name == "makeCall" || name == "replyToWhatsApp" || name == "sendEmail") return true
        if (name == "changeSetting") {
            val setting = args.optString("setting").trim().lowercase()
            return setting in listOf("wifi", "bluetooth", "dnd", "do not disturb", "brightness")
        }
        return false
    }

    private fun buildConfirmationPrompt(name: String, args: JSONObject): String {
        return when (name) {
            "makeCall" -> "Sir, confirm karein — kya main ${args.optString("target")} ko call laga doon?"
            "replyToWhatsApp" -> "Sir, confirm karein — ${args.optString("sender")} ko WhatsApp par '${args.optString("message")}' bhej doon?"
            "sendEmail" -> "Sir, confirm karein — ${args.optString("to")} ko email bhej doon ('${args.optString("subject")}')?"
            "changeSetting" -> "Sir, confirm karein — kya main ${args.optString("setting")} ko '${args.optString("value")}' kar doon?"
            else -> "Sir, kya main yeh kaam confirm karun?"
        }
    }

    private fun executeTool(name: String, args: JSONObject): String {
        val result = when (name) {
            "openApp" -> DeviceActionExecutor.openApp(context, args.optString("appName"))
            "makeCall" -> DeviceActionExecutor.makeCall(context, args.optString("target"))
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

    private fun executeGenerateContentWithFallback(
        apiKey: String,
        payload: JSONObject,
        preferredModel: String
    ): Pair<String, String> {
        val cleanKey = apiKey.trim()
        val chosen = normalizeModelId(preferredModel)
        val candidates = (listOf(chosen, DEFAULT_MODEL) + SUPPORTED_MODELS).distinct()
        var lastError = "Unable to reach Gemini API."
        for (modelId in candidates) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$cleanKey"
            val request = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    if (modelId != prefs.selectedModel && isSupportedGemini25Plus(modelId)) {
                        prefs.selectedModel = modelId
                    }
                    return Pair(body, modelId)
                }
                val errMsg = parseErrorMessage(body) ?: "HTTP ${response.code}"
                lastError = errMsg
                if (!isModelUnavailableError(response.code, errMsg)) {
                    throw IllegalStateException(errMsg)
                }
            }
        }
        throw IllegalStateException(lastError)
    }

    companion object {
        const val DEFAULT_MODEL = JarvisPreferences.DEFAULT_MODEL
        val SUPPORTED_MODELS = listOf(
            "gemini-3.5-flash-lite",
            "gemini-helium",
            "gemini-4-neon",
            "gemini-4-hydrogen",
            "gemini-4-argon",
            "gemini-4-carbon",
            "gemini-2.5-flash",
            "gemini-2.5-pro",
            "gemini-2.5-flash-lite"
        )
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

        declarations.put(JSONObject().apply {
            put("name", "makeCall")
            put("description", "Calls a contact by name or phone number after confirming with the user.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("target", JSONObject().put("type", "STRING").put("description", "Contact name (e.g. Mom, Rahul) or phone number."))
                })
                put("required", JSONArray().put("target"))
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
