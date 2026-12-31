package com.velodl.app.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.velodl.app.data.AppSettings
import com.velodl.app.engine.LocalLibrary
import com.velodl.app.engine.LocalMediaItem
import com.velodl.app.engine.MediaExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Orchestrates smart title translation and .srt Arabic translation using Gemini / Groq.
 * Falls back cleanly to extracting embedded text subtitles via the bundled FFmpeg when needed.
 */
class AiMediaService(
    private val context: Context,
    val keyStore: AiKeyStore,
    val client: AiClient,
    val metadataStore: AiMetadataStore,
    val rulesStore: AiUndoAndRulesStore? = null
) {

    fun isWifiConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    fun hasAnyConfiguredProvider(settings: AppSettings): Boolean =
        keyStore.hasAnyKey() || settings.opencodeBaseUrl.trim().isNotBlank()

    suspend fun translateTitle(
        mediaKey: String,
        rawTitle: String,
        settings: AppSettings,
        force: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!hasAnyConfiguredProvider(settings)) {
            return@withContext Result.failure(
                IllegalStateException("أضف مفتاح Gemini أو Groq أو رابط OpenCode أولاً من الإعدادات")
            )
        }
        val cleaned = SrtProcessor.normalizeSeasonLabels(SrtProcessor.cleanRawTitle(rawTitle))
        if (!force && SrtProcessor.looksArabic(cleaned)) {
            metadataStore.saveTitle(mediaKey, rawTitle, cleaned)
            return@withContext Result.success(cleaned)
        }

        val prompt = """
ترجم عنوان الفيديو التالي إلى العربية الفصحى المختصرة والواضحة والطبيعية، ونظّفه من أي كلمات زائدة أو إيموجي غير ضرورية.
إذا كان العنوان يحتوي على رقم موسم أو حلقة مثل 第04季 أو 第12集 أو S04 فاجعله بصيغة واضحة مثل: الموسم 04 أو الحلقة 12.
أرجع العنوان العربي فقط في سطر واحد بدون علامات اقتباس أو شرح.

$cleaned
        """.trim()

        val result = client.complete(
            prompt = prompt,
            systemInstruction = "أنت مترجم عناوين فيديو محترف. أرجع العنوان العربي النهائي فقط.",
            providerMode = AiProvider.fromId(settings.aiProviderMode),
            geminiModel = settings.geminiModel,
            groqModel = settings.groqModel,
            opencodeBaseUrl = settings.opencodeBaseUrl,
            opencodeModel = settings.opencodeModel,
            temperature = 0.2
        )

        result.map { completion ->
            val arabic = completion.text
                .lines()
                .firstOrNull { it.isNotBlank() }
                ?.trim(' ', '"', '\'', '«', '»')
                ?.let { SrtProcessor.stripDecorativeEmoji(SrtProcessor.normalizeSeasonLabels(it)) }
                .orEmpty()
                .ifBlank { cleaned }
            metadataStore.saveTitle(mediaKey, rawTitle, arabic)
            arabic
        }
    }

    /**
     * Translates a list of library titles in compact batches (10 per request) to save tokens
     * and succeed reliably on free models. Returns map of uriString -> translated Arabic title.
     */
    suspend fun translateTitlesBatch(
        items: List<Pair<String, String>>,
        settings: AppSettings,
        force: Boolean = false,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<Map<String, String>> = withContext(Dispatchers.IO) {
        if (!hasAnyConfiguredProvider(settings)) {
            return@withContext Result.failure(
                IllegalStateException("أضف مفتاح Gemini أو Groq أو رابط OpenCode أولاً من الإعدادات")
            )
        }
        val targets = if (force) items else items.filter { (_, raw) -> SrtProcessor.hasForeignScript(raw) }
        if (targets.isEmpty()) return@withContext Result.success(emptyMap())

        val translated = LinkedHashMap<String, String>()
        val chunks = targets.chunked(10)
        var done = 0
        for (chunk in chunks) {
            onProgress(done, targets.size)
            val lines = chunk.mapIndexed { idx, (_, raw) ->
                val clean = SrtProcessor.normalizeSeasonLabels(SrtProcessor.cleanRawTitle(raw))
                    .replace("\\", " ")
                    .replace("\"", "'")
                """{"id":$idx,"t":"$clean"}"""
            }.joinToString(",\n")
            val prompt = """
ترجم عناوين الفيديوهات التالية (صينية/إنجليزية/أجنبية) إلى العربية الفصحى المختصرة والواضحة والطبيعية.
- حافظ على أرقام المواسم والحلقات مثل "الموسم 04" أو "الحلقة 12" أو "الموسم 1-5".
- لا تضع أي إيموجي أو امتدادات ملفات (.mp4) في النتيجة.
- أرجع مصفوفة JSON فقط بهذا الشكل:
[{"id":0,"ar":"العنوان العربي النظيف"}]

[$lines]
            """.trim()

            val res = client.complete(
                prompt = prompt,
                systemInstruction = "أنت مترجم عناوين فيديو محترف. أرجع مصفوفة JSON صالحة فقط.",
                providerMode = AiProvider.fromId(settings.aiProviderMode),
                geminiModel = settings.geminiModel,
                groqModel = settings.groqModel,
                opencodeBaseUrl = settings.opencodeBaseUrl,
                opencodeModel = settings.opencodeModel,
                temperature = 0.2
            )
            val parsed = res.getOrNull()?.let { AiActionParser.parseBatchTranslations(it.text) }.orEmpty()
            chunk.forEachIndexed { idx, (key, raw) ->
                val ar = parsed[idx]
                if (!ar.isNullOrBlank()) {
                    metadataStore.saveTitle(key, raw, ar)
                    translated[key] = ar
                } else {
                    // Graceful fallback for single item if batch JSON dropped it
                    val single = translateTitle(key, raw, settings, force = true).getOrNull()
                    if (!single.isNullOrBlank()) translated[key] = single
                }
            }
            done += chunk.size
        }
        onProgress(targets.size, targets.size)
        Result.success(translated)
    }

    suspend fun translateSrtContent(
        mediaKey: String,
        originalTitle: String,
        rawSrt: String,
        settings: AppSettings,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!hasAnyConfiguredProvider(settings)) {
            return@withContext Result.failure(
                IllegalStateException("أضف مفتاح Gemini أو Groq أو رابط OpenCode أولاً من الإعدادات")
            )
        }
        val cues = SrtProcessor.parseSrt(rawSrt)
        if (cues.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("ملف الترجمة فارغ أو بصيغة غير مدعومة")
            )
        }

        val batches = SrtProcessor.chunkCues(cues, maxCuesPerBatch = 24, maxCharsPerBatch = 2400)
        val translatedCues = mutableListOf<SrtCue>()
        val provider = AiProvider.fromId(settings.aiProviderMode)

        batches.forEachIndexed { batchIndex, batch ->
            onProgress(batchIndex, batches.size)
            val prompt = SrtProcessor.buildTranslationPrompt(batch, targetLangName = "العربية")
            val res = client.complete(
                prompt = prompt,
                systemInstruction = "أنت مترجم ترجمات فيديو محترف. أرجع مصفوفة JSON صالحة فقط بدون أي نص إضافي.",
                providerMode = provider,
                geminiModel = settings.geminiModel,
                groqModel = settings.groqModel,
                opencodeBaseUrl = settings.opencodeBaseUrl,
                opencodeModel = settings.opencodeModel,
                temperature = 0.15
            )
            val translatedBatch = res.getOrElse { err ->
                return@withContext Result.failure(err)
            }
            translatedCues.addAll(SrtProcessor.parseTranslatedBatch(translatedBatch.text, batch))
        }
        onProgress(batches.size, batches.size)

        val rebuilt = SrtProcessor.buildSrt(translatedCues)
        val hash = sha1Short(mediaKey)
        val outFile = File(metadataStore.aiSubsDir, "sub_$hash.ar.srt")
        outFile.writeText(rebuilt, Charsets.UTF_8)
        metadataStore.saveSubtitle(mediaKey, originalTitle, outFile, badge = "AR•AI")
        Result.success(outFile)
    }

    /**
     * Attempts to locate an existing sidecar .srt or extract an embedded subtitle track
     * via the bundled FFmpeg binary, then translates it into Arabic.
     */
    suspend fun autoFindAndTranslateSubtitle(
        mediaKey: String,
        videoUri: Uri?,
        filePath: String?,
        originalTitle: String,
        settings: AppSettings,
        onProgress: (String) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        onProgress("جاري البحث عن ملف ترجمة…")
        val sidecar = findSiblingSubtitle(filePath)
        val rawSrt: String? = when {
            sidecar != null -> runCatching { sidecar.readText(Charsets.UTF_8) }.getOrNull()
            else -> {
                onProgress("جاري فحص الترجمة المدمجة داخل الفيديو…")
                extractEmbeddedSubtitleViaFfmpeg(videoUri, filePath)
            }
        }

        if (rawSrt.isNullOrBlank()) {
            return@withContext Result.failure(
                IllegalStateException("لا توجد ترجمة مدمجة أو جانبية لهذا الفيديو — اختر ملف .srt يدوياً")
            )
        }

        translateSrtContent(
            mediaKey = mediaKey,
            originalTitle = originalTitle,
            rawSrt = rawSrt,
            settings = settings,
            onProgress = { done, total ->
                onProgress("جاري ترجمة الترجمة للعربية ($done/$total)…")
            }
        )
    }

    /** Called safely in the background right after a download finishes. Never throws. */
    suspend fun onDownloadCompleted(
        mediaKey: String,
        rawTitle: String,
        videoUri: Uri?,
        filePath: String?,
        settings: AppSettings
    ) {
        if (!hasAnyConfiguredProvider(settings)) return
        if (settings.aiWifiOnly && !isWifiConnected()) return

        if (settings.aiAutoTranslateTitles) {
            runCatching { translateTitle(mediaKey, rawTitle, settings, force = false) }
        }
        if (settings.aiAutoTranslateSrt) {
            val sidecar = findSiblingSubtitle(filePath)
            val alreadyArabic = sidecar?.name?.contains(".ar.", ignoreCase = true) == true
            if (!alreadyArabic) {
                runCatching {
                    autoFindAndTranslateSubtitle(
                        mediaKey = mediaKey,
                        videoUri = videoUri,
                        filePath = filePath,
                        originalTitle = rawTitle,
                        settings = settings
                    )
                }
            }
        }
    }

    /**
     * Inspects existing folders and sample filenames inside Downloads/VeloDL, then asks AI
     * to choose the best folder and a clean filename matching the folder's naming style.
     */
    suspend fun suggestFolderAndFileName(
        rawFileName: String,
        url: String,
        uploader: String,
        settings: AppSettings
    ): SmartRenamePlan? = withContext(Dispatchers.IO) {
        if (!hasAnyConfiguredProvider(settings)) return@withContext null
        if (!settings.aiAutoOrganizeOnDownload) return@withContext null
        if (settings.aiWifiOnly && !isWifiConnected()) return@withContext null

        val libraryItems = runCatching { LocalLibrary.scanDownloadFolder(context) }.getOrDefault(emptyList())
        val folderSummary = buildFolderSnapshot(libraryItems)
        val cleanTitle = SrtProcessor.cleanRawTitle(rawFileName)

        val prompt = """
أنت منظم ملفات ذكي لتطبيق تحميل فيديو على أندرويد.
المجلدات الحالية في المكتبة وأمثلة ملفاتها:
$folderSummary

بيانات الفيديو الجديد:
- العنوان/اسم الملف: $cleanTitle
- القناة: ${uploader.ifBlank { "غير معروفة" }}
- الرابط: $url

المطلوب:
1. اختر أنسب مجلد: إن طابق أحد المجلدات الحالية استخدم نفس اسمه بالضبط، وإلا اقترح اسماً عربياً/واضحاً قصيراً لمجلد جديد (مثل: أنمي، دونغهوا، برمجة، تعليم، تقنية، طبخ، بودكاست، موسيقى، أخبار، ترفيه، قرآن).
2. اقترح اسم ملف نظيفاً (بدون امتداد) يتماشى مع أسلوب تسمية ملفات ذلك المجلد، بدون هشتاغات أو "Official Video" أو أرقام مشاهدات.
أرجع JSON فقط بهذا الشكل:
{"folder":"اسم_المجلد","filename":"اسم_الملف_النظيف","reason":"سبب مختصر"}
        """.trim()

        val res = client.complete(
            prompt = prompt,
            systemInstruction = "أرجع كائن JSON صالح فقط بدون أي نص أو شرح إضافي.",
            providerMode = AiProvider.fromId(settings.aiProviderMode),
            geminiModel = settings.geminiModel,
            groqModel = settings.groqModel,
            opencodeBaseUrl = settings.opencodeBaseUrl,
            opencodeModel = settings.opencodeModel,
            temperature = 0.2
        )
        res.getOrNull()?.let { AiActionParser.parseSmartRenamePlan(it.text, cleanTitle) }
    }

    /** Proposes smart folder & filename moves for existing library items (previewed before applying). */
    suspend fun proposeLibraryOrganization(
        items: List<LocalMediaItem>,
        settings: AppSettings,
        extraInstruction: String = ""
    ): Result<List<LibraryMoveProposal>> = withContext(Dispatchers.IO) {
        if (!hasAnyConfiguredProvider(settings)) {
            return@withContext Result.failure(
                IllegalStateException("أضف مفتاح Gemini أو Groq أو رابط OpenCode أولاً من الإعدادات")
            )
        }
        val batch = items.take(30)
        if (batch.isEmpty()) {
            return@withContext Result.success(emptyList())
        }
        val folderSummary = buildFolderSnapshot(items)
        val rulesText = rulesStore?.formatRulesForPrompt() ?: "(لا توجد قواعد مخصصة)"
        val itemLines = batch.mapIndexed { idx, item ->
            val currentFolder = item.folderLabel.substringAfterLast('/').ifBlank { "VeloDL" }
            val clean = SrtProcessor.normalizeSeasonLabels(SrtProcessor.cleanRawTitle(item.name)).replace("\"", "'")
            """{"id":$idx,"folder":"$currentFolder","name":"$clean"}"""
        }.joinToString(",\n")
        val instructionLine = if (extraInstruction.isNotBlank()) "\nطلب المستخدم الإضافي: $extraInstruction" else ""

        val prompt = """
أنت منظم مكتبة فيديو ذكي داخل VeloDL.
المجلدات الحالية:
$folderSummary

قواعد المستخدم المحفوظة:
$rulesText$instructionLine

قائمة الملفات المطلوب تنظيمها وإعادة تسميتها:
[$itemLines]

لكل ملف:
- اختر أنسب مجلد (طابق مجلداً موجوداً أو أنشئ تصنيفاً عربياً واضحاً وقصيراً).
- اقترح اسماً عربياً نظيفاً ومختصراً (ترجم الصينية/الأجنبية للعربية مع إبقاء أرقام المواسم مثل "الموسم 04"، وبدون امتداد أو إيموجي).
أرجع مصفوفة JSON فقط:
[{"id":0,"folder":"التصنيف","name":"الاسم النظيف","reason":"..."}]
        """.trim()

        val res = client.complete(
            prompt = prompt,
            systemInstruction = "أرجع مصفوفة JSON صالحة فقط بدون أي نص أو Markdown.",
            providerMode = AiProvider.fromId(settings.aiProviderMode),
            geminiModel = settings.geminiModel,
            groqModel = settings.groqModel,
            opencodeBaseUrl = settings.opencodeBaseUrl,
            opencodeModel = settings.opencodeModel,
            temperature = 0.2
        )

        res.map { completion ->
            val parsed = AiActionParser.parseBatchOrganization(completion.text)
            batch.mapIndexedNotNull { idx, item ->
                val plan = parsed[idx] ?: return@mapIndexedNotNull null
                val ext = item.name.substringAfterLast('.', "")
                val currentFolder = item.folderLabel.substringAfterLast('/').ifBlank { "VeloDL" }
                val targetFolder = plan.folderName.ifBlank { currentFolder }
                val targetBase = plan.baseFileName.ifBlank { item.name.substringBeforeLast('.') }
                val newFull = if (ext.isNotBlank()) "$targetBase.$ext" else targetBase
                if (newFull == item.name && targetFolder == currentFolder) return@mapIndexedNotNull null
                LibraryMoveProposal(
                    uriString = item.uriString,
                    currentName = item.name,
                    currentFolder = currentFolder,
                    targetFolder = targetFolder,
                    newBaseName = targetBase,
                    extension = ext,
                    mimeType = item.mimeType,
                    sizeBytes = item.sizeBytes,
                    arabicDisplayTitle = targetBase
                )
            }
        }
    }

    /** Sends one chat turn to AI and parses structured agent intent (with real app tools!). */
    suspend fun chatTurn(
        history: List<AiChatMessage>,
        userMessage: String,
        settings: AppSettings,
        librarySummary: String = ""
    ): Result<AiChatIntent> = withContext(Dispatchers.IO) {
        if (!hasAnyConfiguredProvider(settings)) {
            return@withContext Result.failure(
                IllegalStateException("أضف مفتاح Gemini أو Groq أو رابط OpenCode أولاً من الإعدادات")
            )
        }
        val recent = history.takeLast(6).joinToString("\n") { msg ->
            (if (msg.isUser) "المستخدم: " else "المساعد: ") + msg.text.take(240)
        }
        val rulesText = rulesStore?.formatRulesForPrompt() ?: "(لا توجد)"
        val prompt = """
سياق المحادثة:
$recent
حالة المكتبة الحالية:
${librarySummary.ifBlank { "(غير محمّلة)" }}
قواعد المستخدم المحفوظة:
$rulesText

طلب المستخدم الجديد: $userMessage

أنت وكيل VeloDL الذكي داخل تطبيق تحميل فيديو على أندرويد. لديك صلاحيات حقيقية داخل التطبيق:
1. ترجمة عناوين المكتبة للعربية وتغيير أسماء الملفات فعلياً على الجهاز!
2. البحث داخل المكتبة والملفات المحلية.
3. نقل/إعادة تسمية/ترتيب الملفات وإنشاء مجلدات داخل مجلد التحميل Downloads/VeloDL.
4. حذف ملفات من المكتبة (يعرض تأكيداً قبل الحذف).
5. البحث في YouTube وتحميل فيديو أو صوت MP3.
6. البحث في الإنترنت (الويب).
7. متابعة قنوات YouTube وإرسال إشعارات عند نشر حلقات جديدة.
8. حفظ قواعد ترتيب دائمة للمستخدم، والتراجع عن آخر تعديل أسماء.

لا تقل أبداً إن ميزة الترجمة أو إدارة الملفات غير متوفرة! أرجع كائن JSON واحد فقط حسب الأنسب:
- ترجمة العناوين/أسماء الملفات: {"action":"translate_titles","scope":"chinese|foreign|all","rename_files":true,"reply":"..."}
- ترتيب/تنظيم المكتبة: {"action":"organize","instruction":"طلب المستخدم","reply":"..."}
- بحث في المكتبة: {"action":"search_library","query":"كلمة أو اسم قناة","filter":"all|foreign|large|audio|video","reply":"..."}
- نقل أو إعادة تسمية: {"action":"move_or_rename","match":"كلمة مطابقة للملفات أو القناة","folder":"اسم المجلد الجديد","name":"","reply":"..."}
- إنشاء مجلد: {"action":"create_folder","folder":"اسم المجلد","reply":"..."}
- حذف ملفات: {"action":"delete","match":"كلمة مطابقة","reply":"..."}
- بحث يوتيوب: {"action":"search","query":"عبارة البحث","audio_only":false,"max_height":720,"subtitles":false,"reply":"..."}
- بحث إنترنت/ويب: {"action":"web_search","query":"عبارة البحث","reply":"..."}
- تحميل رابط مباشر: {"action":"download","url":"https://...","audio_only":false,"max_height":720,"subtitles":false,"reply":"..."}
- متابعة قناة: {"action":"follow_channel","target":"رابط القناة أو @handle أو اسمها","auto_download":false,"reply":"..."}
- فحص الحلقات الجديدة: {"action":"check_episodes","reply":"..."}
- حفظ قاعدة ترتيب: {"action":"save_rule","rule":"نص القاعدة","reply":"..."}
- تراجع عن آخر تسمية/نقل: {"action":"undo","reply":"..."}
- سؤال عام: {"action":"reply","reply":"إجابة عربية مختصرة ومفيدة"}
        """.trim()

        val res = client.complete(
            prompt = prompt,
            systemInstruction = "أنت وكيل أدوات JSON فقط. أرجع كائن JSON صالح بدون أي شرح خارجه.",
            providerMode = AiProvider.fromId(settings.aiProviderMode),
            geminiModel = settings.geminiModel,
            groqModel = settings.groqModel,
            opencodeBaseUrl = settings.opencodeBaseUrl,
            opencodeModel = settings.opencodeModel,
            temperature = 0.2
        )
        res.map { AiActionParser.parseChatIntent(it.text, userMessage) }
    }

    private fun buildFolderSnapshot(items: List<LocalMediaItem>): String {
        if (items.isEmpty()) return "(المكتبة فارغة حالياً)"
        return items.groupBy { it.folderLabel.substringAfterLast('/').ifBlank { "VeloDL" } }
            .entries
            .take(12)
            .joinToString("\n") { (folder, files) ->
                val samples = files.take(3).joinToString(" | ") { SrtProcessor.cleanRawTitle(it.name).take(45) }
                "- $folder (${files.size} ملف): $samples"
            }
    }

    private fun findSiblingSubtitle(filePath: String?): File? {
        if (filePath.isNullOrBlank()) return null
        val videoFile = File(filePath)
        if (!videoFile.exists()) return null
        val parent = videoFile.parentFile ?: return null
        val base = videoFile.nameWithoutExtension
        val candidates = parent.listFiles()?.filter { f ->
            f.isFile &&
                f.extension.equals("srt", ignoreCase = true) &&
                f.nameWithoutExtension.startsWith(base, ignoreCase = true)
        }.orEmpty()
        // Prefer non-Arabic source tracks if present so we translate EN/FR -> AR cleanly
        return candidates.firstOrNull { !it.name.contains(".ar.", ignoreCase = true) }
            ?: candidates.firstOrNull()
    }

    private fun extractEmbeddedSubtitleViaFfmpeg(videoUri: Uri?, filePath: String?): String? {
        val ffmpegBin = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        if (!ffmpegBin.exists()) return null

        val workDir = MediaExporter.createStagingDir(context, "subext_${System.currentTimeMillis()}")
        return try {
            val inputPath = when {
                !filePath.isNullOrBlank() && File(filePath).exists() -> filePath
                videoUri != null -> {
                    val tempIn = File(workDir, "input.media")
                    context.contentResolver.openInputStream(videoUri)?.use { input ->
                        tempIn.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
                    } ?: return null
                    tempIn.absolutePath
                }
                else -> return null
            }

            val outSrt = File(workDir, "extracted.srt")
            val baseDir = File(context.noBackupFilesDir, "youtubedl-android/packages")
            val ffmpegLibDir = File(baseDir, "ffmpeg/usr/lib").absolutePath
            val pythonLibDir = File(baseDir, "python/usr/lib").absolutePath

            val cmd = listOf(
                ffmpegBin.absolutePath,
                "-y",
                "-i", inputPath,
                "-map", "0:s:0",
                "-c:s", "srt",
                outSrt.absolutePath
            )
            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            pb.environment()["LD_LIBRARY_PATH"] = "$ffmpegLibDir:$pythonLibDir"
            val proc = pb.start()
            proc.inputStream.bufferedReader().readText()
            val exitCode = proc.waitFor()
            if (exitCode == 0 && outSrt.exists() && outSrt.length() > 0L) {
                outSrt.readText(Charsets.UTF_8)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { workDir.deleteRecursively() }
        }
    }

    private fun sha1Short(input: String): String {
        val md = MessageDigest.getInstance("SHA-1")
        return md.digest(input.toByteArray(Charsets.UTF_8))
            .take(8)
            .joinToString("") { "%02x".format(it) }
    }
}
