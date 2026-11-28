package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SignalCellular4Bar
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SignalCellularAlt2Bar
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.NetworkQuality
import com.example.ui.theme.MamunAmber
import com.example.ui.theme.MamunBlueDeep
import com.example.ui.theme.MamunBluePrimary
import com.example.ui.theme.MamunCrimson
import com.example.ui.theme.MamunCyanAccent
import com.example.ui.theme.MamunEmerald
import com.example.ui.theme.MamunGoldCrown
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun MamunBrandWordmark(
    modifier: Modifier = Modifier,
    fontSize: Int = 24,
    lightOnDark: Boolean = true
) {
    val mamunColor = if (lightOnDark) Color.White else MamunBlueDeep
    val talkColor = if (lightOnDark) MamunCyanAccent else MamunBluePrimary
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = mamunColor, fontWeight = FontWeight.ExtraBold)) {
                append("MAMUN ")
            }
            withStyle(SpanStyle(color = talkColor, fontWeight = FontWeight.ExtraBold)) {
                append("TALK")
            }
        },
        style = MaterialTheme.typography.headlineMedium.copy(
            fontSize = fontSize.sp,
            letterSpacing = 0.8.sp
        ),
        modifier = modifier
    )
}

@Composable
fun MamunLogoBadge(
    size: Dp = 88.dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.26f))
            .border(
                width = 2.dp,
                brush = Brush.linearGradient(listOf(MamunCyanAccent, MamunGoldCrown)),
                shape = RoundedCornerShape(size * 0.26f)
            ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.mamun_talk_icon_1795619364076),
            contentDescription = "Mamun Talk logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
fun UserAvatar(
    name: String,
    avatarData: String = "",
    size: Dp = 48.dp,
    showOnlineDot: Boolean = false,
    online: Boolean = false,
    modifier: Modifier = Modifier
) {
    val decodedBitmap = remember(avatarData) {
        if (avatarData.isNotBlank() && !avatarData.startsWith("http")) {
            try {
                val bytes = Base64.decode(avatarData, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        } else null
    }

    val initials = remember(name) {
        name.trim().split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "MT" }
    }

    val gradientColors = remember(name) {
        val palettes = listOf(
            listOf(Color(0xFF0E3BF5), Color(0xFF28D8FF)),
            listOf(Color(0xFF6366F1), Color(0xFFEC4899)),
            listOf(Color(0xFF059669), Color(0xFF22D3EE)),
            listOf(Color(0xFFEA580C), Color(0xFFFACC15)),
            listOf(Color(0xFF7C3AED), Color(0xFF38BDF8))
        )
        palettes[abs(name.hashCode()) % palettes.size]
    }

    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(Brush.linearGradient(gradientColors)),
            contentAlignment = Alignment.Center
        ) {
            when {
                decodedBitmap != null -> {
                    Image(
                        bitmap = decodedBitmap,
                        contentDescription = "$name avatar",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                avatarData.startsWith("http") -> {
                    AsyncImage(
                        model = avatarData,
                        contentDescription = "$name avatar",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> {
                    Text(
                        text = initials,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = (size.value * 0.36f).sp
                    )
                }
            }
        }

        if (showOnlineDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((size.value * 0.28f).coerceAtLeast(12f).dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(if (online) MamunEmerald else Color(0xFF94A3B8))
            )
        }
    }
}

@Composable
fun AnimatedVoiceWaveform(
    modifier: Modifier = Modifier,
    barCount: Int = 26,
    active: Boolean = true
) {
    val transition = rememberInfiniteTransition(label = "waveform")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )

    Canvas(modifier = modifier) {
        val spacing = size.width / (barCount * 2f)
        val barWidth = spacing.coerceAtLeast(3f)
        val centerY = size.height / 2f
        val mid = barCount / 2f

        for (i in 0 until barCount) {
            val distFromCenter = 1f - (abs(i - mid) / mid).coerceIn(0f, 1f)
            val amp = if (active) {
                (0.25f + 0.75f * abs(sin(phase + i * 0.45f).toFloat())) * (0.35f + 0.65f * distFromCenter)
            } else {
                0.15f
            }
            val barH = (size.height * amp).coerceAtLeast(6f)
            val x = i * (barWidth + spacing) + spacing / 2f
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(MamunCyanAccent, Color.White, MamunBluePrimary)),
                topLeft = Offset(x, centerY - barH / 2f),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun NetworkQualityBadge(quality: NetworkQuality, modifier: Modifier = Modifier) {
    val (label, color, icon) = when (quality) {
        NetworkQuality.EXCELLENT -> Triple("HD • Excellent", MamunEmerald, Icons.Default.SignalCellular4Bar)
        NetworkQuality.GOOD -> Triple("HD • Good", MamunCyanAccent, Icons.Default.SignalCellularAlt)
        NetworkQuality.POOR -> Triple("Low Signal", MamunAmber, Icons.Default.SignalCellularAlt2Bar)
        NetworkQuality.RECONNECTING -> Triple("Reconnecting…", MamunCrimson, Icons.Default.Sync)
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = Color.Black.copy(alpha = 0.42f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = color,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                color = Color.White,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

// --- Original MAMUN TALK Bilingual Sticker Pack ---

data class MamunSticker(
    val id: String,
    val emoji: String,
    val caption: String,
    val bgStart: Color,
    val bgEnd: Color
)

val MamunStickerPack = listOf(
    MamunSticker("salam", "🤲", "Assalamu Alaikum", Color(0xFF0E3BF5), Color(0xFF28D8FF)),
    MamunSticker("kemon_achen", "😊", "Kemon Achen?", Color(0xFF10B981), Color(0xFF0EA5E9)),
    MamunSticker("dhonnobad", "🙏", "Dhonnobad!", Color(0xFFF59E0B), Color(0xFFEF4444)),
    MamunSticker("call_me", "📞", "Call Me!", Color(0xFF4F46E5), Color(0xFF06B6D4)),
    MamunSticker("video_call", "🎥", "Video Call?", Color(0xFF9333EA), Color(0xFFEC4899)),
    MamunSticker("on_my_way", "🚀", "On My Way!", Color(0xFF2563EB), Color(0xFF38BDF8)),
    MamunSticker("bhalo_achi", "✨", "Alhamdulillah", Color(0xFF059669), Color(0xFF34D399)),
    MamunSticker("love_it", "💙", "Awesome!", Color(0xFF1D4ED8), Color(0xFF60A5FA)),
    MamunSticker("wait", "⏳", "Just a sec", Color(0xFFD97706), Color(0xFFFBBF24)),
    MamunSticker("good_night", "🌙", "Shubho Ratri", Color(0xFF1E1B4B), Color(0xFF3B82F6)),
    MamunSticker("good_morning", "☀️", "Shubho Shokal", Color(0xFFEA580C), Color(0xFFFACC15)),
    MamunSticker("celebrate", "🎉", "Mubarak!", Color(0xFFBE185D), Color(0xFFF43F5E))
)

@Composable
fun MamunStickerView(
    stickerId: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val sticker = remember(stickerId) {
        MamunStickerPack.firstOrNull { it.id == stickerId } ?: MamunStickerPack.first()
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(sticker.bgStart, sticker.bgEnd)))
            .padding(if (compact) 10.dp else 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = sticker.emoji,
                fontSize = if (compact) 28.sp else 40.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = sticker.caption,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

fun formatTimestampShort(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: return ""
    val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
    return fmt.format(date)
}

fun formatDurationSeconds(totalSeconds: Long): String {
    val hrs = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hrs > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

fun formatDateHeader(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: Date()
    return SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(date)
}
