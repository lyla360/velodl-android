package com.velodl.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.velodl.app.BuildConfig
import com.velodl.app.R
import com.velodl.app.ai.AiClient
import com.velodl.app.ai.AiProvider
import com.velodl.app.data.AppSettings
import com.velodl.app.data.AudioContainer
import com.velodl.app.data.DownloadEngine
import com.velodl.app.data.QualityPreset
import com.velodl.app.data.ThemeMode
import com.velodl.app.data.VideoContainer
import com.velodl.app.data.YouTubeClientMode
import com.velodl.app.engine.StorageManager
import com.velodl.app.engine.StorageStats
import com.velodl.app.ui.components.AppIcons
import com.velodl.app.ui.components.SwitchSettingRow
import com.velodl.app.ui.components.formatBytes
import com.velodl.app.ui.state.MainViewModel
import com.velodl.app.ui.theme.VeloGold
import com.velodl.app.ui.theme.VeloGoldOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class SettingsPage(val title: String) {
    HUB("الإعدادات"),
    GENERAL("عام والمظهر"),
    PLAYER("قارئ الفيديو"),
    AI("الذكاء الاصطناعي ✨"),
    ENGINE("المحرك والمواقع"),
    TOOLS("الأدوات والتخزين"),
    INFO("معلومات والتحديثات")
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    ytDlpVersion: String,
    isUpdatingEngine: Boolean,
    viewModel: MainViewModel,
    onToggleOverlay: (Boolean) -> Unit,
    onOpenWhatsAppSaver: () -> Unit,
    onOpenVault: () -> Unit,
    onPickVideoForMp3: () -> Unit,
    onOpenPlaylistPicker: () -> Unit,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var currentPage by remember { mutableStateOf(SettingsPage.HUB) }
    var showCookiesDialog by remember { mutableStateOf(false) }

    val columnScroll = rememberScrollState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val isCheckingForUpdate by viewModel.isCheckingForUpdate.collectAsState()

    BackHandler(enabled = currentPage != SettingsPage.HUB) {
        currentPage = SettingsPage.HUB
    }

    LaunchedEffect(currentPage) {
        columnScroll.scrollTo(0)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(columnScroll)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Minimalist consistent top bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = {
                    if (currentPage != SettingsPage.HUB) currentPage = SettingsPage.HUB else onBack()
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "العودة",
                    tint = VeloGold
                )
            }
            Text(
                text = currentPage.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        when (currentPage) {
            SettingsPage.HUB -> {
                // Compact sleek identity banner
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF0A1F44),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .background(Brush.horizontalGradient(listOf(Color(0xFF0A1F44), Color(0xFF0F2B5A))))
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher_full),
                            contentDescription = "VeloDL",
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "VeloDL",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            Text(
                                text = "⁦v${BuildConfig.VERSION_NAME} • yt-dlp $ytDlpVersion⁩",
                                style = MaterialTheme.typography.labelSmall,
                                color = VeloGold,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Clean Hub menu: 6 crisp rows instead of a giant 4-screen wall!
                val aiConfigured = remember(currentPage) {
                    viewModel.getSavedGeminiKey().isNotBlank() ||
                        viewModel.getSavedGroqKey().isNotBlank() ||
                        viewModel.getSavedOpenCodeKey().isNotBlank()
                }
                SettingsCard {
                    SettingsNavRow(
                        icon = Icons.Rounded.Settings,
                        title = "عام والمظهر",
                        summary = "${settings.themeMode.label} • ${settings.defaultQuality.shortLabel} ${settings.defaultVideoContainer.label} • متزامن ${if (settings.maxConcurrentDownloads <= 0) "∞" else settings.maxConcurrentDownloads}",
                        onClick = { currentPage = SettingsPage.GENERAL }
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        icon = AppIcons.VideoLibrary,
                        title = "قارئ الفيديو",
                        summary = "${if (settings.autoPlayNext) "انتقال تلقائي ${settings.autoAdvanceSeconds}ث" else "انتقال يدوي"} • تجاوز ${settings.seekStepSeconds}ث",
                        onClick = { currentPage = SettingsPage.PLAYER }
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        icon = AppIcons.Tune,
                        title = "الذكاء الاصطناعي ✨",
                        summary = if (aiConfigured) "${AiProvider.fromId(settings.aiProviderMode).label} • مفعّل" else "أضف مفتاح Gemini أو Groq",
                        accentGold = true,
                        onClick = { currentPage = SettingsPage.AI }
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        icon = AppIcons.Browser,
                        title = "المحرك والمواقع",
                        summary = "${settings.downloadEngine.shortLabel} • حجب الإعلانات ${if (settings.adBlockEnabled) "✓" else "✕"} • ${settings.youtubeClient.label}",
                        onClick = { currentPage = SettingsPage.ENGINE }
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        icon = AppIcons.Folder,
                        title = "الأدوات والتنظيم والتخزين",
                        summary = "واتساب • الخزنة • MP3 • كشف المكررات والتنظيف",
                        onClick = { currentPage = SettingsPage.TOOLS }
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        icon = AppIcons.Shield,
                        title = "معلومات والتحديثات",
                        summary = "الإصدار ⁦${BuildConfig.VERSION_NAME}⁩ • مسار الحفظ",
                        onClick = { currentPage = SettingsPage.INFO }
                    )
                }
            }

            SettingsPage.GENERAL -> {
                SettingsGroupSection(title = "المظهر والتشغيل") {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ThemeMode.entries.forEachIndexed { index, mode ->
                                SegmentedButton(
                                    selected = settings.themeMode == mode,
                                    onClick = { viewModel.updateThemeMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size)
                                ) {
                                    Text(mode.label, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            SwitchSettingRow(
                                title = "ألوان النظام الديناميكية (Material You)",
                                checked = settings.dynamicColor,
                                onCheckedChange = viewModel::updateDynamicColor
                            )
                        }
                    }
                }
                SettingsGroupSection(title = "التحميل والسرعة") {
                    SettingsToggleRow(
                        icon = AppIcons.Overlay,
                        title = "الفقاعة العائمة فوق التطبيقات",
                        subtitle = "للتحميل السريع فوق YouTube وTikTok",
                        checked = settings.floatingOverlayEnabled,
                        onCheckedChange = onToggleOverlay
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = AppIcons.Download,
                        title = "التحميل عبر Wi-Fi فقط",
                        subtitle = "إيقاف تلقائي عند استخدام بيانات الهاتف",
                        checked = settings.wifiOnly,
                        onCheckedChange = viewModel::updateWifiOnly
                    )
                    SettingsDivider()
                    val isIgnoringBattery = remember(currentPage) {
                        runCatching {
                            val pm = context.getSystemService(android.os.PowerManager::class.java)
                            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
                        }.getOrDefault(false)
                    }
                    SettingsActionRow(
                        icon = AppIcons.Shield,
                        title = "استثناء البطارية (التحميل في الخلفية)",
                        subtitle = if (isIgnoringBattery) "مفعّل ✓ — لن يُقتل التحميل عند إطفاء الشاشة"
                        else "اضغط للسماح بالتحميل المستمر في الخلفية بدون انقطاع",
                        onClick = {
                            runCatching {
                                val intent = Intent(
                                    android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}")
                                )
                                context.startActivity(intent)
                            }.onFailure {
                                runCatching {
                                    context.startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }
                            }
                        }
                    )
                    SettingsDivider()
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "التحميلات المتزامنة: ${if (settings.maxConcurrentDownloads <= 0) "بلا حد" else settings.maxConcurrentDownloads}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(2, 4, 6, 8, 12, 0).forEach { count ->
                                FilterChip(
                                    selected = settings.maxConcurrentDownloads == count,
                                    onClick = { viewModel.updateMaxConcurrentDownloads(count) },
                                    label = { Text(if (count == 0) "بلا حد" else "$count") }
                                )
                            }
                        }
                        Text("الجودة الافتراضية", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            QualityPreset.entries.forEach { q ->
                                FilterChip(
                                    selected = settings.defaultQuality == q,
                                    onClick = { viewModel.updateDefaultQuality(q) },
                                    label = { Text(q.shortLabel) }
                                )
                            }
                        }
                        Text("صيغة الفيديو", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            VideoContainer.entries.forEach { c ->
                                FilterChip(
                                    selected = settings.defaultVideoContainer == c,
                                    onClick = { viewModel.updateDefaultVideoContainer(c) },
                                    label = { Text(c.label) }
                                )
                            }
                        }
                        Text("صيغة الصوت", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AudioContainer.entries.forEach { c ->
                                FilterChip(
                                    selected = settings.defaultAudioContainer == c,
                                    onClick = { viewModel.updateDefaultAudioContainer(c) },
                                    label = { Text(c.label) }
                                )
                            }
                        }
                        Text("تسريع الأجزاء المتوازية", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(1, 2, 4, 8).forEach { count ->
                                FilterChip(
                                    selected = settings.concurrentFragments == count,
                                    onClick = { viewModel.updateConcurrentFragments(count) },
                                    label = { Text("${count}x") }
                                )
                            }
                        }
                        Text("حد سرعة التحميل", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0, 100, 512, 1024, 2048, 5120).forEach { kbps ->
                                val label = if (kbps == 0) "بلا حد" else if (kbps < 1024) "${kbps}K" else "${kbps / 1024}M"
                                FilterChip(
                                    selected = settings.speedLimitKBps == kbps,
                                    onClick = { viewModel.updateSpeedLimitKBps(kbps) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                    SettingsDivider()
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        SwitchSettingRow(
                            title = "تضمين البيانات الوصفية (Metadata)",
                            checked = settings.embedMetadata,
                            onCheckedChange = viewModel::updateDefaultEmbedMetadata
                        )
                        SwitchSettingRow(
                            title = "تضمين الصورة المصغرة",
                            checked = settings.embedThumbnail,
                            onCheckedChange = viewModel::updateDefaultEmbedThumbnail
                        )
                        SwitchSettingRow(
                            title = "تحميل الترجمات تلقائياً (SRT)",
                            checked = settings.defaultDownloadSubtitles,
                            onCheckedChange = viewModel::updateDefaultDownloadSubtitles
                        )
                        AnimatedVisibility(visible = settings.defaultDownloadSubtitles) {
                            val langPresets = listOf(
                                "ar,en" to "عربي + إنجليزي",
                                "ar" to "عربي فقط",
                                "en" to "إنجليزي",
                                "fr" to "فرنسي",
                                "ar,en,fr" to "AR+EN+FR",
                                "all" to "الكل"
                            )
                            val normalized = settings.defaultSubtitleLangs.replace(".*", "")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                langPresets.forEach { (code, label) ->
                                    FilterChip(
                                        selected = normalized == code,
                                        onClick = { viewModel.updateDefaultSubtitleLangs(code) },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                        SwitchSettingRow(
                            title = "تخطي الإعلانات بـ SponsorBlock",
                            checked = settings.useSponsorBlock,
                            onCheckedChange = viewModel::updateDefaultSponsorBlock
                        )
                    }
                }
            }

            SettingsPage.PLAYER -> {
                SettingsGroupSection(title = "التشغيل التلقائي والتجاوز") {
                    SettingsToggleRow(
                        icon = AppIcons.VideoLibrary,
                        title = "الانتقال التلقائي للحلقة التالية",
                        subtitle = "عدّ تنازلي ثم تشغيل الفيديو التالي من القائمة",
                        checked = settings.autoPlayNext,
                        onCheckedChange = viewModel::updateAutoPlayNext
                    )
                    if (settings.autoPlayNext) {
                        SettingsDivider()
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text("مدة العد التنازلي (${settings.autoAdvanceSeconds} ث)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(3, 5, 8, 10).forEach { sec ->
                                    FilterChip(
                                        selected = settings.autoAdvanceSeconds == sec,
                                        onClick = { viewModel.updateAutoAdvanceSeconds(sec) },
                                        label = { Text("$sec ث") }
                                    )
                                }
                            }
                        }
                    }
                    SettingsDivider()
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text("خطوة التجاوز بالضغط المزدوج (${settings.seekStepSeconds} ث)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "تتراكم بالضغط المتتالي: ${settings.seekStepSeconds} ← ${settings.seekStepSeconds * 2} ← ${settings.seekStepSeconds * 3} ث",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(5, 10, 15, 30).forEach { sec ->
                                FilterChip(
                                    selected = settings.seekStepSeconds == sec,
                                    onClick = { viewModel.updateSeekStepSeconds(sec) },
                                    label = { Text("$sec ث") }
                                )
                            }
                        }
                    }
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.Refresh,
                        title = "تذكّر سرعة التشغيل",
                        subtitle = "حفظ آخر سرعة بين الفيديوهات",
                        checked = settings.rememberPlaybackSpeed,
                        onCheckedChange = viewModel::updateRememberPlaybackSpeed
                    )
                }
            }

            SettingsPage.AI -> {
                AiSettingsSection(settings = settings, viewModel = viewModel)
            }

            SettingsPage.ENGINE -> {
                SettingsGroupSection(title = "المحرك والمتصفح المدمج") {
                    SettingsToggleRow(
                        icon = AppIcons.Shield,
                        title = "حاجب الإعلانات في التطبيقات المدمجة",
                        subtitle = "إخفاء الإعلانات ولافتات فتح التطبيق",
                        checked = settings.adBlockEnabled,
                        onCheckedChange = viewModel::updateAdBlock
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = AppIcons.Browser,
                        title = "مزامنة Cookies المتصفح تلقائياً",
                        subtitle = "تمرير جلسة الدخول داخل PWA إلى yt-dlp",
                        checked = settings.autoSyncBrowserCookies,
                        onCheckedChange = viewModel::updateAutoSyncBrowserCookies
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Rounded.Refresh,
                        title = "التحديث التلقائي لمحرك yt-dlp",
                        subtitle = "الإصدار: ⁦$ytDlpVersion⁩",
                        checked = settings.autoUpdateYtDlp,
                        onCheckedChange = viewModel::updateAutoUpdateYtDlp
                    )
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { viewModel.updateYtDlp(nightly = false) },
                                enabled = !isUpdatingEngine,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = VeloGold, contentColor = VeloGoldOn)
                            ) {
                                if (isUpdatingEngine) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = VeloGoldOn)
                                } else {
                                    Text("تحديث مستقر", fontWeight = FontWeight.Bold)
                                }
                            }
                            FilledTonalButton(
                                onClick = { viewModel.updateYtDlp(nightly = true) },
                                enabled = !isUpdatingEngine,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text("Nightly") }
                        }
                        Text("محرّك التحميل (التبديل بين aria2c و yt-dlp)", style = MaterialTheme.typography.labelMedium)
                        Text(
                            text = "aria2c يستخدم حتى 16 اتصالاً متوازياً للسرعة القصوى، ويتحول تلقائياً إلى yt-dlp عند الحاجة.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DownloadEngine.entries.forEach { eng ->
                                FilterChip(
                                    selected = settings.downloadEngine == eng,
                                    onClick = { viewModel.updateDownloadEngine(eng) },
                                    label = { Text(eng.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        Text("وضع توافق يوتيوب", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            YouTubeClientMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.youtubeClient == mode,
                                    onClick = { viewModel.updateYoutubeClient(mode) },
                                    label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { showCookiesDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(if (settings.cookiesContent.isBlank()) "إضافة ملف Cookies يدوي" else "تعديل Cookies المحفوظ")
                        }
                    }
                }
            }

            SettingsPage.TOOLS -> {
                SettingsGroupSection(title = "أدوات التحميل") {
                    SettingsActionRow(
                        icon = AppIcons.Download,
                        title = "حافظ حالات واتساب",
                        subtitle = "حفظ الصور والفيديوهات بنقرة واحدة",
                        onClick = onOpenWhatsAppSaver
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = AppIcons.Lock,
                        title = "الخزنة الخاصة (Vault)",
                        subtitle = "ملفات محمية برمز PIN",
                        onClick = onOpenVault
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = AppIcons.Music,
                        title = "محوّل فيديو الهاتف إلى MP3",
                        subtitle = "عبر FFmpeg المدمج",
                        onClick = onPickVideoForMp3
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = AppIcons.Playlist,
                        title = "منتقي قوائم التشغيل",
                        subtitle = "اختيار مقاطع محددة من أي قائمة",
                        onClick = onOpenPlaylistPicker
                    )
                }
                SettingsGroupSection(title = "التنظيم الذكي والتخزين") {
                    SettingsToggleRow(
                        icon = AppIcons.Paste,
                        title = "كشف الروابط في الحافظة",
                        subtitle = "اقتراح فوري عند نسخ رابط فيديو",
                        checked = settings.clipboardLinkDetection,
                        onCheckedChange = viewModel::updateClipboardLinkDetection
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = AppIcons.Shield,
                        title = "منع إعادة تحميل نفس الفيديو",
                        subtitle = "تخطي الفيديوهات المحمّلة سابقاً تلقائياً",
                        checked = settings.preventRedownload,
                        onCheckedChange = viewModel::updatePreventRedownload
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = AppIcons.Folder,
                        title = "مجلدات حسب القناة",
                        subtitle = "⁦Downloads/VeloDL/<القناة>⁩",
                        checked = settings.organizeByChannel,
                        onCheckedChange = viewModel::updateOrganizeByChannel
                    )
                    SettingsDivider()
                    StoragePanel(libraryTreeUri = settings.libraryTreeUri)
                }
            }

            SettingsPage.INFO -> {
                SettingsGroupSection(title = "معلومات التطبيق") {
                    SettingsActionRow(
                        icon = AppIcons.Folder,
                        title = "مسار الحفظ",
                        subtitle = "⁦${viewModel.getOutputPathDisplay()}⁩ — اضغط للنسخ",
                        onClick = {
                            clipboard.setText(AnnotatedString(viewModel.getOutputPathDisplay()))
                            viewModel.showMessage("تم نسخ مسار الحفظ")
                        }
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.Refresh,
                        title = "فحص التحديثات",
                        subtitle = if (isCheckingForUpdate) "جاري التحقق…" else "الإصدار الحالي ⁦${BuildConfig.VERSION_NAME}⁩",
                        onClick = { viewModel.checkForAppUpdate(manual = true) }
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = AppIcons.Shield,
                        title = "حول VeloDL",
                        subtitle = "مفتوح المصدر بدون إعلانات — GitHub",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/lyla360/velodl-android"))
                                )
                            }
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(76.dp))
    }

    if (showCookiesDialog) {
        var cookiesDraft by remember(settings.cookiesContent) { mutableStateOf(settings.cookiesContent) }
        AlertDialog(
            onDismissRequest = { showCookiesDialog = false },
            title = { Text("ملف Cookies (Netscape)") },
            text = {
                OutlinedTextField(
                    value = cookiesDraft,
                    onValueChange = { cookiesDraft = it },
                    modifier = Modifier.fillMaxWidth().height(180.dp),
                    placeholder = { Text("# Netscape HTTP Cookie File...") }
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.updateCookies(cookiesDraft); showCookiesDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = VeloGold, contentColor = VeloGoldOn)
                ) { Text("حفظ", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showCookiesDialog = false }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(content = { content() })
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    summary: String,
    accentGold: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (accentGold) VeloGold.copy(alpha = 0.22f) else VeloGold.copy(alpha = 0.12f),
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = VeloGold, modifier = Modifier.size(20.dp))
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (accentGold) VeloGold else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiSettingsSection(
    settings: AppSettings,
    viewModel: MainViewModel
) {
    var geminiDraft by remember { mutableStateOf(viewModel.getSavedGeminiKey()) }
    var groqDraft by remember { mutableStateOf(viewModel.getSavedGroqKey()) }
    var openCodeDraft by remember { mutableStateOf(viewModel.getSavedOpenCodeKey()) }
    var geminiModelDraft by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }
    var groqModelDraft by remember(settings.groqModel) { mutableStateOf(settings.groqModel) }
    var openCodeUrlDraft by remember(settings.opencodeBaseUrl) { mutableStateOf(settings.opencodeBaseUrl) }
    var openCodeModelDraft by remember(settings.opencodeModel) { mutableStateOf(settings.opencodeModel) }
    var showGeminiKey by remember { mutableStateOf(false) }
    var showGroqKey by remember { mutableStateOf(false) }
    var showOpenCodeKey by remember { mutableStateOf(false) }

    val isAiBusy by viewModel.isAiBusy.collectAsState()
    val testStatus by viewModel.aiTestStatus.collectAsState()
    val usage by viewModel.aiUsage.collectAsState()
    val fetchedGemini by viewModel.fetchedGeminiModels.collectAsState()
    val fetchedGroq by viewModel.fetchedGroqModels.collectAsState()
    val fetchedOpenCode by viewModel.fetchedOpenCodeModels.collectAsState()

    val geminiModelOptions = remember(fetchedGemini) {
        if (fetchedGemini.isNotEmpty()) fetchedGemini.take(12) else AiClient.GEMINI_MODELS
    }
    val groqModelOptions = remember(fetchedGroq) {
        if (fetchedGroq.isNotEmpty()) fetchedGroq.take(12) else AiClient.GROQ_MODELS
    }
    val openCodeModelOptions = remember(fetchedOpenCode) {
        if (fetchedOpenCode.isNotEmpty()) fetchedOpenCode.take(12) else AiClient.OPENCODE_MODELS
    }

    SettingsGroupSection(title = "المزوّد المفضّل") {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiProvider.entries.forEach { provider ->
                    FilterChip(
                        selected = settings.aiProviderMode.equals(provider.id, ignoreCase = true),
                        onClick = { viewModel.updateAiProviderMode(provider.id) },
                        label = { Text(provider.label) }
                    )
                }
            }
            if (!testStatus.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = testStatus.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }

    SettingsGroupSection(title = "Gemini (Google AI)") {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = geminiDraft,
                onValueChange = { geminiDraft = it },
                label = { Text("مفتاح Gemini API") },
                singleLine = true,
                visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = { TextButton(onClick = { showGeminiKey = !showGeminiKey }) { Text(if (showGeminiKey) "إخفاء" else "إظهار") } },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            OutlinedTextField(
                value = geminiModelDraft,
                onValueChange = { geminiModelDraft = it },
                label = { Text("اسم نموذج Gemini (يدعم أي إصدار جديد)") },
                singleLine = true,
                trailingIcon = {
                    TextButton(onClick = { viewModel.updateGeminiModel(geminiModelDraft) }) { Text("اعتماد") }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        viewModel.saveGeminiKey(geminiDraft)
                        viewModel.updateGeminiModel(geminiModelDraft)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VeloGold, contentColor = VeloGoldOn),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("حفظ", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    enabled = !isAiBusy,
                    onClick = { viewModel.fetchAvailableModels(AiProvider.GEMINI, geminiDraft) },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("🔄 جلب النماذج") }
                OutlinedButton(
                    enabled = !isAiBusy,
                    onClick = { viewModel.testAiConnection(AiProvider.GEMINI, geminiDraft, geminiModelDraft) },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("اختبار") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                geminiModelOptions.forEach { model ->
                    FilterChip(
                        selected = settings.geminiModel == model,
                        onClick = {
                            geminiModelDraft = model
                            viewModel.updateGeminiModel(model)
                        },
                        label = { Text(model, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
    }

    SettingsGroupSection(title = "Groq (سريع + مفتوح المصدر)") {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = groqDraft,
                onValueChange = { groqDraft = it },
                label = { Text("مفتاح Groq API") },
                singleLine = true,
                visualTransformation = if (showGroqKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = { TextButton(onClick = { showGroqKey = !showGroqKey }) { Text(if (showGroqKey) "إخفاء" else "إظهار") } },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            OutlinedTextField(
                value = groqModelDraft,
                onValueChange = { groqModelDraft = it },
                label = { Text("اسم نموذج Groq (يدعم أي إصدار جديد)") },
                singleLine = true,
                trailingIcon = {
                    TextButton(onClick = { viewModel.updateGroqModel(groqModelDraft) }) { Text("اعتماد") }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        viewModel.saveGroqKey(groqDraft)
                        viewModel.updateGroqModel(groqModelDraft)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VeloGold, contentColor = VeloGoldOn),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("حفظ", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    enabled = !isAiBusy,
                    onClick = { viewModel.fetchAvailableModels(AiProvider.GROQ, groqDraft) },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("🔄 جلب النماذج") }
                OutlinedButton(
                    enabled = !isAiBusy,
                    onClick = { viewModel.testAiConnection(AiProvider.GROQ, groqDraft, groqModelDraft) },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("اختبار") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                groqModelOptions.forEach { model ->
                    FilterChip(
                        selected = settings.groqModel == model,
                        onClick = {
                            groqModelDraft = model
                            viewModel.updateGroqModel(model)
                        },
                        label = { Text(model, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
    }

    SettingsGroupSection(title = "OpenRouter / OpenCode / Free AI") {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "اختر مزوّداً جاهزاً بنقرة واحدة أو الصق أي Base URL متوافق مع OpenAI:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = openCodeUrlDraft.contains("openrouter.ai", ignoreCase = true),
                    onClick = {
                        openCodeUrlDraft = AiClient.OPENROUTER_BASE_URL
                        viewModel.updateOpenCodeBaseUrl(AiClient.OPENROUTER_BASE_URL)
                        viewModel.showMessage("تم اختيار OpenRouter — اضغط جلب النماذج المجانية")
                    },
                    label = { Text("OpenRouter مجاني", style = MaterialTheme.typography.labelSmall) }
                )
                FilterChip(
                    selected = openCodeUrlDraft.contains("pollinations.ai", ignoreCase = true),
                    onClick = {
                        openCodeUrlDraft = AiClient.POLLINATIONS_BASE_URL
                        openCodeModelDraft = "openai"
                        viewModel.updateOpenCodeBaseUrl(AiClient.POLLINATIONS_BASE_URL)
                        viewModel.updateOpenCodeModel("openai")
                        viewModel.showMessage("تم اختيار Pollinations (بدون مفتاح)")
                    },
                    label = { Text("Pollinations بلا مفتاح", style = MaterialTheme.typography.labelSmall) }
                )
                FilterChip(
                    selected = openCodeUrlDraft.contains("opencode.ai", ignoreCase = true),
                    onClick = {
                        openCodeUrlDraft = AiClient.DEFAULT_OPENCODE_BASE_URL
                        openCodeModelDraft = AiClient.DEFAULT_OPENCODE_MODEL
                        viewModel.updateOpenCodeBaseUrl(AiClient.DEFAULT_OPENCODE_BASE_URL)
                        viewModel.updateOpenCodeModel(AiClient.DEFAULT_OPENCODE_MODEL)
                    },
                    label = { Text("OpenCode Zen", style = MaterialTheme.typography.labelSmall) }
                )
            }
            SwitchSettingRow(
                title = "جلب النماذج المجانية فقط (:free)",
                subtitle = "يُصفّي نماذج OpenRouter وOpenCode لإظهار المجانية فقط",
                checked = settings.aiFreeModelsOnly,
                onCheckedChange = viewModel::updateAiFreeModelsOnly
            )
            OutlinedTextField(
                value = openCodeUrlDraft,
                onValueChange = { openCodeUrlDraft = it },
                label = { Text("Base URL (مجاني أو مخصّص)") },
                placeholder = { Text("https://opencode.ai/zen/v1") },
                singleLine = true,
                trailingIcon = {
                    TextButton(onClick = {
                        val cleaned = AiClient.normalizeBaseUrl(openCodeUrlDraft)
                        openCodeUrlDraft = cleaned
                        viewModel.updateOpenCodeBaseUrl(cleaned)
                        viewModel.showMessage("تم حفظ Base URL")
                    }) { Text("اعتماد") }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            OutlinedTextField(
                value = openCodeDraft,
                onValueChange = { openCodeDraft = it },
                label = { Text("مفتاح API (اختياري لبعض النماذج)") },
                singleLine = true,
                visualTransformation = if (showOpenCodeKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = { TextButton(onClick = { showOpenCodeKey = !showOpenCodeKey }) { Text(if (showOpenCodeKey) "إخفاء" else "إظهار") } },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            OutlinedTextField(
                value = openCodeModelDraft,
                onValueChange = { openCodeModelDraft = it },
                label = { Text("اسم النموذج") },
                singleLine = true,
                trailingIcon = {
                    TextButton(onClick = { viewModel.updateOpenCodeModel(openCodeModelDraft) }) { Text("اعتماد") }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val cleanedUrl = AiClient.normalizeBaseUrl(openCodeUrlDraft)
                        openCodeUrlDraft = cleanedUrl
                        viewModel.saveOpenCodeKey(openCodeDraft)
                        viewModel.updateOpenCodeBaseUrl(cleanedUrl)
                        viewModel.updateOpenCodeModel(openCodeModelDraft)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VeloGold, contentColor = VeloGoldOn),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("حفظ", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    enabled = !isAiBusy,
                    onClick = {
                        val cleanedUrl = AiClient.normalizeBaseUrl(openCodeUrlDraft)
                        openCodeUrlDraft = cleanedUrl
                        viewModel.updateOpenCodeBaseUrl(cleanedUrl)
                        viewModel.fetchAvailableModels(AiProvider.OPENCODE, openCodeDraft, cleanedUrl)
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("🔄 جلب النماذج") }
                OutlinedButton(
                    enabled = !isAiBusy,
                    onClick = {
                        val cleanedUrl = AiClient.normalizeBaseUrl(openCodeUrlDraft)
                        openCodeUrlDraft = cleanedUrl
                        viewModel.updateOpenCodeBaseUrl(cleanedUrl)
                        viewModel.testAiConnection(AiProvider.OPENCODE, openCodeDraft, openCodeModelDraft, cleanedUrl)
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("اختبار") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                openCodeModelOptions.forEach { model ->
                    FilterChip(
                        selected = settings.opencodeModel == model,
                        onClick = {
                            openCodeModelDraft = model
                            viewModel.updateOpenCodeModel(model)
                        },
                        label = { Text(model, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
    }

    SettingsGroupSection(title = "التلقائية والاستخدام") {
        SettingsToggleRow(
            icon = AppIcons.Folder,
            title = "اختيار المجلد وإعادة التسمية عند التحميل",
            subtitle = "يكتشف الذكاء نوع المقطع ويضعه في المجلد المطابق باسم نظيف (مع نقل SRT)",
            checked = settings.aiAutoOrganizeOnDownload,
            onCheckedChange = viewModel::updateAiAutoOrganizeOnDownload
        )
        SettingsDivider()
        SettingsToggleRow(
            icon = AppIcons.Download,
            title = "تحميل تلقائي من دردشة المساعد",
            subtitle = "بدء تحميل أول نتيجة بحث فوراً دون انتظار التأكيد",
            checked = settings.aiChatAutoDownload,
            onCheckedChange = viewModel::updateAiChatAutoDownload
        )
        SettingsDivider()
        SettingsToggleRow(
            icon = AppIcons.Tune,
            title = "ترجمة العناوين للعربية تلقائياً",
            subtitle = "يحفظ العنوان الأصلي دون كسر كشف المكررات",
            checked = settings.aiAutoTranslateTitles,
            onCheckedChange = viewModel::updateAiAutoTranslateTitles
        )
        SettingsDivider()
        SettingsToggleRow(
            icon = AppIcons.Folder,
            title = "تغيير أسماء الملفات فعلياً على الجهاز",
            subtitle = "تطبيق الترجمة والترتيب داخل Downloads/VeloDL مع نقل .srt وإمكانية التراجع",
            checked = settings.aiPhysicalRenameOnDisk,
            onCheckedChange = viewModel::updateAiPhysicalRenameOnDisk
        )
        SettingsDivider()
        SettingsToggleRow(
            icon = AppIcons.Shield,
            title = "إشعارات القنوات على Wi-Fi فقط",
            subtitle = "فحص خفيف عبر RSS كل ${if (settings.channelCheckHours <= 0) "مطفأ" else "${settings.channelCheckHours} ساعة"}",
            checked = settings.channelCheckWifiOnly,
            onCheckedChange = viewModel::updateChannelCheckWifiOnly
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(0 to "إيقاف", 3 to "3 س", 6 to "6 س", 12 to "12 س", 24 to "يومياً").forEach { (hours, label) ->
                FilterChip(
                    selected = settings.channelCheckHours == hours,
                    onClick = { viewModel.updateChannelCheckHours(hours) },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        SettingsDivider()
        SettingsToggleRow(
            icon = AppIcons.Video,
            title = "ترجمة ملفات SRT للعربية تلقائياً",
            subtitle = "تحفظ كـ .ar.srt وتعمل داخل المشغّل",
            checked = settings.aiAutoTranslateSrt,
            onCheckedChange = viewModel::updateAiAutoTranslateSrt
        )
        SettingsDivider()
        SettingsToggleRow(
            icon = AppIcons.Shield,
            title = "تشغيل الذكاء على Wi-Fi فقط",
            subtitle = "لحماية باقة بيانات الهاتف",
            checked = settings.aiWifiOnly,
            onCheckedChange = viewModel::updateAiWifiOnly
        )
        SettingsDivider()
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "الاستخدام: ⁦${usage.requestsCount}⁩ طلب • ⁦${usage.approxTokens}⁩ token",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { viewModel.resetAiUsage() }) { Text("تصفير") }
        }
    }
}

@Composable
private fun SettingsGroupSection(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 4.dp, height = 30.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(VeloGold)
            )
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    trailingIcon: ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(VeloGold.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = VeloGold,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(VeloGold.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = VeloGold,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

private fun storageSizeText(bytes: Long): String =
    if (bytes <= 0L) "0 بايت" else formatBytes(bytes)

@Composable
private fun StoragePanel(libraryTreeUri: String = "") {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stats by remember { mutableStateOf<StorageStats?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showDuplicateConfirm by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            busy = true
            stats = withContext(Dispatchers.IO) { StorageManager.getStats(context, libraryTreeUri) }
            busy = false
        }
    }

    LaunchedEffect(libraryTreeUri) { refresh() }

    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = AppIcons.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(21.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("التخزين والتنظيف", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                val s = stats
                Text(
                    text = when {
                        busy && s == null -> "جاري حساب حجم المكتبة..."
                        s == null -> "Downloads/VeloDL"
                        else -> "المكتبة: ${s.libraryFileCount} ملف • ${storageSizeText(s.libraryBytes)}" +
                            " — مؤقتة: ${storageSizeText(s.stagingBytes)}" +
                            if (s.duplicateCount > 0) " — مكررات: ${s.duplicateCount} (${storageSizeText(s.duplicateBytes)})" else ""
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = VeloGold)
            }
        }

        if (!statusText.isNullOrBlank()) {
            Text(
                text = statusText!!,
                style = MaterialTheme.typography.labelMedium,
                color = VeloGold,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { refresh() },
                enabled = !busy,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("تحديث الأرقام")
            }
            FilledTonalButton(
                onClick = {
                    scope.launch {
                        busy = true
                        val freed = withContext(Dispatchers.IO) { StorageManager.cleanStaging(context) }
                        stats = withContext(Dispatchers.IO) { StorageManager.getStats(context, libraryTreeUri) }
                        busy = false
                        statusText = if (freed > 0L) "تم تنظيف الملفات المؤقتة وتحرير ${storageSizeText(freed)}"
                        else "لا توجد ملفات مؤقتة متبقية"
                    }
                },
                enabled = !busy && (stats?.stagingBytes ?: 0L) > 0L,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("تنظيف المؤقتة")
            }
        }

        val dupCount = stats?.duplicateCount ?: 0
        if (dupCount > 0) {
            OutlinedButton(
                onClick = { showDuplicateConfirm = true },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text("حذف $dupCount ملف مكرر (${storageSizeText(stats?.duplicateBytes ?: 0L)})")
            }
        }
    }

    if (showDuplicateConfirm) {
        val s = stats
        AlertDialog(
            onDismissRequest = { showDuplicateConfirm = false },
            title = { Text("حذف الملفات المكررة؟") },
            text = {
                Text(
                    "سيتم حذف ${s?.duplicateCount ?: 0} ملف بنفس الاسم والحجم (مع الاحتفاظ بنسخة واحدة من كل ملف)، " +
                        "وتحرير ${storageSizeText(s?.duplicateBytes ?: 0L)} تقريباً."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDuplicateConfirm = false
                        scope.launch {
                            busy = true
                            val (deleted, freed) = withContext(Dispatchers.IO) { StorageManager.deleteDuplicates(context) }
                            stats = withContext(Dispatchers.IO) { StorageManager.getStats(context, libraryTreeUri) }
                            busy = false
                            statusText = if (deleted > 0) "تم حذف $deleted ملف مكرر وتحرير ${storageSizeText(freed)}"
                            else "تعذر حذف المكررات"
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VeloGold, contentColor = VeloGoldOn)
                ) {
                    Text("حذف المكررات", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDuplicateConfirm = false }) { Text("إلغاء") }
            }
        )
    }
}
