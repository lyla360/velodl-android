package com.velodl.app.engine

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val latestVersion: String,
    val releaseName: String,
    val releaseUrl: String
)

object AppUpdater {

    private const val RELEASES_LATEST_URL =
        "https://api.github.com/repos/lyla360/velodl-android/releases/latest"

    /** Fetches the latest published GitHub release. Returns null on any network/parse error. */
    fun fetchLatestRelease(): AppUpdateInfo? = runCatching {
        val conn = (URL(RELEASES_LATEST_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "VeloDL-Android")
        }
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").removePrefix("v").trim()
            val url = json.optString("html_url")
            if (tag.isBlank() || url.isBlank()) return@runCatching null
            AppUpdateInfo(
                latestVersion = tag,
                releaseName = json.optString("name").ifBlank { tag },
                releaseUrl = url
            )
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    /** 1 if [a] is newer than [b], -1 if older, 0 if equal. Handles "3.7.0" vs "3.6.1-beta". */
    fun compareVersionNames(a: String, b: String): Int {
        val pa = a.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val pb = b.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val len = maxOf(pa.size, pb.size)
        for (i in 0 until len) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return if (x > y) 1 else -1
        }
        return 0
    }
}
