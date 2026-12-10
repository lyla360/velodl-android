package com.velodl.app.engine

import android.net.Uri
import android.webkit.CookieManager

/**
 * Automatically bridges logged-in WebView/PWA cookies into Netscape cookies.txt format for yt-dlp.
 */
object BrowserCookieBridge {

    fun buildMergedCookies(
        targetUrl: String,
        manualCookies: String,
        autoSyncEnabled: Boolean
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# Netscape HTTP Cookie File")

        if (manualCookies.isNotBlank()) {
            manualCookies.lineSequence()
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .forEach { sb.appendLine(it) }
        }

        if (autoSyncEnabled) {
            runCatching {
                val cm = CookieManager.getInstance()
                val host = Uri.parse(targetUrl).host?.lowercase() ?: return@runCatching
                val rootDomain = extractRootDomain(host)
                val urlsToQuery = linkedSetOf(
                    targetUrl,
                    "https://$host",
                    "https://www.$rootDomain",
                    "https://m.$rootDomain"
                )
                if (rootDomain == "youtube.com" || rootDomain == "youtu.be") {
                    urlsToQuery.add("https://www.youtube.com")
                    urlsToQuery.add("https://m.youtube.com")
                    urlsToQuery.add("https://music.youtube.com")
                    urlsToQuery.add("https://accounts.google.com")
                }

                val seen = HashSet<String>()
                val cookieDomain = if (rootDomain == "youtu.be") ".youtube.com" else ".$rootDomain"
                for (u in urlsToQuery) {
                    val raw = cm.getCookie(u) ?: continue
                    raw.split(';').forEach { pair ->
                        val idx = pair.indexOf('=')
                        if (idx > 0) {
                            val name = pair.substring(0, idx).trim()
                            val value = pair.substring(idx + 1).trim()
                            if (name.isNotBlank() && seen.add("$cookieDomain:$name")) {
                                sb.appendLine("$cookieDomain\tTRUE\t/\tTRUE\t2147483647\t$name\t$value")
                            }
                        }
                    }
                }
            }
        }

        val result = sb.toString()
        return if (result.lines().count { it.isNotBlank() && !it.startsWith("#") } > 0) result else ""
    }

    private fun extractRootDomain(host: String): String {
        val clean = host.removePrefix("www.").removePrefix("m.").removePrefix("mobile.")
        val parts = clean.split('.')
        return if (parts.size >= 2) {
            "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        } else {
            clean
        }
    }
}
