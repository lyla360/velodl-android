package com.velodl.app.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

enum class AiProvider(val id: String, val label: String) {
    AUTO("AUTO", "تلقائي (Gemini ← Groq ← OpenCode)"),
    GEMINI("GEMINI", "Gemini"),
    GROQ("GROQ", "Groq"),
    OPENCODE("OPENCODE", "OpenCode / Custom");

    companion object {
        fun fromId(raw: String): AiProvider =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

data class AiCompletionResult(
    val text: String,
    val providerUsed: AiProvider,
    val estimatedTokens: Int
)

/**
 * Lightweight Gemini + Groq client over HttpURLConnection (no heavy SDKs).
 * Supports automatic fallback when the primary provider returns 429/5xx or fails.
 */
class AiClient(
    private val keyStore: AiKeyStore,
    private val onUsage: (requests: Int, tokens: Int) -> Unit = { _, _ -> }
) {

    fun complete(
        prompt: String,
        systemInstruction: String = "",
        providerMode: AiProvider = AiProvider.AUTO,
        geminiModel: String = DEFAULT_GEMINI_MODEL,
        groqModel: String = DEFAULT_GROQ_MODEL,
        opencodeBaseUrl: String = DEFAULT_OPENCODE_BASE_URL,
        opencodeModel: String = DEFAULT_OPENCODE_MODEL,
        temperature: Double = 0.2
    ): Result<AiCompletionResult> {
        val geminiKey = keyStore.getGeminiKey()
        val groqKey = keyStore.getGroqKey()
        val opencodeKey = keyStore.getOpenCodeKey()
        val normalizedOpenCodeUrl = normalizeBaseUrl(opencodeBaseUrl)

        val chain = when (providerMode) {
            AiProvider.GEMINI -> if (geminiKey.isNotBlank()) listOf(AiProvider.GEMINI to geminiKey) else emptyList()
            AiProvider.GROQ -> if (groqKey.isNotBlank()) listOf(AiProvider.GROQ to groqKey) else emptyList()
            AiProvider.OPENCODE -> if (normalizedOpenCodeUrl.isNotBlank()) listOf(AiProvider.OPENCODE to opencodeKey) else emptyList()
            AiProvider.AUTO -> buildList {
                if (geminiKey.isNotBlank()) add(AiProvider.GEMINI to geminiKey)
                if (groqKey.isNotBlank()) add(AiProvider.GROQ to groqKey)
                // Always allow OpenCode / custom OpenAI-compatible URL even WITHOUT an API key (free endpoints!)
                if (normalizedOpenCodeUrl.isNotBlank() && (opencodeKey.isNotBlank() || !normalizedOpenCodeUrl.equals(DEFAULT_OPENCODE_BASE_URL, ignoreCase = true))) {
                    add(AiProvider.OPENCODE to opencodeKey)
                }
            }
        }

        if (chain.isEmpty()) {
            return Result.failure(
                IllegalStateException("أضف مفتاح Gemini أو Groq أو رابط OpenCode/Custom أولاً من الإعدادات → الذكاء الاصطناعي")
            )
        }

        var lastError: Throwable? = null
        for ((provider, key) in chain) {
            val attempt = when (provider) {
                AiProvider.GEMINI -> callGemini(
                    apiKey = key,
                    model = geminiModel.ifBlank { DEFAULT_GEMINI_MODEL },
                    prompt = prompt,
                    systemInstruction = systemInstruction,
                    temperature = temperature
                )
                AiProvider.GROQ -> callOpenAiCompatible(
                    provider = AiProvider.GROQ,
                    endpoint = "https://api.groq.com/openai/v1/chat/completions",
                    apiKey = key,
                    model = groqModel.ifBlank { DEFAULT_GROQ_MODEL },
                    prompt = prompt,
                    systemInstruction = systemInstruction,
                    temperature = temperature
                )
                AiProvider.OPENCODE -> callOpenAiCompatible(
                    provider = AiProvider.OPENCODE,
                    endpoint = "$normalizedOpenCodeUrl/chat/completions",
                    apiKey = key,
                    model = opencodeModel.ifBlank { DEFAULT_OPENCODE_MODEL },
                    prompt = prompt,
                    systemInstruction = systemInstruction,
                    temperature = temperature
                )
                AiProvider.AUTO -> continue
            }
            if (attempt.isSuccess) {
                val res = attempt.getOrThrow()
                onUsage(1, res.estimatedTokens)
                return attempt
            }
            lastError = attempt.exceptionOrNull()
        }

        return Result.failure(
            lastError ?: IllegalStateException("تعذر الاتصال بمزود الذكاء الاصطناعي")
        )
    }

    fun testConnection(
        provider: AiProvider,
        apiKeyOverride: String,
        model: String,
        baseUrlOverride: String = DEFAULT_OPENCODE_BASE_URL
    ): Result<String> {
        val key = apiKeyOverride.trim().ifBlank {
            when (provider) {
                AiProvider.GEMINI -> keyStore.getGeminiKey()
                AiProvider.GROQ -> keyStore.getGroqKey()
                AiProvider.OPENCODE -> keyStore.getOpenCodeKey()
                AiProvider.AUTO -> return Result.failure(IllegalArgumentException("اختر مزوداً محدداً للاختبار"))
            }
        }
        if (provider != AiProvider.OPENCODE && key.isBlank()) {
            return Result.failure(IllegalStateException("أدخل المفتاح أولاً قبل الاختبار"))
        }
        val ping = "Reply with only the single word: OK"
        val cleanBase = normalizeBaseUrl(baseUrlOverride)
        val resolvedModel = model.ifBlank {
            when (provider) {
                AiProvider.GEMINI -> DEFAULT_GEMINI_MODEL
                AiProvider.GROQ -> DEFAULT_GROQ_MODEL
                AiProvider.OPENCODE -> DEFAULT_OPENCODE_MODEL
                AiProvider.AUTO -> ""
            }
        }
        val res = when (provider) {
            AiProvider.GEMINI -> callGemini(key, resolvedModel, ping, "", null)
            AiProvider.GROQ -> callOpenAiCompatible(
                AiProvider.GROQ, "https://api.groq.com/openai/v1/chat/completions", key, resolvedModel, ping, "", 0.0
            )
            AiProvider.OPENCODE -> callOpenAiCompatible(
                AiProvider.OPENCODE, "$cleanBase/chat/completions", key, resolvedModel, ping, "", 0.0
            )
            AiProvider.AUTO -> return Result.failure(IllegalArgumentException("اختر مزوداً محدداً"))
        }
        return res.map { "متصل بنجاح (${provider.label} • $resolvedModel)" }
    }

    /**
     * Fetches the live list of active models directly from the user's Gemini, Groq, or OpenCode/Custom account.
     */
    fun listAvailableModels(
        provider: AiProvider,
        apiKeyOverride: String,
        baseUrlOverride: String = DEFAULT_OPENCODE_BASE_URL,
        freeOnly: Boolean = true
    ): Result<List<String>> = runCatching {
        val key = apiKeyOverride.trim().ifBlank {
            when (provider) {
                AiProvider.GEMINI -> keyStore.getGeminiKey()
                AiProvider.GROQ -> keyStore.getGroqKey()
                AiProvider.OPENCODE -> keyStore.getOpenCodeKey()
                AiProvider.AUTO -> throw IllegalArgumentException("اختر مزوداً محدداً")
            }
        }
        if (provider != AiProvider.OPENCODE && key.isBlank()) {
            throw IllegalStateException("أدخل المفتاح أولاً قبل جلب النماذج")
        }

        when (provider) {
            AiProvider.GEMINI -> {
                val url = "https://generativelanguage.googleapis.com/v1beta/models?key=$key&pageSize=100"
                val raw = getJson(url, emptyMap())
                val arr = JSONObject(raw).optJSONArray("models") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
                        var supportsGen = false
                        for (j in 0 until methods.length()) {
                            if (methods.optString(j) == "generateContent") { supportsGen = true; break }
                        }
                        if (!supportsGen) continue
                        val name = obj.optString("name").removePrefix("models/").trim()
                        if (name.isNotBlank() && !name.contains("embedding", ignoreCase = true) && !name.contains("imagen", ignoreCase = true)) {
                            add(name)
                        }
                    }
                }.distinct().sortedWith(
                    compareByDescending<String> { it.contains("flash-latest") || it.contains("flash") }
                        .thenByDescending { it }
                )
            }
            AiProvider.GROQ -> {
                val raw = getJson(
                    "https://api.groq.com/openai/v1/models",
                    mapOf("Authorization" to "Bearer $key")
                )
                val arr = JSONObject(raw).optJSONArray("data") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").trim()
                        if (id.isBlank()) continue
                        val isAudioOrSafety = id.contains("whisper", true) ||
                            id.contains("guard", true) ||
                            id.contains("tts", true) ||
                            id.contains("embed", true) ||
                            id.contains("playai", true)
                        if (!isAudioOrSafety) add(id)
                    }
                }.distinct().sortedWith(
                    compareByDescending<String> { it.contains("gpt-oss") || it.contains("qwen") }
                        .thenBy { it }
                )
            }
            AiProvider.OPENCODE -> {
                val cleanBase = normalizeBaseUrl(baseUrlOverride)
                val headers = buildMap {
                    if (key.isNotBlank()) put("Authorization", "Bearer $key")
                    if (cleanBase.contains("openrouter.ai", ignoreCase = true)) {
                        put("HTTP-Referer", "https://github.com/lyla360/velodl-android")
                        put("X-Title", "VeloDL")
                    }
                }
                val raw = getJson("$cleanBase/models", headers)
                val arr = JSONObject(raw).optJSONArray("data") ?: JSONArray()
                val allModels = mutableListOf<String>()
                val freeModels = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    if (id.isBlank()) continue
                    if (id.contains("embed", true) || id.contains("whisper", true) || id.contains("tts", true) || id.contains("guard", true)) {
                        continue
                    }
                    allModels.add(id)
                    val pricing = obj.optJSONObject("pricing")
                    val promptPrice = pricing?.optString("prompt")?.trim()
                    val completionPrice = pricing?.optString("completion")?.trim()
                    if (isFreeOpenAiModel(id, promptPrice, completionPrice)) {
                        freeModels.add(id)
                    }
                }
                val chosen = if (freeOnly && freeModels.isNotEmpty()) freeModels else allModels
                chosen.distinct().sortedWith(
                    compareByDescending<String> { it.contains(":free", true) || it.contains("free", true) || it.contains("flash", true) }
                        .thenBy { it }
                )
            }
            AiProvider.AUTO -> emptyList()
        }
    }

    private fun callGemini(
        apiKey: String,
        model: String,
        prompt: String,
        systemInstruction: String,
        temperature: Double?
    ): Result<AiCompletionResult> = runCatching {
        val cleanModel = model.trim().removePrefix("models/")
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent?key=${apiKey.trim()}"
        val payload = JSONObject().apply {
            if (systemInstruction.isNotBlank()) {
                put("system_instruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                })
            }
            put("contents", JSONArray().put(
                JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                }
            ))
            // Gemini 3.6+ / 4.x / latest / helium reject or ignore custom temperature overrides
            val omitTemp = cleanModel.contains("gemini-3.6") ||
                cleanModel.contains("gemini-3.7") ||
                cleanModel.contains("gemini-3.8") ||
                cleanModel.contains("gemini-4") ||
                cleanModel.contains("gemini-5") ||
                cleanModel.contains("helium") ||
                cleanModel.contains("latest")
            if (temperature != null && !omitTemp) {
                put("generationConfig", JSONObject().apply {
                    put("temperature", temperature)
                })
            }
        }

        val responseBody = postJson(endpoint, payload.toString(), headers = emptyMap())
        val json = JSONObject(responseBody)
        val candidates = json.optJSONArray("candidates")
        val text = candidates
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?.optJSONObject(0)
            ?.optString("text")
            ?.trim()
            .orEmpty()
        if (text.isBlank()) {
            throw IOException("رد فارغ من Gemini")
        }
        val usage = json.optJSONObject("usageMetadata")?.optInt("totalTokenCount", 0) ?: 0
        val estimated = if (usage > 0) usage else ((prompt.length + text.length) / 4).coerceAtLeast(1)
        AiCompletionResult(text = text, providerUsed = AiProvider.GEMINI, estimatedTokens = estimated)
    }

    private fun callOpenAiCompatible(
        provider: AiProvider,
        endpoint: String,
        apiKey: String,
        model: String,
        prompt: String,
        systemInstruction: String,
        temperature: Double
    ): Result<AiCompletionResult> = runCatching {
        val messages = JSONArray().apply {
            if (systemInstruction.isNotBlank()) {
                put(JSONObject().put("role", "system").put("content", systemInstruction))
            }
            put(JSONObject().put("role", "user").put("content", prompt))
        }
        val payload = JSONObject().apply {
            put("model", model.trim())
            put("messages", messages)
            put("temperature", temperature)
        }
        val headers = buildMap {
            if (apiKey.isNotBlank()) put("Authorization", "Bearer ${apiKey.trim()}")
            if (endpoint.contains("openrouter.ai", ignoreCase = true)) {
                put("HTTP-Referer", "https://github.com/lyla360/velodl-android")
                put("X-Title", "VeloDL")
            }
        }
        val responseBody = postJson(
            urlStr = endpoint,
            body = payload.toString(),
            headers = headers
        )
        val json = JSONObject(responseBody)
        val text = json.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content")
            ?.trim()
            .orEmpty()
        if (text.isBlank()) {
            throw IOException("رد فارغ من ${provider.label}")
        }
        val usage = json.optJSONObject("usage")?.optInt("total_tokens", 0) ?: 0
        val estimated = if (usage > 0) usage else ((prompt.length + text.length) / 4).coerceAtLeast(1)
        AiCompletionResult(text = text, providerUsed = provider, estimatedTokens = estimated)
    }

    private fun getJson(urlStr: String, headers: Map<String, String>): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val hint = when (code) {
                    401, 403 -> "مفتاح API غير صالح أو مرفوض ($code)"
                    429 -> "تم تجاوز حد الطلبات ($code)"
                    else -> "خطأ من الخادم ($code): ${text.take(180)}"
                }
                throw IOException(hint)
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun postJson(urlStr: String, body: String, headers: Map<String, String>): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val hint = when (code) {
                    401, 403 -> "مفتاح API غير صالح أو مرفوض ($code)"
                    429 -> "تم تجاوز حد الطلبات ($code)"
                    else -> "خطأ من الخادم ($code): ${text.take(180)}"
                }
                throw IOException(hint)
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-flash-latest"
        const val DEFAULT_GROQ_MODEL = "openai/gpt-oss-120b"
        const val DEFAULT_OPENCODE_BASE_URL = "https://opencode.ai/zen/v1"
        const val OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1"
        const val POLLINATIONS_BASE_URL = "https://text.pollinations.ai/openai"
        const val DEFAULT_OPENCODE_MODEL = "big-pickle"

        /** Returns true if a model from OpenRouter/OpenCode/OpenAI-compatible /models is free. */
        fun isFreeOpenAiModel(id: String, promptPrice: String? = null, completionPrice: String? = null): Boolean {
            val lower = id.lowercase()
            if (lower.endsWith(":free") || lower.contains("-free") || lower.contains("/free") || lower == "free" || lower == "big-pickle") {
                return true
            }
            val pZero = promptPrice != null && (promptPrice.toDoubleOrNull() == 0.0)
            val cZero = completionPrice != null && (completionPrice.toDoubleOrNull() == 0.0)
            return pZero && cZero
        }

        /** Cleans pasted OpenAI-compatible base URLs (adds https://, strips /chat/completions or /models). */
        fun normalizeBaseUrl(raw: String): String {
            var u = raw.trim()
            if (u.isBlank()) return DEFAULT_OPENCODE_BASE_URL
            if (!u.startsWith("http://", ignoreCase = true) && !u.startsWith("https://", ignoreCase = true)) {
                u = "https://$u"
            }
            u = u.trimEnd('/')
            if (u.endsWith("/chat/completions", ignoreCase = true)) {
                u = u.substring(0, u.length - "/chat/completions".length)
            } else if (u.endsWith("/models", ignoreCase = true)) {
                u = u.substring(0, u.length - "/models".length)
            }
            return u.trimEnd('/')
        }

        val GEMINI_MODELS = listOf(
            "gemini-flash-latest",
            "gemini-3.8-flash",
            "gemini-3.5-flash-lite",
            "gemini-4-neon"
        )
        val GROQ_MODELS = listOf(
            "openai/gpt-oss-120b",
            "openai/gpt-oss-20b",
            "qwen/qwen3.8-27b"
        )
        val OPENCODE_MODELS = listOf(
            "big-pickle",
            "deepseek-r1-free",
            "mimo-v2-flash-free"
        )

        val RETIRED_GROQ_MODELS = setOf(
            "llama-3.3-70b-versatile",
            "llama-3.1-8b-instant",
            "qwen/qwen3-32b"
        )
        val RETIRED_GEMINI_MODELS = setOf(
            "gemini-2.5-flash",
            "gemini-2.5-flash-lite",
            "gemini-2.0-flash",
            "gemini-1.5-flash"
        )
    }
}
