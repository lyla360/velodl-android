package com.velodl.app.engine

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * Built-in AdBlocker + PWA Standalone Shell CSS/JS injector.
 * Permanently removes "Open App" banners & full-screen app-install popups on:
 * - YouTube ("Open App" header button & promo banners)
 * - TikTok ("Get the full app experience / Open TikTok" blocking modal & top "Open app" pill)
 * - Instagram ("Use the Instagram app / Open in app / Switch to the App" banners & popups)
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
            [data-e2e="modal-open-app"],
            a[href*="download-link"],
            [class*="OpenInApp"],
            [class*="AppBanner"],
            [class*="DivOpenApp"],
            [class*="AppInstallBanner"] {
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

                    var host = (location.hostname || '').toLowerCase();

                    function nukeAppUpsells() {
                        // 1. Hide YouTube / TikTok / Instagram "Open App" header pills & buttons
                        var btnRx = /^(open app|get app|use app|open in app|use the app|open tiktok|open instagram|get the app|switch to the app|فتح التطبيق|تثبيت التطبيق|افتح التطبيق|استخدام التطبيق)$/i;
                        var nodes = document.querySelectorAll('ytm-mobile-topbar-renderer button, ytm-mobile-topbar-renderer a, header button, header a, nav button, nav a, ytm-button-renderer, button-view-model, [role="button"]');
                        for (var i = 0; i < nodes.length; i++) {
                            var el = nodes[i];
                            var txt = (el.innerText || el.textContent || '').trim();
                            var aria = (el.getAttribute('aria-label') || '').trim();
                            var href = (el.getAttribute('href') || '').toLowerCase();
                            if (btnRx.test(txt) || btnRx.test(aria) || href.indexOf('open_app') !== -1 || href.indexOf('app_promo') !== -1 || href.indexOf('download-link') !== -1) {
                                var wrapper = el.closest('ytm-button-renderer, button-view-model, ytm-open-app-button-renderer') || el;
                                wrapper.style.setProperty('display', 'none', 'important');
                            }
                        }

                        // 2. Kill TikTok "Get the full app experience / Open TikTok" full-screen blocking modal
                        if (host.indexOf('tiktok.com') !== -1) {
                            var ttDialogs = document.querySelectorAll('[role="dialog"], [class*="Modal"], [class*="modal"], [class*="Overlay"], [class*="Popup"], [class*="DivContainer"], div');
                            for (var j = 0; j < ttDialogs.length; j++) {
                                var d = ttDialogs[j];
                                if (!d || d === document.body || d === document.documentElement) continue;
                                var t = (d.innerText || '').trim();
                                if (t.length > 0 && t.length < 320 &&
                                    (t.indexOf('Get the full app experience') !== -1 ||
                                     t.indexOf('Enjoy more videos and great features on the app') !== -1 ||
                                     t.indexOf('Open TikTok') !== -1 ||
                                     t.indexOf('احصل على تجربة التطبيق الكاملة') !== -1 ||
                                     t.indexOf('استمتع بمزيد من الفيديوهات') !== -1)) {
                                    // Walk up to the fixed full-screen backdrop wrapper if present
                                    var target = d;
                                    var p = d.parentElement;
                                    while (p && p !== document.body) {
                                        var cs = getComputedStyle(p);
                                        if (cs.position === 'fixed' && parseInt(cs.zIndex || '0', 10) >= 10) {
                                            target = p;
                                        }
                                        p = p.parentElement;
                                    }
                                    target.style.setProperty('display', 'none', 'important');
                                    target.style.setProperty('pointer-events', 'none', 'important');
                                    document.body.style.setProperty('overflow', 'auto', 'important');
                                    document.documentElement.style.setProperty('overflow', 'auto', 'important');
                                }
                            }
                        }

                        // 3. Kill Instagram "Use the Instagram app / Open in app / Get the app" popups & banners
                        if (host.indexOf('instagram.com') !== -1) {
                            var igNodes = document.querySelectorAll('[role="dialog"], [role="presentation"], section, div');
                            for (var k = 0; k < igNodes.length; k++) {
                                var box = igNodes[k];
                                if (!box || box === document.body || box === document.documentElement) continue;
                                var txtIg = (box.innerText || '').trim();
                                if (txtIg.length > 0 && txtIg.length < 360 &&
                                    (txtIg.indexOf('Use the Instagram app') !== -1 ||
                                     txtIg.indexOf('Get the Instagram app') !== -1 ||
                                     txtIg.indexOf('Open in the Instagram app') !== -1 ||
                                     txtIg.indexOf('Open Instagram') !== -1 ||
                                     txtIg.indexOf('Switch to the App') !== -1 ||
                                     txtIg.indexOf('استخدام تطبيق Instagram') !== -1 ||
                                     txtIg.indexOf('افتح في تطبيق Instagram') !== -1)) {
                                    // Try clicking "Not now" / "Continue on web" first if present
                                    var dismissBtn = Array.from(box.querySelectorAll('button, a, [role="button"]')).find(function(b) {
                                        var bt = (b.innerText || '').trim().toLowerCase();
                                        return bt === 'not now' || bt === 'continue on web' || bt === 'ليس الآن' || bt === 'المتابعة على الويب';
                                    });
                                    if (dismissBtn) {
                                        dismissBtn.click();
                                    } else {
                                        var csIg = getComputedStyle(box);
                                        if (csIg.position === 'fixed' || box.getAttribute('role') === 'dialog' || box.getAttribute('role') === 'presentation') {
                                            box.style.setProperty('display', 'none', 'important');
                                            box.style.setProperty('pointer-events', 'none', 'important');
                                            document.body.style.setProperty('overflow', 'auto', 'important');
                                        }
                                    }
                                }
                            }
                        }
                    }

                    nukeAppUpsells();
                    if (!window.__veloOpenAppObserver) {
                        window.__veloOpenAppObserver = new MutationObserver(function() {
                            nukeAppUpsells();
                        });
                        if (document.body) {
                            window.__veloOpenAppObserver.observe(document.body, { childList: true, subtree: true });
                        }
                        setInterval(nukeAppUpsells, 1200);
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
