package com.velodl.app.ui.components

import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.velodl.app.VideoPlayerActivity
import com.velodl.app.data.AudioContainer
import com.velodl.app.data.QualityPreset
import com.velodl.app.data.StatusMediaItem
import com.velodl.app.data.VaultFileItem
import com.velodl.app.engine.AudioPlayerState
import com.velodl.app.ui.state.MainViewModel
import com.velodl.app.ui.state.PlaylistPickerState
import com.velodl.app.ui.theme.VeloGold
import com.velodl.app.ui.theme.VeloGoldOn
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistPickerSheet(
    state: PlaylistPickerState,
    viewModel: MainViewModel,
    onQueued: () -> Unit
) {
    if (!state.isOpen) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val selectedCount = state.entries.count { it.selected }

    ModalBottomSheet(
        onDismissRequest = viewModel::dismissPlaylistPicker,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(AppIcons.Playlist, contentDescription = null, tint = VeloGold)
                Text("منتقي قوائم التشغيل (Playlist Picker)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = state.urlInput,
                    onValueChange = viewModel::onPlaylistUrlChange,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    placeholder = { Text("الصق رابط قائمة تشغيل YouTube...") },
                    singleLine = true
                )
                Button(
                    onClick = { viewModel.loadPlaylistEntries() },
                    enabled = !state.isLoading && state.urlInput.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VeloGold, contentColor = VeloGoldOn)
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = VeloGoldOn)
                    } else {
                        Icon(Icons.Rounded.Search, contentDescription = "جلب")
                    }
                }
            }

            if (!state.error.isNullOrBlank()) {
                Text(state.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            if (state.isLoading && state.entries.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = VeloGold)
                    Spacer(Modifier.width(10.dp))
                    Text("جاري جلب قائمة الفيديوهات...", style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (state.entries.isNotEmpty()) {
                // Playlist title + count + Select All / Deselect All
                val allSelected = selectedCount == state.entries.size
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        if (state.playlistTitle.isNotBlank()) {
                            Text(
                                text = state.playlistTitle,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "${state.entries.size} فيديو • المحدد: $selectedCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = VeloGold
                        )
                    }
                    TextButton(onClick = { viewModel.selectAllPlaylistItems(!allSelected) }) {
                        Text(
                            text = if (allSelected) "إلغاء الكل" else "تحديد الكل",
                            color = VeloGold,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Video Quality Selector Chips
                val qualityOptions = listOf(
                    QualityPreset.LOW_360,
                    QualityPreset.SD_480,
                    QualityPreset.HD_720,
                    QualityPreset.FHD_1080
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "الجودة:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                    qualityOptions.forEach { preset ->
                        FilterChip(
                            selected = state.selectedQuality == preset,
                            onClick = { viewModel.setPlaylistQuality(preset) },
                            label = { Text(preset.shortLabel, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    FilterChip(
                        selected = state.selectedAudioBitrate == 128 && state.selectedAudioContainer == AudioContainer.MP3,
                        onClick = { viewModel.setPlaylistAudioOption(AudioContainer.MP3, 128) },
                        label = { Text("MP3 128K", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = state.selectedAudioBitrate == 320 && state.selectedAudioContainer == AudioContainer.MP3,
                        onClick = { viewModel.setPlaylistAudioOption(AudioContainer.MP3, 320) },
                        label = { Text("MP3 320K", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = state.downloadSubtitles,
                        onClick = viewModel::togglePlaylistSubtitles,
                        label = { Text("CC ترجمات", style = MaterialTheme.typography.labelSmall) }
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(state.entries) { idx, entry ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.6f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.togglePlaylistItem(idx) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = entry.selected,
                                    onCheckedChange = { viewModel.togglePlaylistItem(idx) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${idx + 1}. ${entry.title}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (entry.durationSeconds > 0L) {
                                        Text(
                                            text = formatDuration(entry.durationSeconds),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            viewModel.downloadSelectedPlaylist(audioOnly = false)
                            onQueued()
                        },
                        enabled = selectedCount > 0,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VeloGold, contentColor = VeloGoldOn)
                    ) {
                        Text("فيديو ${state.selectedQuality.shortLabel} ($selectedCount)", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = {
                            viewModel.downloadSelectedPlaylist(audioOnly = true)
                            onQueued()
                        },
                        enabled = selectedCount > 0,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        val audioLabel = state.selectedAudioBitrate?.let { "${state.selectedAudioContainer.label} ${it}K" } ?: state.selectedAudioContainer.label
                        Text("$audioLabel ($selectedCount)", maxLines = 1)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsAppStatusSheet(
    isOpen: Boolean,
    statuses: List<StatusMediaItem>,
    onDismiss: () -> Unit,
    onPickStatusesFolder: () -> Unit,
    onRefresh: () -> Unit,
    onSave: (StatusMediaItem) -> Unit
) {
    if (!isOpen) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(Unit) { onRefresh() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("حافظ حالات واتساب", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "تحديث")
                }
            }

            OutlinedButton(
                onClick = onPickStatusesFolder,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(AppIcons.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("منح الوصول لمجلد WhatsApp/.Statuses")
            }

            if (statuses.isEmpty()) {
                Text(
                    text = "لم يتم العثور على حالات حالياً. على أندرويد 11+ اضغط الزر أعلاه واختر مجلد:\nAndroid/media/com.whatsapp/WhatsApp/Media/.Statuses",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(statuses, key = { it.uriString }) { item ->
                        Box(
                            modifier = Modifier
                                .height(126.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.background)
                        ) {
                            AsyncImage(
                                model = Uri.parse(item.uriString),
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (item.isVideo) {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                ) {
                                    Text(
                                        text = "فيديو",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Surface(
                                onClick = { onSave(item) },
                                color = VeloGold,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                            ) {
                                Text(
                                    text = "حفظ",
                                    color = VeloGoldOn,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateVaultSheet(
    isOpen: Boolean,
    hasPinConfigured: Boolean,
    isUnlocked: Boolean,
    vaultFiles: List<VaultFileItem>,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    if (!isOpen) return
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pinInput by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(AppIcons.Lock, contentDescription = null, tint = VeloGold)
                    Text("الخزنة الخاصة (Private Vault)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                if (isUnlocked) {
                    OutlinedButton(
                        onClick = viewModel::lockVault,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("قفل الآن", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            if (!isUnlocked) {
                Text(
                    text = if (hasPinConfigured) "أدخل رمز PIN لفتح ملفاتك الخاصة المخفية عن المعرض:"
                    else "أنشئ رمز PIN (4 أرقام أو أكثر) لقفل الخزنة الخاصة:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    placeholder = { Text("****") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                Button(
                    onClick = {
                        if (viewModel.verifyOrSetVaultPin(pinInput)) {
                            pinInput = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VeloGold, contentColor = VeloGoldOn)
                ) {
                    Text(if (hasPinConfigured) "فتح الخزنة" else "تعيين الرمز وفتح الخزنة", fontWeight = FontWeight.Bold)
                }
            } else if (vaultFiles.isEmpty()) {
                Text(
                    text = "الخزنة فارغة حالياً. من تبويب «تشغيل» اضغط أيقونة القفل 🔒 بجانب أي ملف لنقله وإخفائه هنا.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(vaultFiles) { _, item ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (item.isAudio) AppIcons.Music else AppIcons.Video,
                                    contentDescription = null,
                                    tint = VeloGold
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(formatBytes(item.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = {
                                    if (item.isAudio) {
                                        viewModel.playInMiniPlayer(null, item.path, item.name)
                                    } else {
                                        VideoPlayerActivity.launch(context, null, item.path, item.name)
                                    }
                                }) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "تشغيل", tint = VeloGold)
                                }
                                IconButton(onClick = { viewModel.restoreVaultFile(item) }) {
                                    Icon(AppIcons.Download, contentDescription = "استعادة")
                                }
                                IconButton(onClick = { viewModel.deleteVaultFile(item) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "حذف")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun openVaultVideo(context: android.content.Context, item: VaultFileItem) {
    runCatching {
        val file = File(item.path)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "video/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "تشغيل الملف الخاص"))
    }.onFailure {
        Toast.makeText(context, "لا يوجد مشغل مناسب", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun MiniAudioPlayerBar(
    state: AudioPlayerState,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!state.isVisible) return

    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, VeloGold.copy(alpha = 0.45f)),
        shadowElevation = 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(AppIcons.Music, contentDescription = null, tint = VeloGold, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${formatDuration(state.positionMs / 1000)} / ${formatDuration(state.durationMs / 1000)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = VeloGold
                    )
                }
                IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = if (state.isPlaying) AppIcons.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "تشغيل/إيقاف",
                        tint = VeloGold
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق", modifier = Modifier.size(18.dp))
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                color = VeloGold,
                trackColor = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
            )
        }
    }
}
