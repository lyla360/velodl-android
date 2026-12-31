package com.velodl.app.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Pure Kotlin SRT parser/rebuilder + batch translator helper + media title cleaner.
 * Guarantees exact preservation of cue indices and timecodes across AI translation.
 */
@Serializable
data class SrtCue(
    val index: Int,
    val timecode: String,
    val text: String
)

object SrtProcessor {

    private val timecodeRegex = Regex("""^\d{2}:\d{2}:\d{2}[,.]\d{3}\s*-->\s*\d{2}:\d{2}:\d{2}[,.]\d{3}.*$""")
    private val noiseTagRegex = Regex(
        """(?i)[\[\(]\s*(official\s*(music\s*)?(video|audio|lyric(s)?|mv|hd|4k|8k)|lyrics?|hd|4k|1080p|720p|full\s*hd|visualizer|audio\s*only|sub\s*arab|arabic\s*sub)\s*[\]\)]"""
    )
    private val hashtagRegex = Regex("""#\S+""")
    private val multiSpaceRegex = Regex("""\s{2,}""")
    private val videoExtRegex = Regex("""(?i)\.(mp4|mkv|webm|mov|avi|m4a|mp3|opus|flac)$""")

    private val json = Json { ignoreUnknownKeys = true }

    fun parseSrt(raw: String): List<SrtCue> {
        val normalized = raw
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
        if (normalized.isBlank()) return emptyList()

        val blocks = normalized.split(Regex("""\n{2,}"""))
        val cues = mutableListOf<SrtCue>()
        var fallbackIndex = 1

        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.size < 2) continue

            val tcLineIdx = lines.indexOfFirst { timecodeRegex.matches(it.trim()) }
            if (tcLineIdx == -1) continue

            val parsedIdx = if (tcLineIdx > 0) {
                lines[tcLineIdx - 1].trim().toIntOrNull() ?: fallbackIndex
            } else {
                fallbackIndex
            }
            val timecode = lines[tcLineIdx].trim().replace('.', ',')
            val textLines = lines.drop(tcLineIdx + 1).joinToString("\n").trim()
            if (textLines.isBlank()) continue

            cues.add(SrtCue(index = parsedIdx, timecode = timecode, text = textLines))
            fallbackIndex = parsedIdx + 1
        }
        return cues
    }

    fun buildSrt(cues: List<SrtCue>): String = buildString {
        cues.forEachIndexed { i, cue ->
            if (i > 0) append('\n')
            append(cue.index)
            append('\n')
            append(cue.timecode)
            append('\n')
            append(cue.text.trim())
            append('\n')
        }
    }

    fun chunkCues(
        cues: List<SrtCue>,
        maxCuesPerBatch: Int = 25,
        maxCharsPerBatch: Int = 2400
    ): List<List<SrtCue>> {
        if (cues.isEmpty()) return emptyList()
        val batches = mutableListOf<List<SrtCue>>()
        var current = mutableListOf<SrtCue>()
        var charCount = 0

        for (cue in cues) {
            val len = cue.text.length
            if (current.isNotEmpty() && (current.size >= maxCuesPerBatch || charCount + len > maxCharsPerBatch)) {
                batches.add(current)
                current = mutableListOf()
                charCount = 0
            }
            current.add(cue)
            charCount += len
        }
        if (current.isNotEmpty()) batches.add(current)
        return batches
    }

    fun buildTranslationPrompt(batch: List<SrtCue>, targetLangName: String = "العربية"): String {
        val inputArray = buildString {
            append('[')
            batch.forEachIndexed { idx, cue ->
                if (idx > 0) append(',')
                val escaped = cue.text
                    .replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\n", "\\n")
                append("""{"i":${cue.index},"t":"$escaped"}""")
            }
            append(']')
        }
        return """
ترجم الحوار التالي إلى $targetLangName الفصحى السلسة والطبيعية المناسبة للترجمة على الفيديو.
القواعد الصارمة:
- أرجع مصفوفة JSON فقط بدون أي شرح أو علامات Markdown.
- كل عنصر بنفس الصيغة {"i": رقم_السطر, "t": "النص المترجم"}.
- حافظ على نفس الأرقام "i" تماماً ولا تدمج أو تحذف أي سطر.
- حافظ على أسطر السطر الجديد \n إن كانت ضرورية للقراءة.

$inputArray
        """.trim()
    }

    fun parseTranslatedBatch(rawResponse: String, originalBatch: List<SrtCue>): List<SrtCue> {
        val cleaned = stripCodeFences(rawResponse).trim()
        val startBracket = cleaned.indexOf('[')
        val endBracket = cleaned.lastIndexOf(']')
        val jsonSlice = if (startBracket != -1 && endBracket > startBracket) {
            cleaned.substring(startBracket, endBracket + 1)
        } else {
            return originalBatch
        }

        val translatedByIndex = runCatching {
            val element = json.parseToJsonElement(jsonSlice) as? JsonArray ?: return@runCatching emptyMap()
            buildMap<Int, String> {
                for (item in element) {
                    val obj = item.jsonObject
                    val idx = obj["i"]?.jsonPrimitive?.content?.toIntOrNull() ?: continue
                    val txt = obj["t"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (txt.isNotBlank()) put(idx, txt)
                }
            }
        }.getOrDefault(emptyMap())

        return originalBatch.map { cue ->
            val translated = translatedByIndex[cue.index]
            if (!translated.isNullOrBlank()) cue.copy(text = translated) else cue
        }
    }

    private val socialStatsPrefixRegex = Regex(
        """(?i)^\s*[\d.,]+[KMB]?\s*(views?|reactions?|likes?|shares?|comments?)\s*([·•|,]\s*[\d.,]+[KMB]?\s*(views?|reactions?|likes?|shares?|comments?))*\s*[|:\-–—]\s*"""
    )

    fun cleanRawTitle(raw: String): String {
        var cleaned = raw.trim()
        cleaned = videoExtRegex.replace(cleaned, "")
        cleaned = socialStatsPrefixRegex.replace(cleaned, "")
        cleaned = noiseTagRegex.replace(cleaned, " ")
        cleaned = hashtagRegex.replace(cleaned, " ")
        cleaned = cleaned.replace('_', ' ')
        cleaned = cleaned.replace(Regex("""\s*\|\s*[^|]{0,18}$"""), "") // trailing short brand noise
        cleaned = multiSpaceRegex.replace(cleaned, " ")
        return cleaned.trim(' ', '-', '|', '•', ':')
            .ifBlank { raw.trim() }
    }

    fun stripCodeFences(text: String): String {
        var s = text.trim()
        if (s.startsWith("```")) {
            s = s.substringAfter('\n', s)
        }
        if (s.endsWith("```")) {
            s = s.substringBeforeLast("```")
        }
        return s.trim()
    }

    fun looksArabic(text: String): Boolean {
        if (text.isBlank()) return false
        val arabicCount = text.count { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' }
        val letterCount = text.count { it.isLetter() }
        return letterCount > 0 && (arabicCount.toFloat() / letterCount.toFloat()) >= 0.45f
    }

    /** True if text contains CJK/Hangul/Kana/Cyrillic or predominantly non-Arabic letters. */
    fun hasForeignScript(text: String): Boolean {
        val cleaned = cleanRawTitle(text)
        if (cleaned.isBlank()) return false
        val hasCjk = cleaned.any { ch ->
            ch in '\u4E00'..'\u9FFF' || // CJK Unified
                ch in '\u3040'..'\u30FF' || // Hiragana/Katakana
                ch in '\uAC00'..'\uD7AF' || // Hangul
                ch in '\u0400'..'\u04FF'    // Cyrillic
        }
        if (hasCjk) return true
        return !looksArabic(cleaned) && cleaned.count { it.isLetter() } >= 3
    }

    /** Converts CJK season/episode markers like 第04季 / 第12集 into clear Arabic labels. */
    fun normalizeSeasonLabels(raw: String): String = raw
        .replace(Regex("""第\s*(\d{1,3})\s*季""")) { "الموسم ${it.groupValues[1].padStart(2, '0')}" }
        .replace(Regex("""第\s*(\d{1,4})\s*[集话話]""")) { "الحلقة ${it.groupValues[1].padStart(2, '0')}" }
        .replace(Regex("""(?i)\bS(\d{1,2})\s*[-–]?\s*S(\d{1,2})\b""")) { "الموسم ${it.groupValues[1]}-${it.groupValues[2]}" }
        .replace(Regex("""\s*！\s*"""), "! ")
        .replace(Regex("""\s{2,}"""), " ")
        .trim()

    /** Strips sparkle/decorative prefixes before writing a clean filename to disk. */
    fun stripDecorativeEmoji(text: String): String = text
        .replace("✨", "")
        .replace(Regex("""\s{2,}"""), " ")
        .trim()

    /** Natural numeric key so "الموسم 02" / "الحلقة 2" sorts before "الموسم 10" / "الحلقة 10". */
    fun naturalSortKey(text: String): String =
        Regex("""\d+""").replace(text.lowercase()) { it.value.padStart(6, '0') }
}
