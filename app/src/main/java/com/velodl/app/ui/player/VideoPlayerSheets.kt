package com.velodl.app.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.TrackGroup
import com.velodl.app.ui.components.formatDuration
import com.velodl.app.ui.theme.VeloGold
import com.velodl.app.ui.theme.VeloGoldOn

data class TrackOption(
    val id: String,
    val label: String,
    val subLabel: String = "",
    val trackGroup: TrackGroup,
    val trackIndex: Int,
    val isSelected: Boolean
)

enum class SubtitleSizePreset(val label: String, val sp: Float) {
    SMALL("صغير", 14f),
    NORMAL("عادي", 18f),
    LARGE("كبير", 23f),
    XLARGE("ضخم", 28f)
}

enum class SubtitleStylePreset(val label: String) {
    OUTLINE("أبيض بظل"),
    DARK_BOX("خلفية داكنة"),
    CINEMA_GOLD("أصفر سينمائي"),
    TRANSLUCENT("صندوق شفاف")
}

enum class PlayerResizePreset(val label: String) {
    FIT("ملائم"),
    FILL("ملء"),
    ZOOM("تكبير")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SubtitlesSheet(
    tracks: List<TrackOption>,
    subtitlesDisabled: Boolean,
    externalSubtitleName: String?,
    appearance: SubtitleAppearance,
    onDisableSubtitles: () -> Unit,
    onSelectTrack: (TrackOption) -> Unit,
    onPickExternalFile: () -> Unit,
    onChangeAppearance: (SubtitleAppearance) -> Unit,
    onDismiss: () -> Unit,
    onTranslateSubtitleAi: (() -> Unit)? = null,
    isTranslatingSubtitle: Boolean = false,
    translateStatusText: String = ""
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "الترجمات (CC / Subtitles)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = VeloGold
            )

            Button(
                onClick = {
                    onDismiss()
                    onPickExternalFile()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = VeloGold, contentColor = VeloGoldOn)
            ) {
                Text("+ فتح ملف ترجمة خارجي (.srt / .vtt / .ass)", fontWeight = FontWeight.Bold)
            }

            if (onTranslateSubtitleAi != null) {
                OutlinedButton(
                    onClick = { if (!isTranslatingSubtitle) onTranslateSubtitleAi() },
                    enabled = !isTranslatingSubtitle,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VeloGold.copy(alpha = 0.65f))
                ) {
                    Text(
                        text = if (isTranslatingSubtitle) {
                            translateStatusText.ifBlank { "جاري ترجمة الترجمة للعربية…" }
                        } else {
                            "✨ ترجمة ملف الترجمة للعربية بالذكاء الاصطناعي"
                        },
                        color = VeloGold,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!externalSubtitleName.isNullOrBlank()) {
                Text(
                    text = "الملف الخارجي المضاف: $externalSubtitleName",
                    style = MaterialTheme.typography.labelSmall,
                    color = VeloGold.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            TrackChoiceRow(
                title = "إيقاف الترجمة",
                subtitle = "إخفاء جميع الترجمات",
                selected = subtitlesDisabled,
                onClick = {
                    onDisableSubtitles()
                    onDismiss()
                }
            )

            if (tracks.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.06f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "لا توجد مسارات ترجمة مدمجة في هذا الفيديو. يمكنك إضافة ملف ترجمة خارجي من الزر أعلاه.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                tracks.forEach { track ->
                    TrackChoiceRow(
                        title = track.label,
                        subtitle = track.subLabel,
                        selected = !subtitlesDisabled && track.isSelected,
                        onClick = {
                            onSelectTrack(track)
                            onDismiss()
                        }
                    )
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

            // Live preview with the exact rendering used over the video
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF0B0B0E)),
                contentAlignment = Alignment.BottomCenter
            ) {
                SubtitleOverlayText(
                    text = "هادي معاينة الترجمة — Subtitle preview",
                    appearance = appearance,
                    modifier = Modifier.padding(
                        bottom = (appearance.bottomMarginFraction * 96).dp.coerceIn(2.dp, 60.dp)
                    )
                )
            }

            SubtitleSliderRow(
                label = "حجم الخط",
                valueText = "${appearance.sizeSp.toInt()}",
                value = appearance.sizeSp,
                range = 12f..38f,
                onChange = { onChangeAppearance(appearance.copy(sizeSp = it)) }
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtitleSizePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = appearance.sizeSp == preset.sp,
                        onClick = { onChangeAppearance(appearance.copy(sizeSp = preset.sp)) },
                        label = { Text(preset.label) },
                        colors = darkGoldChipColors()
                    )
                }
            }

            SubtitleSliderRow(
                label = "الإزاحة أعلى / أسفل",
                valueText = "${(appearance.bottomMarginFraction * 100).toInt()}%",
                value = appearance.bottomMarginFraction,
                range = 0.01f..0.45f,
                onChange = { onChangeAppearance(appearance.copy(bottomMarginFraction = it)) }
            )

            Text("نوع الخط", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SubtitleFont.entries.forEach { font ->
                    FilterChip(
                        selected = appearance.font == font,
                        onClick = { onChangeAppearance(appearance.copy(font = font)) },
                        label = { Text(font.label, style = MaterialTheme.typography.labelSmall) },
                        colors = darkGoldChipColors()
                    )
                }
            }

            Text("تدرج لون النص", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SubtitleGradient.entries.forEach { gradient ->
                    FilterChip(
                        selected = appearance.gradient == gradient,
                        onClick = { onChangeAppearance(appearance.copy(gradient = gradient)) },
                        label = { Text(gradient.label, style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        androidx.compose.ui.graphics.Brush.verticalGradient(gradient.colors)
                                    )
                            )
                        },
                        colors = darkGoldChipColors()
                    )
                }
            }

            SubtitleSliderRow(
                label = "شفافية النص",
                valueText = "${(appearance.textOpacity * 100).toInt()}%",
                value = appearance.textOpacity,
                range = 0.15f..1f,
                onChange = { onChangeAppearance(appearance.copy(textOpacity = it)) }
            )

            Text("لون خلفية الترجمة", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SubtitleBackground.entries.forEach { bg ->
                    FilterChip(
                        selected = appearance.background == bg,
                        onClick = { onChangeAppearance(appearance.copy(background = bg)) },
                        label = { Text(bg.label, style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = if (bg.color != null) {
                            {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(bg.color)
                                )
                            }
                        } else null,
                        colors = darkGoldChipColors()
                    )
                }
            }

            SubtitleSliderRow(
                label = "شفافية الخلفية",
                valueText = "${(appearance.backgroundOpacity * 100).toInt()}%",
                value = appearance.backgroundOpacity,
                range = 0f..1f,
                onChange = { onChangeAppearance(appearance.copy(backgroundOpacity = it)) }
            )

            Text("مظاهر جاهزة", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SubtitleStylePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            onChangeAppearance(
                                when (preset) {
                                    SubtitleStylePreset.OUTLINE -> appearance.copy(
                                        gradient = SubtitleGradient.NONE,
                                        background = SubtitleBackground.NONE, textOpacity = 1f
                                    )
                                    SubtitleStylePreset.DARK_BOX -> appearance.copy(
                                        gradient = SubtitleGradient.NONE,
                                        background = SubtitleBackground.BLACK,
                                        backgroundOpacity = 0.85f, textOpacity = 1f
                                    )
                                    SubtitleStylePreset.CINEMA_GOLD -> appearance.copy(
                                        gradient = SubtitleGradient.GOLD,
                                        background = SubtitleBackground.NONE, textOpacity = 1f
                                    )
                                    SubtitleStylePreset.TRANSLUCENT -> appearance.copy(
                                        gradient = SubtitleGradient.NONE,
                                        background = SubtitleBackground.BLACK,
                                        backgroundOpacity = 0.45f, textOpacity = 0.95f
                                    )
                                }
                            )
                        },
                        label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                        colors = darkGoldChipColors()
                    )
                }
            }

            OutlinedButton(
                onClick = { onChangeAppearance(SubtitleAppearance()) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("إعادة تعيين مظهر الترجمة", color = VeloGold, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SubtitleSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
            Text(valueText, style = MaterialTheme.typography.labelSmall, color = VeloGold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = VeloGold,
                activeTrackColor = VeloGold,
                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
            )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioTracksSheet(
    tracks: List<TrackOption>,
    volumePercent: Int,
    onVolumePercentChange: (Int) -> Unit,
    onSelectTrack: (TrackOption) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "الصوت ومضخّم الصوت (Boost)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = VeloGold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("مستوى الصوت + المضخّم", style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = if (volumePercent > 100) "$volumePercent% 🔥" else "$volumePercent%",
                    color = VeloGold,
                    fontWeight = FontWeight.Bold
                )
            }
            Slider(
                value = volumePercent.toFloat(),
                onValueChange = { onVolumePercentChange(it.toInt().coerceIn(0, 200)) },
                valueRange = 0f..200f,
                colors = SliderDefaults.colors(
                    thumbColor = VeloGold,
                    activeTrackColor = VeloGold,
                    inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                )
            )

            if (tracks.isNotEmpty()) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                Text("المسارات الصوتية", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
                tracks.forEach { track ->
                    TrackChoiceRow(
                        title = track.label,
                        subtitle = track.subLabel,
                        selected = track.isSelected,
                        onClick = {
                            onSelectTrack(track)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeedSheet(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val speeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "سرعة التشغيل",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = VeloGold
                )
                Text("${currentSpeed}x", color = Color.White, fontWeight = FontWeight.ExtraBold)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                speeds.forEach { sp ->
                    FilterChip(
                        selected = kotlin.math.abs(currentSpeed - sp) < 0.01f,
                        onClick = {
                            onSelectSpeed(sp)
                            onDismiss()
                        },
                        label = { Text("${sp}x") },
                        colors = darkGoldChipColors()
                    )
                }
            }
            Text(
                text = "تلميح: اضغط مطوّلاً على الشاشة أثناء المشاهدة لتفعيل سرعة 2x مؤقتاً!",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.65f)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProToolsSheet(
    resizePreset: PlayerResizePreset,
    repeatOne: Boolean,
    loopStartMs: Long?,
    loopEndMs: Long?,
    sleepMinutesRemaining: Int?,
    videoInfoSummary: String,
    onChangeResize: (PlayerResizePreset) -> Unit,
    onToggleRepeatOne: () -> Unit,
    onSetLoopA: () -> Unit,
    onSetLoopB: () -> Unit,
    onClearLoop: () -> Unit,
    onSelectSleepMinutes: (Int?) -> Unit,
    onDismiss: () -> Unit,
    autoPlayNext: Boolean = true,
    onToggleAutoPlayNext: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "أدوات المشغّل الاحترافية",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = VeloGold
            )

            Text("أبعاد العرض (Aspect Ratio)", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlayerResizePreset.entries.forEach { mode ->
                    FilterChip(
                        selected = resizePreset == mode,
                        onClick = { onChangeResize(mode) },
                        label = { Text(mode.label) },
                        colors = darkGoldChipColors()
                    )
                }
                FilterChip(
                    selected = repeatOne,
                    onClick = onToggleRepeatOne,
                    label = { Text(if (repeatOne) "تكرار الفيديو: مفعّل" else "تكرار الفيديو") },
                    colors = darkGoldChipColors()
                )
                if (onToggleAutoPlayNext != null) {
                    FilterChip(
                        selected = autoPlayNext,
                        onClick = onToggleAutoPlayNext,
                        label = { Text(if (autoPlayNext) "انتقال تلقائي: مفعّل" else "انتقال تلقائي") },
                        colors = darkGoldChipColors()
                    )
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

            Text("تكرار مقطع محدد (A–B Loop)", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onSetLoopA,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        if (loopStartMs != null) "A: ${formatDuration(loopStartMs / 1000L)}" else "تحديد A",
                        color = if (loopStartMs != null) VeloGold else Color.White,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                OutlinedButton(
                    onClick = onSetLoopB,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        if (loopEndMs != null) "B: ${formatDuration(loopEndMs / 1000L)}" else "تحديد B",
                        color = if (loopEndMs != null) VeloGold else Color.White,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                if (loopStartMs != null || loopEndMs != null) {
                    OutlinedButton(
                        onClick = onClearLoop,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("مسح", color = Color(0xFFFF8A80), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

            Text(
                text = if (sleepMinutesRemaining != null) "مؤقت النوم (متبقي ~$sleepMinutesRemaining د)" else "مؤقت النوم",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.8f)
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null to "إيقاف", 15 to "15 د", 30 to "30 د", 45 to "45 د", 60 to "60 د").forEach { (mins, label) ->
                    FilterChip(
                        selected = (mins == null && sleepMinutesRemaining == null) ||
                            (mins != null && sleepMinutesRemaining != null && kotlin.math.abs(sleepMinutesRemaining - mins) <= 1),
                        onClick = { onSelectSleepMinutes(mins) },
                        label = { Text(label) },
                        colors = darkGoldChipColors()
                    )
                }
            }

            if (videoInfoSummary.isNotBlank()) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.06f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("معلومات الملف والبث", style = MaterialTheme.typography.labelMedium, color = VeloGold)
                        Text(videoInfoSummary, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
                    }
                }
            }

            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun TrackChoiceRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) VeloGold.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f),
        border = BorderStroke(
            1.dp,
            if (selected) VeloGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.08f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) VeloGold else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = VeloGold,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun darkGoldChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = Color.White.copy(alpha = 0.08f),
    labelColor = Color.White.copy(alpha = 0.9f),
    selectedContainerColor = VeloGold.copy(alpha = 0.22f),
    selectedLabelColor = VeloGold
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    titles: List<String>,
    currentIndex: Int,
    autoPlayNext: Boolean,
    onToggleAutoPlayNext: () -> Unit,
    onSelectIndex: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "قائمة التشغيل (${titles.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = VeloGold
                )
                FilterChip(
                    selected = autoPlayNext,
                    onClick = onToggleAutoPlayNext,
                    label = { Text(if (autoPlayNext) "تلقائي ✓" else "تلقائي") },
                    colors = darkGoldChipColors()
                )
            }

            titles.forEachIndexed { idx, epTitle ->
                val isCurrent = idx == currentIndex
                TrackChoiceRow(
                    title = "${idx + 1}. $epTitle",
                    subtitle = if (isCurrent) "يُشغَّل الآن" else if (idx == currentIndex + 1) "التالي" else "",
                    selected = isCurrent,
                    onClick = {
                        onSelectIndex(idx)
                        onDismiss()
                    }
                )
            }
        }
    }
}
