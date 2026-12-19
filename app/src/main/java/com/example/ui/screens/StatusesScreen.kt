package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.StatusPost
import com.example.data.UiState
import com.example.ui.components.WaslAvatar
import com.example.ui.components.formatWaslTime
import com.example.ui.theme.RoseMissed
import com.example.ui.theme.StatusPalettePairs
import kotlinx.coroutines.delay

@Composable
fun StatusesScreen(
    statusesState: UiState<List<StatusPost>>,
    currentUserId: String,
    currentDisplayName: String,
    currentPhotoUrl: String,
    onPostStatus: (caption: String, paletteIndex: Int) -> Unit,
    onToggleLike: (StatusPost) -> Unit,
    onDeleteStatus: (String) -> Unit,
) {
    var showCreateSheet by remember { mutableStateOf(false) }
    var viewingStatus by remember { mutableStateOf<StatusPost?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "الحالات",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "شارك لحظاتك وأفكارك بتصاميم فاخرة",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            // My Status Quick Card
            Surface(
                onClick = { showCreateSheet = true },
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("add_status_card"),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        WaslAvatar(
                            name = currentDisplayName,
                            photoUrl = currentPhotoUrl,
                            size = 54.dp,
                            hasStoryRing = true,
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = "إضافة حالة",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("حالتي الجديدة", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "اضغط لكتابة حالة نصية متدرجة الألوان",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            when (statusesState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(statusesState.message, color = MaterialTheme.colorScheme.error)
                    }
                }
                is UiState.Success -> {
                    if (statusesState.data.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "لا توجد حالات منشورة حالياً. كن أول من يشارك لحظة جميلة على وصل!",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 160.dp),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 4.dp,
                                bottom = 96.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(statusesState.data, key = { it.id }) { status ->
                                val palette = StatusPalettePairs[status.paletteIndex.toInt().coerceIn(0, StatusPalettePairs.lastIndex)]
                                val liked = currentUserId in status.likedBy
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(210.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(Brush.linearGradient(listOf(palette.first, palette.second)))
                                        .clickable { viewingStatus = status }
                                        .padding(14.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.align(Alignment.TopStart),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        WaslAvatar(
                                            name = status.authorName,
                                            photoUrl = status.authorPhotoUrl,
                                            size = 34.dp,
                                            hasStoryRing = true,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = status.authorName,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = formatWaslTime(status.createdAt),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White.copy(alpha = 0.78f),
                                            )
                                        }
                                    }

                                    Text(
                                        text = status.caption,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        textAlign = TextAlign.Center,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.align(Alignment.Center),
                                    )

                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Surface(
                                            onClick = { onToggleLike(status) },
                                            color = Color.Black.copy(alpha = 0.25f),
                                            shape = RoundedCornerShape(999.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    imageVector = if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                                    contentDescription = "إعجاب",
                                                    tint = if (liked) RoseMissed else Color.White,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = "${status.likedBy.size}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White,
                                                )
                                            }
                                        }
                                        if (status.authorId == currentUserId) {
                                            IconButton(onClick = { onDeleteStatus(status.id) }) {
                                                Icon(
                                                    Icons.Filled.DeleteOutline,
                                                    contentDescription = "حذف الحالة",
                                                    tint = Color.White.copy(alpha = 0.9f),
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateSheet = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(20.dp)
                .testTag("new_status_fab"),
        ) {
            Icon(Icons.Filled.Add, contentDescription = "حالة جديدة")
        }
    }

    if (showCreateSheet) {
        CreateStatusSheet(
            onDismiss = { showCreateSheet = false },
            onPublish = { caption, paletteIndex ->
                showCreateSheet = false
                onPostStatus(caption, paletteIndex)
            },
        )
    }

    viewingStatus?.let { status ->
        val fresh = (statusesState as? UiState.Success)?.data?.firstOrNull { it.id == status.id } ?: status
        StatusViewerDialog(
            status = fresh,
            isLiked = currentUserId in fresh.likedBy,
            onToggleLike = { onToggleLike(fresh) },
            onDismiss = { viewingStatus = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateStatusSheet(
    onDismiss: () -> Unit,
    onPublish: (String, Int) -> Unit,
) {
    var caption by remember { mutableStateOf("") }
    var selectedPalette by remember { mutableIntStateOf(0) }
    val pair = StatusPalettePairs[selectedPalette]

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("نشر حالة جديدة", style = MaterialTheme.typography.headlineSmall)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(pair.first, pair.second)))
                    .padding(18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = caption.ifBlank { "معاينة حالتك ستظهر هنا…" },
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White.copy(alpha = if (caption.isBlank()) 0.65f else 1f),
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                StatusPalettePairs.forEachIndexed { idx, colors ->
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { selectedPalette = idx }
                            .padding(4.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(colors.first, colors.second)))
                            .then(
                                if (selectedPalette == idx) {
                                    Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                } else Modifier,
                            ),
                    )
                }
            }
            OutlinedTextField(
                value = caption,
                onValueChange = { caption = it.take(280) },
                label = { Text("ماذا يدور في خاطرك؟") },
                shape = RoundedCornerShape(16.dp),
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("status_caption_input"),
            )
            Button(
                onClick = { onPublish(caption.trim(), selectedPalette) },
                enabled = caption.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("publish_status_button"),
            ) {
                Text("نشر الحالة")
            }
        }
    }
}

@Composable
private fun StatusViewerDialog(
    status: StatusPost,
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = StatusPalettePairs[status.paletteIndex.toInt().coerceIn(0, StatusPalettePairs.lastIndex)]
    var progress by remember { mutableFloatStateOf(0f) }
    val animatedProgress by animateFloatAsState(progress, label = "story_progress")

    LaunchedEffect(status.id) {
        val steps = 60
        repeat(steps) {
            delay(100L)
            progress = (it + 1) / steps.toFloat()
        }
        onDismiss()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(palette.first, palette.second)))
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(20.dp),
        ) {
            Column(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.28f),
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WaslAvatar(status.authorName, status.authorPhotoUrl, size = 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(status.authorName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                        Text(formatWaslTime(status.createdAt), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "إغلاق", tint = Color.White)
                    }
                }
            }

            Text(
                text = status.caption,
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 12.dp),
            )

            Surface(
                onClick = onToggleLike,
                color = Color.Black.copy(alpha = 0.28f),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "إعجاب",
                        tint = if (isLiked) RoseMissed else Color.White,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isLiked) "أعجبتك (${status.likedBy.size})" else "إعجاب (${status.likedBy.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                    )
                }
            }
        }
    }
}
