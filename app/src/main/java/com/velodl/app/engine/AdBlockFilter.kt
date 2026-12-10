package com.velodl.app.engine

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * Built-in AdBlocker + PWA Standalone Shell CSS/JS injector.
 * Removes "Open App" pills/banners, hides ads, and enforces dark mode on YouTube mobile.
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
     * Injects clean PWA styling & DOM MutationObserver to:
     * 1. Permanently remove "Open App" / "فتح التطبيق" header buttons & app-promo banners
     * 2. Hide and auto-skip ads
     * 3. Enforce dark surface polish on YouTube mobile when app is in dark mode
     */
    fun buildPwaInjectionScript(adBlockEnabled: Boolean, forceDark: Boolean): String {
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

        val darkCss = if (forceDark) {
            """
            html[dark], html[dark] body, ytm-app[dark] {
                background-color: #121214 !important;
            }
            """
        } else ""

        val pwaCss = """
            ytm-app-promo-banner-renderer,
            ytm-mealbar-promo-renderer,
            ytm-open-app-button-renderer,
            ytm-mobile-topbar-renderer a[href*="open_app"],
            ytm-mobile-topbar-renderer a[href*="intent:"],
            ytm-mobile-topbar-renderer button[aria-label*="Open App" i],
            ytm-mobile-topbar-renderer button[aria-label*="فتح التطبيق"],
            .smartbanner,
            [data-e2e="open-app-banner"],
            [class*="OpenInApp"],
            [class*="AppBanner"] {
                display: none !important;
            }
            $adCss
            $darkCss
        """.trimIndent().replace("\n", " ")

        return """
            (function() {
                try {
                    ${if (forceDark) """
                    document.documentElement.setAttribute('dark', '');
                    """ else ""}
                    var id = 'velodl-pwa-style';
                    var st = document.getElementById(id);
                    if (!st) {
                        st = document.createElement('style');
                        st.id = id;
                        document.head.appendChild(st);
                    }
                    st.textContent = `$pwaCss`;

                    function hideOpenAppButtons() {
                        var rx = /^(open app|get app|use app|open in app|use the app|فتح التطبيق|تثبيت التطبيق|افتح التطبيق)$/i;
                        var nodes = document.querySelectorAll('ytm-mobile-topbar-renderer button, ytm-mobile-topbar-renderer a, header button, header a, ytm-button-renderer, button-view-model');
                        for (var i = 0; i < nodes.length; i++) {
                            var el = nodes[i];
                            var txt = (el.innerText || el.textContent || '').trim();
                            var aria = (el.getAttribute('aria-label') || '').trim();
                            var href = (el.getAttribute('href') || '').toLowerCase();
                            if (rx.test(txt) || rx.test(aria) || href.indexOf('open_app') !== -1 || href.indexOf('app_promo') !== -1) {
                                var wrapper = el.closest('ytm-button-renderer, button-view-model, ytm-open-app-button-renderer') || el;
                                wrapper.style.setProperty('display', 'none', 'important');
                            }
                        }
                    }

                    hideOpenAppButtons();
                    if (!window.__veloOpenAppObserver) {
                        window.__veloOpenAppObserver = new MutationObserver(function() {
                            hideOpenAppButtons();
                        });
                        if (document.body) {
                            window.__veloOpenAppObserver.observe(document.body, { childList: true, subtree: true });
                        }
                    }

                    ${if (adBlockEnabled) """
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
