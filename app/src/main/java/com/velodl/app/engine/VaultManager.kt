package com.velodl.app.engine

import android.content.Context
import android.net.Uri
import com.velodl.app.data.DownloadTask
import com.velodl.app.data.VaultFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Private Vault: stores hidden videos & audio in app-private storage invisible to Android Gallery.
 */
object VaultManager {

    private val AUDIO_EXTS = setOf("mp3", "m4a", "opus", "ogg", "flac", "wav", "aac")

    fun hashPin(pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(pin.trim().toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun getVaultDir(context: Context): File {
        val dir = File(context.filesDir, "velodl_vault")
        if (!dir.exists()) dir.mkdirs()
        val nomedia = File(dir, ".nomedia")
        if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
        return dir
    }

    suspend fun listVaultFiles(context: Context): List<VaultFileItem> = withContext(Dispatchers.IO) {
        val dir = getVaultDir(context)
        dir.listFiles()
            ?.filter { it.isFile && it.name != ".nomedia" && it.length() > 0L }
            ?.sortedByDescending { it.lastModified() }
            ?.map { f ->
                VaultFileItem(
                    name = f.name,
                    path = f.absolutePath,
                    sizeBytes = f.length(),
                    isAudio = f.extension.lowercase() in AUDIO_EXTS,
                    modifiedAt = f.lastModified()
                )
            } ?: emptyList()
    }

    suspend fun moveTaskToVault(context: Context, task: DownloadTask): Result<VaultFileItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = getVaultDir(context)
                val guessedName = task.outputPath?.substringAfterLast('/')
                    ?: "${task.title.replace(Regex("""[\\/:*?"<>|]"""), "_").take(80)}.mp4"
                val dest = uniqueFile(dir, guessedName)

                if (!task.outputUri.isNullOrBlank()) {
                    val uri = Uri.parse(task.outputUri)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
                    } ?: throw IllegalStateException("تعذر قراءة الملف لنقله إلى الخزنة")
                    runCatching { context.contentResolver.delete(uri, null, null) }
                } else if (!task.outputPath.isNullOrBlank()) {
                    val src = File(task.outputPath)
                    if (!src.exists()) throw IllegalStateException("الملف غير موجود")
                    src.copyTo(dest, overwrite = true)
                    runCatching { src.delete() }
                } else {
                    throw IllegalStateException("لا يوجد مسار صالح لهذا الملف")
                }

                VaultFileItem(
                    name = dest.name,
                    path = dest.absolutePath,
                    sizeBytes = dest.length(),
                    isAudio = dest.extension.lowercase() in AUDIO_EXTS,
                    modifiedAt = dest.lastModified()
                )
            }
        }

    suspend fun restoreFromVault(context: Context, item: VaultFileItem): Result<ExportedMedia> =
        withContext(Dispatchers.IO) {
            runCatching {
                val src = File(item.path)
                if (!src.exists()) throw IllegalStateException("الملف غير موجود في الخزنة")
                val staging = MediaExporter.createStagingDir(context, "restore_${System.currentTimeMillis()}")
                try {
                    val copied = File(staging, src.name)
                    src.copyTo(copied, overwrite = true)
                    val exported = MediaExporter.exportFromStaging(context, staging, copied.absolutePath)
                        ?: throw IllegalStateException("تعذر استعادة الملف إلى Downloads/VeloDL")
                    src.delete()
                    exported
                } finally {
                    runCatching { staging.deleteRecursively() }
                }
            }
        }

    suspend fun deleteVaultFile(item: VaultFileItem): Boolean = withContext(Dispatchers.IO) {
        runCatching { File(item.path).delete() }.getOrDefault(false)
    }

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        var i = 1
        while (f.exists()) {
            f = File(dir, if (ext.isNotEmpty()) "${base}_$i.$ext" else "${base}_$i")
            i++
        }
        return f
    }
}
