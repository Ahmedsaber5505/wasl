package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.data.ThemeMode
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.WallpaperStyle
import com.example.ui.components.WaslAvatar

@Composable
fun SettingsScreen(
    profileState: UiState<UserProfile?>,
    fallbackName: String,
    fallbackPhoto: String,
    themeMode: ThemeMode,
    wallpaperStyle: WallpaperStyle,
    notificationSoundEnabled: Boolean = true,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetWallpaperStyle: (WallpaperStyle) -> Unit,
    onSetNotificationSoundEnabled: (Boolean) -> Unit = {},
    onTestNotificationSound: () -> Unit = {},
    onUpdateProfile: (
        displayName: String,
        bio: String,
        handle: String,
        showLastSeen: Boolean,
        showReadReceipts: Boolean,
        defaultDisappearHours: Long,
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
    val photoUrl = profile?.photoUrl?.takeIf { it.isNotBlank() } ?: fallbackPhoto
    val showLastSeen = profile?.showLastSeen ?: true
    val showReadReceipts = profile?.showReadReceipts ?: true
    val defaultDisappear = profile?.defaultDisappearHours ?: 0L

    var showEditProfile by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "الإعدادات والخصوصية",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Profile Card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WaslAvatar(
                        name = displayName,
                        photoUrl = photoUrl,
                        size = 64.dp,
                        hasStoryRing = true,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(displayName, style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "@$handle",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = bio,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = { showEditProfile = true },
                        modifier = Modifier.testTag("edit_profile_button"),
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = "تعديل الملف الشخصي")
                    }
                }
            }

            // Private Share Card (Handle & Invite Code)
            if (currentUserId.isNotBlank()) {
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
                                    clipboard.setText(AnnotatedString("@$handle"))
                                    onShowMessage("تم نسخ المعرّف @$handle")
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("copy_handle_button"),
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("نسخ @$handle", maxLines = 1)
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
                            onUpdateProfile(displayName, bio, handle, it, showReadReceipts, defaultDisappear)
                        },
                    )
                    ToggleRow(
                        title = "مؤشرات قراءة الرسائل",
                        subtitle = "إظهار علامة الصح الزمردية عند القراءة",
                        checked = showReadReceipts,
                        onCheckedChange = {
                            onUpdateProfile(displayName, bio, handle, showLastSeen, it, defaultDisappear)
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
                                    onUpdateProfile(displayName, bio, handle, showLastSeen, showReadReceipts, hours)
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
            initialHandle = handle,
            onDismiss = { showEditProfile = false },
            onSave = { newName, newBio, newHandle ->
                showEditProfile = false
                onUpdateProfile(newName, newBio, newHandle, showLastSeen, showReadReceipts, defaultDisappear)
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
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var bio by remember { mutableStateOf(initialBio) }
    var handle by remember { mutableStateOf(initialHandle) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("تعديل الملف الشخصي", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                label = { Text("الاسم الظاهر") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = handle,
                onValueChange = { handle = it.take(40) },
                label = { Text("المعرّف (إنجليزي وأرقام)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it.take(180) },
                label = { Text("نبذة عني") },
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { onSave(name, bio, handle) },
                enabled = name.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Text("حفظ التغييرات")
            }
        }
    }
}
