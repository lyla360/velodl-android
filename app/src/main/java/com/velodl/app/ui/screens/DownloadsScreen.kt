package com.velodl.app.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import com.velodl.app.ui.components.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.velodl.app.VideoPlayerActivity
import com.velodl.app.ai.AiMediaMeta
import com.velodl.app.ai.SrtProcessor
import com.velodl.app.data.DownloadStatus
import com.velodl.app.data.DownloadTask
import com.velodl.app.data.MediaType
import com.velodl.app.engine.LocalLibrary
import com.velodl.app.engine.LocalMediaItem
import com.velodl.app.player.PlayerQueueItem
import com.velodl.app.ui.components.AppIcons
import com.velodl.app.ui.components.formatBytes
import com.velodl.app.ui.components.formatEta
import com.velodl.app.ui.state.MainViewModel
import com.velodl.app.ui.theme.VeloGold
import com.velodl.app.ui.theme.VeloGoldOn
import java.io.File

private enum class ScreenSection(val label: String) {
    LIBRARY("المكتبة"),
    DOWNLOADS("التحميلات")
}

private enum class FilesFilter(val label: String) {
    ALL("الكل"),
    ACTIVE("جاري التحميل"),
    VIDEO("فيديو"),
    AUDIO("صوت")
}

private enum class LibraryViewMode(val label: String) { GRID("شبكة كبيرة"), LIST("قائمة صغيرة") }
private enum class LibrarySort(val label: String) {
    NEWEST("الأحدث"), NAME("الاسم"), SIZE("الحجم")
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
    val libraryPrefs = remember {
        context.getSharedPreferences("velodl_library_prefs", Context.MODE_PRIVATE)
    }
    var libraryViewMode by remember {
        mutableStateOf(
            runCatching {
                LibraryViewMode.valueOf(libraryPrefs.getString("view_mode", "GRID") ?: "GRID")
            }.getOrDefault(LibraryViewMode.GRID)
        )
    }
    var librarySort by remember { mutableStateOf(LibrarySort.NEWEST) }
    var libraryQuery by remember { mutableStateOf("") }
    var showSearchBar by remember { mutableStateOf(false) }
    var groupByFolder by remember { mutableStateOf(false) }
    var menuItem by remember { mutableStateOf<LocalMediaItem?>(null) }
    var renameTarget by remember { mutableStateOf<LocalMediaItem?>(null) }
    var moveTarget by remember { mutableStateOf<LocalMediaItem?>(null) }
    var deleteTarget by remember { mutableStateOf<LocalMediaItem?>(null) }
    var showChannelsDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val localLibrary by viewModel.localLibrary.collectAsState()
    val missingTaskIds by viewModel.missingTaskIds.collectAsState()
    val isScanningLibrary by viewModel.isScanningLibrary.collectAsState()
    val aiMetadata by viewModel.aiMetadata.collectAsState()
    val isAiBusy by viewModel.isAiBusy.collectAsState()
    val organizeProposals by viewModel.organizeProposals.collectAsState()
    val isOrganizing by viewModel.isOrganizingLibrary.collectAsState()
    val undoHistory by viewModel.undoHistory.collectAsState()
    val subscribedChannels by viewModel.subscribedChannels.collectAsState()
    val newEpisodes by viewModel.newEpisodes.collectAsState()
    val isCheckingChannels by viewModel.isCheckingChannels.collectAsState()
    val unreadEpisodesCount = remember(newEpisodes) { newEpisodes.count { !it.isRead } }
    val playerPrefs = remember { context.getSharedPreferences("velodl_player_prefs", Context.MODE_PRIVATE) }

    val activeDownloadCount = remember(tasks) {
        tasks.count {
            it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.WAITING_WIFI ||
                it.status == DownloadStatus.FETCHING ||
                it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.MERGING
        }
    }
    var activeSection by remember {
        mutableStateOf(if (activeDownloadCount > 0) ScreenSection.DOWNLOADS else ScreenSection.LIBRARY)
    }

    fun playLocalItem(item: LocalMediaItem, queueSource: List<LocalMediaItem> = emptyList()) {
        val displayTitle = aiMetadata[item.uriString]?.arabicTitle?.takeIf { it.isNotBlank() } ?: item.name
        if (item.isAudio) {
            viewModel.playInMiniPlayer(item.uriString, null, displayTitle)
        } else {
            val videoQueue = queueSource.filter { !it.isAudio }
            val startIdx = videoQueue.indexOfFirst { it.uriString == item.uriString }
            if (videoQueue.size > 1 && startIdx >= 0) {
                val qItems = videoQueue.map {
                    PlayerQueueItem(
                        uriString = it.uriString,
                        filePath = null,
                        title = aiMetadata[it.uriString]?.arabicTitle?.takeIf { t -> t.isNotBlank() } ?: it.name
                    )
                }
                VideoPlayerActivity.launchQueue(context, qItems, startIdx)
            } else {
                VideoPlayerActivity.launch(context, item.uriString, null, displayTitle)
            }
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
                viewModel.showMessage("تعذر قراءة هذا الملف")
            }
        }
    }

    // Pick a folder once; request BOTH read & write persistable permissions so rename/move/delete work!
    val pickFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.onFailure {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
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
                    it.status == DownloadStatus.MERGING ||
                    it.status == DownloadStatus.PAUSED
            }
            FilesFilter.VIDEO -> tasks.filter { it.mediaType == MediaType.VIDEO }
            FilesFilter.AUDIO -> tasks.filter { it.mediaType == MediaType.AUDIO }
        }
    }

    val visibleLibrary = remember(localLibrary, selectedFilter, librarySort, libraryQuery, aiMetadata) {
        val byType = when (selectedFilter) {
            FilesFilter.VIDEO -> localLibrary.filter { !it.isAudio }
            FilesFilter.AUDIO -> localLibrary.filter { it.isAudio }
            FilesFilter.ACTIVE -> emptyList()
            FilesFilter.ALL -> localLibrary
        }
        val byQuery = if (libraryQuery.isBlank()) byType else byType.filter {
            val arTitle = aiMetadata[it.uriString]?.arabicTitle.orEmpty()
            it.name.contains(libraryQuery.trim(), ignoreCase = true) ||
                arTitle.contains(libraryQuery.trim(), ignoreCase = true) ||
                it.folderLabel.contains(libraryQuery.trim(), ignoreCase = true)
        }
        when (librarySort) {
            LibrarySort.NEWEST -> byQuery.sortedByDescending { it.modifiedAt }
            LibrarySort.NAME -> byQuery.sortedBy {
                val t = aiMetadata[it.uriString]?.arabicTitle?.takeIf { s -> s.isNotBlank() } ?: it.name
                SrtProcessor.naturalSortKey(SrtProcessor.normalizeSeasonLabels(t))
            }
            LibrarySort.SIZE -> byQuery.sortedByDescending { it.sizeBytes }
        }
    }
    val groupedLibrary = remember(visibleLibrary) {
        visibleLibrary.groupBy { item ->
            item.folderLabel.substringAfterLast('/').ifBlank { "مقاطع من الهاتف" }
        }
    }

    val hasFinished = tasks.any {
        it.status == DownloadStatus.COMPLETED ||
            it.status == DownloadStatus.FAILED ||
            it.status == DownloadStatus.CANCELED
    }

    val hasActiveDownloads = tasks.any {
        it.status == DownloadStatus.QUEUED ||
            it.status == DownloadStatus.WAITING_WIFI ||
            it.status == DownloadStatus.FETCHING ||
            it.status == DownloadStatus.DOWNLOADING ||
            it.status == DownloadStatus.MERGING
    }
    val hasPausedDownloads = tasks.any { it.status == DownloadStatus.PAUSED }
    val haptic = LocalHapticFeedback.current

    Column(modifier = modifier.fillMaxSize()) {
        // Ultra-compact top bar: title + count on right, quick icons on left (saves ~45% vertical space!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "العودة",
                        tint = VeloGold
                    )
                }
                Column {
                    Text(
                        text = if (activeSection == ScreenSection.LIBRARY) "المكتبة" else "التحميلات",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    val totalBytes = localLibrary.sumOf { it.sizeBytes }
                    val subtitle = if (activeSection == ScreenSection.LIBRARY) {
                        if (localLibrary.isEmpty()) "فارغة"
                        else "\u2066${localLibrary.size}\u2069 مقطع" +
                            if (totalBytes > 0L) " • \u2066${formatBytes(totalBytes)}\u2069" else ""
                    } else {
                        if (activeDownloadCount > 0) "$activeDownloadCount قيد التحميل الآن"
                        else "${tasks.size} مهمة في السجل"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (activeSection == ScreenSection.LIBRARY) {
                    IconButton(onClick = { showSearchBar = !showSearchBar; if (!showSearchBar) libraryQuery = "" }) {
                        Icon(
                            imageVector = if (showSearchBar) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "بحث",
                            tint = if (showSearchBar || libraryQuery.isNotEmpty()) VeloGold else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { pickFileLauncher.launch(arrayOf("video/*", "audio/*")) }) {
                        Icon(
                            imageVector = AppIcons.Folder,
                            contentDescription = "فتح ملف من الهاتف",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { pickFolderLauncher.launch(null) }) {
                        Icon(
                            imageVector = AppIcons.VideoLibrary,
                            contentDescription = "ربط مجلد",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { viewModel.refreshLocalLibrary() }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "تحديث",
                            tint = VeloGold
                        )
                    }
                } else if (hasFinished) {
                    TextButton(onClick = viewModel::clearFinishedTasks) {
                        Text("مسح المكتمل", color = VeloGold)
                    }
                }
            }
        }

        // Clean Segmented Switcher: Library | Downloads (with live count)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ScreenSection.entries.forEach { section ->
                    val selected = activeSection == section
                    val label = when (section) {
                        ScreenSection.LIBRARY -> "المكتبة (${localLibrary.size})"
                        ScreenSection.DOWNLOADS -> if (activeDownloadCount > 0) {
                            "التحميلات ($activeDownloadCount نشط)"
                        } else {
                            "التحميلات (${tasks.size})"
                        }
                    }
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeSection = section
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) VeloGold else Color.Transparent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) VeloGoldOn else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Pause-all / resume-all controls (only when relevant in Downloads tab)
        if (activeSection == ScreenSection.DOWNLOADS && (hasActiveDownloads || hasPausedDownloads)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hasActiveDownloads) {
                    AssistChip(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.pauseAllDownloads()
                        },
                        label = { Text("إيقاف الكل مؤقتاً") },
                        leadingIcon = {
                            Icon(AppIcons.Pause, contentDescription = null, modifier = Modifier.size(16.dp), tint = VeloGold)
                        }
                    )
                }
                if (hasPausedDownloads) {
                    AssistChip(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.resumeAllDownloads()
                        },
                        label = { Text("استئناف الكل") },
                        leadingIcon = {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp), tint = VeloGold)
                        }
                    )
                }
            }
        }

        // Collapsible Search Bar (only opens when tapped!)
        if (activeSection == ScreenSection.LIBRARY && (showSearchBar || libraryQuery.isNotEmpty())) {
            OutlinedTextField(
                value = libraryQuery,
                onValueChange = { libraryQuery = it },
                placeholder = { Text("ابحث بالاسم أو القناة…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = VeloGold) },
                trailingIcon = if (libraryQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { libraryQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "مسح")
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        // Single sleek control bar: type filter + sort cycle + view toggle + AI translate (ALL fit cleanly!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilesFilter.entries.filter {
                !(activeSection == ScreenSection.LIBRARY && it == FilesFilter.ACTIVE)
            }.forEach { filter ->
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { selectedFilter = filter },
                    label = { Text(filter.label, style = MaterialTheme.typography.labelMedium) }
                )
            }
            if (activeSection == ScreenSection.LIBRARY && localLibrary.isNotEmpty()) {
                AssistChip(
                    onClick = {
                        val next = LibrarySort.entries[(librarySort.ordinal + 1) % LibrarySort.entries.size]
                        librarySort = next
                    },
                    label = { Text("⇅ ${librarySort.label}", style = MaterialTheme.typography.labelMedium) }
                )
                AssistChip(
                    onClick = {
                        val next = if (libraryViewMode == LibraryViewMode.GRID) LibraryViewMode.LIST else LibraryViewMode.GRID
                        libraryViewMode = next
                        libraryPrefs.edit().putString("view_mode", next.name).apply()
                    },
                    label = { Text(if (libraryViewMode == LibraryViewMode.GRID) "قائمة" else "شبكة", style = MaterialTheme.typography.labelMedium) }
                )
                AssistChip(
                    onClick = { groupByFolder = !groupByFolder },
                    label = { Text(if (groupByFolder) "مجمّع ✓" else "مجلدات", style = MaterialTheme.typography.labelMedium) }
                )
                AssistChip(
                    onClick = { viewModel.requestLibraryOrganizationPreview() },
                    enabled = !isOrganizing && visibleLibrary.isNotEmpty(),
                    label = { Text(if (isOrganizing) "يرتّب…" else "✨ ترتيب", style = MaterialTheme.typography.labelMedium, color = VeloGold) }
                )
                AssistChip(
                    onClick = {
                        viewModel.translateBatchTitlesWithAi(
                            visibleLibrary.map { it.uriString to it.name },
                            onlyForeign = true
                        )
                    },
                    enabled = !isAiBusy && visibleLibrary.isNotEmpty(),
                    label = { Text(if (isAiBusy) "جاري…" else "✨ ترجمة الأجنبية", style = MaterialTheme.typography.labelMedium, color = VeloGold) }
                )
                AssistChip(
                    onClick = {
                        showChannelsDialog = true
                        viewModel.markAllEpisodesRead()
                    },
                    label = {
                        Text(
                            if (unreadEpisodesCount > 0) "🔔 الجديد ($unreadEpisodesCount)" else "🔔 القنوات",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (unreadEpisodesCount > 0) VeloGold else MaterialTheme.colorScheme.onSurface
                        )
                    }
                )
                if (undoHistory.isNotEmpty()) {
                    AssistChip(
                        onClick = { viewModel.undoLastRenameBatch() },
                        label = { Text("↩️ تراجع", style = MaterialTheme.typography.labelMedium, color = VeloGold) }
                    )
                }
            }
        }

        if (activeSection == ScreenSection.LIBRARY && isScanningLibrary) {
            LinearProgressIndicator(
                color = VeloGold,
                trackColor = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }

        val showEmpty = (activeSection == ScreenSection.DOWNLOADS && filteredTasks.isEmpty()) ||
            (activeSection == ScreenSection.LIBRARY && localLibrary.isEmpty())
        if (showEmpty) {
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
                        text = if (activeSection == ScreenSection.DOWNLOADS) "لا توجد تحميلات في هذه القائمة" else "لا توجد ملفات في المكتبة بعد",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "حمّل من YouTube المدمج، أو اضغط «الدخول إلى الملفات» لتشغيل مقطع من هاتفك مباشرة",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { pickFileLauncher.launch(arrayOf("video/*", "audio/*")) }) {
                            Text("الدخول إلى الملفات")
                        }
                        AssistChip(
                            onClick = { pickFolderLauncher.launch(null) },
                            label = { Text("اختيار مجلد") }
                        )
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                // Adaptive grid: 2 large cards on phones, more columns on tablets/landscape/foldables.
                columns = if (activeSection == ScreenSection.LIBRARY && libraryViewMode == LibraryViewMode.GRID) {
                    GridCells.Adaptive(158.dp)
                } else {
                    GridCells.Fixed(1)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (activeSection == ScreenSection.DOWNLOADS) {
                    val completedVideoQueue = filteredTasks
                        .filter { it.status == DownloadStatus.COMPLETED && it.mediaType == MediaType.VIDEO }
                        .mapNotNull { t ->
                            val u = t.outputUri?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                            PlayerQueueItem(u, t.outputPath, aiMetadata[u]?.arabicTitle?.takeIf { it.isNotBlank() } ?: t.title)
                        }
                    gridItems(
                        filteredTasks,
                        key = { it.id },
                        span = { GridItemSpan(maxLineSpan) }
                    ) { task ->
                        DownloadTaskCard(
                            task = task,
                            onCancel = { viewModel.cancelDownload(task.id) },
                            onPause = { viewModel.pauseDownload(task.id) },
                            onRetry = { viewModel.retryDownload(task) },
                            onDelete = { viewModel.deleteTask(task.id, deleteFile = false) },
                            onMoveToVault = { viewModel.moveTaskToVault(task) },
                            onOpen = {
                                if (task.mediaType == MediaType.AUDIO) {
                                    viewModel.playInMiniPlayer(task.outputUri, task.outputPath, task.title)
                                } else {
                                    val qIdx = completedVideoQueue.indexOfFirst { it.uriString == task.outputUri }
                                    if (completedVideoQueue.size > 1 && qIdx >= 0) {
                                        VideoPlayerActivity.launchQueue(context, completedVideoQueue, qIdx)
                                    } else {
                                        VideoPlayerActivity.launch(context, task.outputUri, task.outputPath, task.title)
                                    }
                                }
                            },
                            onShare = { shareMediaFile(context, task) { viewModel.showMessage(it) } },
                            onInspectError = { inspectedErrorTask = task },
                            isMissing = task.id in missingTaskIds
                        )
                    }
                }

                if (activeSection == ScreenSection.LIBRARY && localLibrary.isNotEmpty()) {
                    if (!groupByFolder) {
                        // Flat balanced 2-column grid — ZERO lonely half-width cards!
                        gridItems(visibleLibrary, key = { "local-" + it.uriString }) { item ->
                            val meta = aiMetadata[item.uriString]
                            val watchFrac = playerPrefs.getFloat("prog_${item.uriString.hashCode()}", 0f)
                            if (libraryViewMode == LibraryViewMode.GRID) {
                                LocalMediaGridCard(
                                    item = item,
                                    aiMeta = meta,
                                    watchProgress = watchFrac,
                                    onPlay = { playLocalItem(item, visibleLibrary) },
                                    onLongPress = { menuItem = item }
                                )
                            } else {
                                LocalMediaCard(
                                    item = item,
                                    aiMeta = meta,
                                    watchProgress = watchFrac,
                                    onPlay = { playLocalItem(item, visibleLibrary) },
                                    onLongPress = { menuItem = item }
                                )
                            }
                        }
                    } else {
                    groupedLibrary.forEach { (folder, itemsInFolder) ->
                        item(
                            key = "folder-$folder",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 6.dp)
                            ) {
                                Icon(
                                    AppIcons.Folder,
                                    contentDescription = null,
                                    tint = VeloGold,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = folder,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${itemsInFolder.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VeloGold
                                )
                            }
                        }
                        gridItems(itemsInFolder, key = { "local-" + it.uriString }) { item ->
                            val meta = aiMetadata[item.uriString]
                            val watchFrac = playerPrefs.getFloat("prog_${item.uriString.hashCode()}", 0f)
                            if (libraryViewMode == LibraryViewMode.GRID) {
                                LocalMediaGridCard(
                                    item = item,
                                    aiMeta = meta,
                                    watchProgress = watchFrac,
                                    onPlay = { playLocalItem(item, visibleLibrary) },
                                    onLongPress = { menuItem = item }
                                )
                            } else {
                                LocalMediaCard(
                                    item = item,
                                    aiMeta = meta,
                                    watchProgress = watchFrac,
                                    onPlay = { playLocalItem(item, visibleLibrary) },
                                    onLongPress = { menuItem = item }
                                )
                            }
                        }
                    }
                    }
                    if (visibleLibrary.isEmpty()) {
                        item(
                            key = "library-empty",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            Text(
                                text = "لا توجد نتائج مطابقة في المكتبة",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 16.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // Long-press actions for a library file: play / share / rename / delete
    menuItem?.let { item ->
        AlertDialog(
            onDismissRequest = { menuItem = null },
            title = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    TextButton(onClick = { menuItem = null; playLocalItem(item, visibleLibrary) }) { Text("تشغيل") }
                    TextButton(onClick = {
                        menuItem = null
                        viewModel.translateTitleWithAi(item.uriString, item.name)
                    }) { Text("✨ ترجمة العنوان للعربية", color = VeloGold) }
                    if (!item.isAudio) {
                        TextButton(onClick = {
                            menuItem = null
                            viewModel.translateSubtitleWithAi(item.uriString, item.uriString, null, item.name)
                        }) { Text("✨ ترجمة SRT للعربية", color = VeloGold) }
                    }
                    TextButton(onClick = { menuItem = null; shareLocalItem(context, item) { viewModel.showMessage(it) } }) { Text("مشاركة") }
                    TextButton(onClick = { menuItem = null; renameTarget = item }) { Text("إعادة تسمية (على الجهاز)") }
                    TextButton(onClick = { menuItem = null; moveTarget = item }) { Text("نقل إلى مجلد") }
                    TextButton(onClick = { menuItem = null; deleteTarget = item }) {
                        Text("حذف من الهاتف", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { menuItem = null }) { Text("إلغاء") }
            }
        )
    }

    renameTarget?.let { item ->
        var draft by remember(item.uriString) { mutableStateOf(item.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("إعادة تسمية الملف") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
            },
            confirmButton = {
                Button(onClick = {
                    renameTarget = null
                    val currentFolder = item.folderLabel.substringAfterLast('/').takeUnless { it.equals("VeloDL", true) }.orEmpty()
                    viewModel.moveLibraryItemManual(item, currentFolder, draft)
                }) { Text("حفظ الاسم") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("إلغاء") }
            }
        )
    }

    moveTarget?.let { item ->
        val existingFolders = remember(localLibrary) { LocalLibrary.listSubFolders(localLibrary) }
        var folderDraft by remember(item.uriString) {
            mutableStateOf(item.folderLabel.substringAfterLast('/').takeUnless { it.equals("VeloDL", true) }.orEmpty())
        }
        AlertDialog(
            onDismissRequest = { moveTarget = null },
            title = { Text("نقل إلى مجلد داخل VeloDL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = folderDraft,
                        onValueChange = { folderDraft = it },
                        label = { Text("اسم المجلد (جديد أو موجود)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    )
                    if (existingFolders.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            existingFolders.forEach { f ->
                                AssistChip(
                                    onClick = { folderDraft = f },
                                    label = { Text(f, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    moveTarget = null
                    viewModel.moveLibraryItemManual(item, folderDraft.trim(), item.name)
                }) { Text("نقل الملف") }
            },
            dismissButton = {
                TextButton(onClick = { moveTarget = null }) { Text("إلغاء") }
            }
        )
    }

    if (showChannelsDialog) {
        var newChannelInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showChannelsDialog = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("القنوات والجديد 🔔", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(
                        onClick = { viewModel.checkNewEpisodesNow() },
                        enabled = !isCheckingChannels
                    ) {
                        Text(if (isCheckingChannels) "يفحص…" else "فحص الآن", color = VeloGold)
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newChannelInput,
                        onValueChange = { newChannelInput = it },
                        placeholder = { Text("رابط قناة YouTube أو @handle") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Button(
                        onClick = {
                            val v = newChannelInput.trim()
                            if (v.isNotBlank()) {
                                newChannelInput = ""
                                viewModel.subscribeChannelByUrlOrName(v)
                            }
                        },
                        enabled = newChannelInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("متابعة القناة") }

                    if (newEpisodes.isNotEmpty()) {
                        Text("أحدث الحلقات:", style = MaterialTheme.typography.labelLarge, color = VeloGold)
                        newEpisodes.take(8).forEach { ep ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = ep.arabicTitle.ifBlank { ep.title },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(ep.channelName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Row {
                                            TextButton(onClick = { viewModel.downloadNewEpisode(ep, audioOnly = false) }) {
                                                Text("فيديو", color = VeloGold)
                                            }
                                            TextButton(onClick = { viewModel.downloadNewEpisode(ep, audioOnly = true) }) {
                                                Text("MP3")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (subscribedChannels.isNotEmpty()) {
                        Text("القنوات المتابَعة (${subscribedChannels.size}):", style = MaterialTheme.typography.labelLarge, color = VeloGold)
                        subscribedChannels.forEach { sub ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(sub.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            if (sub.autoDownloadOnWifi) "تحميل تلقائي Wi-Fi" else "إشعار فقط",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(onClick = { viewModel.toggleChannelAutoDownload(sub.channelId, !sub.autoDownloadOnWifi) }) {
                                        Text(if (sub.autoDownloadOnWifi) "يدوي" else "تلقائي", color = VeloGold)
                                    }
                                    IconButton(onClick = { viewModel.unsubscribeChannel(sub.channelId) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "إلغاء المتابعة", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            "لا توجد قنوات متابَعة بعد — أضف رابط أي قناة YouTube أعلاه أو اطلب من الشات متابعتها.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showChannelsDialog = false }) { Text("إغلاق") }
            }
        )
    }

    deleteTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("حذف الملف من الهاتف؟") },
            text = { Text("سيتم حذف «${item.name}» نهائياً من الهاتف، ماشي غير من المكتبة.") },
            confirmButton = {
                Button(onClick = {
                    deleteTarget = null
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            LocalLibrary.deleteItem(context, item)
                        }
                        viewModel.showMessage(
                            if (ok) "تم حذف الملف" else "تعذر حذف الملف — أندرويد رفض الحذف"
                        )
                        if (ok) viewModel.refreshLocalLibrary()
                    }
                }) { Text("حذف نهائياً") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("إلغاء") }
            }
        )
    }

    if (organizeProposals.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissOrganizeProposals() },
            title = { Text("معاينة ترتيب المكتبة (${organizeProposals.size} ملف)") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    organizeProposals.forEach { p ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "📁 ${p.currentFolder}  ←  ${p.targetFolder}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VeloGold,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = p.newFileName,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "كان: ${p.currentName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.applyOrganizeProposals() }) {
                    Text("تطبيق الترتيب (${organizeProposals.size})")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissOrganizeProposals() }) { Text("إلغاء") }
            }
        )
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
                    viewModel.showMessage("تم نسخ سجل الخطأ")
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
    onPause: () -> Unit,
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
                            placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
                            error = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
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
                            DownloadStatus.PAUSED -> "متوقف مؤقتاً"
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
                            if (task.status == DownloadStatus.PAUSED) {
                                IconButton(onClick = onRetry) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "استئناف التحميل")
                                }
                            } else if (isActive) {
                                IconButton(onClick = onPause) {
                                    Icon(AppIcons.Pause, contentDescription = "إيقاف مؤقت")
                                }
                            } else {
                                IconButton(onClick = onRetry) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "إعادة المحاولة")
                                }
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

/** In-memory thumbnail cache so scrolling the library stays smooth. */
private object ThumbnailCache {
    val cache = LruCache<String, Bitmap>(120)
}

@Composable
private fun rememberLocalThumbnail(item: LocalMediaItem): Bitmap? {
    val context = LocalContext.current
    val state = produceState<Bitmap?>(
        initialValue = ThumbnailCache.cache.get(item.uriString),
        item.uriString
    ) {
        if (value == null) {
            val loaded = withContext(Dispatchers.IO) { loadLocalThumbnail(context, item) }
            if (loaded != null) ThumbnailCache.cache.put(item.uriString, loaded)
            value = loaded
        }
    }
    return state.value
}

private fun loadLocalThumbnail(context: Context, item: LocalMediaItem): Bitmap? {
    val uri = runCatching { Uri.parse(item.uriString) }.getOrNull() ?: return null
    // Fast path: MediaStore / DocumentsProvider thumbnail (Android 10+).
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching {
            context.contentResolver.loadThumbnail(uri, Size(640, 360), null)
        }.getOrNull()?.let { return it }
    }
    // Fallback: extract a frame (video) or embedded cover (audio).
    val retriever = MediaMetadataRetriever()
    return try {
        if (uri.scheme == "file") {
            retriever.setDataSource(uri.path)
        } else {
            retriever.setDataSource(context, uri)
        }
        if (item.isAudio) {
            retriever.embeddedPicture?.let { bytes ->
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        } else {
            retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
        }
    } catch (_: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

@Composable
private fun LocalThumbnail(item: LocalMediaItem, modifier: Modifier = Modifier) {
    val bitmap = rememberLocalThumbnail(item)
    Box(
        modifier = modifier
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF23232B), Color(0xFF141418))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            androidx.compose.foundation.Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = if (item.isAudio) AppIcons.Music else AppIcons.Video,
                contentDescription = null,
                tint = VeloGold,
                modifier = Modifier.size(34.dp)
            )
        }
        // Play badge
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(38.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(Color.Black.copy(alpha = 0.45f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = "تشغيل",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
        if (item.durationMs > 0L) {
            Text(
                text = formatDuration(item.durationMs / 1000L),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalMediaGridCard(
    item: LocalMediaItem,
    aiMeta: AiMediaMeta? = null,
    watchProgress: Float = 0f,
    onPlay: () -> Unit,
    onLongPress: () -> Unit = {}
) {
    val arabicTitle = aiMeta?.arabicTitle?.takeIf { it.isNotBlank() }
    val cleanName = remember(item.name) { SrtProcessor.cleanRawTitle(item.name) }
    val displayTitle = arabicTitle ?: cleanName
    val folderChip = item.folderLabel.substringAfterLast('/').takeIf { it.isNotBlank() && it != "VeloDL" }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = { onPlay() }, onLongClick = { onLongPress() })
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            ) {
                LocalThumbnail(item = item, modifier = Modifier.fillMaxSize())
                if (!aiMeta?.subtitleBadge.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, VeloGold.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = aiMeta?.subtitleBadge.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = VeloGold,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
                if (watchProgress in 0.02f..0.96f) {
                    LinearProgressIndicator(
                        progress = { watchProgress.coerceIn(0f, 1f) },
                        color = VeloGold,
                        trackColor = Color.Black.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomCenter)
                    )
                }
            }
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = if (arabicTitle != null) {
                        "✨ \u2067${SrtProcessor.normalizeSeasonLabels(displayTitle)}\u2069"
                    } else {
                        "\u2068${SrtProcessor.normalizeSeasonLabels(displayTitle)}\u2069"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOf(
                        if (item.sizeBytes > 0L) "\u2066${formatBytes(item.sizeBytes)}\u2069" else "",
                        folderChip ?: if (item.isAudio) "صوت" else "فيديو"
                    ).filter { it.isNotBlank() }.joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalMediaCard(
    item: LocalMediaItem,
    aiMeta: AiMediaMeta? = null,
    watchProgress: Float = 0f,
    onPlay: () -> Unit,
    onLongPress: () -> Unit = {}
) {
    val arabicTitle = aiMeta?.arabicTitle?.takeIf { it.isNotBlank() }
    val cleanName = remember(item.name) { SrtProcessor.cleanRawTitle(item.name) }
    val displayTitle = arabicTitle ?: cleanName
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = { onPlay() }, onLongClick = { onLongPress() })
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 118.dp, height = 66.dp)
                    .clip(RoundedCornerShape(12.dp))
            ) {
                LocalThumbnail(item = item, modifier = Modifier.fillMaxSize())
                if (!aiMeta?.subtitleBadge.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                    ) {
                        Text(
                            text = aiMeta?.subtitleBadge.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = VeloGold,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
                if (watchProgress in 0.02f..0.96f) {
                    LinearProgressIndicator(
                        progress = { watchProgress.coerceIn(0f, 1f) },
                        color = VeloGold,
                        trackColor = Color.Black.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomCenter)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = if (arabicTitle != null) {
                        "✨ \u2067${SrtProcessor.normalizeSeasonLabels(displayTitle)}\u2069"
                    } else {
                        "\u2068${SrtProcessor.normalizeSeasonLabels(displayTitle)}\u2069"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (arabicTitle != null) {
                    Text(
                        text = "\u2068${item.name}\u2069",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = listOf(
                        if (item.sizeBytes > 0L) "\u2066${formatBytes(item.sizeBytes)}\u2069" else "",
                        item.folderLabel.substringAfterLast('/')
                    ).filter { it.isNotBlank() }.joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = onLongPress, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "خيارات الملف", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onPlay, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "تشغيل", tint = VeloGold, modifier = Modifier.size(22.dp))
                }
            }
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

private fun openMediaFile(context: Context, task: DownloadTask, notify: (String) -> Unit = {}) {
    val pair = runCatching { resolveTaskUriAndMime(context, task) }.getOrNull()
    if (pair == null) {
        notify("الملف غير موجود في Downloads/VeloDL")
        return
    }
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(pair.first, pair.second)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "فتح الملف باستخدام"))
    }.onFailure {
        notify("لا يوجد مشغل مناسب لفتح هذا الملف")
    }
}

private fun shareMediaFile(context: Context, task: DownloadTask, notify: (String) -> Unit = {}) {
    val pair = runCatching { resolveTaskUriAndMime(context, task) }.getOrNull()
    if (pair == null) {
        notify("الملف غير موجود")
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


private fun shareLocalItem(context: Context, item: LocalMediaItem, notify: (String) -> Unit = {}) {
    val uri = runCatching { Uri.parse(item.uriString) }.getOrNull() ?: return
    val shareUri = if (uri.scheme == "file") {
        val file = uri.path?.let { File(it) } ?: return
        runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return
    } else uri
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "مشاركة الملف"))
    }.onFailure {
        notify("تعذرت مشاركة هذا الملف")
    }
}
