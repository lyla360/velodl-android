package com.velodl.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class HistoryRepository(context: Context) {

    private val historyFile = File(context.filesDir, "download_history.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val mutex = Mutex()

    private val _tasks = MutableStateFlow<List<DownloadTask>>(loadInitial())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    private fun loadInitial(): List<DownloadTask> {
        if (!historyFile.exists()) return emptyList()
        return runCatching {
            val loaded = json.decodeFromString<List<DownloadTask>>(historyFile.readText())
            // Reset interrupted active downloads from previous app session
            loaded.map { task ->
                if (task.status == DownloadStatus.DOWNLOADING ||
                    task.status == DownloadStatus.FETCHING ||
                    task.status == DownloadStatus.MERGING ||
                    task.status == DownloadStatus.QUEUED
                ) {
                    task.copy(
                        status = DownloadStatus.PAUSED,
                        autoResume = true,
                        statusLine = "توقف عند إغلاق التطبيق — سيُستأنف تلقائياً"
                    )
                } else {
                    task
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun upsert(task: DownloadTask) {
        mutex.withLock {
            val current = _tasks.value.toMutableList()
            val idx = current.indexOfFirst { it.id == task.id }
            if (idx >= 0) {
                current[idx] = task
            } else {
                current.add(0, task)
            }
            _tasks.value = current
            persist(current)
        }
    }

    suspend fun updateTask(id: String, transform: (DownloadTask) -> DownloadTask) {
        mutex.withLock {
            val current = _tasks.value.toMutableList()
            val idx = current.indexOfFirst { it.id == id }
            if (idx >= 0) {
                current[idx] = transform(current[idx])
                _tasks.value = current
                persist(current)
            }
        }
    }

    suspend fun remove(id: String) {
        mutex.withLock {
            val updated = _tasks.value.filterNot { it.id == id }
            _tasks.value = updated
            persist(updated)
        }
    }

    suspend fun clearFinished() {
        mutex.withLock {
            val updated = _tasks.value.filter {
                it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.WAITING_WIFI ||
                    it.status == DownloadStatus.FETCHING ||
                    it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.MERGING
            }
            _tasks.value = updated
            persist(updated)
        }
    }

    private suspend fun persist(items: List<DownloadTask>) = withContext(Dispatchers.IO) {
        runCatching {
            historyFile.writeText(json.encodeToString(items))
        }
    }
}
