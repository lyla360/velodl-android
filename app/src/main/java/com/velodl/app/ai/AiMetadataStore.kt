package com.velodl.app.ai

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class AiMediaMeta(
    val key: String,
    val originalTitle: String = "",
    val arabicTitle: String = "",
    val aiSubtitlePath: String? = null,
    val subtitleBadge: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

data class AiUsageStats(
    val requestsCount: Int = 0,
    val approxTokens: Long = 0L
)

/**
 * Lightweight local store mapping video URI/path -> Arabic display title + generated AI .ar.srt path.
 * Keeps original filenames and yt-dlp download-archive completely untouched.
 */
class AiMetadataStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file = File(context.filesDir, "ai_metadata.json")
    private val usagePrefs = context.getSharedPreferences("velodl_ai_usage", Context.MODE_PRIVATE)
    val aiSubsDir: File = File(context.filesDir, "ai_subs").apply { mkdirs() }

    private val _entries = MutableStateFlow<Map<String, AiMediaMeta>>(loadFromDisk())
    val entries: StateFlow<Map<String, AiMediaMeta>> = _entries.asStateFlow()

    private val _usage = MutableStateFlow(loadUsage())
    val usage: StateFlow<AiUsageStats> = _usage.asStateFlow()

    fun get(key: String?): AiMediaMeta? {
        if (key.isNullOrBlank()) return null
        return _entries.value[key]
    }

    fun getArabicTitle(key: String?): String? =
        get(key)?.arabicTitle?.takeIf { it.isNotBlank() }

    fun getAiSubtitleFile(key: String?): File? {
        val path = get(key)?.aiSubtitlePath ?: return null
        val f = File(path)
        return if (f.exists() && f.length() > 0L) f else null
    }

    @Synchronized
    fun saveTitle(key: String, originalTitle: String, arabicTitle: String) {
        if (key.isBlank() || arabicTitle.isBlank()) return
        val existing = _entries.value[key]
        val updated = (existing ?: AiMediaMeta(key = key)).copy(
            originalTitle = existing?.originalTitle?.ifBlank { originalTitle } ?: originalTitle,
            arabicTitle = arabicTitle.trim(),
            updatedAt = System.currentTimeMillis()
        )
        put(key, updated)
    }

    @Synchronized
    fun saveSubtitle(key: String, originalTitle: String, subtitleFile: File, badge: String = "AR•AI") {
        if (key.isBlank() || !subtitleFile.exists()) return
        val existing = _entries.value[key]
        val updated = (existing ?: AiMediaMeta(key = key)).copy(
            originalTitle = existing?.originalTitle?.ifBlank { originalTitle } ?: originalTitle,
            aiSubtitlePath = subtitleFile.absolutePath,
            subtitleBadge = badge,
            updatedAt = System.currentTimeMillis()
        )
        put(key, updated)
    }

    @Synchronized
    fun recordUsage(requestsDelta: Int, tokensDelta: Int) {
        val next = AiUsageStats(
            requestsCount = _usage.value.requestsCount + requestsDelta,
            approxTokens = _usage.value.approxTokens + tokensDelta.coerceAtLeast(0)
        )
        _usage.value = next
        usagePrefs.edit()
            .putInt("requests", next.requestsCount)
            .putLong("tokens", next.approxTokens)
            .apply()
    }

    @Synchronized
    fun migrateKey(oldKey: String, newKey: String, originalTitleFallback: String = "") {
        if (oldKey.isBlank() || newKey.isBlank() || oldKey == newKey) return
        val existing = _entries.value[oldKey] ?: return
        val next = _entries.value.toMutableMap()
        next.remove(oldKey)
        next[newKey] = existing.copy(
            key = newKey,
            originalTitle = existing.originalTitle.ifBlank { originalTitleFallback },
            updatedAt = System.currentTimeMillis()
        )
        _entries.value = next
        runCatching { file.writeText(json.encodeToString(next)) }
    }

    @Synchronized
    fun removeKey(key: String) {
        if (key.isBlank() || key !in _entries.value) return
        val next = _entries.value.toMutableMap()
        next.remove(key)
        _entries.value = next
        runCatching { file.writeText(json.encodeToString(next)) }
    }

    @Synchronized
    fun resetUsage() {
        _usage.value = AiUsageStats()
        usagePrefs.edit().clear().apply()
    }

    private fun put(key: String, meta: AiMediaMeta) {
        val next = _entries.value.toMutableMap()
        next[key] = meta
        _entries.value = next
        runCatching {
            file.writeText(json.encodeToString(next))
        }
    }

    private fun loadFromDisk(): Map<String, AiMediaMeta> {
        if (!file.exists()) return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, AiMediaMeta>>(file.readText())
        }.getOrDefault(emptyMap())
    }

    private fun loadUsage(): AiUsageStats = AiUsageStats(
        requestsCount = usagePrefs.getInt("requests", 0),
        approxTokens = usagePrefs.getLong("tokens", 0L)
    )
}
