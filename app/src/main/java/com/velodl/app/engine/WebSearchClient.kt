package com.velodl.app.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder

data class WebSearchResult(
    val title: String,
    val url: String,
    val snippet: String = ""
) {
    val looksDownloadableMedia: Boolean
        get() {
            val l = url.lowercase()
            return l.contains("youtube.com/") || l.contains("youtu.be/") ||
                l.contains("tiktok.com/") || l.contains("instagram.com/") ||
                l.contains("facebook.com/") || l.contains("fb.watch/") ||
                l.contains("x.com/") || l.contains("twitter.com/") ||
                l.contains("vimeo.com/") || l.contains("reddit.com/") ||
                l.contains("soundcloud.com/") || l.contains("dailymotion.com/") ||
                l.contains("bilibili.com/")
        }
}

/**
 * Lightweight, keyless web search client using DuckDuckGo HTML endpoint.
 * Pure Kotlin parser ([parseDuckDuckGoHtml]) is unit-tested on JVM.
 */
object WebSearchClient {

    suspend fun search(query: String, limit: Int = 6): Result<List<WebSearchResult>> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isBlank()) return@withContext Result.success(emptyList())
            runCatching {
                val encoded = URLEncoder.encode(q, "UTF-8")
                val conn = (URL("https://html.duckduckgo.com/html/?q=$encoded").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12_000
                    readTimeout = 15_000
                    instanceFollowRedirects = true
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                    )
                    setRequestProperty("Accept-Language", "ar,en;q=0.8")
                }
                try {
                    val html = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    if (conn.responseCode !in 200..299) {
                        throw IllegalStateException("فشل البحث في الويب (HTTP ${conn.responseCode})")
                    }
                    parseDuckDuckGoHtml(html, limit)
                } finally {
                    conn.disconnect()
                }
            }
        }

    internal fun parseDuckDuckGoHtml(html: String, limit: Int = 6): List<WebSearchResult> {
        if (html.isBlank()) return emptyList()
        val linkRegex = Regex(
            """<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val snippetRegex = Regex(
            """<a[^>]*class="[^"]*result__snippet[^"]*"[^>]*>(.*?)</a>|<div[^>]*class="[^"]*result__snippet[^"]*"[^>]*>(.*?)</div>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )

        val snippets = snippetRegex.findAll(html).map { m ->
            val raw = m.groupValues[1].ifBlank { m.groupValues[2] }
            cleanHtmlText(raw)
        }.toList()

        val results = mutableListOf<WebSearchResult>()
        val seenUrls = HashSet<String>()
        linkRegex.findAll(html).forEachIndexed { idx, match ->
            if (results.size >= limit) return@forEachIndexed
            val rawHref = match.groupValues[1]
            val finalUrl = unwrapDuckDuckGoUrl(decodeHtmlEntities(rawHref))
            if (!finalUrl.startsWith("http", ignoreCase = true)) return@forEachIndexed
            if (finalUrl.contains("duckduckgo.com/y.js")) return@forEachIndexed
            if (!seenUrls.add(finalUrl)) return@forEachIndexed
            val title = cleanHtmlText(match.groupValues[2])
            if (title.isBlank()) return@forEachIndexed
            val snippet = snippets.getOrNull(idx).orEmpty().take(200)
            results.add(WebSearchResult(title = title, url = finalUrl, snippet = snippet))
        }
        return results
    }

    private fun unwrapDuckDuckGoUrl(href: String): String {
        val normalized = if (href.startsWith("//")) "https:$href" else href
        val uddgMatch = Regex("""[?&]uddg=([^&]+)""").find(normalized)
        return if (uddgMatch != null) {
            runCatching { URLDecoder.decode(uddgMatch.groupValues[1], "UTF-8") }.getOrDefault(normalized)
        } else {
            normalized
        }
    }

    private fun cleanHtmlText(raw: String): String {
        val noTags = raw.replace(Regex("""<[^>]+>"""), " ")
        return decodeHtmlEntities(noTags)
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
    }

    private fun decodeHtmlEntities(input: String): String =
        input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&nbsp;", " ")
}
