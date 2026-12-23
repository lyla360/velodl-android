package com.velodl.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velodl.app.data.AppSettings
import com.velodl.app.data.DEFAULT_PWA_APPS
import com.velodl.app.data.MUSIC_PWA_APPS
import com.velodl.app.data.PwaApp
import com.velodl.app.ui.components.AppIcons
import com.velodl.app.ui.components.PlatformIcon
import com.velodl.app.ui.components.PlatformIconById
import com.velodl.app.ui.components.PwaWebAppView
import com.velodl.app.ui.state.MainViewModel
import com.velodl.app.ui.theme.VeloGold
import com.velodl.app.ui.theme.VeloGoldOn

@Composable
fun HomeScreen(
    selectedSubTab: Int,
    onSelectedSubTabChange: (Int) -> Unit,
    searchInput: String,
    clipboardUrl: String?,
    youtubeUrl: String,
    youtubeLoadTrigger: Int,
    activeStandalonePwa: PwaApp?,
    settings: AppSettings,
    isUpdatingEngine: Boolean,
    isConvertingAudio: Boolean,
    viewModel: MainViewModel,
    onPickVideoForMp3: () -> Unit,
    isActiveScreen: Boolean = true,
    onBrowserScrollHideBars: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var isTopBarHidden by rememberSaveable { mutableStateOf(false) }
    var showAddPwaDialog by remember { mutableStateOf(false) }

    // If a standalone PWA app was launched from More/Music, render it full-screen inside the tab!
    if (activeStandalonePwa != null) {
        PwaWebAppView(
            initialUrl = activeStandalonePwa.url,
            appTitle = activeStandalonePwa.name,
            adBlockEnabled = settings.adBlockEnabled,
            themeMode = settings.themeMode,
            isActiveScreen = isActiveScreen,
            onScrollHideTopBar = onBrowserScrollHideBars,
            onDownloadClick = { url, title -> viewModel.openDownloadSheet(url, title) },
            onCloseApp = viewModel::closeStandalonePwa,
            modifier = modifier
        )
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Signature Snaptube Tilted Social Icons Glass Mosaic (shown cleanly on Search sub-tab)
        if (selectedSubTab == 0) {
            TiltedSocialMosaicBackground(modifier = Modifier.align(Alignment.TopCenter))
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Auto-hiding Top Horizontal Sub-Tabs (Search | YouTube | Music | More)
            val showTopBar = selectedSubTab != 1 || !isTopBarHidden
            AnimatedVisibility(
                visible = showTopBar,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                val subTabs = listOf("بحث", "YouTube", "موسيقى", "المزيد")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(selectedSubTab) {
                            if (selectedSubTab == 1) {
                                detectVerticalDragGestures { _, dragAmount ->
                                    if (dragAmount < -14f) isTopBarHidden = true
                                }
                            }
                        }
                        .padding(top = 10.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    subTabs.forEachIndexed { index, label ->
                        val isSelected = selectedSubTab == index
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onSelectedSubTabChange(index)
                                    if (index != 1) {
                                        isTopBarHidden = false
                                        onBrowserScrollHideBars(false)
                                    }
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.onBackground
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(5.dp))
                            Box(
                                modifier = Modifier
                                    .width(34.dp)
                                    .height(2.5.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(if (isSelected) VeloGold else Color.Transparent)
                            )
                        }
                    }
                }
            }

            when (selectedSubTab) {
                0 -> SnaptubeSearchHeroView(
                    searchInput = searchInput,
                    clipboardUrl = clipboardUrl,
                    isUpdatingEngine = isUpdatingEngine,
                    viewModel = viewModel,
                    onOpenYouTubeTab = { onSelectedSubTabChange(1) },
                    onLaunchPwa = viewModel::launchStandalonePwa,
                    modifier = Modifier.weight(1f)
                )

                // Standalone Embedded YouTube PWA App (zero browser chrome + compact Back/Toggle/Refresh pill!)
                1 -> PwaWebAppView(
                    initialUrl = youtubeUrl,
                    loadTrigger = youtubeLoadTrigger,
                    appTitle = null,
                    adBlockEnabled = settings.adBlockEnabled,
                    themeMode = settings.themeMode,
                    fabBottomPaddingDp = 66,
                    isActiveScreen = isActiveScreen,
                    onUrlChanged = viewModel::onYouTubeUrlChanged,
                    onScrollHideTopBar = { hide ->
                        isTopBarHidden = hide
                        onBrowserScrollHideBars(hide)
                    },
                    onDownloadClick = { url, title -> viewModel.openDownloadSheet(url, title) },
                    topCenterControls = { canGoBack, onGoBack, onReload ->
                        Surface(
                            shape = RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp),
                            color = Color(0xCC16161B),
                            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier.pointerInput(Unit) {
                                detectVerticalDragGestures { _, dragAmount ->
                                    if (dragAmount > 10f) {
                                        isTopBarHidden = false
                                        onBrowserScrollHideBars(false)
                                    } else if (dragAmount < -10f) {
                                        isTopBarHidden = true
                                        onBrowserScrollHideBars(true)
                                    }
                                }
                            }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        if (canGoBack) onGoBack() else onSelectedSubTabChange(0)
                                    },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "العودة",
                                        tint = VeloGold,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val nextHidden = !isTopBarHidden
                                        isTopBarHidden = nextHidden
                                        onBrowserScrollHideBars(nextHidden)
                                    },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isTopBarHidden) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = "إظهار/إخفاء الأشرطة",
                                        tint = VeloGold,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = onReload,
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "تحديث",
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )

                2 -> MusicHubView(
                    isConvertingAudio = isConvertingAudio,
                    onPickVideoForMp3 = onPickVideoForMp3,
                    onLaunchPwa = viewModel::launchStandalonePwa,
                    modifier = Modifier.weight(1f)
                )

                3 -> MorePwaHubView(
                    customPwas = settings.customPwaApps,
                    onLaunchPwa = { pwa ->
                        if (pwa.id == "yt") {
                            onSelectedSubTabChange(1)
                        } else {
                            viewModel.launchStandalonePwa(pwa)
                        }
                    },
                    onOpenPlaylistPicker = { viewModel.openPlaylistPicker() },
                    onAddCustomPwa = { showAddPwaDialog = true },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showAddPwaDialog) {
        var nameInput by remember { mutableStateOf("") }
        var urlInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddPwaDialog = false },
            title = { Text("تثبيت موقع كتطبيق PWA") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("اسم الموقع / التطبيق") },
                        placeholder = { Text("مثال: Dailymotion") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("رابط الموقع") },
                        placeholder = { Text("https://www.dailymotion.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (urlInput.isNotBlank()) {
                            viewModel.installCustomPwa(nameInput, urlInput)
                            showAddPwaDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VeloGold, contentColor = VeloGoldOn)
                ) {
                    Text("تثبيت PWA", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddPwaDialog = false }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun SnaptubeSearchHeroView(
    searchInput: String,
    clipboardUrl: String?,
    isUpdatingEngine: Boolean,
    viewModel: MainViewModel,
    onOpenYouTubeTab: () -> Unit,
    onLaunchPwa: (PwaApp) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Bold Iconic Golden Wordmark (Exact Snaptube aesthetic!)
        Text(
            text = "VeloDL",
            color = VeloGold,
            fontSize = 38.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.8).sp
        )

        Spacer(Modifier.height(26.dp))

        // Ultra-Clean Frosted Glass Pill Search Bar with Golden Circular Search Button
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Download,
                    contentDescription = "لصق رابط",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable {
                            clipboard.getText()?.text?.let { pasted ->
                                viewModel.onSearchInputChange(pasted)
                                if (viewModel.looksLikeUrl(pasted)) {
                                    viewModel.openDownloadSheet(pasted)
                                }
                            }
                        }
                )

                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchInput.isEmpty()) {
                        Text(
                            text = "ابحث أو الصق رابطاً للتحميل",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = searchInput,
                        onValueChange = viewModel::onSearchInputChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 14.sp
                        ),
                        cursorBrush = SolidColor(VeloGold),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { viewModel.submitSearchOrUrl(onOpenYouTubeTab) }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (searchInput.isNotEmpty()) {
                    IconButton(
                        onClick = { viewModel.onSearchInputChange("") },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "مسح",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Golden Circular Search / Download Action Button
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(VeloGold)
                        .clickable {
                            if (searchInput.isBlank()) {
                                clipboard.getText()?.text?.let { pasted ->
                                    if (pasted.isNotBlank()) {
                                        viewModel.onSearchInputChange(pasted)
                                        viewModel.submitSearchOrUrl(onOpenYouTubeTab)
                                    }
                                }
                            } else {
                                viewModel.submitSearchOrUrl(onOpenYouTubeTab)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "بحث أو تحميل",
                        tint = VeloGoldOn,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        // Supported download sources, each with its own platform icon.
        // Tapping one opens that platform inside VeloDL (YouTube opens its tab).
        Text(
            text = "مواقع التحميل المدعومة",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DEFAULT_PWA_APPS.forEach { app ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            if (app.id == "yt") onOpenYouTubeTab() else onLaunchPwa(app)
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    PlatformIcon(app = app, size = 52.dp)
                    Text(
                        text = app.name,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // Subtle Smart Clipboard Detection Pill (appears only when a URL is copied)
        AnimatedVisibility(visible = !clipboardUrl.isNullOrBlank()) {
            clipboardUrl?.let { detected ->
                Surface(
                    onClick = {
                        viewModel.dismissClipboardSuggestion()
                        viewModel.openDownloadSheet(detected)
                    },
                    shape = CircleShape,
                    color = VeloGold.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, VeloGold.copy(alpha = 0.35f))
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

        // Subtle auto-update indicator when updating yt-dlp on first run
        AnimatedVisibility(visible = isUpdatingEngine) {
            Row(
                modifier = Modifier.padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = VeloGold)
                Text(
                    text = "جاري تحديث yt-dlp لأحدث إصدار...",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(72.dp))
    }
}

@Composable
private fun TiltedSocialMosaicBackground(modifier: Modifier = Modifier) {
    val bgColor = MaterialTheme.colorScheme.background
    val mosaicBadges = listOf(
        "fb", "yt", "ig", "tt", "x", "wa", "sc", "vm", "rd", "ytm", "fb", "ig"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(290.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .rotate(-17f)
                .alpha(0.18f)
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            mosaicBadges.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    row.forEach { platformId ->
                        PlatformIconById(platformId = platformId, size = 68.dp)
                    }
                }
            }
        }

        // Smooth fade into pure obsidian background
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.6f to bgColor.copy(alpha = 0.72f),
                        1f to bgColor
                    )
                )
        )
    }
}

@Composable
private fun MusicHubView(
    isConvertingAudio: Boolean,
    onPickVideoForMp3: () -> Unit,
    onLaunchPwa: (PwaApp) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Local Video -> MP3 Converter Card (FFmpeg)
        Surface(
            onClick = onPickVideoForMp3,
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            border = BorderStroke(1.dp, VeloGold.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(VeloGold),
                    contentAlignment = Alignment.Center
                ) {
                    if (isConvertingAudio) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = VeloGoldOn)
                    } else {
                        Icon(AppIcons.Music, contentDescription = null, tint = VeloGoldOn)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "محوّل فيديو الهاتف إلى MP3",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isConvertingAudio) "جاري استخراج الصوت عبر FFmpeg..."
                        else "اختر أي فيديو من معرض هاتفك لاستخراج صوت MP3 320K",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Music PWA Platforms
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "تطبيقات الصوتيات المدمجة (PWA)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    MUSIC_PWA_APPS.forEach { app ->
                        PwaAppTile(pwa = app, onClick = { onLaunchPwa(app) }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MorePwaHubView(
    customPwas: List<PwaApp>,
    onLaunchPwa: (PwaApp) -> Unit,
    onOpenPlaylistPicker: () -> Unit,
    onAddCustomPwa: () -> Unit,
    modifier: Modifier = Modifier
) {
    val allPwas = DEFAULT_PWA_APPS + customPwas

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "التطبيقات المثبّتة داخل VeloDL (PWA)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        onClick = onAddCustomPwa,
                        shape = CircleShape,
                        color = VeloGold.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, VeloGold.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = VeloGold, modifier = Modifier.size(15.dp))
                            Text("تثبيت موقع", style = MaterialTheme.typography.labelSmall, color = VeloGold, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                allPwas.chunked(4).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        row.forEach { pwa ->
                            PwaAppTile(
                                pwa = pwa,
                                onClick = { onLaunchPwa(pwa) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(4 - row.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Playlist Picker shortcut
        Surface(
            onClick = onOpenPlaylistPicker,
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(AppIcons.Playlist, contentDescription = null, tint = VeloGold, modifier = Modifier.size(26.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("منتقي قوائم التشغيل (Playlist Picker)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "اختر فيديوهات محددة من أي قائمة تشغيل لتحميلها دفعة واحدة",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun PwaAppTile(
    pwa: PwaApp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PlatformIcon(app = pwa, size = 54.dp)
        Text(
            text = pwa.name,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
