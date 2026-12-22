package com.velodl.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class SubtitleFont(val label: String) {
    DEFAULT("عادي"),
    BOLD("عريض"),
    SERIF("كلاسيكي"),
    MONOSPACE("آلة كاتبة"),
    CURSIVE("مزخرف")
}

enum class SubtitleGradient(val label: String, val colors: List<Color>) {
    NONE("أبيض", listOf(Color.White, Color.White)),
    GOLD("ذهبي", listOf(Color(0xFFFFF59D), Color(0xFFFFC107), Color(0xFFFF8F00))),
    ICE("ثلجي", listOf(Color.White, Color(0xFF7DD3FC), Color(0xFF2563EB))),
    FIRE("ناري", listOf(Color(0xFFFFE082), Color(0xFFFF7043), Color(0xFFD32F2F))),
    MINT("نعناعي", listOf(Color(0xFFCCFF90), Color(0xFF00E676), Color(0xFF00897B))),
    VIOLET("بنفسجي", listOf(Color(0xFFF8BBD0), Color(0xFFCE93D8), Color(0xFF7B1FA2))),
    RAINBOW(
        "قوس قزح",
        listOf(
            Color(0xFFFF5252), Color(0xFFFFC107), Color(0xFF69F0AE),
            Color(0xFF40C4FF), Color(0xFFB388FF)
        )
    )
}

enum class SubtitleBackground(val label: String, val color: Color?) {
    NONE("بلا خلفية", null),
    BLACK("أسود", Color.Black),
    CHARCOAL("رمادي داكن", Color(0xFF263238)),
    WHITE("أبيض", Color.White),
    GOLD("ذهبي", Color(0xFFFFC107)),
    BLUE("أزرق", Color(0xFF0D47A1)),
    GREEN("أخضر", Color(0xFF1B5E20)),
    RED("أحمر", Color(0xFFB71C1C))
}

/**
 * Full subtitle appearance, rendered by our own Compose overlay instead of
 * Media3's SubtitleView so gradient text, transparency, typeface and
 * background are all really applied (CaptionStyleCompat cannot do gradient).
 */
data class SubtitleAppearance(
    val sizeSp: Float = 20f,
    val bottomMarginFraction: Float = 0.08f,
    val font: SubtitleFont = SubtitleFont.BOLD,
    val gradient: SubtitleGradient = SubtitleGradient.NONE,
    val textOpacity: Float = 1f,
    val background: SubtitleBackground = SubtitleBackground.NONE,
    val backgroundOpacity: Float = 0.65f
) {
    fun fontFamily(): FontFamily = when (font) {
        SubtitleFont.DEFAULT, SubtitleFont.BOLD -> FontFamily.Default
        SubtitleFont.SERIF -> FontFamily.Serif
        SubtitleFont.MONOSPACE -> FontFamily.Monospace
        SubtitleFont.CURSIVE -> FontFamily.Cursive
    }

    fun fontWeight(): FontWeight =
        if (font == SubtitleFont.DEFAULT) FontWeight.Normal else FontWeight.Bold
}

@Composable
fun SubtitleOverlayText(
    text: String,
    appearance: SubtitleAppearance,
    modifier: Modifier = Modifier
) {
    val alpha = appearance.textOpacity.coerceIn(0.1f, 1f)
    val brush = Brush.linearGradient(
        colors = appearance.gradient.colors.map { it.copy(alpha = alpha) },
        start = Offset(0f, 0f),
        end = Offset(0f, 120f)
    )
    val bg = appearance.background.color
    Box(
        modifier = modifier
            .then(
                if (bg != null && appearance.backgroundOpacity > 0.01f) {
                    Modifier.background(
                        bg.copy(alpha = appearance.backgroundOpacity.coerceIn(0f, 1f)),
                        RoundedCornerShape(8.dp)
                    )
                } else Modifier
            )
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            textAlign = TextAlign.Center,
            style = TextStyle(
                brush = brush,
                fontSize = appearance.sizeSp.sp,
                lineHeight = (appearance.sizeSp * 1.25f).sp,
                fontFamily = appearance.fontFamily(),
                fontWeight = appearance.fontWeight(),
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.9f * alpha),
                    offset = Offset(2f, 2f),
                    blurRadius = 4f
                )
            )
        )
    }
}
