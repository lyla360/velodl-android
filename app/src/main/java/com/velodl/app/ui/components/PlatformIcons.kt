package com.velodl.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velodl.app.data.PwaApp

/**
 * Recognizable per-platform brand badges drawn locally with Compose Canvas
 * (no hotlinked assets). Each download source gets its own app-style icon in
 * its brand colors instead of a plain letter badge: YouTube, TikTok,
 * Instagram, Facebook, X, SoundCloud, Reddit, Vimeo, YT Music, Audiomack,
 * Bandcamp and WhatsApp. Unknown/custom sites fall back to their badge text
 * on their accent color. Platform names are used nominatively only, to tell
 * the user which site a tile opens.
 */
@Composable
fun PlatformIcon(
    app: PwaApp,
    modifier: Modifier = Modifier,
    size: Dp = 50.dp
) {
    PlatformIconById(
        platformId = app.id,
        fallbackBadge = app.badge,
        fallbackColor = Color(app.accentHex),
        modifier = modifier,
        size = size
    )
}

@Composable
fun PlatformIconById(
    platformId: String,
    fallbackBadge: String = "",
    fallbackColor: Color = Color(0xFF334155),
    modifier: Modifier = Modifier,
    size: Dp = 50.dp
) {
    val corner = size * 0.30f
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(backgroundBrush(platformId, fallbackColor)),
        contentAlignment = Alignment.Center
    ) {
        when (platformId) {
            "yt", "ytm" -> YouTubeGlyph(withNote = platformId == "ytm")
            "tt" -> TikTokGlyph()
            "ig" -> InstagramGlyph()
            "fb" -> BrandLetter("f", size, italic = true)
            "x" -> BrandLetter("𝕏", size)
            "sc" -> SoundCloudGlyph()
            "rd" -> RedditGlyph()
            "vm" -> BrandLetter("V", size, italic = true)
            "am" -> BrandLetter("A", size)
            "bc" -> BandcampGlyph()
            "wa" -> WhatsAppGlyph()
            else -> Text(
                text = fallbackBadge.ifBlank { "?" },
                color = Color.White,
                fontSize = (size.value * 0.34f).sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

private fun backgroundBrush(id: String, fallback: Color): Brush = when (id) {
    "yt" -> Brush.linearGradient(listOf(Color(0xFFFF3D2E), Color(0xFFD50000)))
    "ytm" -> Brush.linearGradient(listOf(Color(0xFFFF1744), Color(0xFFB71C1C)))
    "tt", "x" -> Brush.linearGradient(listOf(Color(0xFF23232B), Color(0xFF050507)))
    "ig" -> Brush.linearGradient(
        listOf(Color(0xFF833AB4), Color(0xFFE1306C), Color(0xFFF77737), Color(0xFFFCAF45))
    )
    "fb" -> Brush.linearGradient(listOf(Color(0xFF2D88FF), Color(0xFF0B5ED7)))
    "sc" -> Brush.linearGradient(listOf(Color(0xFFFF7700), Color(0xFFFF3300)))
    "rd" -> Brush.linearGradient(listOf(Color(0xFFFF6A33), Color(0xFFFF4500)))
    "vm" -> Brush.linearGradient(listOf(Color(0xFF2EC5F0), Color(0xFF0E9BD8)))
    "am" -> Brush.linearGradient(listOf(Color(0xFFFFB300), Color(0xFFFF8F00)))
    "bc" -> Brush.linearGradient(listOf(Color(0xFF1DA0C3), Color(0xFF0B7EA4)))
    "wa" -> Brush.linearGradient(listOf(Color(0xFF2BD46B), Color(0xFF128C4B)))
    else -> Brush.linearGradient(listOf(fallback, fallback))
}

@Composable
private fun BrandLetter(letter: String, size: Dp, italic: Boolean = false) {
    Text(
        text = letter,
        color = Color.White,
        fontSize = (size.value * 0.58f).sp,
        fontWeight = FontWeight.Black,
        fontStyle = if (italic) androidx.compose.ui.text.font.FontStyle.Italic
        else androidx.compose.ui.text.font.FontStyle.Normal
    )
}

@Composable
private fun YouTubeGlyph(withNote: Boolean) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = this.size.width
        val h = this.size.height
        // White rounded play button plate
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.16f, h * 0.26f),
            size = Size(w * 0.68f, h * 0.48f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f)
        )
        val play = Path().apply {
            moveTo(w * 0.43f, h * 0.38f)
            lineTo(w * 0.43f, h * 0.62f)
            lineTo(w * 0.64f, h * 0.50f)
            close()
        }
        drawPath(play, Color(0xFFE52D27))
        if (withNote) {
            // Small music note dot/stem at the corner for YT Music
            drawCircle(Color.White, radius = w * 0.075f, center = Offset(w * 0.78f, h * 0.80f))
            drawLine(
                Color.White,
                Offset(w * 0.845f, h * 0.80f),
                Offset(w * 0.845f, h * 0.60f),
                strokeWidth = w * 0.045f
            )
        }
    }
}

@Composable
private fun TikTokGlyph() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = this.size.width
        val h = this.size.height
        fun note(color: Color, dx: Float, dy: Float) {
            // Note head
            drawCircle(color, radius = w * 0.13f, center = Offset(w * 0.40f + dx, h * 0.70f + dy))
            // Stem
            drawLine(
                color,
                Offset(w * 0.52f + dx, h * 0.70f + dy),
                Offset(w * 0.52f + dx, h * 0.24f + dy),
                strokeWidth = w * 0.11f
            )
            // Top hook
            val hook = Path().apply {
                moveTo(w * 0.52f + dx, h * 0.24f + dy)
                quadraticBezierTo(
                    w * 0.55f + dx, h * 0.42f + dy,
                    w * 0.76f + dx, h * 0.44f + dy
                )
            }
            drawPath(hook, color, style = Stroke(width = w * 0.11f))
        }
        note(Color(0xFF25F4EE), -w * 0.035f, -h * 0.02f)
        note(Color(0xFFFE2C55), w * 0.035f, h * 0.02f)
        note(Color.White, 0f, 0f)
    }
}

@Composable
private fun InstagramGlyph() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.07f
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.20f, h * 0.20f),
            size = Size(w * 0.60f, h * 0.60f),
            cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
            style = Stroke(width = stroke)
        )
        drawCircle(
            color = Color.White,
            radius = w * 0.16f,
            center = Offset(w * 0.50f, h * 0.50f),
            style = Stroke(width = stroke)
        )
        drawCircle(Color.White, radius = w * 0.045f, center = Offset(w * 0.70f, h * 0.30f))
    }
}

@Composable
private fun SoundCloudGlyph() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = this.size.width
        val h = this.size.height
        // Equalizer bars on the left
        val barHeights = listOf(0.22f, 0.34f, 0.46f, 0.58f)
        barHeights.forEachIndexed { i, bh ->
            val x = w * (0.16f + i * 0.09f)
            drawLine(
                Color.White,
                Offset(x, h * (0.72f - bh / 2f)),
                Offset(x, h * (0.72f + bh / 2f)),
                strokeWidth = w * 0.05f
            )
        }
        // Cloud on the right
        drawCircle(Color.White, radius = w * 0.17f, center = Offset(w * 0.62f, h * 0.58f))
        drawCircle(Color.White, radius = w * 0.13f, center = Offset(w * 0.76f, h * 0.64f))
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.48f, h * 0.58f),
            size = Size(w * 0.38f, h * 0.20f),
            cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
        )
    }
}

@Composable
private fun RedditGlyph() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = this.size.width
        val h = this.size.height
        // Antenna
        drawLine(
            Color.White,
            Offset(w * 0.52f, h * 0.34f),
            Offset(w * 0.72f, h * 0.20f),
            strokeWidth = w * 0.05f
        )
        drawCircle(Color.White, radius = w * 0.07f, center = Offset(w * 0.76f, h * 0.18f))
        // Head
        drawOval(
            color = Color.White,
            topLeft = Offset(w * 0.18f, h * 0.32f),
            size = Size(w * 0.64f, h * 0.46f)
        )
        // Eyes + smile in brand orange
        val orange = Color(0xFFFF4500)
        drawCircle(orange, radius = w * 0.055f, center = Offset(w * 0.38f, h * 0.52f))
        drawCircle(orange, radius = w * 0.055f, center = Offset(w * 0.62f, h * 0.52f))
        val smile = Path().apply {
            moveTo(w * 0.38f, h * 0.64f)
            quadraticBezierTo(w * 0.50f, h * 0.72f, w * 0.62f, h * 0.64f)
        }
        drawPath(smile, orange, style = Stroke(width = w * 0.045f))
    }
}

@Composable
private fun BandcampGlyph() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = this.size.width
        val h = this.size.height
        val shape = Path().apply {
            moveTo(w * 0.34f, h * 0.30f)
            lineTo(w * 0.78f, h * 0.30f)
            lineTo(w * 0.66f, h * 0.70f)
            lineTo(w * 0.22f, h * 0.70f)
            close()
        }
        drawPath(shape, Color.White)
    }
}

@Composable
private fun WhatsAppGlyph() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(
            color = Color.White,
            radius = w * 0.30f,
            center = Offset(w * 0.50f, h * 0.48f),
            style = Stroke(width = w * 0.08f)
        )
        val tail = Path().apply {
            moveTo(w * 0.30f, h * 0.68f)
            lineTo(w * 0.24f, h * 0.86f)
            lineTo(w * 0.44f, h * 0.76f)
            close()
        }
        drawPath(tail, Color.White)
        drawCircle(Color.White, radius = w * 0.10f, center = Offset(w * 0.50f, h * 0.48f))
    }
}
