package com.velodl.app.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.velodl.app.VideoPlayerActivity
import com.velodl.app.data.DownloadStatus
import com.velodl.app.data.DownloadTask
import com.velodl.app.data.MediaType
import com.velodl.app.engine.LocalLibrary
import com.velodl.app.engine.LocalMediaItem
import com.velodl.app.ui.components.AppIcons
import com.velodl.app.ui.components.formatBytes
import com.velodl.app.ui.components.formatEta
import com.velodl.app.ui.state.MainViewModel
import com.velodl.app.ui.theme.VeloGold
import java.io.File

private enum class FilesFilter(val label: String) {
    ALL("الكل"),
    ACTIVE("جاري التحميل"),
    VIDEO("فيديو"),
    AUDIO("صوت")
}

@Composable
fun DownloadsScreen(
    tasks: List<DownloadTask>,
    viewModel: MainViewModel,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var selectedFilter by remember { mutableStateOf(FilesFilter.ALL) }
    var inspectedErrorTask by remember { mutableStateOf<DownloadTask?>(null) }

    val localLibrary by viewModel.localLibrary.collectAsState()
    val missingTaskIds by viewModel.missingTaskIds.collectAsState()
    val isScanningLibrary by viewModel.isScanningLibrary.collectAsState()

    fun playLocalItem(item: LocalMediaItem) {
        if (item.isAudio) {
            viewModel.playInMiniPlayer(item.uriString, null, item.name)
        } else {
            VideoPlayerActivity.launch(context, item.uriString, null, item.name)
        }
    }

    // «الدخول إلى الملفات»: pick any video/audio file on the phone and play it.
    val pickFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val item = LocalLibrary.describePickedFile(context, uri)
            if (item != null) {
                playLocalItem(item)
            } else {
                Toast.makeText(context, "تعذر قراءة هذا الملف", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Pick a folder once; the permission is kept, so its clips stay in the library.
    val pickFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.setLibraryTreeUri(uri.toString())
        }
    }

    LaunchedEffect(tasks.size) {
        viewModel.refreshLocalLibrary()
    }

    val filteredTasks = remember(tasks, selectedFilter) {
        when (selectedFilter) {
            FilesFilter.ALL -> tasks
            FilesFilter.ACTIVE -> tasks.filter {
                it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.WAITING_WIFI ||
                    it.status == DownloadStatus.FETCHING ||
                    it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.MERGING
            }
            FilesFilter.VIDEO -> tasks.filter { it.mediaType == MediaType.VIDEO }
            FilesFilter.AUDIO -> tasks.filter { it.mediaType == MediaType.AUDIO }
        }
    }

    val hasFinished = tasks.any {
        it.status == DownloadStatus.COMPLETED ||
            it.status == DownloadStatus.FAILED ||
            it.status == DownloadStatus.CANCELED
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Minimalist Snaptube Header with clear Back arrow
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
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
                    text = "التحميلات",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            if (hasFinished) {
                TextButton(onClick = viewModel::clearFinishedTasks) {
                    Text("مسح المكتمل", color = VeloGold)
                }
            }
        }

        // Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilesFilter.entries.forEach { filter ->
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { selectedFilter = filter },
                    label = { Text(filter.label) }
                )
            }
        }

        // Local files access: play from the phone / link a folder
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AssistChip(
                onClick = { pickFileLauncher.launch(arrayOf("video/*", "audio/*")) },
                label = { Text("الدخول إلى الملفات") },
                leadingIcon = {
                    Icon(AppIcons.Folder, contentDescription = null, modifier = Modifier.size(16.dp), tint = VeloGold)
                }
            )
            AssistChip(
                onClick = { pickFolderLauncher.launch(null) },
                label = { Text("اختيار مجلد") },
                leadingIcon = {
                    Icon(AppIcons.VideoLibrary, contentDescription = null, modifier = Modifier.size(16.dp), tint = VeloGold)
                }
            )
            IconButton(onClick = { viewModel.refreshLocalLibrary() }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "تحديث المكتبة", tint = VeloGold)
            }
            if (isScanningLibrary) {
                Text(
                    text = "كنقرا المقاطع من الهاتف…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (filteredTasks.isEmpty() && localLibrary.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(32.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.VideoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(62.dp)
                    )
                    Text(
                        text = "لا توجد ملفات محمّلة بعد",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "حمّل من YouTube المدمج، أو اضغط «الدخول إلى الملفات» لتشغيل مقطع من هاتفك مباشرة",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredTasks, key = { it.id }) { task ->
                    DownloadTaskCard(
                        task = task,
                        onCancel = { viewModel.cancelDownload(task.id) },
                        onRetry = { viewModel.retryDownload(task) },
                        onDelete = { viewModel.deleteTask(task.id, deleteFile = false) },
                        onMoveToVault = { viewModel.moveTaskToVault(task) },
                        onOpen = {
                            if (task.mediaType == MediaType.AUDIO) {
                                viewModel.playInMiniPlayer(task.outputUri, task.outputPath, task.title)
                            } else {
                                VideoPlayerActivity.launch(context, task.outputUri, task.outputPath, task.title)
                            }
                        },
                        onShare = { shareMediaFile(context, task) },
                        onInspectError = { inspectedErrorTask = task },
                        isMissing = task.id in missingTaskIds
                    )
                }

                if (localLibrary.isNotEmpty()) {
                    item(key = "local-library-header") {
                        Column(modifier = Modifier.padding(top = 10.dp)) {
                            Text(
                                text = "مقاطع من الهاتف",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "من مكان التحميل Downloads/VeloDL والمجلد المختار — كتقرا مباشرة من الهاتف",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(localLibrary, key = { "local-" + it.uriString }) { item ->
                        LocalMediaCard(item = item, onPlay = { playLocalItem(item) })
                    }
                }
            }
        }
    }

    inspectedErrorTask?.let { failedTask ->
        val fullLog = failedTask.fullErrorLog ?: failedTask.errorMessage ?: "لا توجد تفاصيل إضافية"
        AlertDialog(
            onDismissRequest = { inspectedErrorTask = null },
            title = { Text("تفاصيل سجل الخطأ") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = fullLog,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    clipboard.setText(AnnotatedString(fullLog))
                    Toast.makeText(context, "تم نسخ سجل الخطأ", Toast.LENGTH_SHORT).show()
                    inspectedErrorTask = null
                }) {
                    Text("نسخ الخطأ")
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedErrorTask = null }) {
                    Text("إغلاق")
                }
            }
        )
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTask,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    onMoveToVault: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onInspectError: () -> Unit,
    isMissing: Boolean = false
) {
    val isActive = task.status == DownloadStatus.QUEUED ||
        task.status == DownloadStatus.FETCHING ||
        task.status == DownloadStatus.DOWNLOADING ||
        task.status == DownloadStatus.MERGING

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 82.dp, height = 54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.Center
                ) {
                    if (!task.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = task.thumbnailUrl,
                            contentDescription = task.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = when (task.status) {
                                DownloadStatus.COMPLETED -> if (task.mediaType == MediaType.AUDIO) AppIcons.Music else Icons.Rounded.CheckCircle
                                DownloadStatus.FAILED -> Icons.Rounded.Warning
                                else -> if (task.mediaType == MediaType.AUDIO) AppIcons.Music else AppIcons.Video
                            },
                            contentDescription = null,
                            tint = VeloGold
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = task.formatLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (task.fileSizeBytes > 0L) {
                            Text(
                                text = formatBytes(task.fileSizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (isActive) {
                if (task.status == DownloadStatus.MERGING || task.status == DownloadStatus.QUEUED) {
                    LinearProgressIndicator(
                        color = VeloGold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { task.progress.coerceIn(0f, 1f) },
                        color = VeloGold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val pct = (task.progress * 100).toInt().coerceIn(0, 100)
                        val eta = formatEta(task.etaSeconds)
                        Text(
                            text = if (eta.isNotBlank()) "$pct% • $eta" else "$pct%",
                            style = MaterialTheme.typography.labelMedium,
                            color = VeloGold,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = task.statusLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalIconButton(onClick = onCancel) {
                        Icon(Icons.Rounded.Close, contentDescription = "إلغاء")
                    }
                }
            } else {
                if (task.status == DownloadStatus.WAITING_WIFI) {
                    Surface(
                        color = VeloGold.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "متوقف مؤقتاً لحماية باقة الهاتف — سيُستأنف تلقائياً عند الاتصال بشبكة Wi-Fi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VeloGold,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else if (isMissing && task.status == DownloadStatus.COMPLETED) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "الملف غير موجود في الهاتف — غالباً تحذف أو تنقل من Downloads/VeloDL. تقدر تعاود تحميلو أو تحذف هاد الإدخال.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else if (task.status == DownloadStatus.FAILED && !task.errorMessage.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = task.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (task.status) {
                            DownloadStatus.COMPLETED -> if (isMissing) "الملف غير موجود" else "مكتمل"
                            DownloadStatus.WAITING_WIFI -> "بانتظار Wi-Fi"
                            DownloadStatus.FAILED -> "فشل"
                            DownloadStatus.CANCELED -> "ملغي"
                            else -> ""
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = when (task.status) {
                            DownloadStatus.COMPLETED -> if (isMissing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
                            DownloadStatus.WAITING_WIFI -> VeloGold
                            DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isMissing && task.status == DownloadStatus.COMPLETED) {
                            AssistChip(
                                onClick = onRetry,
                                label = { Text("إعادة التحميل") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = VeloGold)
                                }
                            )
                        } else if (task.status == DownloadStatus.COMPLETED &&
                            (!task.outputUri.isNullOrBlank() || !task.outputPath.isNullOrBlank())
                        ) {
                            AssistChip(
                                onClick = onOpen,
                                label = { Text("تشغيل") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp), tint = VeloGold)
                                }
                            )
                            IconButton(onClick = onMoveToVault) {
                                Icon(AppIcons.Lock, contentDescription = "نقل للخزنة", modifier = Modifier.size(19.dp))
                            }
                            IconButton(onClick = onShare) {
                                Icon(Icons.Rounded.Share, contentDescription = "مشاركة", modifier = Modifier.size(19.dp))
                            }
                        } else {
                            if (task.status == DownloadStatus.FAILED) {
                                AssistChip(
                                    onClick = onInspectError,
                                    label = { Text("السجل") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                )
                            }
                            IconButton(onClick = onRetry) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "إعادة المحاولة")
                            }
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Rounded.Delete, contentDescription = "حذف", modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalMediaCard(item: LocalMediaItem, onPlay: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 82.dp, height = 54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (item.isAudio) AppIcons.Music else AppIcons.Video,
                    contentDescription = null,
                    tint = VeloGold
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOf(
                        if (item.sizeBytes > 0L) formatBytes(item.sizeBytes) else "",
                        item.folderLabel
                    ).filter { it.isNotBlank() }.joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AssistChip(
                onClick = onPlay,
                label = { Text("تشغيل") },
                leadingIcon = {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp), tint = VeloGold)
                }
            )
        }
    }
}

private fun resolveTaskUriAndMime(context: Context, task: DownloadTask): Pair<Uri, String>? {
    if (!task.outputUri.isNullOrBlank()) {
        val uri = Uri.parse(task.outputUri)
        val mime = task.mimeType ?: context.contentResolver.getType(uri) ?: "*/*"
        return uri to mime
    }
    if (!task.outputPath.isNullOrBlank()) {
        val file = File(task.outputPath)
        if (file.exists()) {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = task.mimeType
                ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
                ?: "*/*"
            return uri to mime
        }
    }
    return null
}

private fun openMediaFile(context: Context, task: DownloadTask) {
    val pair = runCatching { resolveTaskUriAndMime(context, task) }.getOrNull()
    if (pair == null) {
        Toast.makeText(context, "الملف غير موجود في Downloads/VeloDL", Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(pair.first, pair.second)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "فتح الملف باستخدام"))
    }.onFailure {
        Toast.makeText(context, "لا يوجد مشغل مناسب لفتح هذا الملف", Toast.LENGTH_SHORT).show()
    }
}

private fun shareMediaFile(context: Context, task: DownloadTask) {
    val pair = runCatching { resolveTaskUriAndMime(context, task) }.getOrNull()
    if (pair == null) {
        Toast.makeText(context, "الملف غير موجود", Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = pair.second
            putExtra(Intent.EXTRA_STREAM, pair.first)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "مشاركة الملف"))
    }
}
