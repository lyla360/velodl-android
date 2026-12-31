package com.velodl.app

import com.velodl.app.ai.AiActionParser
import com.velodl.app.ai.AiChatIntent
import com.velodl.app.ai.AiClient
import com.velodl.app.ai.SrtProcessor
import com.velodl.app.engine.AppUpdater
import com.velodl.app.engine.WebSearchClient
import com.velodl.app.engine.YouTubeRssParser
import com.velodl.app.player.PlayerQueueLogic
import com.velodl.app.player.SeekAccumulator
import com.velodl.app.ui.components.formatBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun newerPatch_isGreater() {
        assertEquals(1, AppUpdater.compareVersionNames("3.7.0", "3.6.1"))
    }

    @Test
    fun older_isLess() {
        assertEquals(-1, AppUpdater.compareVersionNames("3.6.1", "3.7.0"))
    }

    @Test
    fun equalWithPadding_isZero() {
        assertEquals(0, AppUpdater.compareVersionNames("3.7", "3.7.0"))
        assertEquals(0, AppUpdater.compareVersionNames("3.7.0", "3.7.0"))
    }

    @Test
    fun suffixIsIgnored() {
        assertEquals(0, AppUpdater.compareVersionNames("3.7.0-beta", "3.7.0"))
        assertEquals(1, AppUpdater.compareVersionNames("4.0.0", "3.9.9"))
    }
}

class FormatBytesTest {

    @Test
    fun zeroOrNegative_isUnknown() {
        assertEquals("حجم غير معروف", formatBytes(0L))
        assertEquals("حجم غير معروف", formatBytes(-5L))
    }

    @Test
    fun kilobytes() {
        assertEquals("2 KB", formatBytes(2 * 1024L))
    }

    @Test
    fun megabytes() {
        assertEquals("1.5 MB", formatBytes(1_572_864L))
    }

    @Test
    fun gigabytes() {
        assertEquals("1.00 GB", formatBytes(1_073_741_824L))
    }
}

class SrtProcessorTest {

    @Test
    fun parseAndRebuild_preservesTimecodes() {
        val raw = """
            1
            00:00:01,000 --> 00:00:03,500
            Hello world!

            2
            00:00:04.000 --> 00:00:06.250
            Line one
            Line two
        """.trimIndent()
        val cues = SrtProcessor.parseSrt(raw)
        assertEquals(2, cues.size)
        assertEquals("00:00:04,000 --> 00:00:06,250", cues[1].timecode)
        val rebuilt = SrtProcessor.buildSrt(cues)
        assertTrue(rebuilt.contains("00:00:01,000 --> 00:00:03,500"))
        assertTrue(rebuilt.contains("Line one\nLine two"))
    }

    @Test
    fun parseTranslatedBatch_stripsFencesAndFallsBackSafely() {
        val raw = """
            1
            00:00:01,000 --> 00:00:02,000
            Hi

            2
            00:00:03,000 --> 00:00:04,000
            Bye
        """.trimIndent()
        val batch = SrtProcessor.parseSrt(raw)
        val aiResp = "```json\n[{\"i\":1,\"t\":\"مرحباً\"}]\n```"
        val out = SrtProcessor.parseTranslatedBatch(aiResp, batch)
        assertEquals("مرحباً", out[0].text)
        assertEquals("Bye", out[1].text)
        assertEquals(batch[0].timecode, out[0].timecode)
    }

    @Test
    fun cleanRawTitle_stripsTagsAndExtension() {
        val cleaned = SrtProcessor.cleanRawTitle("Python_Crash_Course [4K] (Official Video) #coding.mp4")
        assertEquals("Python Crash Course", cleaned)
    }

    @Test
    fun cleanRawTitle_stripsSocialStatsPrefix() {
        val cleaned = SrtProcessor.cleanRawTitle("20K views · 547 reactions | اكتشف أنه مجرد شخصية محكوم عليها.mp4")
        assertEquals("اكتشف أنه مجرد شخصية محكوم عليها", cleaned)
    }

    @Test
    fun looksArabic_detectsCorrectly() {
        assertTrue(SrtProcessor.looksArabic("شرح تطبيق VeloDL الجديد"))
        assertFalse(SrtProcessor.looksArabic("Learn Kotlin in 10 minutes"))
    }
}

class PlayerQueueLogicTest {

    @Test
    fun nextAndPrev_respectBounds() {
        assertEquals(1, PlayerQueueLogic.nextIndex(0, 3))
        assertNull(PlayerQueueLogic.nextIndex(2, 3))
        assertNull(PlayerQueueLogic.prevIndex(0, 3))
        assertEquals(1, PlayerQueueLogic.prevIndex(2, 3))
        assertNull(PlayerQueueLogic.nextIndex(0, 1))
    }

    @Test
    fun seekAccumulator_stacksConsecutiveTapsAndResetsOnSwitch() {
        val acc = SeekAccumulator(stepSeconds = 10, windowMs = 750L)
        assertEquals(10, acc.registerTap(1, 1000L))
        assertEquals(20, acc.registerTap(1, 1400L))
        assertEquals(30, acc.registerTap(1, 1900L))
        // Switch direction resets immediately
        assertEquals(-10, acc.registerTap(-1, 2100L))
        assertEquals(-20, acc.registerTap(-1, 2500L))
        // Expired window resets
        assertEquals(-10, acc.registerTap(-1, 4000L))
    }
}

class AiActionParserTest {

    @Test
    fun parseChatIntent_searchWithCodeFence() {
        val raw = "```json\n{\"action\":\"search\",\"query\":\"kotlin tutorial\",\"audio_only\":false,\"max_height\":720,\"reply\":\"حاضر!\"}\n```"
        val intent = AiActionParser.parseChatIntent(raw, "ابحث عن شرح كوتلن")
        assertTrue(intent is AiChatIntent.Search)
        val search = intent as AiChatIntent.Search
        assertEquals("kotlin tutorial", search.query)
        assertEquals(720, search.maxHeight)
    }

    @Test
    fun parseSmartRenamePlan_sanitizesFolderAndExtension() {
        val raw = """{"folder":"برمجة/Kotlin","filename":"درس كوتلن 1.mp4","reason":"تعليم"}"""
        val plan = AiActionParser.parseSmartRenamePlan(raw, "fallback.mp4")
        assertEquals("برمجة Kotlin", plan?.folderName)
        assertEquals("درس كوتلن 1", plan?.baseFileName)
    }

    @Test
    fun parseBatchOrganization_parsesArray() {
        val raw = """[{"id":0,"folder":"دونغهوا","name":"الحلقة 12"}]"""
        val map = AiActionParser.parseBatchOrganization(raw)
        assertEquals(1, map.size)
        assertEquals("دونغهوا", map[0]?.folderName)
        assertEquals("الحلقة 12", map[0]?.baseFileName)
    }

    @Test
    fun normalizeBaseUrl_handlesSuffixesAndScheme() {
        assertEquals("https://opencode.ai/zen/v1", AiClient.normalizeBaseUrl("opencode.ai/zen/v1/chat/completions"))
        assertEquals("http://localhost:8080/v1", AiClient.normalizeBaseUrl("http://localhost:8080/v1/models/"))
    }

    @Test
    fun isFreeOpenAiModel_detectsOpenRouterAndZeroPricing() {
        assertTrue(AiClient.isFreeOpenAiModel("meta-llama/llama-3.3-70b-instruct:free"))
        assertTrue(AiClient.isFreeOpenAiModel("deepseek/deepseek-r1", "0", "0"))
        assertTrue(AiClient.isFreeOpenAiModel("big-pickle"))
        assertFalse(AiClient.isFreeOpenAiModel("openai/gpt-4o", "0.0000025", "0.00001"))
    }

    @Test
    fun parseChatIntent_translateFallbackEvenIfModelRefuses() {
        val refused = """{"action":"reply","reply":"ميزة ترجمة العناوين التلقائية غير متوفرة حالياً"}"""
        val intent = AiActionParser.parseChatIntent(refused, "ترجم العناوين الصينية الى العربي")
        assertTrue(intent is AiChatIntent.TranslateLibrary)
        assertEquals("chinese", (intent as AiChatIntent.TranslateLibrary).scope)
    }

    @Test
    fun parseChatIntent_undoAndWebSearchAndFollow() {
        val undoIntent = AiActionParser.parseChatIntent("لا أدري", "تراجع عن آخر تعديل")
        assertTrue(undoIntent is AiChatIntent.UndoLastAction)

        val webRaw = """{"action":"web_search","query":"kotlin coroutines","reply":"سأبحث في الويب"}"""
        val webIntent = AiActionParser.parseChatIntent(webRaw, "ابحث في النت")
        assertTrue(webIntent is AiChatIntent.WebSearch)
        assertEquals("kotlin coroutines", (webIntent as AiChatIntent.WebSearch).query)

        val followRaw = """{"action":"follow_channel","target":"@MangaEraClub","auto_download":true,"reply":"تم"}"""
        val followIntent = AiActionParser.parseChatIntent(followRaw, "تابع القناة")
        assertTrue(followIntent is AiChatIntent.FollowChannel)
        assertTrue((followIntent as AiChatIntent.FollowChannel).autoDownloadOnWifi)
    }

    @Test
    fun parseBatchTranslations_stripsEmojiAndNormalizesSeasons() {
        val raw = """[{"id":0,"ar":"✨ جيش الحدود - 第04季"}]"""
        val map = AiActionParser.parseBatchTranslations(raw)
        assertEquals("جيش الحدود - الموسم 04", map[0])
    }

    @Test
    fun srtProcessor_foreignScriptAndSeasonAndNaturalSort() {
        assertTrue(SrtProcessor.hasForeignScript("乱世边军：儒骨人屠 - 第04季.mp4"))
        assertFalse(SrtProcessor.hasForeignScript("موسى - عادل وان.mp4"))
        assertEquals("乱世边军：儒骨人屠 - الموسم 04", SrtProcessor.normalizeSeasonLabels("乱世边军：儒骨人屠 - 第04季"))
        assertTrue(
            SrtProcessor.naturalSortKey("الموسم 2") < SrtProcessor.naturalSortKey("الموسم 10")
        )
    }

    @Test
    fun youTubeRssParser_extractsChannelIdAndEntries() {
        val sampleXml = """
            <feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/">
              <author><name>Ling Shan Studio</name></author>
              <entry>
                <yt:videoId>abc123XYZ00</yt:videoId>
                <title>Episode 07 &amp; Finale</title>
                <link rel="alternate" href="https://www.youtube.com/watch?v=abc123XYZ00"/>
                <published>2026-12-30T10:00:00+00:00</published>
                <media:thumbnail url="https://i.ytimg.com/vi/abc123XYZ00/hqdefault.jpg"/>
              </entry>
            </feed>
        """.trimIndent()
        val entries = YouTubeRssParser.parseAtomFeed(sampleXml)
        assertEquals(1, entries.size)
        assertEquals("abc123XYZ00", entries[0].videoId)
        assertEquals("Episode 07 & Finale", entries[0].title)
        assertEquals("Ling Shan Studio", entries[0].channelName)
        assertEquals(
            "UC1234567890abcdefghij",
            YouTubeRssParser.extractChannelIdFromHtmlOrUrl("https://www.youtube.com/channel/UC1234567890abcdefghij")
        )
    }

    @Test
    fun webSearchParser_unwrapsDuckDuckGoLinks() {
        val html = """
            <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fvideo">Example <b>Title</b></a>
            <a class="result__snippet">Sample <b>snippet</b> text</a>
        """.trimIndent()
        val results = WebSearchClient.parseDuckDuckGoHtml(html, 5)
        assertEquals(1, results.size)
        assertEquals("https://example.com/video", results[0].url)
        assertEquals("Example Title", results[0].title)
        assertEquals("Sample snippet text", results[0].snippet)
    }
}
