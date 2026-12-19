package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddIcCall
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.unit.dp
import com.example.data.ActiveCallSession
import com.example.data.CallDirection
import com.example.data.CallLogEntry
import com.example.data.CallType
import com.example.data.DirectoryEntry
import com.example.data.UiState
import com.example.ui.components.WaslAvatar
import com.example.ui.components.formatDuration
import com.example.ui.components.formatWaslTime
import com.example.ui.theme.Emerald900
import com.example.ui.theme.Emerald950
import com.example.ui.theme.Mint400
import com.example.ui.theme.RoseMissed
import kotlinx.coroutines.delay

@Composable
fun CallsScreen(
    callsState: UiState<List<CallLogEntry>>,
    directoryState: UiState<List<DirectoryEntry>>,
    onStartCall: (peerId: String, peerName: String, peerPhotoUrl: String, callType: CallType) -> Unit,
    onDeleteCall: (String) -> Unit,
) {
    var missedOnly by remember { mutableStateOf(false) }
    var showDialSheet by remember { mutableStateOf(false) }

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
                                text = "المكالمات",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "سجل المكالمات الصوتية والمرئية",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = !missedOnly,
                            onClick = { missedOnly = false },
                            label = { Text("الكل") },
                        )
                        FilterChip(
                            selected = missedOnly,
                            onClick = { missedOnly = true },
                            label = { Text("الفائتة") },
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            when (callsState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(callsState.message, color = MaterialTheme.colorScheme.error)
                    }
                }
                is UiState.Success -> {
                    val items = if (missedOnly) {
                        callsState.data.filter { it.directionEnum == CallDirection.MISSED }
                    } else {
                        callsState.data
                    }
                    if (items.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "لا توجد مكالمات مسجلة بعد.\nاضغط على زر المكالمة الجديدة لبدء اتصال صوتي أو مرئي.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
                        ) {
                            items(items, key = { it.id }) { entry ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        WaslAvatar(entry.peerName, entry.peerPhotoUrl, size = 48.dp)
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.peerName,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = if (entry.directionEnum == CallDirection.MISSED) RoseMissed
                                                else MaterialTheme.colorScheme.onSurface,
                                            )
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                val dirIcon = when (entry.directionEnum) {
                                                    CallDirection.OUTGOING -> Icons.AutoMirrored.Filled.CallMade
                                                    CallDirection.INCOMING -> Icons.AutoMirrored.Filled.CallReceived
                                                    CallDirection.MISSED -> Icons.AutoMirrored.Filled.CallMissed
                                                }
                                                Icon(
                                                    dirIcon,
                                                    contentDescription = null,
                                                    tint = if (entry.directionEnum == CallDirection.MISSED) RoseMissed else Mint400,
                                                    modifier = Modifier.size(15.dp),
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = "${formatWaslTime(entry.createdAt)} • ${formatDuration(entry.durationSec)}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                onStartCall(entry.peerId, entry.peerName, entry.peerPhotoUrl, entry.callTypeEnum)
                                            },
                                        ) {
                                            Icon(
                                                imageVector = if (entry.callTypeEnum == CallType.VIDEO) Icons.Filled.Videocam else Icons.Filled.Call,
                                                contentDescription = "إعادة الاتصال",
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        IconButton(onClick = { onDeleteCall(entry.id) }) {
                                            Icon(
                                                Icons.Filled.DeleteOutline,
                                                contentDescription = "حذف السجل",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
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

        FloatingActionButton(
            onClick = { showDialSheet = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(20.dp)
                .testTag("new_call_fab"),
        ) {
            Icon(Icons.Filled.AddIcCall, contentDescription = "مكالمة جديدة")
        }
    }

    if (showDialSheet) {
        NewCallSheet(
            directoryState = directoryState,
            onDismiss = { showDialSheet = false },
            onCall = { id, name, photo, type ->
                showDialSheet = false
                onStartCall(id, name, photo, type)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewCallSheet(
    directoryState: UiState<List<DirectoryEntry>>,
    onDismiss: () -> Unit,
    onCall: (String, String, String, CallType) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text("بدء مكالمة جديدة", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WaslAvatar("اختبار الصوت", size = 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("غرفة اختبار الاتصال", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onCall("wasl_echo", "غرفة اختبار الاتصال", "", CallType.AUDIO) }) {
                        Icon(Icons.Filled.Call, contentDescription = "مكالمة صوتية", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { onCall("wasl_echo", "غرفة اختبار الاتصال", "", CallType.VIDEO) }) {
                        Icon(Icons.Filled.Videocam, contentDescription = "مكالمة فيديو", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if (directoryState is UiState.Success && directoryState.data.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                directoryState.data.forEach { entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WaslAvatar(entry.displayName, entry.photoUrl, size = 44.dp, showOnline = entry.online)
                        Spacer(Modifier.width(12.dp))
                        Text(entry.displayName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onCall(entry.userId, entry.displayName, entry.photoUrl, CallType.AUDIO) }) {
                            Icon(Icons.Filled.Call, contentDescription = "مكالمة صوتية", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { onCall(entry.userId, entry.displayName, entry.photoUrl, CallType.VIDEO) }) {
                            Icon(Icons.Filled.Videocam, contentDescription = "مكالمة فيديو", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ActiveCallOverlay(
    session: ActiveCallSession,
    onEndCall: () -> Unit,
) {
    var elapsed by remember { mutableLongStateOf(0L) }
    var muted by remember { mutableStateOf(false) }
    var speaker by remember { mutableStateOf(true) }
    var cameraOff by remember { mutableStateOf(session.callType == CallType.AUDIO) }

    LaunchedEffect(session.startTimeMillis) {
        while (true) {
            elapsed = (System.currentTimeMillis() - session.startTimeMillis) / 1000L
            delay(1000L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Emerald950, Emerald900, Color(0xFF061617))))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp),
    ) {
        Column(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = if (session.callType == CallType.VIDEO) "مكالمة فيديو وصل" else "مكالمة صوتية وصل",
                style = MaterialTheme.typography.labelLarge,
                color = Mint400,
            )
            Spacer(Modifier.height(28.dp))
            WaslAvatar(
                name = session.peerName,
                photoUrl = session.peerPhotoUrl,
                size = 116.dp,
                hasStoryRing = true,
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = session.peerName,
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (elapsed < 2L) "جارٍ الاتصال…" else formatDuration(elapsed),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.8f),
            )
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                CallControlCircle(
                    active = muted,
                    icon = if (muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                    label = "كتم",
                ) { muted = !muted }
                CallControlCircle(
                    active = speaker,
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    label = "السماعة",
                ) { speaker = !speaker }
                if (session.callType == CallType.VIDEO) {
                    CallControlCircle(
                        active = cameraOff,
                        icon = if (cameraOff) Icons.Filled.VideocamOff else Icons.Filled.Videocam,
                        label = "الكاميرا",
                    ) { cameraOff = !cameraOff }
                }
            }

            Surface(
                onClick = onEndCall,
                color = RoseMissed,
                shape = CircleShape,
                modifier = Modifier.size(68.dp).testTag("end_call_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.CallEnd, contentDescription = "إنهاء المكالمة", tint = Color.White, modifier = Modifier.size(30.dp))
                }
            }
        }
    }
}

@Composable
private fun CallControlCircle(
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            color = if (active) Color.White else Color.White.copy(alpha = 0.16f),
            shape = CircleShape,
            modifier = Modifier.size(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) Emerald950 else Color.White,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
    }
}
