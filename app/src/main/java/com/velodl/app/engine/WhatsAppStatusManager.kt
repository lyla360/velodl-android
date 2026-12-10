package com.velodl.app.engine

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.velodl.app.data.StatusMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * WhatsApp & WhatsApp Business Status Saver (supports Android 11+ SAF treeUri & legacy folders).
 */
object WhatsAppStatusManager {

    private val VALID_EXTS = setOf("mp4", "jpg", "jpeg", "png", "webp", "3gp")
    private val VIDEO_EXTS = setOf("mp4", "3gp", "mkv", "webm")

    suspend fun loadStatuses(context: Context, treeUriString: String): List<StatusMediaItem> =
        withContext(Dispatchers.IO) {
            val results = mutableListOf<StatusMediaItem>()

            if (treeUriString.isNotBlank()) {
                runCatching {
                    val treeUri = Uri.parse(treeUriString)
                    val docId = DocumentsContract.getTreeDocumentId(treeUri)
                    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                    val projection = arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_SIZE
                    )
                    context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                        while (cursor.moveToNext()) {
                            val childId = cursor.getString(0) ?: continue
                            val name = cursor.getString(1) ?: continue
                            val size = cursor.getLong(2)
                            val ext = name.substringAfterLast('.', "").lowercase()
                            if (ext in VALID_EXTS && !name.startsWith(".")) {
                                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                                results.add(
                                    StatusMediaItem(
                                        name = name,
                                        uriString = docUri.toString(),
                                        isVideo = ext in VIDEO_EXTS,
                                        sizeBytes = size
                                    )
                                )
                            }
                        }
                    }
                }
            }

            if (results.isEmpty()) {
                val root = Environment.getExternalStorageDirectory()
                val legacyDirs = listOf(
                    File(root, "Android/media/com.whatsapp/WhatsApp/Media/.Statuses"),
                    File(root, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"),
                    File(root, "WhatsApp/Media/.Statuses"),
                    File(root, "WhatsApp Business/Media/.Statuses")
                )
                for (dir in legacyDirs) {
                    if (dir.exists() && dir.isDirectory && dir.canRead()) {
                        dir.listFiles()
                            ?.filter { it.isFile && it.extension.lowercase() in VALID_EXTS }
                            ?.sortedByDescending { it.lastModified() }
                            ?.forEach { f ->
                                results.add(
                                    StatusMediaItem(
                                        name = f.name,
                                        uriString = Uri.fromFile(f).toString(),
                                        isVideo = f.extension.lowercase() in VIDEO_EXTS,
                                        sizeBytes = f.length()
                                    )
                                )
                            }
                    }
                }
            }

            results
        }

    suspend fun saveStatus(context: Context, item: StatusMediaItem): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val ext = item.name.substringAfterLast('.', "mp4").lowercase()
                val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                    ?: if (item.isVideo) "video/mp4" else "image/jpeg"
                val srcUri = Uri.parse(item.uriString)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val resolver = context.contentResolver
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, "WA_${item.name}")
                        put(MediaStore.Downloads.MIME_TYPE, mime)
                        put(
                            MediaStore.Downloads.RELATIVE_PATH,
                            "${Environment.DIRECTORY_DOWNLOADS}/VeloDL/Statuses"
                        )
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val destUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: throw IllegalStateException("تعذر إنشاء الملف في التنزيلات")
                    resolver.openOutputStream(destUri)?.use { out ->
                        resolver.openInputStream(srcUri)?.use { input ->
                            input.copyTo(out, 64 * 1024)
                        } ?: throw IllegalStateException("تعذر قراءة الحالة")
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(destUri, values, null, null)
                    "Downloads/VeloDL/Statuses/WA_${item.name}"
                } else {
                    val targetDir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        "VeloDL/Statuses"
                    ).apply { mkdirs() }
                    val outFile = File(targetDir, "WA_${item.name}")
                    context.contentResolver.openInputStream(srcUri)?.use { input ->
                        outFile.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
                    } ?: throw IllegalStateException("تعذر قراءة الحالة")
                    outFile.absolutePath
                }
            }
        }
}
