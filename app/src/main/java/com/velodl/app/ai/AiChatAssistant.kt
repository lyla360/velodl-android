package com.velodl.app.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

data class AiSearchResult(
    val title: String,
    val url: String,
    val channel: String = "",
    val durationSeconds: Long = 0L,
    val thumbnailUrl: String? = null
)

data class AiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val results: List<AiSearchResult> = emptyList(),
    val actionHint: String? = null
)

sealed class AiChatIntent {
    data class Search(
        val query: String,
        val reply: String,
        val audioOnly: Boolean = false,
        val maxHeight: Int? = null,
        val withSubtitles: Boolean = false
    ) : AiChatIntent()

    data class DirectDownload(
        val url: String,
        val reply: String,
        val audioOnly: Boolean = false,
        val maxHeight: Int? = null,
        val withSubtitles: Boolean = false
    ) : AiChatIntent()

    data class OrganizeLibrary(val reply: String) : AiChatIntent()
    data class ReplyOnly(val reply: String) : AiChatIntent()
}

data class SmartRenamePlan(
    val folderName: String,
    val baseFileName: String,
    val reason: String = ""
)

data class LibraryMoveProposal(
    val uriString: String,
    val currentName: String,
    val currentFolder: String,
    val targetFolder: String,
    val newBaseName: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long
) {
    val newFileName: String
        get() = if (extension.isNotBlank()) "$newBaseName.$extension" else newBaseName
}

/**
 * Pure Kotlin parsers for AI chat actions and smart folder/rename plans.
 * Easy to unit test and resilient to markdown code fences or prose around JSON.
 */
object AiActionParser {

    private val json = Json { ignoreUnknownKeys = true }
    private val urlRegex = Regex("""https?://\S+""")

    fun parseChatIntent(rawAiText: String, userMessage: String): AiChatIntent {
        // Fast-path: if the user pasted a direct URL, treat it as direct download immediately.
        val userUrl = urlRegex.find(userMessage)?.value?.trimEnd('.', ',', ')', ']')
        val jsonObj = extractJsonObject(rawAiText)
        if (jsonObj == null) {
            return if (!userUrl.isNullOrBlank()) {
                AiChatIntent.DirectDownload(userUrl, "سأبدأ بتحميل الرابط مباشرة.")
            } else {
                AiChatIntent.ReplyOnly(rawAiText.trim().ifBlank { "لم أفهم الطلب، جرّب صياغة أخرى." })
            }
        }

        val action = jsonObj.str("action", "reply").lowercase()
        val reply = jsonObj.str("reply", "").trim()
        val audioOnly = jsonObj["audio_only"]?.jsonPrimitive?.booleanOrNull ?: false
        val withSubtitles = jsonObj["subtitles"]?.jsonPrimitive?.booleanOrNull ?: false
        val qualityRaw = jsonObj["max_height"]?.jsonPrimitive?.intOrNull?.takeIf { it in 240..2160 }

        return when (action) {
            "search", "search_video", "search_videos" -> {
                val query = jsonObj.str("query", "").trim()
                if (query.isNotBlank()) {
                    AiChatIntent.Search(
                        query = query,
                        reply = reply.ifBlank { "جاري البحث عن: $query" },
                        audioOnly = audioOnly,
                        maxHeight = qualityRaw,
                        withSubtitles = withSubtitles
                    )
                } else {
                    AiChatIntent.ReplyOnly(reply.ifBlank { "ما اسم الفيديو الذي تريد البحث عنه؟" })
                }
            }
            "download", "download_video" -> {
                val url = jsonObj.str("url", "").trim().ifBlank { userUrl.orEmpty() }
                if (url.startsWith("http", ignoreCase = true)) {
                    AiChatIntent.DirectDownload(
                        url = url,
                        reply = reply.ifBlank { "جاري إضافة الفيديو إلى طابور التحميل…" },
                        audioOnly = audioOnly,
                        maxHeight = qualityRaw,
                        withSubtitles = withSubtitles
                    )
                } else {
                    AiChatIntent.ReplyOnly(reply.ifBlank { "لم أجد رابطاً صالحاً للتحميل." })
                }
            }
            "organize", "organize_library" -> AiChatIntent.OrganizeLibrary(
                reply.ifBlank { "سأفحص المكتبة الآن وأقترح ترتيباً ذكياً للمجلدات والأسماء." }
            )
            else -> AiChatIntent.ReplyOnly(reply.ifBlank { rawAiText.trim() })
        }
    }

    fun parseSmartRenamePlan(rawAiText: String, fallbackName: String): SmartRenamePlan? {
        val obj = extractJsonObject(rawAiText) ?: return null
        val folder = sanitizeSegment(obj.str("folder", ""))
        val name = sanitizeSegment(obj.str("filename", obj.str("name", "")))
            .replace(Regex("""(?i)\.(mp4|mkv|webm|mp3|m4a|opus|flac|mov)$"""), "")
            .trim()
        val reason = obj.str("reason", "").trim()
        if (folder.isBlank() && name.isBlank()) return null
        return SmartRenamePlan(
            folderName = folder,
            baseFileName = name.ifBlank { sanitizeSegment(SrtProcessor.cleanRawTitle(fallbackName)) },
            reason = reason
        )
    }

    fun parseBatchOrganization(rawAiText: String): Map<Int, SmartRenamePlan> {
        val cleaned = SrtProcessor.stripCodeFences(rawAiText)
        val start = cleaned.indexOf('[')
        val end = cleaned.lastIndexOf(']')
        if (start == -1 || end <= start) return emptyMap()
        return runCatching {
            val arr = json.parseToJsonElement(cleaned.substring(start, end + 1)) as? JsonArray ?: return@runCatching emptyMap()
            buildMap {
                for (el in arr) {
                    val obj = el as? JsonObject ?: continue
                    val idx = obj["id"]?.jsonPrimitive?.intOrNull ?: continue
                    val folder = sanitizeSegment(obj.str("folder", ""))
                    val name = sanitizeSegment(obj.str("name", ""))
                        .replace(Regex("""(?i)\.(mp4|mkv|webm|mp3|m4a|opus|flac|mov)$"""), "")
                        .trim()
                    if (folder.isNotBlank() || name.isNotBlank()) {
                        put(idx, SmartRenamePlan(folder, name, obj.str("reason", "")))
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun sanitizeSegment(raw: String): String =
        raw.replace(Regex("""[\\/:*?"<>|\r\n]"""), " ")
            .replace(Regex("""\s{2,}"""), " ")
            .trim(' ', '.', '-', '_')
            .take(80)

    private fun extractJsonObject(raw: String): JsonObject? {
        val cleaned = SrtProcessor.stripCodeFences(raw).trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start == -1 || end <= start) return null
        return runCatching { json.parseToJsonElement(cleaned.substring(start, end + 1)) as? JsonObject }.getOrNull()
    }

    private fun JsonObject.str(key: String, fallback: String): String =
        runCatching { this[key]?.jsonPrimitive?.content }.getOrNull() ?: fallback
}
