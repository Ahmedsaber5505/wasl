package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.CallType
import com.example.data.ChatMessage
import com.example.data.ChatThread
import com.example.data.ChatType
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.example.data.LocationShareHelper
import com.example.data.MediaFileManager
import com.example.data.MessageType
import com.example.data.PdfFileManager
import com.example.data.PresenceUtils
import com.example.data.RecordedVoiceClip
import com.google.firebase.Timestamp
import com.example.data.ThemeMode
import com.example.data.UiState
import com.example.data.VoiceAudioManager
import com.example.data.WallpaperStyle
import java.io.File
import com.example.ui.components.ChatWallpaperBackground
import com.example.ui.components.WaslAvatar
import com.example.ui.components.formatClockTime
import com.example.ui.components.formatDuration
import com.example.ui.theme.AmberTimer
import com.example.ui.theme.Gold300
import com.example.ui.theme.Gold500
import com.example.ui.theme.IncomingBubbleDark
import com.example.ui.theme.IncomingBubbleLight
import com.example.ui.theme.Mint400
import com.example.ui.theme.OutgoingBubbleDark
import com.example.ui.theme.OutgoingBubbleEndDark
import com.example.ui.theme.OutgoingBubbleEndLight
import com.example.ui.theme.OutgoingBubbleLight
import com.example.ui.theme.OutgoingBubbleStartDark
import com.example.ui.theme.OutgoingBubbleStartLight
import com.example.ui.theme.RoseMissed
import kotlinx.coroutines.delay

@Composable
fun ChatRoomScreen(
    chat: ChatThread,
    messagesState: UiState<List<ChatMessage>>,
    currentUserId: String,
    themeMode: ThemeMode,
    wallpaperStyle: WallpaperStyle,
    peerOnline: Boolean = false,
    peerLastSeen: Timestamp? = null,
    onBack: () -> Unit,
    onSendMessage: (
        type: MessageType,
        text: String,
        replyTo: ChatMessage?,
        voiceDurationSec: Long,
        localAudioPath: String,
        pollOptions: List<String>,
        checklistItems: List<String>,
    ) -> Unit,
    onToggleReaction: (ChatMessage, String) -> Unit,
    onVotePoll: (ChatMessage, Int) -> Unit,
    onToggleChecklist: (ChatMessage, Int) -> Unit,
    onTogglePin: (ChatMessage) -> Unit,
    onEditMessage: (String, String) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onUpdateDisappearTimer: (Long) -> Unit,
    onDeleteChat: () -> Unit,
    onStartCall: (CallType) -> Unit,
    onShowMessage: (String) -> Unit,
    isUploadingPdf: Boolean = false,
    downloadingPdfIds: Set<String> = emptySet(),
    onSendPdf: (Uri, ChatMessage?) -> Unit = { _, _ -> },
    onOpenPdf: (ChatMessage, Boolean) -> Unit = { _, _ -> },
    isUploadingVoice: Boolean = false,
    downloadingVoiceIds: Set<String> = emptySet(),
    onSendVoice: (RecordedVoiceClip, ChatMessage?) -> Unit = { _, _ -> },
    onResolveVoice: (ChatMessage, (File) -> Unit) -> Unit = { _, _ -> },
    isUploadingMedia: Boolean = false,
    uploadingMediaLabel: String = "",
    downloadingMediaIds: Set<String> = emptySet(),
    onSendImage: (Uri, ChatMessage?) -> Unit = { _, _ -> },
    onSendVideo: (Uri, ChatMessage?) -> Unit = { _, _ -> },
    onResolveMedia: (ChatMessage, Boolean, (File) -> Unit) -> Unit = { _, _, _ -> },
    onSaveMedia: (ChatMessage) -> Unit = {},
    onShareMedia: (ChatMessage) -> Unit = {},
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val audioManager = remember(context) { VoiceAudioManager(context) }
    var playingMessageId by remember { mutableStateOf<String?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableLongStateOf(0L) }

    DisposableEffect(Unit) {
        onDispose { audioManager.release() }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordSeconds = 0L
            while (true) {
                delay(1000L)
                recordSeconds += 1L
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val started = audioManager.startRecording()
            if (started) isRecording = true
            else onShowMessage("تعذّر تشغيل الميكروفون حالياً.")
        } else {
            onShowMessage("يرجى السماح بصلاحية الميكروفون لتسجيل الرسائل الصوتية.")
        }
    }

    var inputText by remember { mutableStateOf("") }
    var replyingTo by remember { mutableStateOf<ChatMessage?>(null) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var actionMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showPollSheet by remember { mutableStateOf(false) }
    var showChecklistSheet by remember { mutableStateOf(false) }
    var showLocationSheet by remember { mutableStateOf(false) }
    var showEventSheet by remember { mutableStateOf(false) }

    var viewingMedia by remember { mutableStateOf<Pair<ChatMessage, File>?>(null) }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onSendPdf(uri, replyingTo)
            replyingTo = null
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onSendImage(uri, replyingTo)
            replyingTo = null
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onSendVideo(uri, replyingTo)
            replyingTo = null
        }
    }

    val listState = rememberLazyListState()
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
    ) {
        // Top Header Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("chat_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                    WaslAvatar(
                        name = chat.title,
                        photoUrl = chat.peerPhotoUrl,
                        size = 42.dp,
                        accentIndex = chat.accentIndex.toInt(),
                        showOnline = chat.typeEnum == ChatType.DIRECT && peerOnline,
                        chatType = chat.typeEnum,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = chat.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subtitle = when {
                            chat.typeEnum == ChatType.SELF -> "مساحتك السحابية الخاصة"
                            chat.disappearHours > 0L -> "رسائل مؤقتة (${if (chat.disappearHours == 24L) "24 ساعة" else "7 أيام"})"
                            chat.typeEnum == ChatType.GROUP -> "${chat.memberUids.size} مشارك"
                            else -> PresenceUtils.formatStatusLabel(peerOnline, peerLastSeen)
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                chat.disappearHours > 0L -> AmberTimer
                                chat.typeEnum == ChatType.DIRECT && peerOnline -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (chat.typeEnum == ChatType.DIRECT) {
                        IconButton(
                            onClick = { onStartCall(CallType.AUDIO) },
                            modifier = Modifier.testTag("chat_audio_call_button"),
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = "مكالمة صوتية")
                        }
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "المزيد")
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("رسائل مؤقتة: إيقاف") },
                                leadingIcon = { Icon(Icons.Filled.Timer, contentDescription = null) },
                                onClick = { menuExpanded = false; onUpdateDisappearTimer(0L) },
                            )
                            DropdownMenuItem(
                                text = { Text("رسائل مؤقتة: 24 ساعة") },
                                leadingIcon = { Icon(Icons.Filled.Timer, contentDescription = null, tint = AmberTimer) },
                                onClick = { menuExpanded = false; onUpdateDisappearTimer(24L) },
                            )
                            DropdownMenuItem(
                                text = { Text("رسائل مؤقتة: 7 أيام") },
                                leadingIcon = { Icon(Icons.Filled.Timer, contentDescription = null, tint = AmberTimer) },
                                onClick = { menuExpanded = false; onUpdateDisappearTimer(168L) },
                            )
                            if (chat.createdBy == currentUserId && chat.typeEnum != ChatType.SELF) {
                                DropdownMenuItem(
                                    text = { Text("حذف المحادثة", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                    },
                                    onClick = { menuExpanded = false; onDeleteChat() },
                                )
                            }
                        }
                    }
                }

                // Golden Pinned Message Banner
                AnimatedVisibility(visible = chat.pinnedMessageText.isNotBlank()) {
                    Surface(
                        color = Gold500.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PushPin,
                                contentDescription = "رسالة مثبّتة",
                                tint = Gold500,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = chat.pinnedMessageText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        // Messages Area with Wallpaper
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            ChatWallpaperBackground(style = wallpaperStyle, themeMode = themeMode)

            when (messagesState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(messagesState.message, color = MaterialTheme.colorScheme.error)
                    }
                }
                is UiState.Success -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            MessageBubble(
                                message = msg,
                                isMine = msg.senderId == currentUserId,
                                isGroup = chat.typeEnum == ChatType.GROUP,
                                isDark = isDark,
                                currentUserId = currentUserId,
                                isPlayingVoice = playingMessageId == msg.id,
                                isDownloadingVoice = msg.id in downloadingVoiceIds,
                                isDownloadingPdf = msg.id in downloadingPdfIds,
                                isDownloadingMedia = msg.id in downloadingMediaIds,
                                onToggleVoice = {
                                    if (playingMessageId == msg.id) {
                                        audioManager.stopPlayback()
                                        playingMessageId = null
                                    } else {
                                        onResolveVoice(msg) { file ->
                                            val started = audioManager.togglePlayback(file.absolutePath) {
                                                playingMessageId = null
                                            }
                                            playingMessageId = if (started) msg.id else null
                                            if (!started) {
                                                onShowMessage("تعذّر تشغيل الرسالة الصوتية على هذا الجهاز.")
                                            }
                                        }
                                    }
                                },
                                onOpenPdf = { share -> onOpenPdf(msg, share) },
                                onResolveMedia = { silent, onReady -> onResolveMedia(msg, silent, onReady) },
                                onOpenMedia = { file -> viewingMedia = msg to file },
                                onSaveMedia = { onSaveMedia(msg) },
                                onVotePoll = { idx -> onVotePoll(msg, idx) },
                                onToggleChecklist = { idx -> onToggleChecklist(msg, idx) },
                                onLongPressOrTap = { actionMessage = msg },
                            )
                        }
                    }
                }
            }
        }

        // Upload Progress Bar (PDF, Voice, Image, or Video)
        AnimatedVisibility(visible = isUploadingPdf || isUploadingVoice || isUploadingMedia) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = when {
                            isUploadingMedia -> uploadingMediaLabel.ifBlank { "جارٍ رفع الوسائط…" }
                            isUploadingPdf -> "جارٍ رفع وإرسال ملف PDF…"
                            else -> "جارٍ رفع وإرسال الرسالة الصوتية…"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // Reply / Edit Preview Bar
        AnimatedVisibility(visible = replyingTo != null || editingMessage != null) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(34.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (editingMessage != null) "تعديل الرسالة"
                            else "الرد على ${replyingTo?.senderName.orEmpty()}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = (editingMessage ?: replyingTo)?.text.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = {
                        replyingTo = null
                        editingMessage = null
                        inputText = ""
                    }) {
                        Icon(Icons.Filled.Close, contentDescription = "إلغاء")
                    }
                }
            }
        }

        // Composer Bar (Voice Recording OR Text Input)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isRecording) {
                    IconButton(
                        onClick = {
                            audioManager.cancelRecording()
                            isRecording = false
                        },
                    ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "إلغاء التسجيل", tint = RoseMissed)
                    }
                    Surface(
                        color = RoseMissed.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(RoseMissed),
                            )
                            Text(
                                text = "جارٍ التسجيل… ${formatDuration(recordSeconds)}",
                                style = MaterialTheme.typography.titleSmall,
                                color = RoseMissed,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        onClick = {
                            val clip = audioManager.stopRecording()
                            isRecording = false
                            if (clip != null) {
                                onSendVoice(clip, replyingTo)
                                replyingTo = null
                            }
                        },
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Stop, contentDescription = "إرسال الصوت", tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                } else {
                    IconButton(
                        onClick = { showAttachSheet = true },
                        modifier = Modifier.testTag("attach_menu_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "إرفاق محتوى تفاعلي")
                    }

                    TextField(
                        value = inputText,
                        onValueChange = { inputText = it.take(1500) },
                        placeholder = { Text("اكتب رسالة…") },
                        maxLines = 4,
                        shape = RoundedCornerShape(24.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_message_input"),
                    )

                    Spacer(Modifier.width(8.dp))

                    if (inputText.isNotBlank()) {
                        Surface(
                            onClick = {
                                val text = inputText.trim()
                                val editTarget = editingMessage
                                if (editTarget != null) {
                                    onEditMessage(editTarget.id, text)
                                    editingMessage = null
                                } else {
                                    onSendMessage(
                                        MessageType.TEXT,
                                        text,
                                        replyingTo,
                                        0L,
                                        "",
                                        emptyList(),
                                        emptyList(),
                                    )
                                    replyingTo = null
                                }
                                inputText = ""
                            },
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("send_message_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "إرسال",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    } else {
                        Surface(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    val started = audioManager.startRecording()
                                    if (started) isRecording = true
                                    else onShowMessage("تعذّر بدء التسجيل الصوتي.")
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("record_voice_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Mic,
                                    contentDescription = "تسجيل رسالة صوتية",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    actionMessage?.let { msg ->
        MessageActionsSheet(
            message = msg,
            isMine = msg.senderId == currentUserId,
            onDismiss = { actionMessage = null },
            onReact = { emoji -> onToggleReaction(msg, emoji) },
            onReply = { replyingTo = msg; editingMessage = null },
            onPin = { onTogglePin(msg) },
            onEdit = { editingMessage = msg; replyingTo = null; inputText = msg.text },
            onDelete = { onDeleteMessage(msg.id) },
        )
    }

    if (showAttachSheet) {
        AttachMenuSheet(
            onDismiss = { showAttachSheet = false },
            onPickImage = {
                imagePickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onPickVideo = {
                videoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                )
            },
            onPickPdf = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
            onPickPoll = { showPollSheet = true },
            onPickChecklist = { showChecklistSheet = true },
            onPickLocation = { showLocationSheet = true },
            onPickEvent = { showEventSheet = true },
        )
    }

    viewingMedia?.let { (mediaMsg, mediaFile) ->
        if (mediaMsg.typeEnum == MessageType.VIDEO) {
            VideoViewerDialog(
                file = mediaFile,
                title = mediaMsg.fileName.ifBlank { "فيديو" },
                onDismiss = { viewingMedia = null },
                onSave = { onSaveMedia(mediaMsg) },
                onShare = { onShareMedia(mediaMsg) },
            )
        } else {
            ImageViewerDialog(
                file = mediaFile,
                title = mediaMsg.fileName.ifBlank { "صورة" },
                onDismiss = { viewingMedia = null },
                onSave = { onSaveMedia(mediaMsg) },
                onShare = { onShareMedia(mediaMsg) },
            )
        }
    }

    if (showPollSheet) {
        CreatePollSheet(
            onDismiss = { showPollSheet = false },
            onSubmit = { q, opts ->
                onSendMessage(MessageType.POLL, q, null, 0L, "", opts, emptyList())
            },
        )
    }

    if (showChecklistSheet) {
        CreateChecklistSheet(
            onDismiss = { showChecklistSheet = false },
            onSubmit = { t, items ->
                onSendMessage(MessageType.CHECKLIST, t, null, 0L, "", emptyList(), items)
            },
        )
    }

    if (showLocationSheet) {
        ShareLocationSheet(
            onDismiss = { showLocationSheet = false },
            onSubmit = { onSendMessage(MessageType.LOCATION, it, null, 0L, "", emptyList(), emptyList()) },
            onShowMessage = onShowMessage,
        )
    }

    if (showEventSheet) {
        CreateCardMessageSheet(
            titleLabel = "إنشاء موعد وتذكير",
            placeholder = "مثال: اجتماع الفريق - الخميس 7 مساءً",
            buttonLabel = "إرسال الموعد",
            onDismiss = { showEventSheet = false },
            onSubmit = { onSendMessage(MessageType.EVENT, it, null, 0L, "", emptyList(), emptyList()) },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessage,
    isMine: Boolean,
    isGroup: Boolean,
    isDark: Boolean,
    currentUserId: String,
    isPlayingVoice: Boolean,
    isDownloadingVoice: Boolean,
    isDownloadingPdf: Boolean,
    isDownloadingMedia: Boolean,
    onToggleVoice: () -> Unit,
    onOpenPdf: (Boolean) -> Unit,
    onResolveMedia: (Boolean, (File) -> Unit) -> Unit,
    onOpenMedia: (File) -> Unit,
    onSaveMedia: () -> Unit,
    onVotePoll: (Int) -> Unit,
    onToggleChecklist: (Int) -> Unit,
    onLongPressOrTap: () -> Unit,
) {
    val incomingColor = if (isDark) IncomingBubbleDark else IncomingBubbleLight
    val textColor = if (isMine) Color.White else MaterialTheme.colorScheme.onSurface
    val metaColor = if (isMine) Color.White.copy(alpha = 0.76f) else MaterialTheme.colorScheme.onSurfaceVariant

    val bubbleShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = if (isMine) 6.dp else 20.dp,
        bottomEnd = if (isMine) 20.dp else 6.dp,
    )

    val outgoingBrush = remember(isDark) {
        if (isDark) {
            Brush.linearGradient(listOf(OutgoingBubbleStartDark, OutgoingBubbleEndDark))
        } else {
            Brush.linearGradient(listOf(OutgoingBubbleStartLight, OutgoingBubbleEndLight))
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.Start else Alignment.End,
    ) {
        Surface(
            color = if (isMine) Color.Transparent else incomingColor,
            shape = bubbleShape,
            tonalElevation = if (isMine) 0.dp else 1.dp,
            shadowElevation = if (isMine) 2.dp else 1.dp,
            border = if (isMine) {
                BorderStroke(
                    width = 0.8.dp,
                    color = Gold300.copy(alpha = if (isDark) 0.22f else 0.18f),
                )
            } else {
                BorderStroke(
                    width = 0.8.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.55f else 0.75f),
                )
            },
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(bubbleShape)
                .then(
                    if (isMine) Modifier.background(brush = outgoingBrush, shape = bubbleShape)
                    else Modifier,
                )
                .combinedClickable(
                    onClick = onLongPressOrTap,
                    onLongClick = onLongPressOrTap,
                ),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (isGroup && !isMine) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelMedium,
                        color = Mint400,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                }

                // Reply Quote Preview with vertical accent bar
                if (message.replyToText.isNotBlank()) {
                    Surface(
                        color = if (isMine) Color.Black.copy(alpha = 0.2f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(if (isMine) Gold300 else MaterialTheme.colorScheme.primary),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = message.replyToSender,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isMine) Gold300 else MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = message.replyToText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = metaColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                if (message.deleted) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = metaColor,
                        fontStyle = FontStyle.Italic,
                    )
                } else {
                    when (message.typeEnum) {
                        MessageType.TEXT -> {
                            Text(
                                text = message.text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = textColor,
                            )
                        }
                        MessageType.VOICE -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    onClick = onToggleVoice,
                                    enabled = !isDownloadingVoice,
                                    shape = CircleShape,
                                    color = if (isMine) Color.White.copy(alpha = 0.22f)
                                    else MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("voice_play_button"),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (isDownloadingVoice) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                strokeWidth = 2.dp,
                                                color = if (isMine) Color.White else MaterialTheme.colorScheme.primary,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (isPlayingVoice) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                                contentDescription = "تشغيل الصوت",
                                                tint = if (isMine) Color.White else MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        repeat(14) { idx ->
                                            val h = listOf(10, 18, 26, 14, 24, 12, 22, 28, 16, 20, 12, 24, 18, 10)[idx]
                                            Box(
                                                modifier = Modifier
                                                    .padding(horizontal = 1.5.dp)
                                                    .width(3.dp)
                                                    .height(h.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(
                                                        if (isPlayingVoice) Gold300
                                                        else if (isMine) Color.White.copy(alpha = 0.85f)
                                                        else MaterialTheme.colorScheme.primary,
                                                    ),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = if (isDownloadingVoice) "جارٍ تنزيل الصوت…" else formatDuration(message.voiceDurationSec),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = metaColor,
                                    )
                                }
                            }
                        }
                        MessageType.POLL -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Poll, contentDescription = null, tint = if (isMine) Gold300 else MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(message.text, style = MaterialTheme.typography.titleSmall, color = textColor)
                                }
                                val totalVotes = message.pollVotes.size.coerceAtLeast(1)
                                val myVote = message.pollVotes[currentUserId]
                                message.pollOptions.forEachIndexed { idx, opt ->
                                    val count = message.pollVotes.values.count { it == idx.toString() }
                                    val ratio by animateFloatAsState(
                                        targetValue = if (message.pollVotes.isEmpty()) 0f else count.toFloat() / totalVotes,
                                        label = "poll_bar",
                                    )
                                    val isSelected = myVote == idx.toString()
                                    Surface(
                                        onClick = { onVotePoll(idx) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isMine) Color.White.copy(alpha = 0.14f)
                                        else MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.fillMaxWidth().height(42.dp),
                                    ) {
                                        Box(modifier = Modifier.fillMaxSize()) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .fillMaxWidth(ratio)
                                                    .background(
                                                        if (isSelected) Mint400.copy(alpha = 0.45f)
                                                        else Gold300.copy(alpha = 0.25f),
                                                    ),
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = if (isSelected) "✓ $opt" else opt,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = textColor,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                )
                                                Text("$count", style = MaterialTheme.typography.labelSmall, color = metaColor)
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = "${message.pollVotes.size} تصويت",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = metaColor,
                                )
                            }
                        }
                        MessageType.CHECKLIST -> {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(message.text, style = MaterialTheme.typography.titleSmall, color = textColor)
                                message.checklistItems.forEachIndexed { idx, item ->
                                    val done = idx.toString() in message.checklistDone
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { onToggleChecklist(idx) }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = if (done) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                                            contentDescription = item,
                                            tint = if (done) Mint400 else textColor,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = item,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (done) metaColor else textColor,
                                            textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                                        )
                                    }
                                }
                                Text(
                                    text = "${message.checklistDone.size}/${message.checklistItems.size} مكتمل",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isMine) Gold300 else MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        MessageType.LOCATION -> {
                            val parsedLoc = LocationShareHelper.parseLocationMessage(message.text)
                            val bubbleContext = LocalContext.current
                            Surface(
                                onClick = {
                                    LocationShareHelper.openInMaps(bubbleContext, message.text)
                                        .onFailure { /* handled safely by Maps fallback */ }
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isMine) Color.Black.copy(alpha = 0.16f)
                                else Color(0xFF2B6CB0).copy(alpha = 0.08f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("location_message_card"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF2B6CB0).copy(alpha = if (isMine) 0.35f else 0.18f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Filled.LocationOn,
                                            contentDescription = "فتح في الخرائط",
                                            tint = if (isMine) Color.White else Color(0xFF2B6CB0),
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "موقع على الخرائط",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = metaColor,
                                        )
                                        Text(
                                            text = parsedLoc.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = textColor,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "اضغط للفتح في خرائط Google",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isMine) Gold300 else Color(0xFF2B6CB0),
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                        MessageType.EVENT -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(Gold300.copy(alpha = 0.25f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Filled.Event, contentDescription = null, tint = Gold300)
                                }
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("موعد وتذكير", style = MaterialTheme.typography.labelSmall, color = metaColor)
                                    Text(message.text, style = MaterialTheme.typography.bodyMedium, color = textColor, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        MessageType.PDF -> {
                            val displayName = message.fileName.ifBlank { message.text }.ifBlank { "document.pdf" }
                            val sizeLabel = PdfFileManager.formatFileSize(message.fileSizeBytes)
                            Surface(
                                onClick = { onOpenPdf(false) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isMine) Color.Black.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pdf_message_card"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFFC53030).copy(alpha = if (isMine) 0.30f else 0.14f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (isDownloadingPdf) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(22.dp),
                                                strokeWidth = 2.dp,
                                                color = if (isMine) Color.White else Color(0xFFC53030),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.PictureAsPdf,
                                                contentDescription = "ملف PDF",
                                                tint = if (isMine) Color(0xFFFFC1C1) else Color(0xFFC53030),
                                                modifier = Modifier.size(26.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = textColor,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = if (isDownloadingPdf) "جارٍ تنزيل الملف…" else "$sizeLabel • اضغط للفتح",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = metaColor,
                                        )
                                    }
                                    IconButton(
                                        onClick = { onOpenPdf(true) },
                                        enabled = !isDownloadingPdf,
                                        modifier = Modifier.testTag("pdf_share_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Share,
                                            contentDescription = "مشاركة ملف PDF",
                                            tint = if (isMine) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                        MessageType.IMAGE -> {
                            val imgContext = LocalContext.current
                            var localFile by remember(message.id, message.localFilePath) {
                                mutableStateOf(MediaFileManager.getCachedFile(imgContext, message))
                            }
                            LaunchedEffect(message.id) {
                                if (localFile == null && message.fileChunkCount > 0L) {
                                    onResolveMedia(true) { file -> localFile = file }
                                }
                            }
                            val sizeLabel = MediaFileManager.formatMediaSize(message.fileSizeBytes)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(min = 200.dp, max = 264.dp)
                                        .height(210.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.Black.copy(alpha = 0.16f))
                                        .clickable {
                                            val ready = localFile
                                            if (ready != null) {
                                                onOpenMedia(ready)
                                            } else {
                                                onResolveMedia(false) { file ->
                                                    localFile = file
                                                    onOpenMedia(file)
                                                }
                                            }
                                        }
                                        .testTag("image_message_card"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val file = localFile
                                    if (file != null) {
                                        AsyncImage(
                                            model = file,
                                            contentDescription = "صورة",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else if (isDownloadingMedia) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(26.dp),
                                                strokeWidth = 2.dp,
                                                color = if (isMine) Color.White else MaterialTheme.colorScheme.primary,
                                            )
                                            Text("جارٍ تحميل الصورة…", style = MaterialTheme.typography.labelSmall, color = metaColor)
                                        }
                                    } else {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                Icons.Filled.Image,
                                                contentDescription = "تحميل الصورة",
                                                tint = if (isMine) Color.White else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(34.dp),
                                            )
                                            Text("اضغط لتحميل الصورة", style = MaterialTheme.typography.labelSmall, color = metaColor)
                                        }
                                    }
                                    IconButton(
                                        onClick = onSaveMedia,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp)
                                            .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                                            .testTag("image_save_button"),
                                    ) {
                                        Icon(
                                            Icons.Filled.Download,
                                            contentDescription = "حفظ الصورة",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                if (sizeLabel.isNotBlank()) {
                                    Text(
                                        text = "صورة • $sizeLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = metaColor,
                                    )
                                }
                            }
                        }
                        MessageType.VIDEO -> {
                            val vidContext = LocalContext.current
                            var localFile by remember(message.id, message.localFilePath) {
                                mutableStateOf(MediaFileManager.getCachedFile(vidContext, message))
                            }
                            var thumb by remember(message.id) { mutableStateOf<Bitmap?>(null) }
                            LaunchedEffect(localFile) {
                                val f = localFile
                                if (f != null && thumb == null) {
                                    thumb = MediaFileManager.extractVideoThumbnail(f)
                                }
                            }
                            val sizeLabel = MediaFileManager.formatMediaSize(message.fileSizeBytes)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(min = 210.dp, max = 264.dp)
                                        .height(175.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0xFF141E22))
                                        .clickable {
                                            val ready = localFile
                                            if (ready != null) {
                                                onOpenMedia(ready)
                                            } else {
                                                onResolveMedia(false) { file ->
                                                    localFile = file
                                                    onOpenMedia(file)
                                                }
                                            }
                                        }
                                        .testTag("video_message_card"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val bmp = thumb
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "معاينة الفيديو",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(Color.Black.copy(alpha = 0.28f)),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.58f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (isDownloadingMedia) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(26.dp),
                                                strokeWidth = 2.5.dp,
                                                color = Color.White,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (localFile != null) Icons.Filled.PlayArrow else Icons.Filled.Download,
                                                contentDescription = if (localFile != null) "تشغيل الفيديو" else "تحميل الفيديو",
                                                tint = Color.White,
                                                modifier = Modifier.size(30.dp),
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = onSaveMedia,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp)
                                            .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                                            .testTag("video_save_button"),
                                    ) {
                                        Icon(
                                            Icons.Filled.Download,
                                            contentDescription = "حفظ الفيديو",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = when {
                                        isDownloadingMedia -> "جارٍ تنزيل الفيديو…"
                                        localFile != null -> "فيديو • $sizeLabel • اضغط للتشغيل"
                                        else -> "فيديو • $sizeLabel • اضغط للتحميل والتشغيل"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = metaColor,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                // Footer Metadata Row
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (message.pinned) {
                        Icon(Icons.Filled.PushPin, contentDescription = "مثبّتة", tint = Gold300, modifier = Modifier.size(12.dp))
                    }
                    if (message.edited && !message.deleted) {
                        Text("معدّلة", style = MaterialTheme.typography.labelSmall, color = metaColor)
                    }
                    Text(
                        text = formatClockTime(message.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = metaColor,
                    )
                    if (isMine) {
                        Icon(
                            imageVector = Icons.Filled.DoneAll,
                            contentDescription = "تم الإرسال",
                            tint = Mint400,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }

        // Reaction Pills
        if (message.reactions.isNotEmpty()) {
            val grouped = message.reactions.values.groupingBy { it }.eachCount()
            Row(
                modifier = Modifier.padding(top = 2.dp, start = 6.dp, end = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                grouped.forEach { (emoji, count) ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(999.dp),
                        tonalElevation = 3.dp,
                        shadowElevation = 1.dp,
                    ) {
                        Text(
                            text = if (count > 1) "$emoji $count" else emoji,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}
