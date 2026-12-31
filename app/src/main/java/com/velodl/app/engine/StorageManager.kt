package com.velodl.app.engine

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

data class StorageStats(
    val libraryBytes: Long = 0L,
    val libraryFileCount: Int = 0,
    val stagingBytes: Long = 0L,
    val stagingFileCount: Int = 0,
    val duplicateCount: Int = 0,
    val duplicateBytes: Long = 0L
)

/**
 * Storage insights for the Smart Organize panel: size of the public
 * Downloads/VeloDL library (via MediaStore on Android 10+, direct files below),
 * leftover staging data after crashes, and exact duplicates (same name + size).
 */
object StorageManager {

    private data class LibraryEntry(
        val uri: Uri?,
        val file: File?,
        val name: String,
        val size: Long
    )

    fun getStats(context: Context, libraryTreeUri: String = ""): StorageStats {
        val fromDownloads = LocalLibrary.scanDownloadFolder(context)
        val fromPicked = if (libraryTreeUri.isNotBlank()) {
            LocalLibrary.scanPickedFolder(context, libraryTreeUri)
        } else {
            emptyList()
        }
        val merged = LocalLibrary.mergeLibrary(fromDownloads, fromPicked)
        val stagingFiles = stagingDir(context).walkTopDown()
            .filter { it.isFile }
            .toList()
        val duplicates = merged
            .filter { it.sizeBytes > 0L }
            .groupBy { it.name.trim().lowercase() to it.sizeBytes }
            .values
            .filter { it.size > 1 }
            .flatMap { it.drop(1) }
        return StorageStats(
            libraryBytes = merged.sumOf { it.sizeBytes },
            libraryFileCount = merged.size,
            stagingBytes = stagingFiles.sumOf { it.length() },
            stagingFileCount = stagingFiles.size,
            duplicateCount = duplicates.size,
            duplicateBytes = duplicates.sumOf { it.sizeBytes }
        )
    }

    /** Deletes leftover staging task dirs (normally cleaned after every download). Returns freed bytes. */
    fun cleanStaging(context: Context): Long {
        val base = stagingDir(context)
        if (!base.exists()) return 0L
        var freed = 0L
        base.listFiles()?.forEach { child ->
            freed += child.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            runCatching { child.deleteRecursively() }
        }
        return freed
    }

    /** Deletes exact duplicates (same display name + size), keeping the first copy. Returns (count, bytes). */
    fun deleteDuplicates(context: Context): Pair<Int, Long> {
        val duplicates = findDuplicateEntries(listLibrary(context))
        var deleted = 0
        var freed = 0L
        for (entry in duplicates) {
            val ok = when {
                entry.uri != null -> runCatching { context.contentResolver.delete(entry.uri, null, null) > 0 }.getOrDefault(false)
                entry.file != null -> runCatching { entry.file.delete() }.getOrDefault(false)
                else -> false
            }
            if (ok) {
                deleted++
                freed += entry.size
            }
        }
        return deleted to freed
    }

    private fun findDuplicateEntries(library: List<LibraryEntry>): List<LibraryEntry> =
        library.filter { it.size > 0L }
            .groupBy { it.name to it.size }
            .values
            .filter { it.size > 1 }
            .flatMap { it.drop(1) }

    private fun stagingDir(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
        return File(base, "VeloDL_staging")
    }

    private fun listLibrary(context: Context): List<LibraryEntry> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val result = mutableListOf<LibraryEntry>()
            runCatching {
                val collection = MediaStore.Files.getContentUri("external")
                val projection = arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE
                )
                context.contentResolver.query(
                    collection,
                    projection,
                    "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                    arrayOf("${Environment.DIRECTORY_DOWNLOADS}/VeloDL%"),
                    null
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    while (cursor.moveToNext()) {
                        val size = cursor.getLong(sizeIdx)
                        if (size <= 0L) continue
                        result.add(
                            LibraryEntry(
                                uri = ContentUris.withAppendedId(collection, cursor.getLong(idIdx)),
                                file = null,
                                name = cursor.getString(nameIdx).orEmpty(),
                                size = size
                            )
                        )
                    }
                }
            }
            return result
        }
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "VeloDL"
        )
        if (!dir.exists()) return emptyList()
        return dir.walkTopDown()
            .filter { it.isFile && it.length() > 0L }
            .map { LibraryEntry(uri = null, file = it, name = it.name, size = it.length()) }
            .toList()
    }
}
