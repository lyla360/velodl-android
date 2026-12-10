package com.velodl.app.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.velodl.app.data.AppSettings
import com.velodl.app.data.AudioContainer
import com.velodl.app.data.QualityPreset
import com.velodl.app.data.ThemeMode
import com.velodl.app.data.VideoContainer
import com.velodl.app.data.YouTubeClientMode
import com.velodl.app.ui.components.AppIcons
import com.velodl.app.ui.components.SectionTitle
import com.velodl.app.ui.components.SwitchSettingRow
import com.velodl.app.ui.state.MainViewModel

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    ytDlpVersion: String,
    isUpdatingEngine: Boolean,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    var showCookiesDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Engine Updates & YouTube Compatibility
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionTitle("محرك yt-dlp والتحديث التلقائي")

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "إصدار yt-dlp الحالي",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = ytDlpVersion,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (isUpdatingEngine) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                }

                SwitchSettingRow(
                    title = "التحديث التلقائي لـ yt-dlp",
                    subtitle = "تحديث المحرك تلقائياً لأحدث إصدار عند فتح التطبيق لتفادي أخطاء يوتيوب",
                    checked = settings.autoUpdateYtDlp,
                    onCheckedChange = viewModel::updateAutoUpdateYtDlp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { viewModel.updateYtDlp(nightly = false) },
                        enabled = !isUpdatingEngine,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تحديث مستقر")
                    }
                    FilledTonalButton(
                        onClick = { viewModel.updateYtDlp(nightly = true) },
                        enabled = !isUpdatingEngine,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("تحديث Nightly")
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                Text("وضع توافق يوتيوب (Player Client)", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    YouTubeClientMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.youtubeClient == mode,
                            onClick = { viewModel.updateYoutubeClient(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }

                Text("تسريع التحميل (عدد الأجزاء المتوازية)", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 4, 8).forEach { count ->
                        FilterChip(
                            selected = settings.concurrentFragments == count,
                            onClick = { viewModel.updateConcurrentFragments(count) },
                            label = { Text("${count}x") }
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showCookiesDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (settings.cookiesContent.isBlank()) "إضافة Cookies (للفيديوهات المقيدة)"
                        else "تعديل الـ Cookies المحفوظة"
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "مجلد الحفظ: ${viewModel.getOutputPathDisplay()} (MediaStore)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 2. Appearance
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionTitle("المظهر والتصميم (Material 3)")

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = settings.themeMode == mode,
                            onClick = { viewModel.updateThemeMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = ThemeMode.entries.size
                            )
                        ) {
                            Text(mode.label)
                        }
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SwitchSettingRow(
                        title = "الألوان الديناميكية (Material You)",
                        subtitle = "استخراج ألوان التطبيق تلقائياً من خلفية الهاتف",
                        checked = settings.dynamicColor,
                        onCheckedChange = viewModel::updateDynamicColor
                    )
                }
            }
        }

        // 3. Default Download Preferences
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionTitle("الإعدادات الافتراضية للوسائط و FFmpeg")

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
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    QualityPreset.entries.forEach { q ->
                        FilterChip(
                            selected = settings.defaultQuality == q,
                            onClick = { viewModel.updateDefaultQuality(q) },
                            label = { Text(q.label) }
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                SwitchSettingRow(
                    title = "تضمين البيانات الوصفية افتراضياً",
                    checked = settings.embedMetadata,
                    onCheckedChange = viewModel::updateDefaultEmbedMetadata
                )
                SwitchSettingRow(
                    title = "تضمين الصورة المصغرة افتراضياً",
                    subtitle = "تحويل تلقائي لـ JPG قبل الدمج لتوافق كامل مع MP4 و MP3",
                    checked = settings.embedThumbnail,
                    onCheckedChange = viewModel::updateDefaultEmbedThumbnail
                )
                SwitchSettingRow(
                    title = "تفعيل SponsorBlock افتراضياً",
                    checked = settings.useSponsorBlock,
                    onCheckedChange = viewModel::updateDefaultSponsorBlock
                )
            }
        }

        Spacer(Modifier.height(12.dp))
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
                Button(onClick = {
                    viewModel.updateCookies(cookiesDraft)
                    showCookiesDialog = false
                }) {
                    Text("حفظ")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCookiesDialog = false }) {
                    Text("إلغاء")
                }
            }
        )
    }
}
