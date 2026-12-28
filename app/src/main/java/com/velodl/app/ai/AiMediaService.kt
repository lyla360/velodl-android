package com.velodl.app.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.velodl.app.data.AppSettings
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
    val metadataStore: AiMetadataStore
) {

    fun isWifiConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    suspend fun translateTitle(
        mediaKey: String,
        rawTitle: String,
        settings: AppSettings,
        force: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!keyStore.hasAnyKey()) {
            return@withContext Result.failure(
                IllegalStateException("أضف مفتاح Gemini أو Groq أولاً من الإعدادات")
            )
        }
        val cleaned = SrtProcessor.cleanRawTitle(rawTitle)
        if (!force && SrtProcessor.looksArabic(cleaned)) {
            metadataStore.saveTitle(mediaKey, rawTitle, cleaned)
            return@withContext Result.success(cleaned)
        }

        val prompt = """
ترجم عنوان الفيديو التالي إلى العربية الفصحى المختصرة والواضحة والطبيعية، ونظّفه من أي كلمات زائدة أو إيموجي غير ضرورية.
أرجع العنوان العربي فقط في سطر واحد بدون علامات اقتباس أو شرح.

$cleaned
        """.trim()

        val result = client.complete(
            prompt = prompt,
            systemInstruction = "أنت مترجم عناوين فيديو محترف. أرجع العنوان العربي النهائي فقط.",
            providerMode = AiProvider.fromId(settings.aiProviderMode),
            geminiModel = settings.geminiModel,
            groqModel = settings.groqModel,
            temperature = 0.2
        )

        result.map { completion ->
            val arabic = completion.text
                .lines()
                .firstOrNull { it.isNotBlank() }
                ?.trim(' ', '"', '\'', '«', '»')
                .orEmpty()
                .ifBlank { cleaned }
            metadataStore.saveTitle(mediaKey, rawTitle, arabic)
            arabic
        }
    }

    suspend fun translateSrtContent(
        mediaKey: String,
        originalTitle: String,
        rawSrt: String,
        settings: AppSettings,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!keyStore.hasAnyKey()) {
            return@withContext Result.failure(
                IllegalStateException("أضف مفتاح Gemini أو Groq أولاً من الإعدادات")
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
        if (!keyStore.hasAnyKey()) return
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
