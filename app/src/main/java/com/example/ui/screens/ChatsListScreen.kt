package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.MarkChatRead
import androidx.compose.material.icons.filled.MarkChatUnread
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.ChatFilter
import com.example.data.ChatListItem
import com.example.data.ChatType
import com.example.data.DirectoryEntry
import com.example.data.PhoneUtils
import com.example.data.UiState
import com.example.ui.components.DisappearBadge
import com.example.ui.components.WaslAvatar
import com.example.ui.components.WaslBrandHeader
import com.example.ui.components.formatWaslTime
import com.example.ui.theme.Emerald600
import com.example.ui.theme.Emerald900
import com.example.ui.theme.Gold300
import com.example.ui.theme.Gold500
import com.example.ui.theme.Mint400

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatsListScreen(
    chatsState: UiState<List<ChatListItem>>,
    directoryState: UiState<List<DirectoryEntry>>,
    currentUserId: String,
    searchQuery: String,
    selectedFilter: ChatFilter,
    showArchived: Boolean,
    onSearchChange: (String) -> Unit,
    onFilterChange: (ChatFilter) -> Unit,
    onToggleArchived: () -> Unit,
    onOpenChat: (ChatListItem) -> Unit,
    onCreateDirectChat: (DirectoryEntry) -> Unit,
    onCreateGroupChat: (title: String, memberUids: List<String>, disappearHours: Long) -> Unit,
    onTogglePin: (ChatListItem) -> Unit,
    onToggleMute: (ChatListItem) -> Unit,
    onToggleArchive: (ChatListItem) -> Unit,
    onToggleUnread: (ChatListItem) -> Unit,
    onDeleteChat: (ChatListItem) -> Unit,
    isAddingContact: Boolean = false,
    isMatchingContacts: Boolean = false,
    defaultCountryCode: String = "966",
    onAddContact: (query: String, countryCode: String, onDone: () -> Unit) -> Unit = { _, _, _ -> },
    onMatchPhoneContacts: (countryCode: String) -> Unit = {},
    onRemoveContact: (String) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
) {
    var searchExpanded by remember { mutableStateOf(false) }
    var showNewChatSheet by remember { mutableStateOf(false) }
    var showNewGroupSheet by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Signature Wasl Brand Header
            WaslBrandHeader(
                title = if (showArchived) "المؤرشفة" else "وصل",
                subtitle = if (showArchived) "محادثات مخفية بعيداً عن الرئيسية" else "تواصل أذكى وأكثر خصوصية",
                showEmblem = !showArchived,
                actions = {
                    IconButton(
                        onClick = {
                            searchExpanded = !searchExpanded
                            if (!searchExpanded) onSearchChange("")
                        },
                        modifier = Modifier.testTag("toggle_search_button"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    if (searchExpanded) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (searchExpanded) Icons.Filled.Close else Icons.Filled.Search,
                                contentDescription = "بحث",
                                tint = if (searchExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = onToggleArchived,
                        modifier = Modifier.testTag("toggle_archived_button"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    if (showArchived) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (showArchived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                                contentDescription = if (showArchived) "عرض الرئيسية" else "المؤرشفة",
                                tint = if (showArchived) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = { showNewGroupSheet = true },
                        modifier = Modifier.testTag("new_group_button"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GroupAdd,
                                contentDescription = "مجموعة جديدة",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                },
                extraContent = {
                    AnimatedVisibility(visible = searchExpanded) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchChange,
                            placeholder = { Text("ابحث في المحادثات…") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { onSearchChange("") }) {
                                        Icon(Icons.Filled.Close, contentDescription = "مسح البحث")
                                    }
                                }
                            } else null,
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 12.dp)
                                .testTag("search_chats_input"),
                        )
                    }

                    // Smart Filter Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val filters = listOf(
                            ChatFilter.ALL to "الكل",
                            ChatFilter.UNREAD to "غير مقروءة",
                            ChatFilter.PINNED to "مثبّتة",
                            ChatFilter.GROUPS to "المجموعات",
                            ChatFilter.DISAPPEARING to "مؤقتة",
                        )
                        filters.forEach { (filter, label) ->
                            val selected = selectedFilter == filter
                            FilterChip(
                                selected = selected,
                                onClick = { onFilterChange(filter) },
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                                    selectedBorderColor = Gold500.copy(alpha = 0.5f),
                                ),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("filter_${filter.name.lowercase()}"),
                            )
                        }
                    }
                },
            )

            when (chatsState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                is UiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = chatsState.message,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                is UiState.Success -> {
                    val filtered = chatsState.data.filter { item ->
                        val matchesArchive = item.pref.archived == showArchived
                        val matchesQuery = searchQuery.isBlank() ||
                            item.chat.title.contains(searchQuery, ignoreCase = true) ||
                            item.chat.lastMessageText.contains(searchQuery, ignoreCase = true)
                        val matchesFilter = when (selectedFilter) {
                            ChatFilter.ALL -> true
                            ChatFilter.UNREAD -> item.pref.unread
                            ChatFilter.PINNED -> item.pref.pinned
                            ChatFilter.GROUPS -> item.chat.typeEnum == ChatType.GROUP
                            ChatFilter.DISAPPEARING -> item.chat.disappearHours > 0L
                        }
                        matchesArchive && matchesQuery && matchesFilter
                    }

                    if (filtered.isEmpty()) {
                        EmptyChatsView(
                            isFiltered = selectedFilter != ChatFilter.ALL || searchQuery.isNotBlank() || showArchived,
                            onStartChat = { showNewChatSheet = true },
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
                        ) {
                            items(filtered, key = { it.chat.id }) { item ->
                                ChatRowCard(
                                    item = item,
                                    currentUserId = currentUserId,
                                    onClick = { onOpenChat(item) },
                                    onTogglePin = { onTogglePin(item) },
                                    onToggleMute = { onToggleMute(item) },
                                    onToggleArchive = { onToggleArchive(item) },
                                    onToggleUnread = { onToggleUnread(item) },
                                    onDelete = { onDeleteChat(item) },
                                )
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showNewChatSheet = true },
            containerColor = Color.Transparent,
            contentColor = Color.White,
            shape = RoundedCornerShape(18.dp),
            elevation = androidx.compose.material3.FloatingActionButtonDefaults.elevation(
                defaultElevation = 0.dp,
                pressedElevation = 0.dp,
            ),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(20.dp)
                .shadow(
                    elevation = 10.dp,
                    shape = RoundedCornerShape(18.dp),
                    ambientColor = Emerald900.copy(alpha = 0.45f),
                    spotColor = Emerald600.copy(alpha = 0.45f),
                )
                .background(
                    brush = Brush.linearGradient(listOf(Emerald600, Emerald900)),
                    shape = RoundedCornerShape(18.dp),
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(Gold300.copy(alpha = 0.72f), Gold500.copy(alpha = 0.25f)),
                    ),
                    shape = RoundedCornerShape(18.dp),
                )
                .testTag("new_chat_fab"),
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = "محادثة جديدة",
                tint = Gold300,
                modifier = Modifier.size(26.dp),
            )
        }
    }

    if (showNewChatSheet) {
        NewChatSheet(
            directoryState = directoryState,
            isAddingContact = isAddingContact,
            isMatchingContacts = isMatchingContacts,
            defaultCountryCode = defaultCountryCode,
            onDismiss = { showNewChatSheet = false },
            onSelectPeer = { peer ->
                showNewChatSheet = false
                onCreateDirectChat(peer)
            },
            onOpenNewGroup = {
                showNewChatSheet = false
                showNewGroupSheet = true
            },
            onAddContact = onAddContact,
            onMatchPhoneContacts = onMatchPhoneContacts,
            onRemoveContact = onRemoveContact,
            onShowMessage = onShowMessage,
        )
    }

    if (showNewGroupSheet) {
        NewGroupSheet(
            directoryState = directoryState,
            onDismiss = { showNewGroupSheet = false },
            onCreate = { title, members, hours ->
                showNewGroupSheet = false
                onCreateGroupChat(title, members, hours)
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRowCard(
    item: ChatListItem,
    currentUserId: String,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleArchive: () -> Unit,
    onToggleUnread: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { menuExpanded = true },
            )
            .testTag("chat_row_${item.chat.id}"),
        color = if (item.pref.pinned) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.30f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        shadowElevation = if (item.pref.unread) 2.dp else 0.5.dp,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                item.pref.unread -> MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                item.pref.pinned -> Gold500.copy(alpha = 0.32f)
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
            },
        ),
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WaslAvatar(
                name = item.chat.title,
                photoUrl = item.chat.peerPhotoUrl,
                size = 54.dp,
                accentIndex = item.chat.accentIndex.toInt(),
                showOnline = item.chat.typeEnum == ChatType.DIRECT && item.peerOnline,
                chatType = item.chat.typeEnum,
            )

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.chat.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (item.chat.disappearHours > 0L) {
                        Spacer(Modifier.width(6.dp))
                        DisappearBadge(item.chat.disappearHours)
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = formatWaslTime(item.chat.updatedAt ?: item.chat.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.pref.unread) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item.chat.lastMessageSenderId == currentUserId && item.chat.typeEnum != ChatType.SELF) {
                        Icon(
                            imageVector = Icons.Filled.DoneAll,
                            contentDescription = "مقروءة",
                            tint = Mint400,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = item.chat.lastMessageText.ifEmpty { "ابدأ المحادثة الآن" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (item.pref.unread) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (item.pref.unread) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (item.pref.muted) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = "مكتومة",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (item.pref.pinned) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Filled.PushPin,
                            contentDescription = "مثبّتة",
                            tint = Gold500,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (item.pref.unread) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "خيارات المحادثة",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(if (item.pref.pinned) "إلغاء التثبيت" else "تثبيت المحادثة") },
                        leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) },
                        onClick = { menuExpanded = false; onTogglePin() },
                    )
                    DropdownMenuItem(
                        text = { Text(if (item.pref.muted) "تفعيل الإشعارات" else "كتم الإشعارات") },
                        leadingIcon = {
                            Icon(
                                if (item.pref.muted) Icons.Filled.NotificationsActive
                                else Icons.AutoMirrored.Filled.VolumeOff,
                                contentDescription = null,
                            )
                        },
                        onClick = { menuExpanded = false; onToggleMute() },
                    )
                    DropdownMenuItem(
                        text = { Text(if (item.pref.unread) "تحديد كمقروءة" else "تحديد كغير مقروءة") },
                        leadingIcon = {
                            Icon(
                                if (item.pref.unread) Icons.Filled.MarkChatRead
                                else Icons.Filled.MarkChatUnread,
                                contentDescription = null,
                            )
                        },
                        onClick = { menuExpanded = false; onToggleUnread() },
                    )
                    DropdownMenuItem(
                        text = { Text(if (item.pref.archived) "إلغاء الأرشفة" else "أرشفة") },
                        leadingIcon = {
                            Icon(
                                if (item.pref.archived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                                contentDescription = null,
                            )
                        },
                        onClick = { menuExpanded = false; onToggleArchive() },
                    )
                    if (item.chat.createdBy == currentUserId && item.chat.typeEnum != ChatType.SELF) {
                        DropdownMenuItem(
                            text = { Text("حذف المحادثة", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = { menuExpanded = false; onDelete() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyChatsView(
    isFiltered: Boolean,
    onStartChat: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        coil.compose.AsyncImage(
            model = R.drawable.img_empty_chats_1797704189319,
            contentDescription = "لا توجد محادثات",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(180.dp)
                .clip(RoundedCornerShape(28.dp)),
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = if (isFiltered) "لا توجد نتائج مطابقة" else "ابدأ أول محادثة على وصل",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (isFiltered) "جرّب تغيير الفلتر أو البحث بكلمة أخرى."
            else "أنشئ مجموعة عمل، تواصل مع أصدقائك، أو دوّن ملاحظاتك الخاصة.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (!isFiltered) {
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onStartChat,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.height(50.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("محادثة جديدة")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewChatSheet(
    directoryState: UiState<List<DirectoryEntry>>,
    isAddingContact: Boolean,
    isMatchingContacts: Boolean,
    defaultCountryCode: String,
    onDismiss: () -> Unit,
    onSelectPeer: (DirectoryEntry) -> Unit,
    onOpenNewGroup: () -> Unit,
    onAddContact: (query: String, countryCode: String, onDone: () -> Unit) -> Unit,
    onMatchPhoneContacts: (countryCode: String) -> Unit,
    onRemoveContact: (String) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var contactInput by remember { mutableStateOf("") }
    var countryCode by remember(defaultCountryCode) { mutableStateOf(defaultCountryCode) }
    var countryMenuExpanded by remember { mutableStateOf(false) }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onMatchPhoneContacts(countryCode)
        } else {
            onShowMessage("تم رفض إذن جهات الاتصال. يمكنك البحث يدوياً برقم الجوال أو @المعرّف.")
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = "بدء محادثة جديدة",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onOpenNewGroup,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("sheet_new_group_button"),
            ) {
                Icon(Icons.Filled.GroupAdd, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("إنشاء مجموعة ذكية جديدة")
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "إضافة بالرقم أو المعرّف",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box {
                    TextButton(
                        onClick = { countryMenuExpanded = true },
                        modifier = Modifier.testTag("search_country_code_button"),
                    ) {
                        Text("الدولة: +$countryCode")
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
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = contactInput,
                    onValueChange = { contactInput = it.take(128) },
                    placeholder = { Text("رقم الجوال أو @المعرّف أو رمز الدعوة") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("add_contact_input"),
                )
                Button(
                    onClick = {
                        val query = contactInput.trim()
                        if (query.isNotEmpty()) {
                            onAddContact(query, countryCode) { contactInput = "" }
                        }
                    },
                    enabled = !isAddingContact && contactInput.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(54.dp)
                        .testTag("add_contact_button"),
                ) {
                    if (isAddingContact) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(Icons.Filled.PersonAdd, contentDescription = "إضافة جهة اتصال")
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    val alreadyGranted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.READ_CONTACTS,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (alreadyGranted) {
                        onMatchPhoneContacts(countryCode)
                    } else {
                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    }
                },
                enabled = !isMatchingContacts,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("match_phone_contacts_button"),
            ) {
                if (isMatchingContacts) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("جارٍ مطابقة جهات الاتصال بشكل مشفّر...")
                } else {
                    Icon(Icons.Filled.Contacts, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("مطابقة جهات اتصال الهاتف (تشفير آمن)")
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "جهات اتصالي الخاصة",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))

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
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "لحماية خصوصيتك، لا تظهر حسابات المشتركين تلقائياً.\nأضف أصدقاءك برقم الجوال أو @المعرّف أو رمز الدعوة، أو اضغط «مطابقة جهات اتصال الهاتف» لمطابقتها محلياً بتشفير SHA-256 دون رفع أرقامك.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp),
                        ) {
                            items(directoryState.data, key = { it.userId }) { entry ->
                                Surface(
                                    onClick = { onSelectPeer(entry) },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        WaslAvatar(
                                            name = entry.displayName,
                                            photoUrl = entry.photoUrl,
                                            size = 46.dp,
                                            showOnline = entry.online,
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(entry.displayName, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = "@${entry.handle} • ${entry.bio}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        IconButton(
                                            onClick = { onRemoveContact(entry.userId) },
                                            modifier = Modifier.testTag("remove_contact_${entry.userId}"),
                                        ) {
                                            Icon(
                                                Icons.Filled.DeleteOutline,
                                                contentDescription = "إزالة جهة الاتصال",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewGroupSheet(
    directoryState: UiState<List<DirectoryEntry>>,
    onDismiss: () -> Unit,
    onCreate: (title: String, memberUids: List<String>, disappearHours: Long) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var disappearHours by remember { mutableLongStateOf(0L) }
    val selectedUids = remember { mutableStateListOf<String>() }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text("مجموعة جديدة", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(80) },
                label = { Text("اسم المجموعة") },
                placeholder = { Text("مثال: فريق العمل، العائلة…") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("group_title_input"),
            )
            Spacer(Modifier.height(14.dp))
            Text("مؤقت الرسائل المؤقتة", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0L to "إيقاف", 24L to "24 ساعة", 168L to "7 أيام").forEach { (hours, label) ->
                    FilterChip(
                        selected = disappearHours == hours,
                        onClick = { disappearHours = hours },
                        leadingIcon = if (hours > 0L) {
                            { Icon(Icons.Filled.Timer, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        label = { Text(label) },
                    )
                }
            }

            if (directoryState is UiState.Success && directoryState.data.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("أضف أعضاء (اختياري)", style = MaterialTheme.typography.titleSmall)
                LazyColumn(modifier = Modifier.height(160.dp)) {
                    items(directoryState.data, key = { it.userId }) { entry ->
                        val checked = entry.userId in selectedUids
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (checked) selectedUids.remove(entry.userId)
                                    else selectedUids.add(entry.userId)
                                },
                            )
                            WaslAvatar(entry.displayName, entry.photoUrl, size = 38.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(entry.displayName, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(50.dp)) {
                    Text("إلغاء")
                }
                Button(
                    onClick = {
                        if (title.isNotBlank()) onCreate(title, selectedUids.toList(), disappearHours)
                    },
                    enabled = title.isNotBlank(),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1.5f)
                        .height(50.dp)
                        .testTag("create_group_confirm_button"),
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("إنشاء")
                }
            }
        }
    }
}
