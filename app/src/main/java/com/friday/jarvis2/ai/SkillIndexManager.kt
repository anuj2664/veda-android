package com.friday.jarvis2.ai

import android.content.Context
import org.json.JSONArray
import java.util.Locale

data class IndexedSkillMatch(
    val id: Int,
    val code: String,
    val title: String,
    val categoryId: String,
    val categoryName: String,
    val score: Double
)

private data class SkillCategoryBucket(
    val id: String,
    val name: String,
    val channels: Set<String>,
    val skills: List<Pair<Int, String>>
)

/**
 * Dynamic 1040-skill (20 categories) retriever backed by assets/veda_skills_1040.json.
 * Strictly loads only 3-5 relevant skills per request based on intent & channel
 * so the Gemini system prompt stays fast, focused, and token-efficient.
 */
object SkillIndexManager {
    private const val ASSET_FILE = "veda_skills_1040.json"

    @Volatile
    private var cachedCategories: List<SkillCategoryBucket>? = null

    private val categoryAliases: Map<String, List<String>> = mapOf(
        "tone" to listOf("angry", "anger", "gussa", "calm", "shant", "sorry", "maaf", "upset", "frustrated", "rude", "polite", "respect", "mood", "emotion", "stress", "urgent", "jaldi", "greeting", "namaste", "thanks", "motivate"),
        "clarity" to listOf("summary", "summarize", "short", "brief", "tldr", "explain", "samjhao", "simple", "eli5", "step", "steps", "list", "checklist", "compare", "pros", "cons", "table", "notes", "timeline", "priority", "faq"),
        "voice_call" to listOf("call", "calling", "phone", "ring", "dial", "callback", "missed", "voicemail", "speak", "voice", "bolo", "audio", "number", "ivr", "hold", "transfer", "caller", "spam", "dnd", "transcript", "repeat"),
        "messaging" to listOf("whatsapp", "email", "mail", "message", "msg", "sms", "reply", "bhej", "bhejo", "send", "draft", "subject", "forward", "chat", "group", "template", "inbox", "followup", "text"),
        "support_csc" to listOf("refund", "return", "ticket", "complaint", "issue", "problem", "status", "track", "kyc", "aadhaar", "aadhar", "pan", "csc", "form", "apply", "certificate", "ration", "voter", "passport", "grievance", "support", "customer", "portal", "document", "claim"),
        "commerce" to listOf("price", "daam", "cost", "rate", "order", "cod", "buy", "sell", "sale", "shop", "product", "discount", "offer", "coupon", "stock", "shipping", "delivery", "brand", "marketing", "review", "upsell"),
        "negotiation" to listOf("negotiate", "deal", "bargain", "margin", "budget", "quote", "proposal", "contract", "bulk", "wholesale", "counter", "pitch", "outreach", "partnership", "lead", "close", "expensive", "mahanga", "sasta", "vendor", "supplier"),
        "technical" to listOf("sop", "handover", "tolerance", "defect", "shift", "maintenance", "log", "postmortem", "commit", "readme", "regex", "triage", "downtime", "rollback", "backup"),
        "scheduling" to listOf("meeting", "schedule", "calendar", "book", "appointment", "time", "date", "today", "aaj", "tomorrow", "kal", "reminder", "remind", "alarm", "yaad", "train", "pnr", "flight", "hotel", "travel", "deadline", "reschedule", "morning", "evening"),
        "compliance" to listOf("consent", "confirm", "confirmation", "sensitive", "policy", "gdpr", "pii", "redact", "accessibility", "disclaimer", "hallucination", "moderation", "emergency", "delete", "erase", "reset", "override", "audit"),
        "trading" to listOf("trade", "trading", "stock", "share", "nifty", "banknifty", "sensex", "candlestick", "doji", "hammer", "rsi", "macd", "bollinger", "vwap", "ema", "sma", "fibonacci", "breakout", "intraday", "swing", "scalping", "options", "greeks", "straddle", "pcr", "stoploss", "backtest", "sharpe", "crypto", "forex", "gold", "crude", "ipo", "dcf", "portfolio", "fomo", "quant"),
        "ml_ai" to listOf("ml", "ai", "machine", "learning", "deep", "neural", "cnn", "rnn", "transformer", "attention", "xgboost", "lightgbm", "catboost", "svm", "kmeans", "pca", "smote", "lora", "qlora", "rag", "vector", "faiss", "chroma", "pinecone", "embedding", "bm25", "agent", "pydantic", "shap", "lime", "overfitting", "yolo", "opencv", "nlp", "whisper", "tts", "lstm", "quantization", "onnx", "mlflow", "llm"),
        "cybersecurity" to listOf("cyber", "security", "hack", "hacking", "nmap", "owasp", "cvss", "sqli", "injection", "xss", "csrf", "jwt", "mfa", "2fa", "phishing", "scam", "fraud", "ssl", "tls", "firewall", "dns", "aes", "rsa", "ssh", "malware", "siem", "pentest", "osint", "wpa3", "vpn", "zerotrust", "ransomware", "simswap", "dpdp", "wireshark", "ctf", "passkey", "otp", "password"),
        "software_dev" to listOf("code", "coding", "python", "javascript", "typescript", "react", "nextjs", "tailwind", "node", "express", "fastapi", "flask", "sql", "nosql", "mongodb", "firestore", "git", "github", "cicd", "pytest", "jest", "webhook", "oauth", "firebase", "websocket", "android", "flutter", "kotlin", "sqlite", "redis", "graphql", "playwright", "nginx", "cors", "seo", "razorpay"),
        "data_science" to listOf("data", "analytics", "bi", "kpi", "cte", "pandas", "numpy", "excel", "xlookup", "powerquery", "cohort", "retention", "funnel", "abtest", "pvalue", "correlation", "rfm", "churn", "forecast", "cac", "ltv", "dashboard", "chart", "sheets", "etl", "warehouse", "pareto", "variance", "parquet", "csv", "okr", "scorecard"),
        "cloud_devops" to listOf("cloud", "devops", "docker", "compose", "kubernetes", "k8s", "bash", "cron", "gcp", "aws", "azure", "vm", "s3", "gcs", "serverless", "lambda", "cloudrun", "loadbalancer", "systemd", "prometheus", "grafana", "terraform", "powershell", "canary", "cdn", "wireguard", "ping", "curl", "adb", "wsl2", "wifi", "bluetooth", "battery", "brightness", "setting", "settings", "storage"),
        "automation" to listOf("automation", "automate", "wake", "wakeword", "veda", "jarvis", "deeplink", "morning", "briefing", "evening", "clipboard", "ocr", "screenshot", "zapier", "n8n", "folder", "pdf", "habit", "streak", "expense", "music", "shortcut", "offline", "undo", "persona", "timer", "alarm", "grocery", "subscription", "flashlight", "volume"),
        "business_finance" to listOf("business", "finance", "lean", "canvas", "gst", "hsn", "sac", "invoice", "pnl", "profit", "loss", "balance", "cashflow", "breakeven", "roas", "markup", "upi", "reconciliation", "sku", "reorder", "rto", "swot", "loyalty", "budget", "sip", "loan", "emi", "credit", "cibil", "insurance", "tax", "80c", "80d", "freelance", "nda", "pitchdeck", "runway", "salary", "retirement"),
        "manufacturing_vmc" to listOf("vmc", "cnc", "gcode", "mcode", "g00", "g01", "g02", "g03", "g54", "g59", "m03", "m06", "offset", "feed", "speed", "rpm", "chipload", "cycle", "blueprint", "gdt", "tolerance", "micrometer", "vernier", "coolant", "chatter", "fixture", "clamping", "spindle", "fai", "spc", "scrap", "ppe", "loto", "oee", "deburring", "thread", "tap", "chamfer", "hydraulic", "ncr", "iso", "kaizen", "5s", "datum", "calibration", "machining"),
        "research_life" to listOf("research", "factcheck", "citation", "study", "exam", "padhai", "revision", "flashcard", "feynman", "essay", "grammar", "translate", "hinglish", "resume", "cv", "ats", "interview", "pomodoro", "journal", "eisenhower", "mindmap", "book", "podcast", "rail", "firstaid", "112", "108", "meal", "sleep", "posture", "workout", "festival", "cpgrams", "rti", "consumer", "telecom", "slide", "career")
    )

    private val sensitiveKeywords = setOf(
        "otp", "password", "pin", "cvv", "scam", "fraud", "phishing", "delete", "erase",
        "confirm", "send", "bhej", "bhejo", "call", "bank", "upi", "wifi", "bluetooth",
        "dnd", "brightness", "emergency", "setting", "settings", "reset", "transfer", "112", "108"
    )

    private val channelDefaults: Map<String, List<Int>> = mapOf(
        "chat" to listOf(12, 71, 471, 2),
        "voice" to listOf(137, 122, 138, 12),
        "call" to listOf(125, 137, 122, 141),
        "messaging" to listOf(171, 103, 186, 482),
        "whatsapp" to listOf(171, 172, 103, 482),
        "email" to listOf(158, 103, 64, 482)
    )

    private fun loadCategories(context: Context): List<SkillCategoryBucket> {
        cachedCategories?.let { return it }
        synchronized(this) {
            cachedCategories?.let { return it }
            return try {
                val raw = context.applicationContext.assets.open(ASSET_FILE).bufferedReader().use { it.readText() }
                val arr = JSONArray(raw)
                val parsed = mutableListOf<SkillCategoryBucket>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.optString("id")
                    val name = obj.optString("name")
                    val chArr = obj.optJSONArray("channels")
                    val channels = mutableSetOf<String>()
                    if (chArr != null) {
                        for (c in 0 until chArr.length()) {
                            channels.add(chArr.optString(c).lowercase(Locale.US))
                        }
                    }
                    val skillsArr = obj.optJSONArray("skills")
                    val skills = mutableListOf<Pair<Int, String>>()
                    if (skillsArr != null) {
                        for (s in 0 until skillsArr.length()) {
                            val so = skillsArr.getJSONObject(s)
                            skills.add(so.optInt("id") to so.optString("title"))
                        }
                    }
                    parsed.add(SkillCategoryBucket(id, name, channels, skills))
                }
                cachedCategories = parsed
                parsed
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    private fun tokenize(text: String): List<String> {
        return text.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }
    }

    private fun findById(categories: List<SkillCategoryBucket>, targetId: Int): IndexedSkillMatch? {
        for (cat in categories) {
            val found = cat.skills.firstOrNull { it.first == targetId } ?: continue
            return IndexedSkillMatch(
                id = found.first,
                code = found.first.toString().padStart(4, '0'),
                title = found.second,
                categoryId = cat.id,
                categoryName = cat.name,
                score = 1.0
            )
        }
        return null
    }

    fun selectRelevantSkills(
        context: Context,
        query: String,
        channel: String = "chat",
        maxCount: Int = 5
    ): List<IndexedSkillMatch> {
        val categories = loadCategories(context)
        if (categories.isEmpty()) return emptyList()

        val limit = maxCount.coerceIn(3, 5)
        val normalizedChannel = channel.lowercase(Locale.US)
        val lowerQuery = query.lowercase(Locale.US)
        val tokens = tokenize(query)
        val tokenSet = tokens.toSet()

        if (tokens.isEmpty()) {
            val defaults = channelDefaults[normalizedChannel] ?: channelDefaults.getValue("chat")
            return defaults.take(limit).mapNotNull { findById(categories, it) }
        }

        val categoryScores = mutableMapOf<String, Double>()
        for (cat in categories) {
            var score = if (cat.channels.contains(normalizedChannel)) 2.0 else 0.0
            val aliases = categoryAliases[cat.id].orEmpty()
            for (alias in aliases) {
                if (tokenSet.contains(alias)) {
                    score += 3.2
                } else if (alias.length >= 4 && lowerQuery.contains(alias)) {
                    score += 1.6
                }
            }
            categoryScores[cat.id] = score
        }

        val scored = mutableListOf<IndexedSkillMatch>()
        for (cat in categories) {
            val catBase = categoryScores[cat.id] ?: 0.0
            val catNameTokens = tokenize(cat.name).toSet()
            for ((skillId, title) in cat.skills) {
                val titleLower = title.lowercase(Locale.US)
                val titleTokens = tokenize(title)
                var score = catBase * 0.45

                for (token in tokens) {
                    when {
                        titleTokens.contains(token) -> score += 5.2
                        token.length >= 4 && titleLower.contains(token) -> score += 2.8
                        catNameTokens.contains(token) -> score += 1.2
                    }
                }

                if ((lowerQuery.contains("angry") || lowerQuery.contains("gussa")) && skillId == 1) score += 8.0
                if ((lowerQuery.contains("otp") || lowerQuery.contains("password")) && skillId == 475) score += 12.0
                if ((lowerQuery.contains("scam") || lowerQuery.contains("fraud")) && skillId == 474) score += 12.0
                if ((lowerQuery.contains("emergency") || lowerQuery.contains("ambulance") || lowerQuery.contains("police") || lowerQuery.contains("112")) && skillId == 499) score += 12.0
                if ((lowerQuery.contains("refund") || lowerQuery.contains("return")) && skillId == 211) score += 6.0
                if (lowerQuery.contains("hinglish") && skillId == 122) score += 6.0
                if ((lowerQuery.contains("call") || normalizedChannel == "call") && skillId == 137) score += 3.0
                if ((lowerQuery.contains("confirm") || lowerQuery.contains("setting")) && skillId == 471) score += 7.0
                if ((lowerQuery.contains("whatsapp") || lowerQuery.contains("email") || lowerQuery.contains("bhej")) && skillId == 482) score += 6.0
                if ((lowerQuery.contains("delete") || lowerQuery.contains("erase") || lowerQuery.contains("reset")) && skillId == 481) score += 8.0
                if ((lowerQuery.contains("rsi") && skillId == 525) || (lowerQuery.contains("macd") && skillId == 526)) score += 9.0
                if ((lowerQuery.contains("rag") && skillId == 594) || (lowerQuery.contains("lora") && skillId == 592)) score += 9.0
                if ((lowerQuery.contains("owasp") && skillId == 627) || (lowerQuery.contains("xss") && skillId == 629)) score += 9.0
                if ((lowerQuery.contains("gst") && skillId == 886) || (lowerQuery.contains("sip") && skillId == 913) || (lowerQuery.contains("emi") && skillId == 914)) score += 8.0
                if ((lowerQuery.contains("g54") && skillId == 939) || (lowerQuery.contains("gcode") && skillId == 937) || (lowerQuery.contains("oee") && skillId == 966)) score += 9.0
                if ((lowerQuery.contains("resume") && skillId == 999) || (lowerQuery.contains("rti") && skillId == 1030) || (lowerQuery.contains("cpgrams") && skillId == 1029)) score += 8.0

                if (score > 0.5) {
                    scored.add(
                        IndexedSkillMatch(
                            id = skillId,
                            code = skillId.toString().padStart(4, '0'),
                            title = title,
                            categoryId = cat.id,
                            categoryName = cat.name,
                            score = score
                        )
                    )
                }
            }
        }

        scored.sortWith(compareByDescending<IndexedSkillMatch> { it.score }.thenBy { it.id })

        val picked = mutableListOf<IndexedSkillMatch>()
        val perCategory = mutableMapOf<String, Int>()
        for (candidate in scored) {
            if (picked.size >= limit) break
            val count = perCategory[candidate.categoryId] ?: 0
            if (count >= 2 && candidate.score < 9.0) continue
            picked.add(candidate)
            perCategory[candidate.categoryId] = count + 1
        }

        val needsSafety = sensitiveKeywords.any { kw ->
            tokenSet.contains(kw) || (kw.length >= 4 && lowerQuery.contains(kw))
        }
        if (needsSafety && picked.none { it.categoryId == "compliance" }) {
            val safetyId = when {
                lowerQuery.contains("otp") || lowerQuery.contains("password") -> 475
                lowerQuery.contains("scam") || lowerQuery.contains("fraud") -> 474
                lowerQuery.contains("emergency") || lowerQuery.contains("112") || lowerQuery.contains("108") -> 499
                lowerQuery.contains("delete") || lowerQuery.contains("erase") -> 481
                lowerQuery.contains("send") || lowerQuery.contains("bhej") -> 482
                else -> 471
            }
            findById(categories, safetyId)?.let { safetySkill ->
                if (picked.size >= limit) picked[picked.lastIndex] = safetySkill else picked.add(safetySkill)
            }
        }

        val defaults = channelDefaults[normalizedChannel] ?: channelDefaults.getValue("chat")
        for (id in defaults) {
            if (picked.size >= minOf(3, limit)) break
            if (picked.none { it.id == id }) {
                findById(categories, id)?.let { picked.add(it) }
            }
        }

        return picked.take(limit)
    }

    fun buildPromptBlock(
        context: Context,
        query: String,
        channel: String = "chat",
        maxCount: Int = 5
    ): String {
        val selected = selectRelevantSkills(context, query, channel, maxCount)
        if (selected.isEmpty()) return ""
        val lines = selected.joinToString("\n") { "- [#${it.code}] ${it.title} (${it.categoryName})" }
        return "Active Skills (apply strictly; dynamically loaded from 1040-skill index):\n$lines"
    }
}
