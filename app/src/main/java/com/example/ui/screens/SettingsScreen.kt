package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.PhoneUtils
import com.example.data.ThemeMode
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.WallpaperStyle
import com.example.ui.components.WaslAvatar
import com.example.ui.components.WaslBrandHeader
import com.example.ui.theme.Emerald600
import com.example.ui.theme.Emerald900
import com.example.ui.theme.Emerald950
import com.example.ui.theme.Gold300
import com.example.ui.theme.Gold500
import com.example.ui.theme.Mint400
import kotlinx.coroutines.launch

private val QUICK_BIO_PRESETS = listOf(
    "متاح على وصل",
    "مشغول حالياً",
    "في العمل",
    "لا أستقبل مكالمات الآن",
)

private fun normalizeHandlePreview(raw: String): String =
    raw.trim()
        .removePrefix("@")
        .lowercase()
        .replace(Regex("[^a-z0-9_-]+"), "_")
        .trim('_')
        .take(40)

@Composable
fun SettingsScreen(
    profileState: UiState<UserProfile?>,
    fallbackName: String,
    fallbackPhoto: String,
    googlePhotoUrl: String = "",
    isSavingProfile: Boolean = false,
    themeMode: ThemeMode,
    wallpaperStyle: WallpaperStyle,
    notificationSoundEnabled: Boolean = true,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetWallpaperStyle: (WallpaperStyle) -> Unit,
    onSetNotificationSoundEnabled: (Boolean) -> Unit = {},
    onTestNotificationSound: () -> Unit = {},
    onEncodeAvatar: suspend (Uri) -> Result<String> = {
        Result.failure(IllegalStateException("اختيار الصورة غير متاح."))
    },
    onUpdateProfile: (
        displayName: String,
        bio: String,
        handle: String,
        showLastSeen: Boolean,
        showReadReceipts: Boolean,
        defaultDisappearHours: Long,
        photoUrl: String?,
        phoneNumber: String?,
        countryCode: String,
        onDone: () -> Unit,
    ) -> Unit,
    onSignOut: () -> Unit,
    currentUserId: String = "",
    onShowMessage: (String) -> Unit = {},
) {
    val clipboard = LocalClipboardManager.current
    val profile = (profileState as? UiState.Success)?.data
    val displayName = profile?.displayName?.takeIf { it.isNotBlank() } ?: fallbackName
    val bio = profile?.bio?.takeIf { it.isNotBlank() } ?: "متاح على تطبيق وصل"
    val handle = profile?.handle?.takeIf { it.isNotBlank() } ?: "wasl_user"
    val photoUrl = if (profile != null) profile.photoUrl else fallbackPhoto
    val phoneNumber = profile?.phoneNumber.orEmpty()
    val showLastSeen = profile?.showLastSeen ?: true
    val showReadReceipts = profile?.showReadReceipts ?: true
    val defaultDisappear = profile?.defaultDisappearHours ?: 0L

    var showEditProfile by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        WaslBrandHeader(
            title = "الإعدادات والخصوصية",
            subtitle = "ملفك الشخصي، الخصوصية، والمظهر",
            showEmblem = true,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Signature Velvet Emerald & Gold Profile Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(24.dp), spotColor = Emerald900.copy(alpha = 0.35f))
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Emerald950, Emerald900, Emerald600.copy(alpha = 0.92f)),
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(Gold300.copy(alpha = 0.65f), Color.White.copy(alpha = 0.14f), Mint400.copy(alpha = 0.45f))
                        ),
                        shape = RoundedCornerShape(24.dp),
                    )
                    .clickable { showEditProfile = true }
                    .testTag("profile_card"),
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(contentAlignment = Alignment.BottomEnd) {
                        WaslAvatar(
                            name = displayName,
                            photoUrl = photoUrl,
                            size = 66.dp,
                            hasStoryRing = true,
                        )
                        Surface(
                            shape = CircleShape,
                            color = Gold300,
                            tonalElevation = 2.dp,
                            modifier = Modifier.size(24.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = "تعديل الصورة الشخصية",
                                    tint = Emerald950,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                        )
                        Surface(
                            color = Color.White.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(0.8.dp, Gold300.copy(alpha = 0.45f)),
                        ) {
                            Text(
                                text = "@${handle.removePrefix("@")}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Gold300,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            text = bio,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.80f),
                        )
                        if (phoneNumber.isNotBlank()) {
                            Text(
                                text = "📞 $phoneNumber (خاص للمطابقة)",
                                style = MaterialTheme.typography.labelSmall,
                                color = Mint400,
                            )
                        }
                    }
                    IconButton(
                        onClick = { showEditProfile = true },
                        modifier = Modifier.testTag("edit_profile_button"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .border(1.dp, Gold300.copy(alpha = 0.40f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "تعديل الملف الشخصي",
                                tint = Gold300,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            // Private Share Card (Handle & Invite Code)
            if (currentUserId.isNotBlank()) {
                val cleanHandle = handle.removePrefix("@")
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(22.dp),
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("إضافتك عبر جهات الاتصال الخاصة", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "حسابك غير ظاهر للمشتركين الغرباء. شارك معرّفك أو رمز دعوتك فقط مع الأشخاص الذين تريد مراسلتهم.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString("@$cleanHandle"))
                                    onShowMessage("تم نسخ المعرّف @$cleanHandle")
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("copy_handle_button"),
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("نسخ @$cleanHandle", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(currentUserId))
                                    onShowMessage("تم نسخ رمز الدعوة الخاص بك")
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("copy_invite_code_button"),
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("نسخ الرمز", maxLines = 1)
                            }
                        }
                    }
                }
            }

            // Privacy Controls Section
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.PrivacyTip, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("الخصوصية والأمان", style = MaterialTheme.typography.titleMedium)
                    }
                    ToggleRow(
                        title = "إظهار آخر ظهور",
                        subtitle = "السماح للآخرين بمعرفة وقت تواجدك",
                        checked = showLastSeen,
                        onCheckedChange = {
                            onUpdateProfile(displayName, bio, handle, it, showReadReceipts, defaultDisappear, null, null, "966") {}
                        },
                    )
                    ToggleRow(
                        title = "مؤشرات قراءة الرسائل",
                        subtitle = "إظهار علامة الصح الزمردية عند القراءة",
                        checked = showReadReceipts,
                        onCheckedChange = {
                            onUpdateProfile(displayName, bio, handle, showLastSeen, it, defaultDisappear, null, null, "966") {}
                        },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("المؤقت الافتراضي للمحادثات الجديدة", style = MaterialTheme.typography.titleSmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0L to "إيقاف", 24L to "24 ساعة", 168L to "7 أيام").forEach { (hours, label) ->
                            FilterChip(
                                selected = defaultDisappear == hours,
                                onClick = {
                                    onUpdateProfile(displayName, bio, handle, showLastSeen, showReadReceipts, hours, null, null, "966") {}
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }

            // Appearance Section
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("المظهر وخلفية الدردشة", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.DarkMode, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("الوضع", style = MaterialTheme.typography.titleSmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ThemeMode.LIGHT to "فاتح",
                            ThemeMode.DARK to "داكن",
                            ThemeMode.SYSTEM to "النظام",
                        ).forEach { (mode, label) ->
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("theme_${mode.name.lowercase()}"),
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Wallpaper, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("خلفية المحادثات", style = MaterialTheme.typography.titleSmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            WallpaperStyle.ARABESQUE to "نقش عربي",
                            WallpaperStyle.SOFT_EMERALD to "زمردي",
                            WallpaperStyle.MINIMAL to "بسيط",
                        ).forEach { (style, label) ->
                            FilterChip(
                                selected = wallpaperStyle == style,
                                onClick = { onSetWallpaperStyle(style) },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }

            // Notifications & Sound Section
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("الإشعارات والنغمات", style = MaterialTheme.typography.titleMedium)
                    }
                    ToggleRow(
                        title = "نغمة إشعارات الرسائل",
                        subtitle = "تشغيل نغمة التنبيه والاهتزاز عند وصول رسالة جديدة",
                        checked = notificationSoundEnabled,
                        onCheckedChange = onSetNotificationSoundEnabled,
                    )
                    OutlinedButton(
                        onClick = onTestNotificationSound,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("test_notification_sound_button"),
                    ) {
                        Icon(Icons.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("تجربة نغمة الإشعارات")
                    }
                }
            }

            // Sign Out
            Button(
                onClick = onSignOut,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("sign_out_button"),
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("تسجيل الخروج")
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showEditProfile) {
        EditProfileSheet(
            initialName = displayName,
            initialBio = bio,
            initialHandle = handle.removePrefix("@"),
            initialPhotoUrl = photoUrl,
            initialPhoneNumber = phoneNumber,
            googlePhotoUrl = googlePhotoUrl,
            isSaving = isSavingProfile,
            onEncodeAvatar = onEncodeAvatar,
            onShowMessage = onShowMessage,
            onDismiss = { if (!isSavingProfile) showEditProfile = false },
            onSave = { newName, newBio, newHandle, newPhotoUrl, newPhoneE164, countryCode ->
                val photoChanged = if (newPhotoUrl != photoUrl) newPhotoUrl else null
                val phoneChanged = if (newPhoneE164 != phoneNumber) newPhoneE164 else null
                onUpdateProfile(
                    newName,
                    newBio,
                    newHandle,
                    showLastSeen,
                    showReadReceipts,
                    defaultDisappear,
                    photoChanged,
                    phoneChanged,
                    countryCode,
                ) {
                    showEditProfile = false
                }
            },
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditProfileSheet(
    initialName: String,
    initialBio: String,
    initialHandle: String,
    initialPhotoUrl: String,
    initialPhoneNumber: String,
    googlePhotoUrl: String,
    isSaving: Boolean,
    onEncodeAvatar: suspend (Uri) -> Result<String>,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (name: String, bio: String, handle: String, photoUrl: String, phoneE164: String, countryCode: String) -> Unit,
) {
    val initialCountry = remember(initialPhoneNumber) {
        PhoneUtils.detectCountryCode(initialPhoneNumber, "966")
    }
    var name by remember { mutableStateOf(initialName) }
    var bio by remember { mutableStateOf(initialBio) }
    var handle by remember { mutableStateOf(initialHandle) }
    var draftPhoto by remember { mutableStateOf(initialPhotoUrl) }
    var countryCode by remember { mutableStateOf(initialCountry) }
    var phoneLocal by remember {
        mutableStateOf(
            if (initialPhoneNumber.isNotBlank()) PhoneUtils.stripCountryCode(initialPhoneNumber, initialCountry) else ""
        )
    }
    var countryMenuExpanded by remember { mutableStateOf(false) }
    var isProcessingAvatar by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            isProcessingAvatar = true
            scope.launch {
                onEncodeAvatar(uri)
                    .onSuccess { dataUrl -> draftPhoto = dataUrl }
                    .onFailure { err ->
                        onShowMessage(err.message ?: "تعذّر تجهيز الصورة الشخصية.")
                    }
                isProcessingAvatar = false
            }
        }
    }

    val normalizedHandle = remember(handle) { normalizeHandlePreview(handle) }
    val normalizedPhoneE164 = remember(phoneLocal, countryCode) {
        if (phoneLocal.trim().isEmpty()) "" else PhoneUtils.formatE164(phoneLocal, countryCode)
    }
    val isNameValid = name.trim().isNotEmpty()
    val isHandleValid = normalizedHandle.length in 2..40
    val isPhoneValid = phoneLocal.trim().isEmpty() || normalizedPhoneE164.isNotEmpty()
    val busy = isSaving || isProcessingAvatar

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("تعديل الملف الشخصي", style = MaterialTheme.typography.headlineSmall)

            // Avatar Editor Section
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    contentAlignment = Alignment.BottomEnd,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(enabled = !busy) {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        }
                        .testTag("edit_avatar_preview"),
                ) {
                    WaslAvatar(
                        name = name.ifBlank { "و" },
                        photoUrl = draftPhoto,
                        size = 88.dp,
                        hasStoryRing = true,
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        tonalElevation = 3.dp,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isProcessingAvatar) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = "تغيير الصورة",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("pick_avatar_button"),
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تغيير الصورة")
                    }
                    if (draftPhoto.isNotBlank()) {
                        TextButton(
                            onClick = { draftPhoto = "" },
                            enabled = !busy,
                            modifier = Modifier.testTag("remove_avatar_button"),
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("إزالة")
                        }
                    }
                }
                if (googlePhotoUrl.isNotBlank() && draftPhoto != googlePhotoUrl) {
                    TextButton(
                        onClick = { draftPhoto = googlePhotoUrl },
                        enabled = !busy,
                        modifier = Modifier.testTag("restore_google_avatar_button"),
                    ) {
                        Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("استعادة صورة Google")
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                label = { Text("الاسم الظاهر") },
                singleLine = true,
                enabled = !busy,
                isError = !isNameValid,
                supportingText = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(if (isNameValid) "سيظهر اسمك للأشخاص الذين تتواصل معهم" else "يرجى إدخال اسم ظاهر")
                        Text("${name.length}/60")
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_name_input"),
            )

            OutlinedTextField(
                value = handle,
                onValueChange = { handle = it.take(40) },
                label = { Text("المعرّف الخاص بك") },
                leadingIcon = { Icon(Icons.Filled.AlternateEmail, contentDescription = null) },
                singleLine = true,
                enabled = !busy,
                isError = !isHandleValid,
                supportingText = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            if (isHandleValid) {
                                "سيُحفظ كـ @$normalizedHandle (أحرف إنجليزية وأرقام و _ و -)"
                            } else {
                                "يجب أن يتكوّن من حرفين إنجليزيين أو أرقام على الأقل"
                            },
                        )
                        Text("${handle.length}/40")
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_handle_input"),
            )

            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it.take(180) },
                label = { Text("نبذة عني") },
                maxLines = 3,
                enabled = !busy,
                supportingText = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Text("${bio.length}/180")
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_bio_input"),
            )

            Text(
                text = "اقتراحات سريعة للنبذة",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QUICK_BIO_PRESETS.forEach { preset ->
                    AssistChip(
                        onClick = { if (!busy) bio = preset },
                        label = { Text(preset) },
                    )
                }
            }

            Spacer(Modifier.height(2.dp))
            Text(
                text = "رقم الجوال لمطابقة جهات الاتصال (اختياري وخاص)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box {
                    OutlinedButton(
                        onClick = { countryMenuExpanded = true },
                        enabled = !busy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(56.dp)
                            .testTag("profile_country_code_button"),
                    ) {
                        Text("+$countryCode")
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = "اختيار رمز الدولة")
                    }
                    DropdownMenu(
                        expanded = countryMenuExpanded,
                        onDismissRequest = { countryMenuExpanded = false },
                    ) {
                        PhoneUtils.COMMON_COUNTRY_CODES.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    countryCode = option.code
                                    countryMenuExpanded = false
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = phoneLocal,
                    onValueChange = { phoneLocal = it.take(20) },
                    label = { Text("رقم الجوال") },
                    placeholder = { Text("5xxxxxxxx") },
                    leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null) },
                    trailingIcon = {
                        if (phoneLocal.isNotBlank()) {
                            IconButton(
                                onClick = { phoneLocal = "" },
                                enabled = !busy,
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "حذف الرقم")
                            }
                        }
                    },
                    singleLine = true,
                    enabled = !busy,
                    isError = !isPhoneValid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    supportingText = {
                        Text(
                            when {
                                phoneLocal.trim().isEmpty() -> "يُشفّر الرقم تلقائياً (SHA-256) للمطابقة فقط ولا يظهر للغرباء"
                                isPhoneValid -> "سيُربط الرقم $normalizedPhoneE164 بشكل مشفّر"
                                else -> "تأكد من إدخال رقم جوال صحيح"
                            }
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("profile_phone_input"),
                )
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { onSave(name.trim(), bio.trim(), normalizedHandle, draftPhoto, normalizedPhoneE164, countryCode) },
                enabled = isNameValid && isHandleValid && isPhoneValid && !busy,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_profile_button"),
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("جارٍ الحفظ...")
                } else {
                    Text("حفظ التغييرات")
                }
            }
        }
    }
}
