package com.velodl.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.velodl.app.BuildConfig
import com.velodl.app.R
import com.velodl.app.ai.AiClient
import com.velodl.app.ai.AiProvider
import com.velodl.app.data.AppSettings
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.velodl.app.data.AudioContainer
import com.velodl.app.data.QualityPreset
import com.velodl.app.data.ThemeMode
import com.velodl.app.data.VideoContainer
import com.velodl.app.data.YouTubeClientMode
import com.velodl.app.engine.StorageManager
import com.velodl.app.engine.StorageStats
import com.velodl.app.ui.components.AppIcons
import com.velodl.app.ui.components.SwitchSettingRow
import com.velodl.app.ui.components.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.velodl.app.ui.state.MainViewModel
import com.velodl.app.ui.theme.VeloGold
import com.velodl.app.ui.theme.VeloGoldOn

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
    var showCookiesDialog by remember { mutableStateOf(false) }
    var expandDownloadPrefs by remember { mutableStateOf(false) }
    var expandThemePrefs by remember { mutableStateOf(false) }

    val columnScroll = rememberScrollState()
    val settingsScope = rememberCoroutineScope()
    val sectionOffsets = remember { mutableMapOf<String, Int>() }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val isCheckingForUpdate by viewModel.isCheckingForUpdate.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(columnScroll)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "العودة",
                    tint = VeloGold
                )
            }
            Text(
                text = "الإعدادات",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        // App identity header: new launcher icon + version, in the app's own colors
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF0A1F44),
            border = BorderStroke(1.dp, VeloGold.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF0A1F44), Color(0xFF12315F), Color(0xFF071633))
                        )
                    )
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_full),
                    contentDescription = "أيقونة VeloDL",
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(16.dp))
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "VeloDL",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Text(
                        text = "محمّل ومشغّل ومكتبة في تطبيق واحد",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                    Text(
                        text = "الإصدار ${BuildConfig.VERSION_NAME} • yt-dlp $ytDlpVersion",
                        style = MaterialTheme.typography.labelSmall,
                        color = VeloGold,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Quick-jump chips: scroll the long settings column straight to a section.
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("عام", "قارئ الفيديو", "الذكاء الاصطناعي", "أدوات التحميل", "المحرك والتطبيقات المدمجة", "التنظيم الذكي", "معلومات").forEach { sectionTitle ->
                AssistChip(
                    onClick = {
                        val target = (sectionOffsets[sectionTitle] ?: 0).coerceAtLeast(0)
                        settingsScope.launch { columnScroll.animateScrollTo(target) }
                    },
                    label = { Text(sectionTitle) }
                )
            }
        }

        // 1. General (Matches Snaptube Screenshot 2)
        SettingsGroupSection(
            title = "عام",
            subtitle = "التحميل، Wi-Fi، الجودة والمظهر",
            modifier = Modifier.onPlaced { sectionOffsets["عام"] = it.positionInParent().y.toInt() }
        ) {
            SettingsToggleRow(
                icon = AppIcons.Overlay,
                title = "العرض فوق التطبيقات (Display over app)",
                subtitle = "إظهار فقاعة ذهبية عائمة للتحميل السريع فوق YouTube وTikTok",
                checked = settings.floatingOverlayEnabled,
                onCheckedChange = onToggleOverlay
            )
            SettingsDivider()
            SettingsToggleRow(
                icon = AppIcons.Download,
                title = "التحميل عبر Wi-Fi فقط",
                subtitle = "إيقاف فوري لأي تحميل عند انقطاع Wi-Fi أو استخدام بيانات الهاتف، واستئنافه تلقائياً عند العودة",
                checked = settings.wifiOnly,
                onCheckedChange = viewModel::updateWifiOnly
            )
            SettingsDivider()
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "عدد التحميلات المتزامنة",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (settings.maxConcurrentDownloads <= 0) {
                                "بلا حد — تحميل كل عناصر الطابور معاً"
                            } else {
                                "حتى ${settings.maxConcurrentDownloads} تحميلات في نفس الوقت"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(2, 4, 6, 8, 12, 0).forEach { count ->
                        val label = if (count == 0) "بلا حد" else "$count"
                        FilterChip(
                            selected = settings.maxConcurrentDownloads == count,
                            onClick = { viewModel.updateMaxConcurrentDownloads(count) },
                            label = { Text(label) }
                        )
                    }
                }
                Text(
                    text = "موصى به 4–8 للحفاظ على استقرار الذاكرة. التغيير يُطبَّق فوراً.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }
            SettingsDivider()
            SettingsActionRow(
                icon = AppIcons.Tune,
                title = "إعدادات التحميل والجودة الافتراضية",
                subtitle = "${settings.defaultQuality.shortLabel} • ${settings.defaultVideoContainer.label} • تسريع ${settings.concurrentFragments}x",
                trailingIcon = if (expandDownloadPrefs) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                onClick = { expandDownloadPrefs = !expandDownloadPrefs }
            )
            AnimatedVisibility(visible = expandDownloadPrefs) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("صيغة الفيديو الافتراضية", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VideoContainer.entries.forEach { c ->
                            FilterChip(
                                selected = settings.defaultVideoContainer == c,
                                onClick = { viewModel.updateDefaultVideoContainer(c) },
                                label = { Text(c.label) }
                            )
                        }
                    }
                    Text("صيغة الصوت الافتراضية", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudioContainer.entries.forEach { c ->
                            FilterChip(
                                selected = settings.defaultAudioContainer == c,
                                onClick = { viewModel.updateDefaultAudioContainer(c) },
                                label = { Text(c.label) }
                            )
                        }
                    }
                    Text("الدقة الافتراضية", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        QualityPreset.entries.forEach { q ->
                            FilterChip(
                                selected = settings.defaultQuality == q,
                                onClick = { viewModel.updateDefaultQuality(q) },
                                label = { Text(q.shortLabel) }
                            )
                        }
                    }
                    Text("تسريع التحميل (الأجزاء المتوازية)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 2, 4, 8).forEach { count ->
                            FilterChip(
                                selected = settings.concurrentFragments == count,
                                onClick = { viewModel.updateConcurrentFragments(count) },
                                label = { Text("${count}x") }
                            )
                        }
                    }
                    Text("حد سرعة التحميل", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 100, 512, 1024, 2048, 5120).forEach { kbps ->
                            val label = if (kbps == 0) "بلا حد" else if (kbps < 1024) "${kbps}K" else "${kbps / 1024}M"
                            FilterChip(
                                selected = settings.speedLimitKBps == kbps,
                                onClick = { viewModel.updateSpeedLimitKBps(kbps) },
                                label = { Text(label) }
                            )
                        }
                    }
                    SwitchSettingRow(
                        title = "تضمين البيانات الوصفية (Metadata)",
                        checked = settings.embedMetadata,
                        onCheckedChange = viewModel::updateDefaultEmbedMetadata
                    )
                    SwitchSettingRow(
                        title = "تضمين الصورة المصغرة (JPG)",
                        checked = settings.embedThumbnail,
                        onCheckedChange = viewModel::updateDefaultEmbedThumbnail
                    )
                    SwitchSettingRow(
                        title = "تحميل الترجمات تلقائياً (مدمجة SRT)",
                        subtitle = "تحميل ودمج الترجمة داخل الفيديو تلقائياً مع حفظ نسخة احتياطية عند الحاجة",
                        checked = settings.defaultDownloadSubtitles,
                        onCheckedChange = viewModel::updateDefaultDownloadSubtitles
                    )
                    AnimatedVisibility(visible = settings.defaultDownloadSubtitles) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("لغات الترجمة المفضّلة", style = MaterialTheme.typography.labelMedium)
                            val langPresets = listOf(
                                "ar,en" to "عربي + إنجليزي",
                                "ar" to "عربي فقط",
                                "en" to "إنجليزي",
                                "fr" to "فرنسي",
                                "ar,en,fr" to "عربي + إنجليزي + فرنسي",
                                "all" to "كل اللغات"
                            )
                            val normalizedCurrent = settings.defaultSubtitleLangs.replace(".*", "")
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                langPresets.forEach { (code, label) ->
                                    FilterChip(
                                        selected = normalizedCurrent == code,
                                        onClick = { viewModel.updateDefaultSubtitleLangs(code) },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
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
            SettingsDivider()
            SettingsActionRow(
                icon = Icons.Rounded.Settings,
                title = "المظهر (Theme)",
                subtitle = settings.themeMode.label,
                trailingIcon = if (expandThemePrefs) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                onClick = { expandThemePrefs = !expandThemePrefs }
            )
            AnimatedVisibility(visible = expandThemePrefs) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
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
                            subtitle = "استبدال اللون الذهبي بألوان خلفية الهاتف",
                            checked = settings.dynamicColor,
                            onCheckedChange = viewModel::updateDynamicColor
                        )
                    }
                }
            }
        }

        // 2. Download Tools (Matches Snaptube Screenshot 2!)
        SettingsGroupSection(
            title = "أدوات التحميل",
            subtitle = "واتساب، الخزنة، التحويل وقوائم التشغيل",
            modifier = Modifier.onPlaced { sectionOffsets["أدوات التحميل"] = it.positionInParent().y.toInt() }
        ) {
            SettingsActionRow(
                icon = AppIcons.Download,
                title = "حافظ حالات واتساب (WhatsApp status saver)",
                subtitle = "عرض وحفظ صور وفيديوهات حالات واتساب بنقرة واحدة",
                onClick = onOpenWhatsAppSaver
            )
            SettingsDivider()
            SettingsActionRow(
                icon = AppIcons.Lock,
                title = "الخزنة الخاصة (Vault)",
                subtitle = "ملفات محمية برمز PIN ومخفية تماماً عن المعرض",
                onClick = onOpenVault
            )
            SettingsDivider()
            SettingsActionRow(
                icon = AppIcons.Music,
                title = "محوّل فيديو الهاتف إلى MP3",
                subtitle = "تحويل أي فيديو من جهازك إلى صوت عبر FFmpeg المدمج",
                onClick = onPickVideoForMp3
            )
            SettingsDivider()
            SettingsActionRow(
                icon = AppIcons.Playlist,
                title = "منتقي قوائم التشغيل (Playlist Picker)",
                subtitle = "تحديد فيديوهات معينة للتحميل من أي قائمة تشغيل",
                onClick = onOpenPlaylistPicker
            )
        }

        // 3. Engine & Embedded PWA Browser
        SettingsGroupSection(
            title = "المحرك والتطبيقات المدمجة",
            subtitle = "yt-dlp، حجب الإعلانات والكوكيز",
            modifier = Modifier.onPlaced { sectionOffsets["المحرك والتطبيقات المدمجة"] = it.positionInParent().y.toInt() }
        ) {
            SettingsToggleRow(
                icon = AppIcons.Shield,
                title = "حاجب الإعلانات في التطبيقات المدمجة",
                subtitle = "إخفاء الإعلانات ولافتات «افتح في التطبيق» داخل YouTube والمواقع",
                checked = settings.adBlockEnabled,
                onCheckedChange = viewModel::updateAdBlock
            )
            SettingsDivider()
            SettingsToggleRow(
                icon = AppIcons.Browser,
                title = "مزامنة Cookies المتصفح تلقائياً",
                subtitle = "تمرير جلسة تسجيل الدخول داخل PWA مباشرة إلى yt-dlp",
                checked = settings.autoSyncBrowserCookies,
                onCheckedChange = viewModel::updateAutoSyncBrowserCookies
            )
            SettingsDivider()
            SettingsToggleRow(
                icon = Icons.Rounded.Refresh,
                title = "التحديث التلقائي لمحرك yt-dlp",
                subtitle = "الإصدار الحالي: $ytDlpVersion",
                checked = settings.autoUpdateYtDlp,
                onCheckedChange = viewModel::updateAutoUpdateYtDlp
            )
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                    ) {
                        Text("Nightly")
                    }
                }

                Text("وضع توافق يوتيوب (Player Client)", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                    Text(
                        if (settings.cookiesContent.isBlank()) "إضافة ملف Cookies يدوي (اختياري)"
                        else "تعديل ملف الـ Cookies المحفوظ"
                    )
                }
            }
        }

        // 4. Smart Organize (v3.2): clipboard detection, dedupe archive, channel folders, storage
        SettingsGroupSection(
            title = "التنظيم الذكي",
            subtitle = "كشف الروابط، منع التكرار، المجلدات والتخزين",
            modifier = Modifier.onPlaced { sectionOffsets["التنظيم الذكي"] = it.positionInParent().y.toInt() }
        ) {
            SettingsToggleRow(
                icon = AppIcons.Paste,
                title = "كشف الروابط في الحافظة",
                subtitle = "بانبثاق صغير عند نسخ رابط فيديو — اضغطه للتحميل مباشرة",
                checked = settings.clipboardLinkDetection,
                onCheckedChange = viewModel::updateClipboardLinkDetection
            )
            SettingsDivider()
            SettingsToggleRow(
                icon = AppIcons.Shield,
                title = "منع إعادة تحميل نفس الفيديو",
                subtitle = "يتذكّر ما تم تحميله من قبل ويتخطّاه تلقائياً بدل تنزيله مرة أخرى",
                checked = settings.preventRedownload,
                onCheckedChange = viewModel::updatePreventRedownload
            )
            SettingsDivider()
            SettingsToggleRow(
                icon = AppIcons.Folder,
                title = "مجلدات حسب القناة",
                subtitle = "Downloads/VeloDL/<القناة>/<العنوان> — وقوائم التشغيل في مجلد بعنوان القائمة",
                checked = settings.organizeByChannel,
                onCheckedChange = viewModel::updateOrganizeByChannel
            )
            SettingsDivider()
            StoragePanel()
        }

        // Video Player Pro Settings
        SettingsGroupSection(
            title = "قارئ الفيديو",
            subtitle = "الانتقال التلقائي للحلقات، التجاوز المتراكم، والسرعة",
            modifier = Modifier.onPlaced { sectionOffsets["قارئ الفيديو"] = it.positionInParent().y.toInt() }
        ) {
            SettingsToggleRow(
                icon = AppIcons.VideoLibrary,
                title = "الانتقال التلقائي للحلقة التالية",
                subtitle = "عند انتهاء الفيديو يظهر عدّ تنازلي ثم يبدأ الفيديو التالي من القائمة",
                checked = settings.autoPlayNext,
                onCheckedChange = viewModel::updateAutoPlayNext
            )
            if (settings.autoPlayNext) {
                SettingsDivider()
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(
                        text = "مدة العد التنازلي قبل الانتقال (${settings.autoAdvanceSeconds} ث)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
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
                Text(
                    text = "خطوة التجاوز بالضغط المزدوج (${settings.seekStepSeconds} ث)",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "تتراكم مع توالي الضغط السريع: ${settings.seekStepSeconds} ← ${settings.seekStepSeconds * 2} ← ${settings.seekStepSeconds * 3} ث",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 6.dp)
                ) {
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
                subtitle = "الاحتفاظ بآخر سرعة تشغيل بين الفيديوهات",
                checked = settings.rememberPlaybackSpeed,
                onCheckedChange = viewModel::updateRememberPlaybackSpeed
            )
        }

        // AI Settings (Gemini & Groq — encrypted locally via Android Keystore)
        AiSettingsSection(
            settings = settings,
            viewModel = viewModel,
            modifier = Modifier.onPlaced { sectionOffsets["الذكاء الاصطناعي"] = it.positionInParent().y.toInt() }
        )

        // 5. Info
        SettingsGroupSection(
            title = "معلومات",
            subtitle = "مسار الحفظ وحول التطبيق",
            modifier = Modifier.onPlaced { sectionOffsets["معلومات"] = it.positionInParent().y.toInt() }
        ) {
            SettingsActionRow(
                icon = AppIcons.Folder,
                title = "مسار الحفظ",
                subtitle = "${viewModel.getOutputPathDisplay()} (MediaStore) — اضغط لنسخ المسار",
                onClick = {
                    clipboard.setText(AnnotatedString(viewModel.getOutputPathDisplay()))
                    viewModel.showMessage("تم نسخ مسار الحفظ")
                }
            )
            SettingsDivider()
            SettingsActionRow(
                icon = Icons.Rounded.Refresh,
                title = "فحص التحديثات",
                subtitle = if (isCheckingForUpdate) "جاري التحقق من GitHub..."
                else "الإصدار الحالي ${BuildConfig.VERSION_NAME} — اضغط للتحقق من نسخة أحدث",
                onClick = { viewModel.checkForAppUpdate(manual = true) }
            )
            SettingsDivider()
            SettingsActionRow(
                icon = AppIcons.Shield,
                title = "حول التطبيق (VeloDL)",
                subtitle = "الإصدار ${BuildConfig.VERSION_NAME} • مفتوح المصدر بدون إعلانات — اضغط لفتح المستودع",
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/lyla360/velodl-android"))
                        )
                    }
                }
            )
        }

        Spacer(Modifier.height(76.dp))
    }

    if (showCookiesDialog) {
        var cookiesDraft by remember(settings.cookiesContent) { mutableStateOf(settings.cookiesContent) }
        AlertDialog(
            onDismissRequest = { showCookiesDialog = false },
            title = { Text("ملف Cookies (صيغة Netscape)") },
            text = {
                OutlinedTextField(
                    value = cookiesDraft,
                    onValueChange = { cookiesDraft = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    placeholder = { Text("# Netscape HTTP Cookie File\nالصق محتوى cookies.txt هنا...") }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateCookies(cookiesDraft)
                        showCookiesDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VeloGold, contentColor = VeloGoldOn)
                ) {
                    Text("حفظ", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCookiesDialog = false }) { Text("إلغاء") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiSettingsSection(
    settings: AppSettings,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    var geminiDraft by remember { mutableStateOf(viewModel.getSavedGeminiKey()) }
    var groqDraft by remember { mutableStateOf(viewModel.getSavedGroqKey()) }
    var showGeminiKey by remember { mutableStateOf(false) }
    var showGroqKey by remember { mutableStateOf(false) }
    val isAiBusy by viewModel.isAiBusy.collectAsState()
    val testStatus by viewModel.aiTestStatus.collectAsState()
    val usage by viewModel.aiUsage.collectAsState()

    SettingsGroupSection(
        title = "الذكاء الاصطناعي ✨",
        subtitle = "Gemini & Groq — مفاتيحك مشفّرة محلياً عبر Android Keystore",
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "المزوّد المفضّل",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiProvider.entries.forEach { provider ->
                    FilterChip(
                        selected = settings.aiProviderMode.equals(provider.id, ignoreCase = true),
                        onClick = { viewModel.updateAiProviderMode(provider.id) },
                        label = { Text(provider.label) }
                    )
                }
            }

            OutlinedTextField(
                value = geminiDraft,
                onValueChange = { geminiDraft = it },
                label = { Text("مفتاح Gemini API") },
                placeholder = { Text("AIza...") },
                singleLine = true,
                visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { showGeminiKey = !showGeminiKey }) {
                        Text(if (showGeminiKey) "إخفاء" else "إظهار")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { viewModel.saveGeminiKey(geminiDraft) },
                    colors = ButtonDefaults.buttonColors(containerColor = VeloGold, contentColor = VeloGoldOn),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("حفظ Gemini", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    enabled = !isAiBusy,
                    onClick = { viewModel.testAiConnection(AiProvider.GEMINI, geminiDraft, settings.geminiModel) },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("اختبار") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AiClient.GEMINI_MODELS.forEach { model ->
                    FilterChip(
                        selected = settings.geminiModel == model,
                        onClick = { viewModel.updateGeminiModel(model) },
                        label = { Text(model, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

            OutlinedTextField(
                value = groqDraft,
                onValueChange = { groqDraft = it },
                label = { Text("مفتاح Groq API") },
                placeholder = { Text("gsk_...") },
                singleLine = true,
                visualTransformation = if (showGroqKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { showGroqKey = !showGroqKey }) {
                        Text(if (showGroqKey) "إخفاء" else "إظهار")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { viewModel.saveGroqKey(groqDraft) },
                    colors = ButtonDefaults.buttonColors(containerColor = VeloGold, contentColor = VeloGoldOn),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("حفظ Groq", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    enabled = !isAiBusy,
                    onClick = { viewModel.testAiConnection(AiProvider.GROQ, groqDraft, settings.groqModel) },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("اختبار") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AiClient.GROQ_MODELS.forEach { model ->
                    FilterChip(
                        selected = settings.groqModel == model,
                        onClick = { viewModel.updateGroqModel(model) },
                        label = { Text(model, style = MaterialTheme.typography.labelSmall) }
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

        SettingsDivider()
        SettingsToggleRow(
            icon = AppIcons.Tune,
            title = "ترجمة العناوين للعربية تلقائياً",
            subtitle = "بعد اكتمال كل تحميل (يحفظ العنوان الأصلي دون كسر كشف المكررات)",
            checked = settings.aiAutoTranslateTitles,
            onCheckedChange = viewModel::updateAiAutoTranslateTitles
        )
        SettingsDivider()
        SettingsToggleRow(
            icon = AppIcons.Video,
            title = "ترجمة ملفات SRT للعربية تلقائياً",
            subtitle = "إذا لم تتوفر ترجمة عربية يستخرج/يقرأ الترجمة المتوفرة ويحفظها كـ .ar.srt",
            checked = settings.aiAutoTranslateSrt,
            onCheckedChange = viewModel::updateAiAutoTranslateSrt
        )
        SettingsDivider()
        SettingsToggleRow(
            icon = AppIcons.Shield,
            title = "تشغيل الذكاء على Wi-Fi فقط",
            subtitle = "توفير باقة بيانات الهاتف من أي طلبات AI تلقائية",
            checked = settings.aiWifiOnly,
            onCheckedChange = viewModel::updateAiWifiOnly
        )
        SettingsDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "الاستخدام التقريبي: ${usage.requestsCount} طلب • ${usage.approxTokens} token",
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
private fun StoragePanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stats by remember { mutableStateOf<StorageStats?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showDuplicateConfirm by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            busy = true
            stats = withContext(Dispatchers.IO) { StorageManager.getStats(context) }
            busy = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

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
                        stats = withContext(Dispatchers.IO) { StorageManager.getStats(context) }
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
                            stats = withContext(Dispatchers.IO) { StorageManager.getStats(context) }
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
