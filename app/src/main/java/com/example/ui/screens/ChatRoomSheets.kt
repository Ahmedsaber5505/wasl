package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Poll
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.example.data.CapturedLocation
import com.example.data.LocationShareHelper
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.IconButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import coil.compose.AsyncImage
import com.example.data.ChatMessage
import com.example.data.MessageType
import com.example.ui.theme.Emerald600
import com.example.ui.theme.Gold600
import com.example.ui.theme.Mint400
import java.io.File

val WaslQuickReactions = listOf("❤️", "👍", "😂", "😮", "🙏", "🔥")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageActionsSheet(
    message: ChatMessage,
    isMine: Boolean,
    onDismiss: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onPin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            // Quick Emoji Reaction Row
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WaslQuickReactions.forEach { emoji ->
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { onReact(emoji); onDismiss() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(text = emoji, fontSize = 24.sp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            SheetActionItem(Icons.AutoMirrored.Filled.Reply, "رد على الرسالة") {
                onReply()
                onDismiss()
            }
            SheetActionItem(
                Icons.Filled.PushPin,
                if (message.pinned) "إلغاء تثبيت الرسالة" else "تثبيت الرسالة في الأعلى",
            ) {
                onPin()
                onDismiss()
            }
            if (isMine && !message.deleted) {
                if (message.typeEnum != MessageType.PDF && message.typeEnum != MessageType.VOICE) {
                    SheetActionItem(Icons.Filled.Edit, "تعديل الرسالة") {
                        onEdit()
                        onDismiss()
                    }
                }
                SheetActionItem(
                    Icons.Filled.DeleteOutline,
                    "حذف الرسالة",
                    tint = MaterialTheme.colorScheme.error,
                ) {
                    onDelete()
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun SheetActionItem(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, color = tint)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachMenuSheet(
    onDismiss: () -> Unit,
    onPickImage: () -> Unit,
    onPickVideo: () -> Unit,
    onPickPdf: () -> Unit,
    onPickPoll: () -> Unit,
    onPickChecklist: () -> Unit,
    onPickLocation: () -> Unit,
    onPickEvent: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 30.dp),
        ) {
            Text(
                text = "إرسال ملف أو محتوى تفاعلي",
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                AttachTile(
                    icon = Icons.Filled.Image,
                    label = "صورة",
                    color = Color(0xFF0E7490),
                    testTag = "attach_image_button",
                ) {
                    onDismiss(); onPickImage()
                }
                AttachTile(
                    icon = Icons.Filled.Videocam,
                    label = "فيديو",
                    color = Color(0xFF7C3AED),
                    testTag = "attach_video_button",
                ) {
                    onDismiss(); onPickVideo()
                }
                AttachTile(
                    icon = Icons.Filled.PictureAsPdf,
                    label = "ملف PDF",
                    color = Color(0xFFC53030),
                    testTag = "attach_pdf_button",
                ) {
                    onDismiss(); onPickPdf()
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                AttachTile(Icons.Filled.Poll, "تصويت", Emerald600) {
                    onDismiss(); onPickPoll()
                }
                AttachTile(Icons.Filled.Checklist, "قائمة مهام", Gold600) {
                    onDismiss(); onPickChecklist()
                }
                AttachTile(Icons.Filled.LocationOn, "موقع", Color(0xFF2B6CB0)) {
                    onDismiss(); onPickLocation()
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                AttachTile(Icons.Filled.Event, "موعد", Color(0xFF8B4C70)) {
                    onDismiss(); onPickEvent()
                }
                Spacer(modifier = Modifier.width(74.dp))
                Spacer(modifier = Modifier.width(74.dp))
            }
        }
    }
}

@Composable
private fun AttachTile(
    icon: ImageVector,
    label: String,
    color: Color,
    testTag: String? = null,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(color.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatePollSheet(
    onDismiss: () -> Unit,
    onSubmit: (question: String, options: List<String>) -> Unit,
) {
    var question by remember { mutableStateOf("") }
    val options = remember { mutableStateListOf("", "") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("إنشاء تصويت حي", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = question,
                onValueChange = { question = it.take(180) },
                label = { Text("السؤال") },
                placeholder = { Text("مثال: أين نجتمع يوم الخميس؟") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("poll_question_input"),
            )
            options.forEachIndexed { idx, opt ->
                OutlinedTextField(
                    value = opt,
                    onValueChange = { options[idx] = it.take(80) },
                    label = { Text("خيار ${idx + 1}") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (options.size < 4) {
                TextButton(onClick = { options.add("") }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("إضافة خيار آخر")
                }
            }
            val validOptions = options.map { it.trim() }.filter { it.isNotEmpty() }
            Button(
                onClick = { onSubmit(question.trim(), validOptions); onDismiss() },
                enabled = question.isNotBlank() && validOptions.size >= 2,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("send_poll_button"),
            ) {
                Text("إرسال التصويت")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateChecklistSheet(
    onDismiss: () -> Unit,
    onSubmit: (title: String, items: List<String>) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    val items = remember { mutableStateListOf("", "") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("قائمة مهام تعاونية", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(120) },
                label = { Text("عنوان القائمة") },
                placeholder = { Text("مثال: تجهيزات الرحلة") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            items.forEachIndexed { idx, item ->
                OutlinedTextField(
                    value = item,
                    onValueChange = { items[idx] = it.take(100) },
                    label = { Text("مهمة ${idx + 1}") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (items.size < 6) {
                TextButton(onClick = { items.add("") }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("إضافة مهمة")
                }
            }
            val validItems = items.map { it.trim() }.filter { it.isNotEmpty() }
            Button(
                onClick = { onSubmit(title.trim(), validItems); onDismiss() },
                enabled = title.isNotBlank() && validItems.isNotEmpty(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Text("إرسال القائمة")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateCardMessageSheet(
    titleLabel: String,
    placeholder: String,
    buttonLabel: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(titleLabel, style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(240) },
                placeholder = { Text(placeholder) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { onSubmit(text.trim()); onDismiss() },
                enabled = text.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Text(buttonLabel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareLocationSheet(
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var captured by remember { mutableStateOf<CapturedLocation?>(null) }
    var noteText by remember { mutableStateOf("") }
    var isLocating by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val triggerFetch: () -> Unit = {
        isLocating = true
        errorMessage = null
        scope.launch {
            LocationShareHelper.fetchCurrentLocation(context)
                .onSuccess { loc ->
                    captured = loc
                    if (noteText.isBlank()) {
                        noteText = loc.addressLabel
                    }
                }
                .onFailure { err ->
                    errorMessage = err.message ?: "تعذّر جلب موقعك الحالي."
                }
            isLocating = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            triggerFetch()
        } else {
            errorMessage = "يرجى السماح بصلاحية الموقع لمشاركة موقعك الحالي من الخرائط."
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LocationOn, contentDescription = null, tint = Color(0xFF2B6CB0))
                Spacer(Modifier.width(8.dp))
                Text("مشاركة الموقع من الخرائط", style = MaterialTheme.typography.headlineSmall)
            }

            Button(
                onClick = {
                    if (LocationShareHelper.hasLocationPermission(context)) {
                        triggerFetch()
                    } else {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                            )
                        )
                    }
                },
                enabled = !isLocating,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("fetch_gps_location_button"),
            ) {
                if (isLocating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("جارٍ تحديد موقعك عبر GPS…")
                } else {
                    Icon(Icons.Filled.MyLocation, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("تحديد موقعي الحالي (GPS)")
                }
            }

            captured?.let { loc ->
                Surface(
                    color = Color(0xFF2B6CB0).copy(alpha = 0.12f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.LocationOn, contentDescription = null, tint = Color(0xFF2B6CB0))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = loc.addressLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = loc.coordsLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            errorMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it.take(400) },
                label = { Text("وصف المكان أو رابط خرائط Google") },
                placeholder = { Text("مثال: موقعي الحالي أو الصق رابط الخرائط") },
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("location_note_input"),
            )

            OutlinedButton(
                onClick = {
                    LocationShareHelper.openMapsApp(context).onFailure { err ->
                        onShowMessage(err.message ?: "تعذّر فتح الخرائط.")
                    }
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(Icons.Filled.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("فتح تطبيق الخرائط")
            }

            val canSend = captured != null || noteText.isNotBlank()
            Button(
                onClick = {
                    val loc = captured
                    val payload = if (loc != null) {
                        loc.toMessageText(noteText)
                    } else {
                        noteText.trim()
                    }
                    onSubmit(payload)
                    onDismiss()
                },
                enabled = canSend && !isLocating,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("send_location_button"),
            ) {
                Text("إرسال الموقع")
            }
        }
    }
}


@Composable
fun ImageViewerDialog(
    file: File,
    title: String,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            AsyncImage(
                model = file,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = newScale
                            offset = if (newScale > 1f) {
                                Offset(
                                    x = (offset.x + pan.x).coerceIn(-600f, 600f),
                                    y = (offset.y + pan.y).coerceIn(-800f, 800f),
                                )
                            } else {
                                Offset.Zero
                            }
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "إغلاق", tint = Color.White)
                }
                Text(
                    text = title.ifBlank { "صورة" },
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onSave, modifier = Modifier.testTag("viewer_save_image_button")) {
                    Icon(Icons.Filled.Download, contentDescription = "حفظ في المعرض", tint = Color.White)
                }
                IconButton(onClick = onShare, modifier = Modifier.testTag("viewer_share_image_button")) {
                    Icon(Icons.Filled.Share, contentDescription = "مشاركة الصورة", tint = Color.White)
                }
            }
        }
    }
}

@Composable
fun VideoViewerDialog(
    file: File,
    title: String,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
            DisposableEffect(file) {
                onDispose {
                    videoViewRef?.stopPlayback()
                    videoViewRef = null
                }
            }
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        val controller = MediaController(ctx)
                        controller.setAnchorView(this)
                        setMediaController(controller)
                        setVideoURI(Uri.fromFile(file))
                        setOnPreparedListener { mp ->
                            mp.isLooping = false
                            start()
                        }
                        videoViewRef = this
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.Center)
                    .navigationBarsPadding(),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "إغلاق", tint = Color.White)
                }
                Text(
                    text = title.ifBlank { "فيديو" },
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onSave, modifier = Modifier.testTag("viewer_save_video_button")) {
                    Icon(Icons.Filled.Download, contentDescription = "حفظ في المعرض", tint = Color.White)
                }
                IconButton(onClick = onShare, modifier = Modifier.testTag("viewer_share_video_button")) {
                    Icon(Icons.Filled.Share, contentDescription = "مشاركة الفيديو", tint = Color.White)
                }
            }
        }
    }
}
