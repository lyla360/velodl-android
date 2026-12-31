package com.velodl.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.velodl.app.ai.AiChatMessage
import com.velodl.app.ai.AiLocalFilePreview
import com.velodl.app.ai.AiPendingAction
import com.velodl.app.ai.AiSearchResult
import com.velodl.app.engine.WebSearchResult
import com.velodl.app.ui.theme.VeloGold
import com.velodl.app.ui.theme.VeloGoldOn

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatSheet(
    isOpen: Boolean,
    messages: List<AiChatMessage>,
    isBusy: Boolean,
    autoDownload: Boolean,
    hasUndo: Boolean = false,
    onToggleAutoDownload: (Boolean) -> Unit,
    onSendMessage: (String) -> Unit,
    onDownloadResult: (AiSearchResult, Boolean) -> Unit,
    onDownloadUrl: (String, String) -> Unit = { _, _ -> },
    onFollowChannel: (String, String) -> Unit = { _, _ -> },
    onPlayLocalFile: (AiLocalFilePreview) -> Unit = {},
    onConfirmPendingAction: (String, AiPendingAction) -> Unit = { _, _ -> },
    onDismissPendingAction: (String) -> Unit = {},
    onUndo: () -> Unit = {},
    onTriggerOrganize: () -> Unit,
    onClearChat: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!isOpen) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF141418),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 460.dp, max = 690.dp)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "وكيل VeloDL الذكي ✨",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = VeloGold
                    )
                    Text(
                        text = "ترجمة وتسمية الملفات • ترتيب • بحث ويب ويوتيوب • إشعارات القنوات",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (messages.size > 1) {
                    TextButton(onClick = onClearChat) {
                        Text("مسح", color = Color.White.copy(alpha = 0.7f))
                    }
                }
            }

            // Auto-download mode switch
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.White.copy(alpha = 0.06f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (autoDownload) "تحميل تلقائي للنتيجة الأولى" else "عرض النتائج للتأكيد أولاً",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        Text(
                            text = if (autoDownload) "سيبدأ التحميل فوراً عند إيجاد الفيديو" else "اختر فيديو أو صوت أو تابع القناة",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.6f)
                        )
                    }
                    Switch(checked = autoDownload, onCheckedChange = onToggleAutoDownload)
                }
            }

            // Quick agent prompts
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = { onSendMessage("ترجم العناوين الأجنبية والصينية للعربية وغيّر أسماء الملفات") },
                    label = { Text("✨ ترجم العناوين") }
                )
                AssistChip(
                    onClick = { onTriggerOrganize() },
                    label = { Text("📁 رتّب المكتبة") }
                )
                AssistChip(
                    onClick = { onSendMessage("اعرض الملفات غير المترجمة في مكتبتي") },
                    label = { Text("🔎 فحص المكتبة") }
                )
                AssistChip(
                    onClick = { onSendMessage("افحص القنوات المتابعة بحثاً عن حلقات جديدة") },
                    label = { Text("🔔 حلقات جديدة") }
                )
                if (hasUndo) {
                    AssistChip(
                        onClick = onUndo,
                        label = { Text("↩️ تراجع") }
                    )
                }
            }

            // Messages list
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    ChatBubbleItem(
                        message = msg,
                        onDownloadResult = onDownloadResult,
                        onDownloadUrl = onDownloadUrl,
                        onFollowChannel = onFollowChannel,
                        onPlayLocalFile = onPlayLocalFile,
                        onConfirmPendingAction = { action -> onConfirmPendingAction(msg.id, action) },
                        onDismissPendingAction = { onDismissPendingAction(msg.id) }
                    )
                }
                if (isBusy) {
                    item(key = "typing") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            CircularProgressIndicator(
                                color = VeloGold,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "يعمل على طلبك…",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            }

            // Input bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("اكتب أمراً أو ابحث في مكتبتك/النت…") },
                    singleLine = true,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = {
                        val text = input.trim()
                        if (text.isNotBlank() && !isBusy) {
                            input = ""
                            onSendMessage(text)
                        }
                    },
                    shape = CircleShape,
                    color = if (input.isNotBlank() && !isBusy) VeloGold else Color.White.copy(alpha = 0.14f),
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "إرسال",
                            tint = if (input.isNotBlank() && !isBusy) VeloGoldOn else Color.White.copy(alpha = 0.5f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubbleItem(
    message: AiChatMessage,
    onDownloadResult: (AiSearchResult, Boolean) -> Unit,
    onDownloadUrl: (String, String) -> Unit,
    onFollowChannel: (String, String) -> Unit,
    onPlayLocalFile: (AiLocalFilePreview) -> Unit,
    onConfirmPendingAction: (AiPendingAction) -> Unit,
    onDismissPendingAction: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (message.isUser) VeloGold.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
            border = BorderStroke(
                1.dp,
                if (message.isUser) VeloGold.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.08f)
            ),
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
            )
        }

        // Pending confirmation card (physical rename / move / delete)
        message.pendingAction?.let { pending ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (pending.isDestructive) Color(0xFF3A1616) else Color(0xFF232016),
                border = BorderStroke(
                    1.dp,
                    if (pending.isDestructive) Color(0xFFEF5350).copy(alpha = 0.7f) else VeloGold.copy(alpha = 0.6f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = pending.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (pending.isDestructive) Color(0xFFFF8A80) else VeloGold
                    )
                    Text(
                        text = pending.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onConfirmPendingAction(pending) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (pending.isDestructive) Color(0xFFE53935) else VeloGold,
                                contentColor = if (pending.isDestructive) Color.White else VeloGoldOn
                            )
                        ) {
                            Text(if (pending.isDestructive) "تأكيد الحذف" else "تأكيد التطبيق")
                        }
                        OutlinedButton(onClick = onDismissPendingAction) {
                            Text("إلغاء", color = Color.White.copy(alpha = 0.85f))
                        }
                    }
                }
            }
        }

        // Local library search matches
        message.localFiles.forEach { file ->
            Surface(
                onClick = { onPlayLocalFile(file) },
                shape = RoundedCornerShape(14.dp),
                color = Color.White.copy(alpha = 0.06f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (file.isAudio) AppIcons.Music else AppIcons.Video,
                        contentDescription = null,
                        tint = VeloGold,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = file.displayTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${file.folderName} • \u2066${formatBytes(file.sizeBytes)}\u2069",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.6f),
                            maxLines = 1
                        )
                    }
                    Text("تشغيل", style = MaterialTheme.typography.labelSmall, color = VeloGold, fontWeight = FontWeight.Bold)
                }
            }
        }

        // YouTube search results with Video / Audio / Follow buttons
        message.results.forEach { res ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.White.copy(alpha = 0.06f),
                border = BorderStroke(1.dp, VeloGold.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!res.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = res.thumbnailUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 88.dp, height = 50.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(width = 64.dp, height = 44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.08f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = VeloGold)
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = res.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = listOf(
                                res.channel,
                                if (res.durationSeconds > 0L) "\u2066${formatDuration(res.durationSeconds)}\u2069" else ""
                            ).filter { it.isNotBlank() }.joinToString(" • ")
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.62f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            onClick = { onDownloadResult(res, false) },
                            shape = RoundedCornerShape(9.dp),
                            color = VeloGold
                        ) {
                            Text(
                                text = "فيديو",
                                color = VeloGoldOn,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Surface(
                            onClick = { onDownloadResult(res, true) },
                            shape = RoundedCornerShape(9.dp),
                            color = Color.White.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = "صوت MP3",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Surface(
                            onClick = { onFollowChannel(res.url, res.channel) },
                            shape = RoundedCornerShape(9.dp),
                            color = Color.White.copy(alpha = 0.1f),
                            border = BorderStroke(1.dp, VeloGold.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = "🔔 متابعة القناة",
                                color = VeloGold,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        // Web search results
        message.webResults.forEach { web ->
            WebResultCard(
                result = web,
                onOpen = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(web.url)))
                    }
                },
                onDownload = { onDownloadUrl(web.url, web.title) }
            )
        }
    }
}

@Composable
private fun WebResultCard(
    result: WebSearchResult,
    onOpen: () -> Unit,
    onDownload: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, Color(0xFF64B5F6).copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = result.title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF90CAF9),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (result.snippet.isNotBlank()) {
                Text(
                    text = result.snippet,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onOpen) {
                    Text("فتح الرابط", color = Color(0xFF90CAF9))
                }
                if (result.looksDownloadableMedia) {
                    TextButton(onClick = onDownload) {
                        Text("تحميل ⬇️", color = VeloGold, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
