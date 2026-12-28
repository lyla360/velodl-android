package com.velodl.app.engine

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File

data class ExportedMedia(
    val uriString: String?,
    val displayPath: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long
)

object MediaExporter {

    private val IGNORED_EXTENSIONS = setOf("part", "ytdl", "tmp", "temp", "f*", "aria2")
    private val MEDIA_EXTENSIONS = setOf(
        "mp4", "mkv", "webm", "mov", "avi", "flv", "3gp", "ts",
        "mp3", "m4a", "opus", "ogg", "flac", "wav", "aac", "wma"
    )
    private val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa", "ttml")

    fun createStagingDir(context: Context, taskId: String): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
        val dir = File(File(base, "VeloDL_staging"), taskId)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun exportFromStaging(
        context: Context,
        stagingDir: File,
        reportedPath: String?,
        preferredSubFolder: String? = null,
        preferredBaseName: String? = null
    ): ExportedMedia? {
        val candidates = collectOutputFiles(stagingDir, reportedPath)
        if (candidates.isEmpty()) return null

        val primarySource = candidates.maxByOrNull { it.length() }
        val originalPrimaryBase = primarySource?.nameWithoutExtension.orEmpty()
        val safePreferredFolder = preferredSubFolder
            ?.split('/')
            ?.map { sanitizeFileName(it) }
            ?.filter { it.isNotBlank() && it != "." && it != ".." }
            ?.joinToString("/")
        val safePreferredBase = preferredBaseName
            ?.let { sanitizeFileName(it) }
            ?.replace(Regex("""(?i)\.(mp4|mkv|webm|mp3|m4a|opus|flac|mov)$"""), "")
            ?.trim()
            ?.takeIf { it.isNotBlank() }

        var primaryExport: ExportedMedia? = null
        var primarySize = -1L
        for (file in candidates) {
            val targetFolder = safePreferredFolder ?: relativeSubFolder(stagingDir, file)
            val overrideName = if (safePreferredBase != null && file.absolutePath == primarySource?.absolutePath) {
                "$safePreferredBase.${file.extension}"
            } else {
                null
            }
            val exported = exportSingleFile(context, file, targetFolder, overrideName)
            if (primaryExport == null || file.length() > primarySize) {
                primaryExport = exported
                primarySize = file.length()
            }
        }
        // Also export any leftover sidecar subtitle files (.srt/.vtt/.ass) keeping name aligned!
        if (stagingDir.exists()) {
            stagingDir.walkTopDown()
                .filter { it.isFile && it.length() > 0L && it.extension.lowercase() in SUBTITLE_EXTENSIONS }
                .forEach { subFile ->
                    val targetFolder = safePreferredFolder ?: relativeSubFolder(stagingDir, subFile)
                    val overrideSubName = if (
                        safePreferredBase != null &&
                        originalPrimaryBase.isNotBlank() &&
                        subFile.nameWithoutExtension.startsWith(originalPrimaryBase, ignoreCase = true)
                    ) {
                        val suffix = subFile.nameWithoutExtension.removePrefix(originalPrimaryBase)
                        "$safePreferredBase$suffix.${subFile.extension}"
                    } else {
                        null
                    }
                    runCatching { exportSingleFile(context, subFile, targetFolder, overrideSubName) }
                }
        }
        return primaryExport
    }

    /** Subfolder (e.g. channel name) between staging root and file, sanitized; "" when flat. */
    private fun relativeSubFolder(stagingDir: File, source: File): String {
        val rel = runCatching { stagingDir.toURI().relativize(source.toURI()).path }.getOrNull() ?: return ""
        val folder = rel.substringBeforeLast('/', "")
        if (folder.isBlank()) return ""
        return folder.split('/')
            .map { sanitizeFileName(it) }
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .joinToString("/")
    }

    private fun collectOutputFiles(stagingDir: File, reportedPath: String?): List<File> {
        val list = mutableListOf<File>()
        if (!reportedPath.isNullOrBlank()) {
            val reported = File(reportedPath)
            if (reported.exists() && reported.isFile && reported.length() > 0L) {
                list.add(reported)
            }
        }
        if (stagingDir.exists()) {
            stagingDir.walkTopDown()
                .filter { it.isFile && it.length() > 0L }
                .filter { f ->
                    val ext = f.extension.lowercase()
                    ext in MEDIA_EXTENSIONS && ext !in IGNORED_EXTENSIONS
                }
                .forEach { f ->
                    if (list.none { it.absolutePath == f.absolutePath }) {
                        list.add(f)
                    }
                }
        }
        return list
    }

    private fun exportSingleFile(
        context: Context,
        source: File,
        subFolder: String = "",
        overrideFileName: String? = null
    ): ExportedMedia {
        val relativeSuffix = if (subFolder.isBlank()) "" else "/$subFolder"
        val safeName = sanitizeFileName(overrideFileName?.takeIf { it.isNotBlank() } ?: source.name)
        val ext = source.extension.lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "opus" -> "audio/opus"
            "flac" -> "audio/flac"
            "srt" -> "application/x-subrip"
            "vtt" -> "text/vtt"
            "ass", "ssa" -> "text/x-ssa"
            "ttml" -> "application/ttml+xml"
            else -> "application/octet-stream"
        }
        val size = source.length()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/VeloDL$relativeSuffix")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        source.inputStream().use { input ->
                            input.copyTo(out, bufferSize = 64 * 1024)
                        }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    return ExportedMedia(
                        uriString = uri.toString(),
                        displayPath = "Downloads/VeloDL$relativeSuffix/$safeName",
                        fileName = safeName,
                        mimeType = mime,
                        sizeBytes = size
                    )
                } catch (_: Exception) {
                    runCatching { resolver.delete(uri, null, null) }
                }
            }
        }

        // Legacy fallback (Android 7–9 or if MediaStore insert failed)
        val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val targetDir = File(File(publicDownloads, "VeloDL"), subFolder).apply { mkdirs() }
        val targetFile = uniqueTargetFile(targetDir, safeName)
        return try {
            source.copyTo(targetFile, overwrite = true)
            MediaScannerConnection.scanFile(
                context,
                arrayOf(targetFile.absolutePath),
                arrayOf(mime),
                null
            )
            ExportedMedia(
                uriString = null,
                displayPath = targetFile.absolutePath,
                fileName = targetFile.name,
                mimeType = mime,
                sizeBytes = targetFile.length()
            )
        } catch (_: Exception) {
            // Ultimate safe fallback: persist in app's external Downloads directory
            val appFallbackDir = File(
                File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "VeloDL"),
                subFolder
            ).apply { mkdirs() }
            val fallbackFile = uniqueTargetFile(appFallbackDir, safeName)
            source.copyTo(fallbackFile, overwrite = true)
            ExportedMedia(
                uriString = null,
                displayPath = fallbackFile.absolutePath,
                fileName = fallbackFile.name,
                mimeType = mime,
                sizeBytes = fallbackFile.length()
            )
        }
    }

    private fun uniqueTargetFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val dot = fileName.lastIndexOf('.')
        val base = if (dot > 0) fileName.substring(0, dot) else fileName
        val ext = if (dot > 0) fileName.substring(dot) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    private fun sanitizeFileName(name: String): String {
        val cleaned = name.replace(Regex("""[\\/:*?"<>|]"""), "_").trim()
        return if (cleaned.isBlank()) "velodl_media_${System.currentTimeMillis()}.mp4" else cleaned
    }
}
