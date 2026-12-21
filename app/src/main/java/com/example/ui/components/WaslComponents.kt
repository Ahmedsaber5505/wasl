package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import android.util.Base64
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ChatType
import com.example.data.ThemeMode
import com.example.data.WallpaperStyle
import com.example.ui.theme.AmberTimer
import com.example.ui.theme.AvatarAccentColors
import com.example.ui.theme.Emerald600
import com.example.ui.theme.Emerald900
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.Gold300
import com.example.ui.theme.Gold500
import com.example.ui.theme.Mint400
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Bespoke Wasl brand mark: emerald squircle, gold hairline rim, interlocking connection arcs. */
@Composable
fun WaslBrandEmblem(
    size: Dp = 40.dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape((size.value * 0.30f).dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Emerald600, Emerald900, Color(0xFF041A18)),
                )
            )
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    colors = listOf(Gold300, Gold500.copy(alpha = 0.45f), Mint400.copy(alpha = 0.55f)),
                ),
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size * 0.60f)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = Stroke(width = w * 0.13f, cap = StrokeCap.Round)
            drawArc(
                brush = Brush.linearGradient(listOf(Mint400, Gold300)),
                startAngle = 35f,
                sweepAngle = 250f,
                useCenter = false,
                topLeft = Offset(w * 0.08f, h * 0.10f),
                size = Size(w * 0.84f, h * 0.80f),
                style = stroke,
            )
            drawArc(
                brush = Brush.linearGradient(listOf(Gold300, Color.White)),
                startAngle = 215f,
                sweepAngle = 195f,
                useCenter = false,
                topLeft = Offset(w * 0.24f, h * 0.26f),
                size = Size(w * 0.52f, h * 0.48f),
                style = Stroke(width = w * 0.10f, cap = StrokeCap.Round),
            )
            drawCircle(
                color = Gold300,
                radius = w * 0.09f,
                center = Offset(w * 0.78f, h * 0.24f),
            )
        }
    }
}

/** Refined unified header shared across Chats, Statuses, Calls, and Settings tabs. */
@Composable
fun WaslBrandHeader(
    title: String,
    subtitle: String = "",
    showEmblem: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    extraContent: @Composable ColumnScope.() -> Unit = {},
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.045f),
                            MaterialTheme.colorScheme.surface,
                        )
                    )
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showEmblem) {
                    WaslBrandEmblem(size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    content = actions,
                )
            }
            extraContent()
            // Subtle champagne-gold hairline brand signature
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                MaterialTheme.colorScheme.outlineVariant,
                                Gold500.copy(alpha = 0.42f),
                                MaterialTheme.colorScheme.outlineVariant,
                            )
                        )
                    ),
            )
        }
    }
}

@Composable
fun WaslAvatar(
    name: String,
    photoUrl: String = "",
    size: Dp = 52.dp,
    accentIndex: Int = 0,
    showOnline: Boolean = false,
    hasStoryRing: Boolean = false,
    chatType: ChatType = ChatType.DIRECT,
    modifier: Modifier = Modifier,
) {
    val accent = AvatarAccentColors[accentIndex.coerceIn(0, AvatarAccentColors.lastIndex)]
    val ringModifier = if (hasStoryRing) {
        Modifier
            .size(size + 6.dp)
            .border(
                width = 2.5.dp,
                brush = Brush.linearGradient(listOf(Mint400, Gold300, Emerald600)),
                shape = CircleShape,
            )
            .padding(3.dp)
    } else {
        Modifier.size(size)
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = ringModifier
                .clip(CircleShape)
                .background(
                    when (chatType) {
                        ChatType.SELF -> Brush.linearGradient(listOf(Emerald900, Gold500))
                        ChatType.GROUP -> Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.72f)))
                        ChatType.DIRECT -> Brush.linearGradient(listOf(accent, Emerald900))
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                chatType == ChatType.SELF -> {
                    Icon(
                        imageVector = Icons.Filled.Bookmark,
                        contentDescription = "ملاحظاتي المحفوظة",
                        tint = Color.White,
                        modifier = Modifier.size(size * 0.48f),
                    )
                }
                photoUrl.isNotBlank() -> {
                    val imageModel: Any = remember(photoUrl) {
                        if (photoUrl.startsWith("data:image/") && photoUrl.contains(";base64,")) {
                            try {
                                Base64.decode(photoUrl.substringAfter(";base64,"), Base64.DEFAULT)
                            } catch (_: Exception) {
                                photoUrl
                            }
                        } else {
                            photoUrl
                        }
                    }
                    AsyncImage(
                        model = imageModel,
                        contentDescription = name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                chatType == ChatType.GROUP -> {
                    Icon(
                        imageVector = Icons.Filled.Group,
                        contentDescription = name,
                        tint = Color.White,
                        modifier = Modifier.size(size * 0.48f),
                    )
                }
                else -> {
                    val initials = name.trim()
                        .split(" ")
                        .filter { it.isNotBlank() }
                        .take(1)
                        .joinToString("") { it.take(1) }
                        .ifEmpty { "و" }
                    Text(
                        text = initials,
                        color = Color.White,
                        fontSize = (size.value * 0.38f).sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        if (showOnline) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .size((size.value * 0.27f).coerceAtLeast(12f).dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(EmeraldOnline),
            )
        }
    }
}

@Composable
fun DisappearBadge(hours: Long, modifier: Modifier = Modifier) {
    if (hours <= 0L) return
    val label = if (hours == 24L) "24س" else "7ي"
    Surface(
        modifier = modifier,
        color = AmberTimer.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Timer,
                contentDescription = "رسائل مؤقتة",
                tint = AmberTimer,
                modifier = Modifier.size(12.dp),
            )
            Spacer(Modifier.width(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = AmberTimer,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun ChatWallpaperBackground(
    style: WallpaperStyle,
    themeMode: ThemeMode,
    modifier: Modifier = Modifier,
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    Box(modifier = modifier.fillMaxSize()) {
        when (style) {
            WallpaperStyle.ARABESQUE -> {
                AsyncImage(
                    model = if (isDark) R.drawable.img_chat_wallpaper_dark_1797704188747
                    else R.drawable.img_chat_wallpaper_light_1797704189914,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (isDark) 0.92f else 0.96f),
                )
            }
            WallpaperStyle.MINIMAL -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                )
            }
            WallpaperStyle.SOFT_EMERALD -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                if (isDark) listOf(Color(0xFF0A1D1E), Color(0xFF102A2C))
                                else listOf(Color(0xFFEAF5F2), Color(0xFFF6F5F0))
                            )
                        ),
                )
            }
        }
    }
}

fun formatWaslTime(timestamp: Timestamp?): String {
    if (timestamp == null) return "الآن"
    val date = timestamp.toDate()
    val nowCal = Calendar.getInstance()
    val msgCal = Calendar.getInstance().apply { time = date }
    return when {
        nowCal.get(Calendar.YEAR) == msgCal.get(Calendar.YEAR) &&
            nowCal.get(Calendar.DAY_OF_YEAR) == msgCal.get(Calendar.DAY_OF_YEAR) -> {
            SimpleDateFormat("HH:mm", Locale.US).format(date)
        }
        nowCal.get(Calendar.YEAR) == msgCal.get(Calendar.YEAR) &&
            nowCal.get(Calendar.DAY_OF_YEAR) - msgCal.get(Calendar.DAY_OF_YEAR) == 1 -> {
            "أمس"
        }
        else -> {
            SimpleDateFormat("d/M", Locale.US).format(date)
        }
    }
}

fun formatClockTime(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: Date()
    return SimpleDateFormat("HH:mm", Locale.US).format(date)
}

fun formatDuration(seconds: Long): String {
    val total = seconds.coerceAtLeast(0L)
    val mins = total / 60L
    val secs = total % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
