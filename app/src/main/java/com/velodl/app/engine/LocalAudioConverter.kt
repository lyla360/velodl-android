package com.velodl.app.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.velodl.app.data.AudioContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Converts any local video on the device into MP3/M4A/OPUS using the bundled FFmpeg binary.
 */
object LocalAudioConverter {

    suspend fun convertVideoToAudio(
        context: Context,
        sourceUri: Uri,
        targetFormat: AudioContainer = AudioContainer.MP3,
        bitrateKbps: Int = 320
    ): Result<ExportedMedia> = withContext(Dispatchers.IO) {
        val workDir = MediaExporter.createStagingDir(context, "conv_${System.currentTimeMillis()}")
        try {
            val sourceName = queryDisplayName(context, sourceUri) ?: "video_${System.currentTimeMillis()}.mp4"
            val baseName = sourceName.substringBeforeLast('.').ifBlank { "audio_${System.currentTimeMillis()}" }
            val inputFile = File(workDir, "input.${sourceName.substringAfterLast('.', "mp4")}")

            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                inputFile.outputStream().use { out ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            } ?: throw IllegalStateException("تعذر قراءة ملف الفيديو المختار")

            val outputFile = File(workDir, "$baseName.${targetFormat.ext}")
            val ffmpegBin = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
            if (!ffmpegBin.exists()) {
                throw IllegalStateException("محرك FFmpeg غير جاهز بعد")
            }

            val baseDir = File(context.noBackupFilesDir, "youtubedl-android/packages")
            val ffmpegLibDir = File(baseDir, "ffmpeg/usr/lib").absolutePath
            val pythonLibDir = File(baseDir, "python/usr/lib").absolutePath

            val cmd = mutableListOf(
                ffmpegBin.absolutePath,
                "-y",
                "-i", inputFile.absolutePath,
                "-vn"
            )
            when (targetFormat) {
                AudioContainer.MP3 -> cmd.addAll(listOf("-c:a", "libmp3lame", "-b:a", "${bitrateKbps}k"))
                AudioContainer.M4A -> cmd.addAll(listOf("-c:a", "aac", "-b:a", "${bitrateKbps}k"))
                AudioContainer.OPUS -> cmd.addAll(listOf("-c:a", "libopus", "-b:a", "192k"))
                AudioContainer.FLAC -> cmd.addAll(listOf("-c:a", "flac"))
            }
            cmd.add(outputFile.absolutePath)

            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            pb.environment()["LD_LIBRARY_PATH"] = "$ffmpegLibDir:$pythonLibDir"
            val proc = pb.start()
            val logs = proc.inputStream.bufferedReader().readText()
            val exitCode = proc.waitFor()

            if (exitCode != 0 || !outputFile.exists() || outputFile.length() == 0L) {
                throw IllegalStateException("فشل تحويل الصوت عبر FFmpeg: ${logs.takeLast(240)}")
            }

            inputFile.delete()
            val exported = MediaExporter.exportFromStaging(context, workDir, outputFile.absolutePath)
                ?: throw IllegalStateException("فشل حفظ ملف الصوت الناتج")

            Result.success(exported)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { workDir.deleteRecursively() }
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
