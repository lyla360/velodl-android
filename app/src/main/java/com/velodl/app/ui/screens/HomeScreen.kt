package com.velodl.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.velodl.app.data.AudioContainer
import com.velodl.app.data.MediaType
import com.velodl.app.data.QualityPreset
import com.velodl.app.data.VideoContainer
import com.velodl.app.ui.components.SectionTitle
import com.velodl.app.ui.components.SwitchSettingRow
import com.velodl.app.ui.components.formatBytes
import com.velodl.app.ui.components.formatDuration
import com.velodl.app.ui.state.HomeUiState
import com.velodl.app.ui.state.MainViewModel

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    viewModel: MainViewModel,
    onDownloadStarted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var showAdvanced by remember { mutableStateOf(false) }
    var showExtractedFormats by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. URL Input Card
        ElevatedCard(
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "تحميل من أكثر من 1000 موقع",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = state.urlInput,
                    onValueChange = viewModel::onUrlChange,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("الصق رابط YouTube أو TikTok أو Instagram أو X...") },
                    singleLine = true,
                    trailingIcon = {
                        Row {
                            if (state.urlInput.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onUrlChange("") }) {
                                    Icon(Icons.Rounded.Clear, contentDescription = "مسح")
                                }
                            } else {
                                IconButton(onClick = {
                                    clipboard.getText()?.text?.let { viewModel.onUrlChange(it) }
                                }) {
                                    Icon(Icons.Rounded.ContentPaste, contentDescription = "لصق")
                                }
                            }
                        }
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = viewModel::fetchPreview,
                        enabled = !state.isFetchingInfo && state.urlInput.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        if (state.isFetchingInfo) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("جاري الجلب...")
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("جلب الجودات")
                        }
                    }

                    Button(
                        onClick = {
                            if (viewModel.startDownload()) {
                                onDownloadStarted()
                            }
                        },
                        enabled = state.urlInput.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تحميل الآن")
                    }
                }

                if (!state.fetchError.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.fetchError,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        // 2. Media Preview Card
        AnimatedVisibility(visible = state.preview != null) {
            state.preview?.let { preview ->
                ElevatedCard(
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            AsyncImage(
                                model = preview.thumbnailUrl,
                                contentDescription = preview.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (preview.durationSeconds > 0L) {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.75f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = formatDuration(preview.durationSeconds),
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = preview.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (preview.uploader.isNotBlank()) {
                                Text(
                                    text = preview.uploader,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (preview.formats.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { showExtractedFormats = !showExtractedFormats }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "الصيغ المستخرجة (${preview.formats.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = if (showExtractedFormats) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }

                                AnimatedVisibility(visible = showExtractedFormats) {
                                    val filtered = preview.formats.filter {
                                        if (state.mediaType == MediaType.AUDIO) it.isAudioOnly else !it.isAudioOnly
                                    }.take(16)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(top = 6.dp)
                                    ) {
                                        filtered.forEach { fmt ->
                                            val selected = state.selectedFormatId == fmt.formatId
                                            FilterChip(
                                                selected = selected,
                                                onClick = {
                                                    viewModel.setSelectedFormatId(
                                                        if (selected) null else fmt.formatId
                                                    )
                                                },
                                                label = {
                                                    val sizeText = if (fmt.fileSizeBytes > 0) {
                                                        " • ${formatBytes(fmt.fileSizeBytes)}"
                                                    } else ""
                                                    Text("${fmt.resolution} (${fmt.ext})$sizeText")
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Format & Quality Selector Card
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionTitle("نوع الملف والصيغة")

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = state.mediaType == MediaType.VIDEO,
                        onClick = { viewModel.setMediaType(MediaType.VIDEO) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        icon = { Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    ) {
                        Text("فيديو")
                    }
                    SegmentedButton(
                        selected = state.mediaType == MediaType.AUDIO,
                        onClick = { viewModel.setMediaType(MediaType.AUDIO) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        icon = { Icon(Icons.Rounded.Audiotrack, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    ) {
                        Text("صوت فقط")
                    }
                }

                // Container chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.mediaType == MediaType.VIDEO) {
                        VideoContainer.entries.forEach { container ->
                            FilterChip(
                                selected = state.videoContainer == container,
                                onClick = { viewModel.setVideoContainer(container) },
                                label = { Text(container.label) }
                            )
                        }
                    } else {
                        AudioContainer.entries.forEach { container ->
                            FilterChip(
                                selected = state.audioContainer == container,
                                onClick = { viewModel.setAudioContainer(container) },
                                label = { Text(container.label) }
                            )
                        }
                    }
                }

                if (state.mediaType == MediaType.VIDEO) {
                    SectionTitle("دقة الفيديو")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        QualityPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = state.selectedFormatId == null && state.qualityPreset == preset,
                                onClick = { viewModel.setQualityPreset(preset) },
                                label = { Text(preset.label) }
                            )
                        }
                    }
                }
            }
        }

        // 4. Advanced Options Accordion
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "خيارات متقدمة (FFmpeg / SponsorBlock / أوامر)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Icon(
                        imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null
                    )
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(
                        modifier = Modifier.padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        HorizontalDivider(modifier = Modifier.padding(bottom = 6.dp))

                        SwitchSettingRow(
                            title = "تضمين البيانات الوصفية (Metadata)",
                            subtitle = "إضافة العنوان واسم القناة وتاريخ النشر عبر FFmpeg",
                            checked = state.embedMetadata,
                            onCheckedChange = viewModel::toggleEmbedMetadata
                        )
                        SwitchSettingRow(
                            title = "تضمين الصورة المصغرة (Thumbnail)",
                            subtitle = "حفظ غلاف الفيديو داخل ملف الفيديو أو الصوت",
                            checked = state.embedThumbnail,
                            onCheckedChange = viewModel::toggleEmbedThumbnail
                        )
                        SwitchSettingRow(
                            title = "تحميل الترجمات (Subtitles)",
                            subtitle = "تحميل وتضمين الترجمة العربية والإنجليزية إن توفرت",
                            checked = state.downloadSubtitles,
                            onCheckedChange = viewModel::toggleSubtitles
                        )
                        SwitchSettingRow(
                            title = "تفعيل SponsorBlock",
                            subtitle = "إزالة المقاطع الدعائية والإعلانات المدمجة تلقائياً",
                            checked = state.useSponsorBlock,
                            onCheckedChange = viewModel::toggleSponsorBlock
                        )
                        SwitchSettingRow(
                            title = "تحميل قائمة التشغيل كاملة",
                            subtitle = "تنزيل جميع الفيديوهات إذا كان الرابط لقائمة تشغيل",
                            checked = state.downloadPlaylist,
                            onCheckedChange = viewModel::togglePlaylist
                        )
                        SwitchSettingRow(
                            title = "تسريع التحميل بـ Aria2c",
                            subtitle = "تقسيم الاتصال لزيادة سرعة التحميل",
                            checked = state.useAria2c,
                            onCheckedChange = viewModel::toggleAria2c
                        )

                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = state.customArgs,
                            onValueChange = viewModel::setCustomArgs,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            label = { Text("أوامر yt-dlp إضافية (اختياري)") },
                            placeholder = { Text("مثال: --download-sections *00:10-01:30") },
                            singleLine = true
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}
