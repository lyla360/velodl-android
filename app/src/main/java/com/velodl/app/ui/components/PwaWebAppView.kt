package com.velodl.app.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.velodl.app.data.ThemeMode
import com.velodl.app.engine.AdBlockFilter
import com.velodl.app.ui.theme.VeloGold
import com.velodl.app.ui.theme.VeloGoldOn
import org.json.JSONObject

/**
 * Full-screen Standalone Embedded PWA Container (zero browser chrome).
 * - Permanently removes YouTube "Open App" pill & banners
 * - Forces YouTube OLED Dark Mode when app is dark
 * - Reads LIVE window.location.href & document.title on download tap (fixes SPA stale URL bug)
 * - Compact circular golden download icon (⬇) so titles are never covered
 * - Reports scroll direction for auto-hiding the top tabs bar
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PwaWebAppView(
    initialUrl: String,
    loadTrigger: Int = 0,
    appTitle: String? = null,
    adBlockEnabled: Boolean = true,
    themeMode: ThemeMode = ThemeMode.DARK,
    onUrlChanged: (String) -> Unit = {},
    onScrollHideTopBar: (Boolean) -> Unit = {},
    onDownloadClick: (url: String, liveTitle: String?) -> Unit,
    onCloseApp: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val forceDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(initialUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var lastTrigger by remember { mutableIntStateOf(loadTrigger) }
    var fullscreenView by remember { mutableStateOf<View?>(null) }
    var fullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    // Only reload when loadTrigger explicitly increments (e.g. user ran a new Search)
    LaunchedEffect(loadTrigger) {
        if (loadTrigger != lastTrigger && webViewRef != null) {
            lastTrigger = loadTrigger
            webViewRef?.loadUrl(initialUrl)
        }
    }

    BackHandler(enabled = fullscreenView != null || canGoBack || onCloseApp != null) {
        when {
            fullscreenView != null -> {
                fullscreenCallback?.onCustomViewHidden()
                fullscreenView = null
                fullscreenCallback = null
            }
            webViewRef?.canGoBack() == true -> {
                webViewRef?.goBack()
            }
            onCloseApp != null -> {
                onCloseApp()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(
                        if (forceDark) android.graphics.Color.parseColor("#121214")
                        else android.graphics.Color.WHITE
                    )

                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        mediaPlaybackRequiresUserGesture = false
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        javaScriptCanOpenWindowsAutomatically = false
                        setSupportMultipleWindows(false)
                        allowFileAccess = true
                        cacheMode = WebSettings.LOAD_DEFAULT
                    }

                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.setAcceptThirdPartyCookies(this, true)

                    // Force native YouTube Dark Mode right from first load!
                    if (forceDark && initialUrl.contains("youtube.com", ignoreCase = true)) {
                        runCatching {
                            val existing = cm.getCookie("https://m.youtube.com").orEmpty()
                            if (!existing.contains("f6=400")) {
                                cm.setCookie("https://m.youtube.com", "PREF=f6=400; domain=.youtube.com; path=/")
                                cm.setCookie("https://www.youtube.com", "PREF=f6=400; domain=.youtube.com; path=/")
                                cm.flush()
                            }
                        }
                    }

                    setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                        val dy = scrollY - oldScrollY
                        if (dy > 20 && scrollY > 70) {
                            onScrollHideTopBar(true)
                        } else if (dy < -20 || scrollY < 24) {
                            onScrollHideTopBar(false)
                        }
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                            isLoading = newProgress in 1..99
                        }

                        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                            fullscreenView = view
                            fullscreenCallback = callback
                        }

                        override fun onHideCustomView() {
                            fullscreenView = null
                            fullscreenCallback?.onCustomViewHidden()
                            fullscreenCallback = null
                        }
                    }

                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            if (adBlockEnabled && AdBlockFilter.isAdRequest(request?.url?.toString())) {
                                return AdBlockFilter.emptyBlockedResponse()
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val target = request?.url?.toString() ?: return false
                            return !(target.startsWith("http://") || target.startsWith("https://"))
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            isLoading = true
                            if (!url.isNullOrBlank()) {
                                currentUrl = url
                                onUrlChanged(url)
                            }
                            canGoBack = view?.canGoBack() == true
                        }

                        override fun onPageCommitVisible(view: WebView?, url: String?) {
                            super.onPageCommitVisible(view, url)
                            view?.evaluateJavascript(
                                AdBlockFilter.buildPwaInjectionScript(adBlockEnabled, forceDark),
                                null
                            )
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            isLoading = false
                            if (!url.isNullOrBlank()) {
                                currentUrl = url
                                onUrlChanged(url)
                            }
                            canGoBack = view?.canGoBack() == true
                            view?.evaluateJavascript(
                                AdBlockFilter.buildPwaInjectionScript(adBlockEnabled, forceDark),
                                null
                            )
                            runCatching { CookieManager.getInstance().flush() }
                        }

                        override fun doUpdateVisitedHistory(
                            view: WebView?,
                            url: String?,
                            isReload: Boolean
                        ) {
                            super.doUpdateVisitedHistory(view, url, isReload)
                            if (!url.isNullOrBlank()) {
                                currentUrl = url
                                onUrlChanged(url)
                            }
                            canGoBack = view?.canGoBack() == true
                            view?.evaluateJavascript(
                                AdBlockFilter.buildPwaInjectionScript(adBlockEnabled, forceDark),
                                null
                            )
                        }
                    }

                    webViewRef = this
                    lastTrigger = loadTrigger
                    loadUrl(initialUrl)
                }
            }
        )

        // Slim top progress indicator
        if (isLoading) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                color = VeloGold,
                trackColor = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .align(Alignment.TopCenter)
            )
        }

        // Minimalist floating PWA exit chip ONLY when opened from "More"
        if (onCloseApp != null && !appTitle.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xCC16161B),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                ) {
                    Text(
                        text = appTitle,
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = { webViewRef?.reload() },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "تحديث",
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = onCloseApp,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "إغلاق التطبيق",
                            tint = VeloGold,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Sleek Compact Circular Golden Floating Download Icon (⬇ only — never covers video titles!)
        if (fullscreenView == null) {
            FloatingActionButton(
                onClick = {
                    val wv = webViewRef
                    if (wv != null) {
                        wv.evaluateJavascript(
                            """
                            (function(){
                                var u = window.location.href;
                                var t = document.title;
                                try {
                                    if (u.indexOf('tiktok.com') !== -1 && u.indexOf('/video/') === -1 && u.indexOf('/photo/') === -1) {
                                        var vids = document.querySelectorAll('video');
                                        var bestVid = null;
                                        var bestDist = 999999;
                                        var midY = window.innerHeight / 2;
                                        for (var i = 0; i < vids.length; i++) {
                                            var r = vids[i].getBoundingClientRect();
                                            if (r.height > 80) {
                                                var d = Math.abs((r.top + r.bottom)/2 - midY);
                                                if (d < bestDist) { bestDist = d; bestVid = vids[i]; }
                                            }
                                        }
                                        var container = bestVid ? bestVid.closest('article, [data-e2e="recommend-list-item-container"], [class*="ItemContainer"], div[id*="grid-item"]') : null;
                                        var link = container ? container.querySelector('a[href*="/video/"], a[href*="/photo/"]') : document.querySelector('a[href*="/video/"], a[href*="/photo/"]');
                                        if (link && link.href) u = link.href;
                                    }
                                } catch(e) {}
                                return JSON.stringify({url: u, title: t});
                            })();
                            """.trimIndent()
                        ) { raw ->
                            val parsed = runCatching {
                                if (raw.isNullOrBlank() || raw == "null") null
                                else {
                                    // Unquote JS string literal
                                    val unescaped = JSONObject("{\"v\":$raw}").getString("v")
                                    JSONObject(unescaped)
                                }
                            }.getOrNull()

                            val liveUrl = parsed?.optString("url")
                                ?.takeIf { it.startsWith("http", ignoreCase = true) }
                                ?: wv.url
                                ?: currentUrl
                            val liveTitle = parsed?.optString("title")
                                ?.takeIf { it.isNotBlank() }
                                ?: wv.title

                            currentUrl = liveUrl
                            onUrlChanged(liveUrl)
                            onDownloadClick(liveUrl, liveTitle)
                        }
                    } else {
                        onDownloadClick(currentUrl, null)
                    }
                },
                shape = CircleShape,
                containerColor = VeloGold,
                contentColor = VeloGoldOn,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 8.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .size(52.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Download,
                    contentDescription = "تحميل الفيديو الحالي",
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // Native fullscreen video overlay
        fullscreenView?.let { fsView ->
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        (fsView.parent as? ViewGroup)?.removeView(fsView)
                        addView(
                            fsView,
                            FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT
                            )
                        )
                    }
                }
            )
        }
    }
}
