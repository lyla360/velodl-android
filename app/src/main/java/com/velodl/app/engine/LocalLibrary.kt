package com.velodl.app.engine

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.velodl.app.data.DownloadTask
import java.io.File

data class RenameResult(
    val success: Boolean,
    val newUriString: String = "",
    val newFileName: String = "",
    val newFolderLabel: String = "",
    val srtOldPath: String? = null,
    val srtNewPath: String? = null
)

/**
 * A media file that actually exists on the phone, discovered either in the
 * app's own download folder (Downloads/VeloDL, via MediaStore) or in a folder
 * the user granted through the Storage Access Framework.
 */
data class LocalMediaItem(
    val uriString: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val durationMs: Long = 0L,
    val folderLabel: String = ""
) {
    val isAudio: Boolean get() = mimeType.startsWith("audio/")
}

/**
 * Local library: reads clips back from where they were downloaded on the
 * phone, so playback does not depend on the download-history entry alone.
 * If the user deletes a downloaded file, [taskFileExists] reports it and the
 * UI can mark the entry as missing instead of failing to play it.
 */
object LocalLibrary {

    private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "mov", "avi", "flv", "3gp", "ts", "m4v")
    private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "opus", "ogg", "flac", "wav", "aac", "wma")
    private val MEDIA_EXTENSIONS = VIDEO_EXTENSIONS + AUDIO_EXTENSIONS

    /** All media currently present in Downloads/VeloDL (and its subfolders). */
    fun scanDownloadFolder(context: Context): List<LocalMediaItem> {
        val items = mutableListOf<LocalMediaItem>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            items += scanMediaStore(context)
        }
        if (items.isEmpty()) {
            // Legacy devices (or MediaStore returned nothing): scan the folders directly.
            @Suppress("DEPRECATION")
            val publicDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "VeloDL"
            )
            items += scanDirectory(publicDir)
            val appDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                "VeloDL"
            )
            items += scanDirectory(appDir)
        }
        return items
            .distinctBy { it.uriString }
            .sortedByDescending { it.modifiedAt }
    }

    private fun scanMediaStore(context: Context): List<LocalMediaItem> {
        val items = mutableListOf<LocalMediaItem>()
        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.DURATION
        )
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                arrayOf("${Environment.DIRECTORY_DOWNLOADS}/VeloDL%"),
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val dateIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val pathIdx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val durIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIdx) ?: continue
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (ext !in MEDIA_EXTENSIONS) continue
                    val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null)
                        ?: mimeForExtension(ext)
                    if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue
                    val id = cursor.getLong(idIdx)
                    val uri = Uri.withAppendedPath(collection, id.toString())
                    items += LocalMediaItem(
                        uriString = uri.toString(),
                        name = name,
                        mimeType = mime,
                        sizeBytes = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L,
                        modifiedAt = if (dateIdx >= 0) cursor.getLong(dateIdx) * 1000L else 0L,
                        folderLabel = if (pathIdx >= 0) cursor.getString(pathIdx)?.trimEnd('/') ?: "" else "",
                        durationMs = if (durIdx >= 0 && !cursor.isNull(durIdx)) cursor.getLong(durIdx) else 0L
                    )
                }
            }
        }
        return items
    }

    private fun scanDirectory(dir: File): List<LocalMediaItem> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return runCatching {
            dir.walkTopDown()
                .maxDepth(4)
                .filter { it.isFile && it.length() > 0L && it.extension.lowercase() in MEDIA_EXTENSIONS }
                .map { file ->
                    LocalMediaItem(
                        uriString = Uri.fromFile(file).toString(),
                        name = file.name,
                        mimeType = mimeForExtension(file.extension.lowercase()),
                        sizeBytes = file.length(),
                        modifiedAt = file.lastModified(),
                        folderLabel = file.parentFile?.name ?: ""
                    )
                }
                .toList()
        }.getOrDefault(emptyList())
    }

    /**
     * Media inside a user-picked folder (SAF tree). The caller must have taken
     * a persistable read permission for [treeUriString] when it was picked.
     */
    fun scanPickedFolder(context: Context, treeUriString: String): List<LocalMediaItem> {
        if (treeUriString.isBlank()) return emptyList()
        val items = mutableListOf<LocalMediaItem>()
        runCatching {
            val treeUri = Uri.parse(treeUriString)
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            collectTreeChildren(context, treeUri, rootDocId, depth = 0, items, folderName = "مجلد مختار")
        }
        return items.sortedByDescending { it.modifiedAt }
    }

    private fun collectTreeChildren(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        depth: Int,
        out: MutableList<LocalMediaItem>,
        folderName: String
    ) {
        if (depth > 4 || out.size >= 500) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        collectTreeChildren(context, treeUri, docId, depth + 1, out, folderName = name)
                    } else {
                        val ext = name.substringAfterLast('.', "").lowercase()
                        val resolvedMime = mime.ifBlank { mimeForExtension(ext) }
                        if (ext in MEDIA_EXTENSIONS &&
                            (resolvedMime.startsWith("video/") || resolvedMime.startsWith("audio/"))
                        ) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            out += LocalMediaItem(
                                uriString = docUri.toString(),
                                name = name,
                                mimeType = resolvedMime,
                                sizeBytes = if (cursor.isNull(3)) 0L else cursor.getLong(3),
                                modifiedAt = if (cursor.isNull(4)) 0L else cursor.getLong(4),
                                folderLabel = folderName
                            )
                        }
                    }
                }
            }
        }
    }

    /**
     * Merges the download-folder scan with the picked-folder scan without
     * duplicates: the same file reachable through both (e.g. the user picked
     * Downloads/VeloDL itself) appears once. Identity is name + size, which
     * is stable across MediaStore and SAF URIs for the same file. The
     * download-folder entry wins because it carries the real channel path.
     */
    fun mergeLibrary(
        fromDownloads: List<LocalMediaItem>,
        fromPicked: List<LocalMediaItem>
    ): List<LocalMediaItem> {
        fun key(item: LocalMediaItem) =
            item.name.trim().lowercase() + "|" + item.sizeBytes
        val seen = HashSet<String>()
        val merged = ArrayList<LocalMediaItem>(fromDownloads.size + fromPicked.size)
        for (item in fromDownloads + fromPicked) {
            if (seen.add(key(item))) merged += item
        }
        return merged.sortedByDescending { it.modifiedAt }
    }

    /** Describes a single file the user picked with "الدخول إلى الملفات". */
    fun describePickedFile(context: Context, uri: Uri): LocalMediaItem? {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "ملف من الهاتف"
        var size = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)?.takeIf { it.isNotBlank() }?.let { name = it }
                    if (!cursor.isNull(1)) size = cursor.getLong(1)
                }
            }
        }
        val ext = name.substringAfterLast('.', "").lowercase()
        val mime = context.contentResolver.getType(uri)?.takeIf { it.isNotBlank() }
            ?: mimeForExtension(ext)
        return LocalMediaItem(
            uriString = uri.toString(),
            name = name,
            mimeType = mime,
            sizeBytes = size,
            modifiedAt = System.currentTimeMillis(),
            folderLabel = "من ملفات الهاتف"
        )
    }

    /**
     * True when the file behind a completed download entry is still on the
     * phone. False means the user deleted/moved it: the entry must be shown
     * as «الملف غير موجود» instead of attempting playback.
     */
    fun taskFileExists(context: Context, task: DownloadTask): Boolean {
        val uriString = task.outputUri
        if (!uriString.isNullOrBlank()) {
            val uri = runCatching { Uri.parse(uriString) }.getOrNull()
            if (uri != null && uriExists(context, uri)) return true
        }
        val path = task.outputPath
        if (!path.isNullOrBlank()) {
            // outputPath may be a display path like Downloads/VeloDL/... on
            // Android 10+; only a real filesystem path can be checked directly.
            val file = File(path)
            if (file.isAbsolute && file.exists() && file.length() > 0L) return true
            if (!uriString.isNullOrBlank()) return false
            // No URI and no real file: fall back to looking the name up in the
            // download folder, so a still-present file is not marked missing.
            val fileName = path.substringAfterLast('/')
            if (fileName.isNotBlank()) {
                return scanDownloadFolder(context).any { it.name == fileName }
            }
            return false
        }
        return !uriString.isNullOrBlank()
    }

    private fun uriExists(context: Context, uri: Uri): Boolean {
        if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) }
            return file != null && file.exists() && file.length() > 0L
        }
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize != 0L } ?: false
        }.getOrDefault(false)
    }

    /**
     * Renames a library file in place. Works for plain files, SAF documents
     * (when the grant allows writing) and MediaStore items owned by the app;
     * returns false instead of faking success when Android refuses.
     */
    fun renameItem(context: Context, item: LocalMediaItem, newName: String): Boolean =
        renameItemDetailed(context, item, newName).success

    fun renameItemDetailed(context: Context, item: LocalMediaItem, newName: String): RenameResult {
        val clean = sanitizeFileName(newName, item.name)
        if (clean.isBlank() || clean == item.name) return RenameResult(false)
        val uri = runCatching { Uri.parse(item.uriString) }.getOrNull() ?: return RenameResult(false)

        if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) } ?: return RenameResult(false)
            val parent = file.parentFile ?: return RenameResult(false)
            val target = ensureUniqueTarget(parent, clean)
            val srtPair = renameSiblingSrt(file, target)
            val ok = runCatching { file.renameTo(target) }.getOrDefault(false)
            if (!ok) return RenameResult(false)
            if (srtPair != null) {
                runCatching { File(srtPair.first).renameTo(File(srtPair.second)) }
            }
            scanFiles(context, listOf(file.absolutePath, target.absolutePath))
            return RenameResult(
                success = true,
                newUriString = Uri.fromFile(target).toString(),
                newFileName = target.name,
                newFolderLabel = item.folderLabel,
                srtOldPath = srtPair?.first,
                srtNewPath = srtPair?.second
            )
        }
        if (DocumentsContract.isDocumentUri(context, uri)) {
            val renamedUri = runCatching {
                DocumentsContract.renameDocument(context.contentResolver, uri, clean)
            }.getOrNull()
            if (renamedUri != null) {
                return RenameResult(
                    success = true,
                    newUriString = renamedUri.toString(),
                    newFileName = clean,
                    newFolderLabel = item.folderLabel
                )
            }
        }
        val oldRealFile = resolveRealPathFromMediaStore(context, uri)?.let { File(it) }
        val updated = runCatching {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, clean)
            }
            context.contentResolver.update(uri, values, null, null) > 0
        }.getOrDefault(false)
        if (updated) {
            var srtOld: String? = null
            var srtNew: String? = null
            if (oldRealFile != null && oldRealFile.parentFile != null) {
                val destFile = File(oldRealFile.parentFile, clean)
                val srtPair = renameSiblingSrt(oldRealFile, destFile)
                if (srtPair != null && runCatching { File(srtPair.first).renameTo(File(srtPair.second)) }.getOrDefault(false)) {
                    srtOld = srtPair.first
                    srtNew = srtPair.second
                }
            }
            return RenameResult(
                success = true,
                newUriString = item.uriString,
                newFileName = clean,
                newFolderLabel = item.folderLabel,
                srtOldPath = srtOld,
                srtNewPath = srtNew
            )
        }
        // Fallback: direct filesystem rename if writable
        if (oldRealFile != null && oldRealFile.exists() && oldRealFile.parentFile != null) {
            val target = ensureUniqueTarget(oldRealFile.parentFile!!, clean)
            val srtPair = renameSiblingSrt(oldRealFile, target)
            if (runCatching { oldRealFile.renameTo(target) }.getOrDefault(false)) {
                if (srtPair != null) runCatching { File(srtPair.first).renameTo(File(srtPair.second)) }
                scanFiles(context, listOf(oldRealFile.absolutePath, target.absolutePath))
                return RenameResult(
                    success = true,
                    newUriString = Uri.fromFile(target).toString(),
                    newFileName = target.name,
                    newFolderLabel = item.folderLabel,
                    srtOldPath = srtPair?.first,
                    srtNewPath = srtPair?.second
                )
            }
        }
        return RenameResult(false)
    }

    /**
     * Moves a library file into Downloads/VeloDL/<subFolder>/ and renames it (plus sibling .srt!).
     */
    fun moveAndRenameItem(
        context: Context,
        item: LocalMediaItem,
        targetSubFolder: String,
        newName: String
    ): Boolean = moveAndRenameItemDetailed(context, item, targetSubFolder, newName).success

    fun moveAndRenameItemDetailed(
        context: Context,
        item: LocalMediaItem,
        targetSubFolder: String,
        newName: String
    ): RenameResult {
        val cleanName = sanitizeFileName(newName, item.name)
        val cleanFolder = sanitizeFolderPath(targetSubFolder)
        val uri = runCatching { Uri.parse(item.uriString) }.getOrNull() ?: return RenameResult(false)
        val relPath = if (cleanFolder.isBlank()) {
            "${Environment.DIRECTORY_DOWNLOADS}/VeloDL"
        } else {
            "${Environment.DIRECTORY_DOWNLOADS}/VeloDL/$cleanFolder"
        }

        // Plain file:// path move + rename
        if (uri.scheme == "file") {
            val srcFile = uri.path?.let { File(it) } ?: return RenameResult(false)
            val baseRoot = publicVeloDlDir()
            val destDir = if (cleanFolder.isBlank()) baseRoot else File(baseRoot, cleanFolder)
            if (!destDir.exists()) destDir.mkdirs()
            val destFile = ensureUniqueTarget(destDir, cleanName)
            val srtPair = renameSiblingSrt(srcFile, destFile)
            val moved = runCatching {
                srcFile.renameTo(destFile) || (srcFile.copyTo(destFile, overwrite = false).let { srcFile.delete() })
            }.getOrDefault(false)
            if (!moved) return RenameResult(false)
            if (srtPair != null) {
                runCatching {
                    val s = File(srtPair.first)
                    val d = File(srtPair.second)
                    d.parentFile?.mkdirs()
                    if (!s.renameTo(d)) { s.copyTo(d, overwrite = true); s.delete() }
                }
            }
            scanFiles(context, listOf(srcFile.absolutePath, destFile.absolutePath))
            return RenameResult(
                success = true,
                newUriString = Uri.fromFile(destFile).toString(),
                newFileName = destFile.name,
                newFolderLabel = relPath,
                srtOldPath = srtPair?.first,
                srtNewPath = srtPair?.second
            )
        }

        // MediaStore move + rename (Android 10+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            uri.scheme == "content" &&
            !DocumentsContract.isDocumentUri(context, uri)
        ) {
            val oldRealFile = resolveRealPathFromMediaStore(context, uri)?.let { File(it) }
            val updated = runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, cleanName)
                    put(MediaStore.Downloads.RELATIVE_PATH, relPath)
                }
                context.contentResolver.update(uri, values, null, null) > 0
            }.getOrDefault(false)
            if (updated) {
                var srtOld: String? = null
                var srtNew: String? = null
                if (oldRealFile != null) {
                    val destDir = File(publicVeloDlDir(), cleanFolder)
                    if (!destDir.exists()) destDir.mkdirs()
                    val destFile = File(destDir, cleanName)
                    val srtPair = renameSiblingSrt(oldRealFile, destFile)
                    if (srtPair != null) {
                        val okSrt = runCatching {
                            val s = File(srtPair.first)
                            val d = File(srtPair.second)
                            d.parentFile?.mkdirs()
                            s.renameTo(d) || (s.copyTo(d, overwrite = true).let { s.delete() })
                        }.getOrDefault(false)
                        if (okSrt) {
                            srtOld = srtPair.first
                            srtNew = srtPair.second
                        }
                    }
                }
                return RenameResult(
                    success = true,
                    newUriString = item.uriString,
                    newFileName = cleanName,
                    newFolderLabel = relPath,
                    srtOldPath = srtOld,
                    srtNewPath = srtNew
                )
            }
        }
        return if (cleanName != item.name) renameItemDetailed(context, item, cleanName) else RenameResult(false)
    }

    /** Creates a subfolder inside Downloads/VeloDL. */
    fun createSubFolder(subFolderName: String): Boolean {
        val clean = sanitizeFolderPath(subFolderName)
        if (clean.isBlank()) return false
        val dir = File(publicVeloDlDir(), clean)
        return dir.exists() || runCatching { dir.mkdirs() }.getOrDefault(false)
    }

    /** Lists existing subfolders inside Downloads/VeloDL. */
    fun listSubFolders(items: List<LocalMediaItem>): List<String> {
        val fromItems = items.mapNotNull { item ->
            item.folderLabel.substringAfterLast('/').takeIf { it.isNotBlank() && it != "VeloDL" && it != "مقاطع من الهاتف" }
        }
        val fromDisk = runCatching {
            publicVeloDlDir().listFiles()?.filter { it.isDirectory }?.map { it.name }.orEmpty()
        }.getOrDefault(emptyList())
        return (fromItems + fromDisk).distinct().sorted()
    }

    fun publicVeloDlDir(): File {
        @Suppress("DEPRECATION")
        return File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "VeloDL"
        )
    }

    private fun sanitizeFileName(raw: String, fallback: String): String {
        val cleaned = raw.trim()
            .replace("✨", "")
            .replace(Regex("""[/\\:*?"<>|\r\n]"""), " ")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        if (cleaned.isBlank()) return fallback
        val origExt = fallback.substringAfterLast('.', "")
        val hasExt = origExt.isNotBlank() && cleaned.endsWith(".$origExt", ignoreCase = true)
        val finalName = if (origExt.isNotBlank() && !hasExt) "$cleaned.$origExt" else cleaned
        return finalName.take(140)
    }

    private fun sanitizeFolderPath(raw: String): String =
        raw.trim().split('/')
            .map { it.trim().replace("✨", "").replace(Regex("""[/\\:*?"<>|\r\n]"""), " ").trim() }
            .filter { it.isNotBlank() && it != "." && it != ".." && !it.equals("VeloDL", ignoreCase = true) }
            .joinToString("/")

    private fun ensureUniqueTarget(dir: File, name: String): File {
        val candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        for (i in 2..99) {
            val alt = if (ext.isNotBlank()) "$base ($i).$ext" else "$base ($i)"
            val f = File(dir, alt)
            if (!f.exists()) return f
        }
        return File(dir, "${base}_${System.currentTimeMillis()}" + if (ext.isNotBlank()) ".$ext" else "")
    }

    private fun renameSiblingSrt(srcVideo: File, dstVideo: File): Pair<String, String>? {
        val parent = srcVideo.parentFile ?: return null
        val srcBase = srcVideo.nameWithoutExtension
        val dstBase = dstVideo.nameWithoutExtension
        val srt = parent.listFiles()?.firstOrNull { f ->
            f.isFile &&
                f.extension.equals("srt", ignoreCase = true) &&
                f.nameWithoutExtension.startsWith(srcBase, ignoreCase = true)
        } ?: return null
        val suffix = srt.name.removePrefix(srcBase)
        val targetSrt = File(dstVideo.parentFile ?: parent, "$dstBase$suffix")
        return srt.absolutePath to targetSrt.absolutePath
    }

    private fun resolveRealPathFromMediaStore(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DISPLAY_NAME),
            null, null, null
        )?.use { c ->
            if (!c.moveToFirst()) return@use null
            val dataIdx = c.getColumnIndex(MediaStore.MediaColumns.DATA)
            val dataPath = if (dataIdx >= 0) c.getString(dataIdx) else null
            if (!dataPath.isNullOrBlank()) return@use dataPath
            val relIdx = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
            val nameIdx = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            val rel = if (relIdx >= 0) c.getString(relIdx) else null
            val name = if (nameIdx >= 0) c.getString(nameIdx) else null
            if (!rel.isNullOrBlank() && !name.isNullOrBlank()) {
                @Suppress("DEPRECATION")
                File(Environment.getExternalStorageDirectory(), "$rel$name").absolutePath
            } else null
        }
    }.getOrNull()

    private fun scanFiles(context: Context, paths: List<String>) {
        if (paths.isEmpty()) return
        runCatching {
            MediaScannerConnection.scanFile(context, paths.toTypedArray(), null, null)
        }
    }

    /** Deletes a library file; false when Android refuses the delete. */
    fun deleteItem(context: Context, item: LocalMediaItem): Boolean {
        val uri = runCatching { Uri.parse(item.uriString) }.getOrNull() ?: return false
        if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) } ?: return false
            return runCatching { file.delete() }.getOrDefault(false)
        }
        if (DocumentsContract.isDocumentUri(context, uri)) {
            val deleted = runCatching {
                DocumentsContract.deleteDocument(context.contentResolver, uri)
            }.getOrDefault(false)
            if (deleted) return true
        }
        return runCatching {
            context.contentResolver.delete(uri, null, null) > 0
        }.getOrDefault(false)
    }

    private fun mimeForExtension(ext: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            in VIDEO_EXTENSIONS -> "video/mp4"
            in AUDIO_EXTENSIONS -> "audio/mpeg"
            else -> "application/octet-stream"
        }
}
