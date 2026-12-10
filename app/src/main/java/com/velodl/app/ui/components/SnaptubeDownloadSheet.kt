package com.velodl.app.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.velodl.app.data.AudioContainer
import com.velodl.app.data.QualityPreset
import com.velodl.app.data.VideoContainer
import com.velodl.app.ui.state.DownloadSheetState
import com.velodl.app.ui.state.MainViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SnaptubeDownloadSheet(
    state: DownloadSheetState,
    viewModel: MainViewModel,
    onDownloadQueued: () -> Unit
) {
    if (!state.isOpen) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showAdvanced by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = viewModel::dismissDownloadSheet,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Header with Video Preview
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 112.dp, height = 68.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    val thumb = state.preview?.thumbnailUrl
                    if (!thumb.isNullOrBlank()) {
                        AsyncImage(
                            model = thumb,
                            contentDescription = state.preview.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (state.preview.durationSeconds > 0L) {
                            Surface(
                                color = Color.Black.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp)
                            ) {
                                Text(
                                    text = formatDuration(state.preview.durationSeconds),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    } else if (state.isFetching) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = AppIcons.Video,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = state.preview?.title ?: if (state.isFetching) "جاري تحليل الرابط..." else state.url,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val sub = state.preview?.uploader?.takeIf { it.isNotBlank() }
                        ?: if (state.isFetching) "يمكنك اختيار الجودة فوراً دون انتظار" else state.url
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!state.fetchError.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "تنبيه التحليل: ${state.fetchError}",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            HorizontalDivider()

            // 2. Music / Audio Section (Snaptube Style)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Music,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "الموسيقى / الصوت",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            val audioEstSize = state.preview?.estimateAudioSizeBytes() ?: 0L
            val audioOptions = listOf(
                Triple("MP3 128K", "حجم صغير", Pair(AudioContainer.MP3, 128)),
                Triple("MP3 320K", "أعلى جودة", Pair(AudioContainer.MP3, 320)),
                Triple("M4A", "سريع ومتوافق", Pair(AudioContainer.M4A, null)),
                Triple("OPUS", "نقاء عالي", Pair(AudioContainer.OPUS, null))
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                audioOptions.chunked(2).forEach { pairRow ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pairRow.forEach { (title, sub, pair) ->
                            QualityOptionTile(
                                title = title,
                                subtitle = if (audioEstSize > 0L) "$sub • ~${formatBytes(audioEstSize)}" else sub,
                                badgeColor = MaterialTheme.colorScheme.tertiaryContainer,
                                badgeContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                onClick = {
                                    viewModel.startQuickAudioDownload(pair.first, pair.second)
                                    onDownloadQueued()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 3. Video Section (Snaptube Style)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Video,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "الفيديو",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VideoContainer.entries.forEach { c ->
                        FilterChip(
                            selected = state.videoContainer == c,
                            onClick = { viewModel.setSheetVideoContainer(c) },
                            label = { Text(c.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            val videoPresets = listOf(
                QualityPreset.LOW_360,
                QualityPreset.SD_480,
                QualityPreset.HD_720,
                QualityPreset.FHD_1080,
                QualityPreset.QHD_2K,
                QualityPreset.UHD_4K
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                videoPresets.chunked(2).forEach { pairRow ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pairRow.forEach { preset ->
                            val estBytes = state.preview?.estimateVideoSizeBytes(preset.maxHeight) ?: 0L
                            val subtitle = when {
                                estBytes > 0L -> "~${formatBytes(estBytes)} • ${state.videoContainer.label}"
                                else -> state.videoContainer.label
                            }
                            QualityOptionTile(
                                title = preset.label,
                                subtitle = subtitle,
                                badgeColor = MaterialTheme.colorScheme.primaryContainer,
                                badgeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                onClick = {
                                    viewModel.startQuickVideoDownload(preset)
                                    onDownloadQueued()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 4. Advanced Options Accordion
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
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
                                imageVector = AppIcons.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "خيارات متقدمة (الترجمات / SponsorBlock / قوائم التشغيل)",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        Icon(
                            imageVector = if (showAdvanced) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null
                        )
                    }

                    AnimatedVisibility(visible = showAdvanced) {
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            SwitchSettingRow(
                                title = "تضمين البيانات الوصفية (Metadata)",
                                checked = state.embedMetadata,
                                onCheckedChange = viewModel::toggleSheetEmbedMetadata
                            )
                            SwitchSettingRow(
                                title = "تضمين الغلاف (Thumbnail)",
                                checked = state.embedThumbnail,
                                onCheckedChange = viewModel::toggleSheetEmbedThumbnail
                            )
                            SwitchSettingRow(
                                title = "تحميل الترجمات (عربي/إنجليزي)",
                                checked = state.downloadSubtitles,
                                onCheckedChange = viewModel::toggleSheetSubtitles
                            )
                            SwitchSettingRow(
                                title = "تخطي الإعلانات (SponsorBlock)",
                                checked = state.useSponsorBlock,
                                onCheckedChange = viewModel::toggleSheetSponsorBlock
                            )
                            SwitchSettingRow(
                                title = "تحميل قائمة التشغيل كاملة",
                                checked = state.downloadPlaylist,
                                onCheckedChange = viewModel::toggleSheetPlaylist
                            )
                            Spacer(Modifier.height(4.dp))
                            OutlinedTextField(
                                value = state.customArgs,
                                onValueChange = viewModel::setSheetCustomArgs,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                label = { Text("أوامر yt-dlp إضافية") },
                                placeholder = { Text("--download-sections *00:00-01:00") },
                                singleLine = true
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QualityOptionTile(
    title: String,
    subtitle: String,
    badgeColor: Color,
    badgeContentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(badgeColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.Download,
                    contentDescription = null,
                    tint = badgeContentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
