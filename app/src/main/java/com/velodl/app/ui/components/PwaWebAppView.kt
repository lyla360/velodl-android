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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExtendedFloatingActionButton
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
import com.velodl.app.engine.AdBlockFilter
import com.velodl.app.ui.theme.VeloGold
import com.velodl.app.ui.theme.VeloGoldOn

/**
 * Full-screen Standalone Embedded PWA Container (zero browser URL chrome!).
 * Runs YouTube and other platforms as isolated native-like PWAs inside VeloDL with:
 * - Built-in AdBlocker + "Open in App" banner removal
 * - Native fullscreen video playback (CustomView)
 * - Persistent Cookies auto-synced with yt-dlp
 * - Hardware Back navigation + Golden Floating Download Button
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PwaWebAppView(
    initialUrl: String,
    loadTrigger: Int = 0,
    appTitle: String? = null,
    adBlockEnabled: Boolean = true,
    onUrlChanged: (String) -> Unit = {},
    onDownloadClick: (String) -> Unit,
    onCloseApp: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var lastTrigger by remember { mutableIntStateOf(-1) }
    var fullscreenView by remember { mutableStateOf<View?>(null) }
    var fullscreenCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    LaunchedEffect(loadTrigger, initialUrl) {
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
                    setBackgroundColor(android.graphics.Color.parseColor("#121214"))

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
                            // Block intent:// / external app hijack links so everything stays inside the PWA!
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
                                AdBlockFilter.buildPwaInjectionScript(adBlockEnabled),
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
                                AdBlockFilter.buildPwaInjectionScript(adBlockEnabled),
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
                        }
                    }

                    webViewRef = this
                    lastTrigger = loadTrigger
                    loadUrl(initialUrl)
                }
            }
        )

        // Subtle slim progress line at the very top (no browser toolbar!)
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

        // Minimalist floating PWA exit chip ONLY when launched as a separate PWA from "More"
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

        // Signature Snaptube Golden Floating Download Button
        if (fullscreenView == null) {
            ExtendedFloatingActionButton(
                onClick = { onDownloadClick(currentUrl) },
                containerColor = VeloGold,
                contentColor = VeloGoldOn,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(18.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Download,
                    contentDescription = "تحميل",
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "تحميل",
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // Fullscreen native video container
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
