package com.velodl.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.velodl.app.data.DownloadStatus
import com.velodl.app.service.FloatingOverlayService
import com.velodl.app.ui.components.AiChatSheet
import com.velodl.app.ui.components.AppIcons
import com.velodl.app.ui.components.MiniAudioPlayerBar
import com.velodl.app.ui.components.PlaylistPickerSheet
import com.velodl.app.ui.components.PrivateVaultSheet
import com.velodl.app.ui.components.SnaptubeDownloadSheet
import com.velodl.app.ui.components.WhatsAppStatusSheet
import com.velodl.app.ui.screens.DownloadsScreen
import com.velodl.app.ui.screens.HomeScreen
import com.velodl.app.ui.screens.SettingsScreen
import com.velodl.app.ui.state.MainViewModel
import com.velodl.app.ui.theme.VeloDLTheme
import com.velodl.app.ui.theme.VeloGold

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Permissions handled */ }

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Settings.canDrawOverlays(this)) {
            viewModel.setFloatingOverlayEnabled(true)
        }
    }

    private val pickVideoLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.convertLocalVideoToAudio(uri)
        }
    }

    private val pickWhatsAppFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.saveWhatsAppTreeUri(treeUri.toString())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestRuntimePermissions()
        handleIncomingIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                VeloDLTheme(
                    themeMode = settings.themeMode,
                    dynamicColor = settings.dynamicColor
                ) {
                    VeloDLRootScreen(
                        viewModel = viewModel,
                        onToggleOverlay = { enable ->
                            if (enable && !Settings.canDrawOverlays(this)) {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:$packageName")
                                )
                                overlayPermissionLauncher.launch(intent)
                            } else {
                                viewModel.setFloatingOverlayEnabled(enable)
                            }
                        },
                        onPickVideoForMp3 = {
                            pickVideoLauncher.launch(arrayOf("video/*"))
                        },
                        onPickWhatsAppFolder = {
                            pickWhatsAppFolderLauncher.launch(null)
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (FloatingOverlayService.isRunning) {
            runCatching {
                startService(Intent(this, FloatingOverlayService::class.java).apply {
                    action = FloatingOverlayService.ACTION_HIDE_TEMP
                })
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (FloatingOverlayService.isRunning) {
            runCatching {
                startService(Intent(this, FloatingOverlayService::class.java).apply {
                    action = FloatingOverlayService.ACTION_SHOW_TEMP
                })
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            checkClipboardForUrl()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun checkClipboardForUrl() {
        runCatching {
            val cm = getSystemService(ClipboardManager::class.java)
            val clip = cm?.primaryClip
            if (clip != null && clip.itemCount > 0) {
                val text = clip.getItemAt(0).coerceToText(this)?.toString()
                viewModel.updateDetectedClipboardUrl(text)
            }
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!sharedText.isNullOrBlank()) {
                viewModel.handleSharedText(sharedText)
            }
        } else if (intent.getBooleanExtra(EXTRA_FROM_OVERLAY, false)) {
            val overlayUrl = intent.getStringExtra(EXTRA_OVERLAY_URL)
            if (!overlayUrl.isNullOrBlank()) {
                viewModel.handleSharedText(overlayUrl)
            }
        }
    }

    private fun requestRuntimePermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    companion object {
        const val EXTRA_FROM_OVERLAY = "extra_from_overlay"
        const val EXTRA_OVERLAY_URL = "extra_overlay_url"
    }
}

@Composable
private fun VeloDLRootScreen(
    viewModel: MainViewModel,
    onToggleOverlay: (Boolean) -> Unit,
    onPickVideoForMp3: () -> Unit,
    onPickWhatsAppFolder: () -> Unit
) {
    val searchInput by viewModel.searchInput.collectAsStateWithLifecycle()
    val clipboardUrl by viewModel.clipboardDetectedUrl.collectAsStateWithLifecycle()
    val youtubeUrl by viewModel.youtubePwaUrl.collectAsStateWithLifecycle()
    val youtubeLoadTrigger by viewModel.youtubeLoadTrigger.collectAsStateWithLifecycle()
    val activeStandalonePwa by viewModel.activeStandalonePwa.collectAsStateWithLifecycle()
    val sheetState by viewModel.sheetState.collectAsStateWithLifecycle()
    val playlistState by viewModel.playlistState.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val audioState by viewModel.audioPlayerState.collectAsStateWithLifecycle()
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val vaultFiles by viewModel.vaultFiles.collectAsStateWithLifecycle()
    val isVaultUnlocked by viewModel.isVaultUnlocked.collectAsStateWithLifecycle()
    val ytDlpVersion by viewModel.ytDlpVersion.collectAsStateWithLifecycle()
    val isUpdatingEngine by viewModel.isUpdatingEngine.collectAsStateWithLifecycle()
    val isConvertingAudio by viewModel.isConvertingAudio.collectAsStateWithLifecycle()
    val appUpdate by viewModel.appUpdate.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val isChatBusy by viewModel.isChatBusy.collectAsStateWithLifecycle()
    val undoHistory by viewModel.undoHistory.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    // Silent app-update check once per launch (GitHub Releases); dialog appears if newer.
    LaunchedEffect(Unit) {
        viewModel.checkForAppUpdate(manual = false)
    }

    // Exact 3-Tab Snaptube Bottom Navigation: Download (0) | Play (1) | Settings (2)
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var homeSubTab by rememberSaveable { mutableIntStateOf(0) }
    var isBottomBarHidden by rememberSaveable { mutableStateOf(false) }
    var showWhatsAppSheet by remember { mutableStateOf(false) }
    var showVaultSheet by remember { mutableStateOf(false) }
    var showAiChatSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val isBrowsingPwa = selectedTab == 0 && (homeSubTab == 1 || activeStandalonePwa != null)
    val showBottomNav = !isBrowsingPwa || !isBottomBarHidden

    // Smart Android System Back button handling:
    // From Downloads/Settings -> returns instantly to open YouTube/Instagram/Home without reload!
    // From YouTube/Music/More (when WebView can't go back) -> returns to Search tab!
    BackHandler(enabled = selectedTab != 0 || (activeStandalonePwa == null && homeSubTab != 0)) {
        when {
            selectedTab != 0 -> selectedTab = 0
            activeStandalonePwa == null && homeSubTab != 0 -> {
                homeSubTab = 0
                isBottomBarHidden = false
            }
        }
    }

    val activeCount = remember(tasks) {
        tasks.count {
            it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.WAITING_WIFI ||
                it.status == DownloadStatus.FETCHING ||
                it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.MERGING
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Clean native-like PWA browsing (YouTube & standalone apps): the VeloDL
    // bottom bar is hidden by default there and returns on every other tab.
    // Scrolling inside the page no longer toggles it (top tabs still auto-hide).
    LaunchedEffect(isBrowsingPwa) {
        isBottomBarHidden = isBrowsingPwa
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column {
                MiniAudioPlayerBar(
                    state = audioState,
                    onTogglePlayPause = viewModel::toggleAudioPlayPause,
                    onClose = viewModel::stopAudioPlayer
                )
                AnimatedVisibility(
                    visible = showBottomNav,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut()
                ) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.88f)
                    ) {
                        val navColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = VeloGold,
                            selectedTextColor = MaterialTheme.colorScheme.onBackground,
                            indicatorColor = VeloGold.copy(alpha = 0.18f),
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedTab = 0
                            },
                            colors = navColors,
                            icon = { Icon(Icons.Rounded.Search, contentDescription = "تحميل") },
                            label = { Text("تحميل") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedTab = 1
                            },
                            colors = navColors,
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (activeCount > 0) {
                                            Badge(containerColor = VeloGold, contentColor = Color(0xFF14120A)) {
                                                Text(activeCount.toString())
                                            }
                                        }
                                    }
                                ) {
                                    Icon(AppIcons.VideoLibrary, contentDescription = "المكتبة")
                                }
                            },
                            label = { Text("المكتبة") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedTab = 2
                            },
                            colors = navColors,
                            icon = { Icon(Icons.Rounded.Settings, contentDescription = "الإعدادات") },
                            label = { Text("الإعدادات") }
                        )
                    }
                }
                if (!showBottomNav) {
                    Spacer(Modifier.navigationBarsPadding())
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Keep HomeScreen & its WebView (YouTube / Instagram / TikTok) ALIVE when switching to Downloads or Settings!
            HomeScreen(
                selectedSubTab = homeSubTab,
                onSelectedSubTabChange = { newSub ->
                    homeSubTab = newSub
                    if (newSub != 1 && activeStandalonePwa == null) {
                        isBottomBarHidden = false
                    }
                },
                searchInput = searchInput,
                clipboardUrl = clipboardUrl,
                youtubeUrl = youtubeUrl,
                youtubeLoadTrigger = youtubeLoadTrigger,
                activeStandalonePwa = activeStandalonePwa,
                settings = settings,
                isUpdatingEngine = isUpdatingEngine,
                isConvertingAudio = isConvertingAudio,
                viewModel = viewModel,
                onPickVideoForMp3 = onPickVideoForMp3,
                isActiveScreen = selectedTab == 0
                // NOTE: no onBrowserScrollHideBars here on purpose — page scroll only
                // auto-hides the top sub-tabs now; the bottom bar stays hidden in PWAs.
            )

            // Overlay Downloads / Settings cleanly on top so WebView state & scroll position stay intact!
            // AnimatedVisibility gives a soft crossfade+rise between tabs while Home/WebView underneath
            // stays composed (never disposed) the whole time.
            AnimatedVisibility(
                visible = selectedTab == 1,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 14 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 14 }),
                modifier = Modifier.fillMaxSize()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize()
                ) {
                    DownloadsScreen(
                        tasks = tasks,
                        viewModel = viewModel,
                        onBack = { selectedTab = 0 }
                    )
                }
            }
            AnimatedVisibility(
                visible = selectedTab == 2,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 14 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 14 }),
                modifier = Modifier.fillMaxSize()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize()
                ) {
                    SettingsScreen(
                        settings = settings,
                        ytDlpVersion = ytDlpVersion,
                        isUpdatingEngine = isUpdatingEngine,
                        viewModel = viewModel,
                        onToggleOverlay = onToggleOverlay,
                        onOpenWhatsAppSaver = { showWhatsAppSheet = true },
                        onOpenVault = {
                            viewModel.refreshVaultFiles()
                            showVaultSheet = true
                        },
                        onPickVideoForMp3 = onPickVideoForMp3,
                        onOpenPlaylistPicker = { viewModel.openPlaylistPicker() },
                        onBack = { selectedTab = 0 }
                    )
                }
            }

            // Slim bottom-edge handle while browsing PWAs: the VeloDL bottom bar
            // stays hidden (clean native-like YouTube page); swipe up / tap this
            // hairline to bring it back temporarily, swipe down to hide again.
            if (isBrowsingPwa) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .size(width = 72.dp, height = 24.dp)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures { _, dragAmount ->
                                if (dragAmount < -10f) isBottomBarHidden = false
                                else if (dragAmount > 10f) isBottomBarHidden = true
                            }
                        }
                        .clickable { isBottomBarHidden = !isBottomBarHidden },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 44.dp, height = 4.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(VeloGold.copy(alpha = if (isBottomBarHidden) 0.45f else 0.2f))
                    )
                    if (isBottomBarHidden && activeCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(VeloGold),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = activeCount.toString(),
                                color = Color(0xFF14120A),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            // Global clipboard pill on Downloads/Settings tabs (Home has its own pill)
            AnimatedVisibility(
                visible = selectedTab != 0 && !clipboardUrl.isNullOrBlank() && !sheetState.isOpen,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp)
            ) {
                clipboardUrl?.let { detected ->
                    Surface(
                        onClick = {
                            viewModel.dismissClipboardSuggestion()
                            viewModel.openDownloadSheet(detected)
                        },
                        shape = CircleShape,
                        color = VeloGold.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, VeloGold.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(AppIcons.Paste, contentDescription = null, tint = VeloGold, modifier = Modifier.size(15.dp))
                            Text(
                                text = "تم اكتشاف رابط في الحافظة • اضغط للتحميل",
                                style = MaterialTheme.typography.labelMedium,
                                color = VeloGold,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            // Floating AI Assistant button (kept outside the clean 3-tab bottom bar)
            if (selectedTab != 2 && !isBrowsingPwa && settings.onboardingSeen) {
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showAiChatSheet = true
                    },
                    shape = CircleShape,
                    color = VeloGold,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 16.dp, bottom = 18.dp)
                        .size(50.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("✨", fontSize = 20.sp)
                    }
                }
            }

            // First-run onboarding (3 pages, remembered in settings)
            if (!settings.onboardingSeen) {
                OnboardingOverlay(onFinish = viewModel::setOnboardingSeen)
            }
        }
    }

    // Global Snaptube Liquid-Glass Quality + Trimmer Sheet
    SnaptubeDownloadSheet(
        state = sheetState,
        viewModel = viewModel,
        onDownloadQueued = { selectedTab = 1 }
    )

    // Playlist Item Picker Sheet
    PlaylistPickerSheet(
        state = playlistState,
        viewModel = viewModel,
        onQueued = { selectedTab = 1 }
    )

    // WhatsApp Status Saver Sheet
    WhatsAppStatusSheet(
        isOpen = showWhatsAppSheet,
        statuses = statuses,
        onDismiss = { showWhatsAppSheet = false },
        onPickStatusesFolder = onPickWhatsAppFolder,
        onRefresh = viewModel::refreshWhatsAppStatuses,
        onSave = viewModel::saveStatusMedia
    )

    // Private Vault Sheet
    PrivateVaultSheet(
        isOpen = showVaultSheet,
        hasPinConfigured = settings.vaultPinHash.isNotBlank(),
        isUnlocked = isVaultUnlocked,
        vaultFiles = vaultFiles,
        viewModel = viewModel,
        onDismiss = { showVaultSheet = false }
    )

    // AI Assistant Chat Sheet (full agent with translate, physical rename, web/YouTube search, follow channels, undo)
    AiChatSheet(
        isOpen = showAiChatSheet,
        messages = chatMessages,
        isBusy = isChatBusy,
        autoDownload = settings.aiChatAutoDownload,
        hasUndo = undoHistory.isNotEmpty(),
        onToggleAutoDownload = viewModel::updateAiChatAutoDownload,
        onSendMessage = viewModel::sendAiChatMessage,
        onDownloadResult = { res, audioOnly ->
            viewModel.downloadSearchResult(res, audioOnly = audioOnly)
            showAiChatSheet = false
            selectedTab = 1
        },
        onDownloadUrl = { url, title ->
            viewModel.downloadSearchResult(
                com.velodl.app.ai.AiSearchResult(title = title, url = url),
                audioOnly = false
            )
            showAiChatSheet = false
            selectedTab = 1
        },
        onFollowChannel = { url, name ->
            viewModel.subscribeChannelByUrlOrName(url, fallbackName = name)
        },
        onPlayLocalFile = { file ->
            showAiChatSheet = false
            if (file.isAudio) {
                viewModel.playInMiniPlayer(file.uriString, null, file.displayTitle)
            } else {
                VideoPlayerActivity.launch(context, file.uriString, null, file.displayTitle)
            }
        },
        onConfirmPendingAction = viewModel::confirmPendingChatAction,
        onDismissPendingAction = viewModel::dismissPendingChatAction,
        onUndo = viewModel::undoLastRenameBatch,
        onTriggerOrganize = {
            showAiChatSheet = false
            selectedTab = 1
            viewModel.requestLibraryOrganizationPreview()
        },
        onClearChat = viewModel::clearAiChat,
        onDismiss = { showAiChatSheet = false }
    )

    // App update available (checked silently on launch / manually from Settings)
    appUpdate?.let { info ->
        AlertDialog(
            onDismissRequest = viewModel::dismissAppUpdate,
            title = { Text("تحديث جديد متوفر") },
            text = { Text("النسخة ${info.latestVersion} من VeloDL جاهزة للتنزيل.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl))
                            )
                        }
                        viewModel.dismissAppUpdate()
                    }
                ) { Text("تنزيل النسخة الجديدة") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissAppUpdate) { Text("لاحقاً") }
            }
        )
    }
}

@Composable
private fun OnboardingOverlay(onFinish: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    val pages = listOf(
        Triple(
            AppIcons.Download,
            "أهلاً بك في VeloDL",
            "حمّل الفيديو والصوت من أي موقع بجودة تصل إلى 4K، مع مجلدات منظمة حسب القناة وقوائم التشغيل."
        ),
        Triple(
            AppIcons.Browser,
            "تصفح وحمّل بنقرة واحدة",
            "يوتيوب وتيك توك وإنستغرام يعملون داخل التطبيق كتطبيقات حقيقية. اضغط زر التحميل الذهبي واختر الجودة."
        ),
        Triple(
            AppIcons.Overlay,
            "لا يفوتك أي تحميل",
            "فعّل الفقاعة العائمة للتحميل السريع من أي تطبيق آخر — والتحميلات تتوقف وتُستأنف تلقائياً مع Wi-Fi وحتى بعد إغلاق التطبيق."
        )
    )
    val (icon, title, body) = pages[page]

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(CircleShape)
                    .background(VeloGold.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = VeloGold,
                    modifier = Modifier.size(52.dp)
                )
            }
            Spacer(Modifier.height(26.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pages.indices.forEach { i ->
                    Box(
                        modifier = Modifier
                            .size(if (i == page) 22.dp else 8.dp, 8.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(
                                if (i == page) VeloGold
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            )
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onFinish) { Text("تخطي") }
                Button(
                    onClick = { if (page < pages.lastIndex) page++ else onFinish() }
                ) {
                    Text(if (page < pages.lastIndex) "التالي" else "ابدأ الآن")
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
