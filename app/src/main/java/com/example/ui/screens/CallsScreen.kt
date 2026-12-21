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
import android.media.RingtoneManager
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import com.example.data.ActiveCallSession
import com.example.data.CallDirection
import com.example.data.CallLogEntry
import com.example.data.CallType
import com.example.data.DirectoryEntry
import com.example.data.LiveCallSignal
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
            Text("بدء مكالمة صوتية جديدة", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            when (directoryState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Text(directoryState.message, color = MaterialTheme.colorScheme.error)
                }
                is UiState.Success -> {
                    if (directoryState.data.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "لا توجد جهات اتصال في قائمتك الخاصة بعد.\nأضف أصدقاءك بالمعرّف (@handle) أو رمز الدعوة من تبويب «الدردشات» لبدء المكالمة الصوتية.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(18.dp),
                            )
                        }
                    } else {
                        directoryState.data.forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WaslAvatar(entry.displayName, entry.photoUrl, size = 44.dp, showOnline = entry.online)
                                Spacer(Modifier.width(12.dp))
                                Text(entry.displayName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                IconButton(
                                    onClick = { onCall(entry.userId, entry.displayName, entry.photoUrl, CallType.AUDIO) },
                                    modifier = Modifier.testTag("dial_peer_audio_${entry.userId}"),
                                ) {
                                    Icon(Icons.Filled.Call, contentDescription = "مكالمة صوتية", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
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
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onEndCall: () -> Unit,
) {
    var elapsed by remember { mutableLongStateOf(0L) }

    LaunchedEffect(session.connectedAtMillis, session.isConnected) {
        val anchor = session.connectedAtMillis ?: return@LaunchedEffect
        while (session.isConnected) {
            elapsed = ((System.currentTimeMillis() - anchor) / 1000L).coerceAtLeast(0L)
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
                text = "مكالمة صوتية وصل",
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
                text = if (session.isConnected) formatDuration(elapsed) else session.statusLabel,
                style = MaterialTheme.typography.titleMedium,
                color = if (session.isConnected) Mint400 else Color.White.copy(alpha = 0.85f),
            )
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                CallControlCircle(
                    active = session.muted,
                    icon = if (session.muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                    label = if (session.muted) "مكتوم" else "كتم",
                    onClick = onToggleMute,
                )
                CallControlCircle(
                    active = session.speakerOn,
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    label = "السماعة",
                    onClick = onToggleSpeaker,
                )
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
fun IncomingCallOverlay(
    signal: LiveCallSignal,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val context = LocalContext.current
    DisposableEffect(signal.callId) {
        val ringtone = try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            RingtoneManager.getRingtone(context.applicationContext, uri)?.apply {
                audioAttributes = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                play()
            }
        } catch (_: Exception) {
            null
        }
        onDispose {
            try {
                ringtone?.stop()
            } catch (_: Exception) {
            }
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "incoming_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse_scale",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Emerald950, Emerald900, Color(0xFF061617))))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp),
    ) {
        Column(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "مكالمة صوتية واردة…",
                style = MaterialTheme.typography.titleMedium,
                color = Mint400,
            )
            Spacer(Modifier.height(34.dp))
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(144.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(Mint400.copy(alpha = 0.22f)),
                )
                WaslAvatar(
                    name = signal.callerName.ifBlank { "مستخدم وصل" },
                    photoUrl = signal.callerPhotoUrl,
                    size = 116.dp,
                    hasStoryRing = true,
                )
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = signal.callerName.ifBlank { "مستخدم وصل" },
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 36.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    onClick = onDecline,
                    color = RoseMissed,
                    shape = CircleShape,
                    modifier = Modifier.size(72.dp).testTag("decline_call_button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.CallEnd, contentDescription = "رفض المكالمة", tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("رفض", style = MaterialTheme.typography.titleSmall, color = Color.White)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    onClick = onAccept,
                    color = Color(0xFF1E9E63),
                    shape = CircleShape,
                    modifier = Modifier.size(72.dp).testTag("accept_call_button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Call, contentDescription = "رد على المكالمة", tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("رد", style = MaterialTheme.typography.titleSmall, color = Color.White)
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
