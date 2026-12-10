package com.velodl.app.engine

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * Built-in AdBlocker + PWA Standalone Shell CSS/JS injector.
 * Makes embedded YouTube and other sites feel like clean installed native PWAs.
 */
object AdBlockFilter {

    private val BLOCKED_HOSTS = setOf(
        "doubleclick.net",
        "googleadservices.com",
        "googlesyndication.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "adclick.g.doubleclick.net",
        "googleads.g.doubleclick.net",
        "tpc.googlesyndication.com",
        "ads.youtube.com",
        "an.facebook.com",
        "pixel.facebook.com",
        "ads.tiktok.com",
        "analytics.tiktok.com",
        "ads-api.twitter.com",
        "static.ads-twitter.com",
        "taboola.com",
        "outbrain.com",
        "adnxs.com",
        "criteo.com",
        "rubiconproject.com",
        "pubmatic.com",
        "amazon-adsystem.com",
        "moatads.com",
        "scorecardresearch.com",
        "quantserve.com",
        "zedo.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "exoclick.com"
    )

    private val BLOCKED_URL_FRAGMENTS = listOf(
        "/pagead/",
        "/ptracking",
        "/api/stats/ads",
        "youtube.com/get_midroll",
        "doubleclick.net",
        "ad_status=1",
        "/adunit/"
    )

    fun isAdRequest(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        val host = runCatching { Uri.parse(lower).host }.getOrNull() ?: return false
        if (BLOCKED_HOSTS.any { blocked -> host == blocked || host.endsWith(".$blocked") }) {
            return true
        }
        return BLOCKED_URL_FRAGMENTS.any { lower.contains(it) }
    }

    fun emptyBlockedResponse(): WebResourceResponse {
        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
    }

    /**
     * Injects clean PWA styling to hide "Open in App" nag banners and ad containers.
     */
    fun buildPwaInjectionScript(adBlockEnabled: Boolean): String {
        val adCss = if (adBlockEnabled) {
            """
            ytm-promoted-sparkles-web-renderer,
            ytm-companion-ad-renderer,
            ytm-ad-slot-renderer,
            .ad-showing .video-ads,
            .ytp-ad-overlay-container,
            .ytp-ad-message-container,
            ad-slot-renderer,
            [class*="ad-banner"],
            [id*="google_ads"] {
                display: none !important;
            }
            """
        } else ""

        val pwaCss = """
            /* Hide "Open in App" banners to keep native standalone PWA feel */
            ytm-app-promo-banner-renderer,
            ytm-mealbar-promo-renderer,
            .smartbanner,
            [data-e2e="open-app-banner"],
            [class*="OpenInApp"],
            [class*="AppBanner"] {
                display: none !important;
            }
            $adCss
        """.trimIndent().replace("\n", " ")

        return """
            (function() {
                try {
                    var id = 'velodl-pwa-style';
                    var st = document.getElementById(id);
                    if (!st) {
                        st = document.createElement('style');
                        st.id = id;
                        document.head.appendChild(st);
                    }
                    st.textContent = `$pwaCss`;
                    ${if (adBlockEnabled) """
                    // Auto-skip video ads if present on YouTube mobile
                    if (!window.__veloAdHook) {
                        window.__veloAdHook = setInterval(function() {
                            var skip = document.querySelector('.ytp-ad-skip-button, .ytp-skip-ad-button, .ytp-ad-skip-button-modern');
                            if (skip) skip.click();
                            var adPlayer = document.querySelector('.ad-showing video');
                            if (adPlayer && isFinite(adPlayer.duration) && adPlayer.duration > 0) {
                                adPlayer.currentTime = adPlayer.duration;
                            }
                        }, 900);
                    }
                    """ else ""}
                } catch (e) {}
            })();
        """.trimIndent()
    }
}
