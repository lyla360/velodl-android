package com.velodl.app.ai

import com.velodl.app.engine.WebSearchResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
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

data class AiLocalFilePreview(
    val uriString: String,
    val displayTitle: String,
    val fileName: String,
    val folderName: String,
    val sizeBytes: Long,
    val isAudio: Boolean
)

data class AiPendingAction(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val description: String,
    val isDestructive: Boolean = false,
    val proposals: List<LibraryMoveProposal> = emptyList(),
    val deleteUris: List<String> = emptyList()
)

data class AiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val results: List<AiSearchResult> = emptyList(),
    val webResults: List<WebSearchResult> = emptyList(),
    val localFiles: List<AiLocalFilePreview> = emptyList(),
    val pendingAction: AiPendingAction? = null,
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

    data class WebSearch(
        val query: String,
        val reply: String
    ) : AiChatIntent()

    data class DirectDownload(
        val url: String,
        val reply: String,
        val audioOnly: Boolean = false,
        val maxHeight: Int? = null,
        val withSubtitles: Boolean = false
    ) : AiChatIntent()

    data class OrganizeLibrary(
        val reply: String,
        val instruction: String = ""
    ) : AiChatIntent()

    data class TranslateLibrary(
        val reply: String,
        val scope: String = "foreign", // foreign | chinese | all
        val renameFilesOnDisk: Boolean = true
    ) : AiChatIntent()

    data class SearchLibrary(
        val query: String,
        val filter: String = "all", // all | foreign | large | audio | video
        val reply: String
    ) : AiChatIntent()

    data class MoveOrRename(
        val matchQuery: String,
        val targetFolder: String,
        val newName: String = "",
        val reply: String
    ) : AiChatIntent()

    data class DeleteFiles(
        val matchQuery: String,
        val reply: String
    ) : AiChatIntent()

    data class CreateFolder(
        val folderName: String,
        val reply: String
    ) : AiChatIntent()

    data class FollowChannel(
        val target: String, // URL or handle or channel name
        val autoDownloadOnWifi: Boolean = false,
        val reply: String
    ) : AiChatIntent()

    data class CheckNewEpisodes(val reply: String) : AiChatIntent()

    data class SaveRule(
        val ruleText: String,
        val reply: String
    ) : AiChatIntent()

    data class UndoLastAction(val reply: String) : AiChatIntent()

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
    val sizeBytes: Long,
    val arabicDisplayTitle: String = ""
) {
    val newFileName: String
        get() = if (extension.isNotBlank()) "$newBaseName.$extension" else newBaseName
}

/**
 * Pure Kotlin parsers for AI chat actions and smart folder/rename plans.
 * Supports all providers (including weaker free models) via strict JSON + deterministic fallback.
 */
object AiActionParser {

    private val json = Json { ignoreUnknownKeys = true }
    private val urlRegex = Regex("""https?://\S+""")

    fun parseChatIntent(rawAiText: String, userMessage: String): AiChatIntent {
        val userUrl = urlRegex.find(userMessage)?.value?.trimEnd('.', ',', ')', ']')
        val jsonObj = extractJsonObject(rawAiText)

        if (jsonObj == null) {
            detectDeterministicFallback(userMessage)?.let { return it }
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

        val parsed = when (action) {
            "search", "search_video", "search_videos", "youtube_search" -> {
                val query = jsonObj.str("query", "").trim()
                if (query.isNotBlank()) {
                    AiChatIntent.Search(
                        query = query,
                        reply = reply.ifBlank { "جاري البحث في YouTube عن: $query" },
                        audioOnly = audioOnly,
                        maxHeight = qualityRaw,
                        withSubtitles = withSubtitles
                    )
                } else AiChatIntent.ReplyOnly(reply.ifBlank { "ما اسم الفيديو الذي تريد البحث عنه؟" })
            }
            "web_search", "search_web", "internet_search" -> {
                val query = jsonObj.str("query", "").trim().ifBlank { userMessage }
                AiChatIntent.WebSearch(
                    query = query,
                    reply = reply.ifBlank { "جاري البحث في الإنترنت عن: $query" }
                )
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
                } else AiChatIntent.ReplyOnly(reply.ifBlank { "لم أجد رابطاً صالحاً للتحميل." })
            }
            "translate_titles", "translate_library", "translate" -> {
                val scope = jsonObj.str("scope", "foreign").lowercase()
                val renameDisk = jsonObj["rename_files"]?.jsonPrimitive?.booleanOrNull ?: true
                AiChatIntent.TranslateLibrary(
                    reply = reply.ifBlank { "سأترجم العناوين الأجنبية للعربية وأعدّل أسماء الملفات على الجهاز." },
                    scope = if (scope in setOf("foreign", "chinese", "all")) scope else "foreign",
                    renameFilesOnDisk = renameDisk
                )
            }
            "search_library", "find_files", "list_files" -> {
                AiChatIntent.SearchLibrary(
                    query = jsonObj.str("query", "").trim(),
                    filter = jsonObj.str("filter", "all").lowercase(),
                    reply = reply.ifBlank { "هذه الملفات المطابقة في مكتبتك:" }
                )
            }
            "move", "move_files", "rename", "rename_files", "move_or_rename" -> {
                AiChatIntent.MoveOrRename(
                    matchQuery = jsonObj.str("match", jsonObj.str("query", "")).trim(),
                    targetFolder = sanitizeSegment(jsonObj.str("folder", "")),
                    newName = sanitizeSegment(jsonObj.str("name", jsonObj.str("filename", ""))),
                    reply = reply.ifBlank { "سأجهّز معاينة النقل/إعادة التسمية للتأكيد قبل التطبيق." }
                )
            }
            "delete", "delete_files" -> {
                AiChatIntent.DeleteFiles(
                    matchQuery = jsonObj.str("match", jsonObj.str("query", "")).trim(),
                    reply = reply.ifBlank { "سأعرض الملفات المطابقة للتأكيد قبل حذفها." }
                )
            }
            "create_folder", "mkdir" -> {
                val folder = sanitizeSegment(jsonObj.str("folder", jsonObj.str("name", "")))
                if (folder.isNotBlank()) {
                    AiChatIntent.CreateFolder(folder, reply.ifBlank { "سأنشئ المجلد «$folder» داخل مجلد التحميل." })
                } else AiChatIntent.ReplyOnly(reply.ifBlank { "ما اسم المجلد المطلوب إنشاؤه؟" })
            }
            "follow_channel", "subscribe", "subscribe_channel" -> {
                val target = jsonObj.str("target", jsonObj.str("url", jsonObj.str("channel", ""))).trim()
                val autoDl = jsonObj["auto_download"]?.jsonPrimitive?.booleanOrNull ?: false
                AiChatIntent.FollowChannel(
                    target = target.ifBlank { userUrl.orEmpty() },
                    autoDownloadOnWifi = autoDl,
                    reply = reply.ifBlank { "سأتابع القناة وأفعّل إشعارات الحلقات الجديدة." }
                )
            }
            "check_episodes", "check_channels", "new_episodes" -> {
                AiChatIntent.CheckNewEpisodes(reply.ifBlank { "جاري فحص القنوات المتابَعة بحثاً عن حلقات جديدة…" })
            }
            "save_rule", "add_rule", "remember_rule" -> {
                val rule = jsonObj.str("rule", "").trim().ifBlank { userMessage }
                AiChatIntent.SaveRule(rule, reply.ifBlank { "تم حفظ القاعدة وسأطبقها عند الترتيب القادم." })
            }
            "undo", "rollback" -> {
                AiChatIntent.UndoLastAction(reply.ifBlank { "سأتراجع عن آخر عملية إعادة تسمية/نقل." })
            }
            "organize", "organize_library" -> AiChatIntent.OrganizeLibrary(
                reply = reply.ifBlank { "سأفحص المكتبة الآن وأقترح ترتيباً ذكياً للمجلدات والأسماء." },
                instruction = jsonObj.str("instruction", userMessage).trim()
            )
            else -> AiChatIntent.ReplyOnly(reply.ifBlank { rawAiText.trim() })
        }

        // Guardrail: if a weak free model mistakenly answers "reply" with "غير متوفرة", catch real user intent!
        if (parsed is AiChatIntent.ReplyOnly) {
            val loweredReply = parsed.reply
            if (loweredReply.contains("غير متوفر") || loweredReply.contains("لا يمكنني")) {
                detectDeterministicFallback(userMessage)?.let { return it }
            }
        }
        return parsed
    }

    /** Catches obvious Arabic commands even if a free model refuses or forgets JSON formatting. */
    fun detectDeterministicFallback(userMessage: String): AiChatIntent? {
        val m = userMessage.trim()
        val lower = m.lowercase()
        return when {
            (lower.contains("ترجم") || lower.contains("ترجمة")) &&
                (lower.contains("عنوان") || lower.contains("عناوين") || lower.contains("ملف") || lower.contains("مكتبة") || lower.contains("صيني") || lower.contains("اجنب") || lower.contains("أجنب")) -> {
                val scope = when {
                    lower.contains("صيني") -> "chinese"
                    lower.contains("كل") && !lower.contains("الأجنب") -> "all"
                    else -> "foreign"
                }
                AiChatIntent.TranslateLibrary(
                    reply = "حاضر! سأترجم العناوين الآن وأجهّز إعادة تسمية الملفات على الجهاز.",
                    scope = scope,
                    renameFilesOnDisk = true
                )
            }
            lower == "تراجع" || lower.contains("تراجع عن") || lower.contains("ارجع الأسماء") || lower.contains("استرجاع الأسماء") -> {
                AiChatIntent.UndoLastAction("سأتراجع عن آخر عملية إعادة تسمية/نقل.")
            }
            lower.contains("رتب") || lower.contains("رتّب") || lower.contains("نظم") || lower.contains("نظّم") -> {
                AiChatIntent.OrganizeLibrary("سأفحص المكتبة وأقترح ترتيباً ذكياً مع معاينة قبل التطبيق.", m)
            }
            lower.contains("حلقات جديد") || lower.contains("فحص القنوات") || lower.contains("افحص القنوات") -> {
                AiChatIntent.CheckNewEpisodes("جاري فحص القنوات المتابَعة الآن…")
            }
            lower.contains("ابحث في النت") || lower.contains("ابحث في الويب") || lower.contains("ابحث في جوجل") -> {
                val q = m.replace(Regex("""ابحث في (النت|الويب|جوجل|الانترنت|الإنترنت)\s*(عن)?"""), "").trim()
                if (q.isNotBlank()) AiChatIntent.WebSearch(q, "جاري البحث في الإنترنت عن: $q") else null
            }
            else -> null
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

    fun parseBatchTranslations(rawAiText: String): Map<Int, String> {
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
                    val title = obj.str("ar", obj.str("title", obj.str("t", "")))
                        .trim(' ', '"', '\'', '«', '»')
                        .let { SrtProcessor.stripDecorativeEmoji(SrtProcessor.normalizeSeasonLabels(it)) }
                    if (title.isNotBlank()) put(idx, title)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun sanitizeSegment(raw: String): String =
        SrtProcessor.stripDecorativeEmoji(raw)
            .replace(Regex("""[\\/:*?"<>|\r\n]"""), " ")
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
