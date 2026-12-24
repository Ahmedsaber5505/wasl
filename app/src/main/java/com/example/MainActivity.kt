package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.CallType
import com.example.data.ThemeMode
import com.example.data.UiState
import com.example.data.WaslBackgroundService
import com.example.data.WaslNotificationHelper
import com.example.data.WaslPreferences
import com.example.data.WaslRepository
import com.example.data.findActivity
import com.example.data.performSignOut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.ui.WaslViewModel
import com.example.ui.screens.ActiveCallOverlay
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CallsScreen
import com.example.ui.screens.IncomingCallOverlay
import com.example.ui.screens.ChatRoomScreen
import com.example.ui.screens.ChatsListScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StatusesScreen
import com.example.ui.theme.WaslTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth

private enum class WaslTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
) {
    CHATS("الدردشات", Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline, "nav_chats"),
    STATUSES("الحالات", Icons.Filled.DataUsage, Icons.Outlined.DataUsage, "nav_statuses"),
    CALLS("المكالمات", Icons.Filled.Call, Icons.Outlined.Call, "nav_calls"),
    SETTINGS("الإعدادات", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings"),
}

class MainActivity : ComponentActivity() {
    private var launchIntent by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appCtx = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            WaslNotificationHelper.ensureChannels(appCtx)
        }
        launchIntent = intent
        setContent {
            WaslAppRoot(
                incomingIntent = launchIntent,
                onIntentConsumed = { launchIntent = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchIntent = intent
    }
}

@Composable
private fun WaslAppRoot(
    incomingIntent: Intent? = null,
    onIntentConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val preferences = remember(context) { WaslPreferences(context.applicationContext) }
    val themeMode by preferences.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.LIGHT)
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    WaslTheme(darkTheme = darkTheme) {
        val user = currentUser
        if (user == null) {
            AuthScreen(
                onAuthSuccess = { authedUser -> currentUser = authedUser },
            )
        } else {
            key(user.uid) {
                WaslAuthenticatedShell(
                    firebaseUser = user,
                    incomingIntent = incomingIntent,
                    onIntentConsumed = onIntentConsumed,
                    onSignedOut = { currentUser = null },
                )
            }
        }
    }
}

@Composable
private fun WaslAuthenticatedShell(
    firebaseUser: FirebaseUser,
    incomingIntent: Intent? = null,
    onIntentConsumed: () -> Unit = {},
    onSignedOut: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: WaslViewModel = viewModel(
        key = firebaseUser.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = com.google.firebase.firestore.FirebaseFirestore.getInstance(databaseId)
                WaslViewModel(
                    appContext = app.applicationContext,
                    repository = WaslRepository(db),
                    preferences = WaslPreferences(app),
                    currentUserId = firebaseUser.uid,
                    firebaseUser = firebaseUser,
                )
            }
        },
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val chatsState by viewModel.chatsState.collectAsStateWithLifecycle()
    val directoryState by viewModel.directoryState.collectAsStateWithLifecycle()
    val statusesState by viewModel.statusesState.collectAsStateWithLifecycle()
    val callsState by viewModel.callsState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val selectedChatId by viewModel.selectedChatId.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val showArchived by viewModel.showArchived.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val wallpaperStyle by viewModel.wallpaperStyle.collectAsStateWithLifecycle()
    val notificationSoundEnabled by viewModel.notificationSoundEnabled.collectAsStateWithLifecycle()
    val activeCall by viewModel.activeCall.collectAsStateWithLifecycle()
    val incomingCall by viewModel.incomingCall.collectAsStateWithLifecycle()
    val isUploadingPdf by viewModel.isUploadingPdf.collectAsStateWithLifecycle()
    val downloadingPdfIds by viewModel.downloadingPdfIds.collectAsStateWithLifecycle()
    val isUploadingVoice by viewModel.isUploadingVoice.collectAsStateWithLifecycle()
    val downloadingVoiceIds by viewModel.downloadingVoiceIds.collectAsStateWithLifecycle()
    val isUploadingMedia by viewModel.isUploadingMedia.collectAsStateWithLifecycle()
    val uploadingMediaLabel by viewModel.uploadingMediaLabel.collectAsStateWithLifecycle()
    val downloadingMediaIds by viewModel.downloadingMediaIds.collectAsStateWithLifecycle()
    val isAddingContact by viewModel.isAddingContact.collectAsStateWithLifecycle()
    val isSavingProfile by viewModel.isSavingProfile.collectAsStateWithLifecycle()
    val isMatchingContacts by viewModel.isMatchingContacts.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    WaslNotificationHelper.isAppInForeground = true
                    WaslNotificationHelper.cancelIncomingCallNotification(context)
                    viewModel.startPresenceHeartbeat()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    WaslNotificationHelper.isAppInForeground = false
                }
                Lifecycle.Event.ON_STOP -> {
                    viewModel.stopPresenceHeartbeat(markOffline = true)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopPresenceHeartbeat(markOffline = false)
        }
    }

    val isRinging = incomingCall != null
    LaunchedEffect(isRinging) {
        val activity = context.findActivity() ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            activity.setShowWhenLocked(isRinging)
            activity.setTurnScreenOn(isRinging)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && WaslNotificationHelper.isAppInForeground) {
            WaslBackgroundService.start(context)
        }
    }

    LaunchedEffect(Unit) {
        // Let initial frame & SurfaceSyncGroup commit before starting background service or permission dialog.
        withFrameNanos { }
        delay(1200L)
        if (WaslNotificationHelper.hasNotificationPermission(context)) {
            WaslBackgroundService.start(context)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    var currentTab by remember { mutableStateOf(WaslTab.CHATS) }
    var pendingCallAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val callPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingCallAction
        pendingCallAction = null
        if (granted) {
            action?.invoke()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("يرجى السماح بصلاحية الميكروفون لإجراء واستقبال المكالمات الصوتية.")
            }
        }
    }

    val runWithCallPermission: (() -> Unit) -> Unit = { action ->
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            action()
        } else {
            pendingCallAction = action
            callPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(incomingIntent) {
        val intent = incomingIntent ?: return@LaunchedEffect
        val chatId = intent.getStringExtra(WaslNotificationHelper.EXTRA_CHAT_ID)
        val callId = intent.getStringExtra(WaslNotificationHelper.EXTRA_CALL_ID)
        val callAction = intent.getStringExtra(WaslNotificationHelper.EXTRA_CALL_ACTION)
        if (!chatId.isNullOrBlank()) {
            viewModel.selectChat(chatId)
        }
        if (!callId.isNullOrBlank()) {
            WaslNotificationHelper.cancelIncomingCallNotification(context, callId)
            if (callAction == WaslNotificationHelper.ACTION_ACCEPT_CALL) {
                runWithCallPermission {
                    viewModel.acceptIncomingCallById(callId)
                }
            }
        }
        onIntentConsumed()
    }

    val selectedChatItem = (chatsState as? UiState.Success)?.data
        ?.firstOrNull { it.chat.id == selectedChatId }
    val selectedChat = selectedChatItem?.chat

    Box(modifier = Modifier.fillMaxSize()) {
        if (selectedChat != null) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets(0),
            ) { innerPadding ->
                Box(modifier = Modifier.padding(innerPadding)) {
                    ChatRoomScreen(
                        chat = selectedChat,
                        messagesState = messagesState,
                        currentUserId = firebaseUser.uid,
                        themeMode = themeMode,
                        wallpaperStyle = wallpaperStyle,
                        peerOnline = selectedChatItem.peerOnline,
                        peerLastSeen = selectedChatItem.peerLastSeen,
                        onBack = { viewModel.selectChat(null) },
                        onSendMessage = { type, text, replyTo, duration, audioPath, pollOpts, checklistItems ->
                            viewModel.sendMessage(
                                chat = selectedChat,
                                messageType = type,
                                text = text,
                                replyTo = replyTo,
                                voiceDurationSec = duration,
                                localAudioPath = audioPath,
                                pollOptions = pollOpts,
                                checklistItems = checklistItems,
                            )
                        },
                        onToggleReaction = { msg, emoji -> viewModel.toggleReaction(selectedChat.id, msg, emoji) },
                        onVotePoll = { msg, idx -> viewModel.votePoll(selectedChat.id, msg, idx) },
                        onToggleChecklist = { msg, idx -> viewModel.toggleChecklistItem(selectedChat.id, msg, idx) },
                        onTogglePin = { msg -> viewModel.togglePinMessage(selectedChat.id, msg) },
                        onEditMessage = { msgId, newText -> viewModel.editMessage(selectedChat.id, msgId, newText) },
                        onDeleteMessage = { msgId -> viewModel.deleteMessage(selectedChat.id, msgId) },
                        onUpdateDisappearTimer = { hours -> viewModel.updateDisappearTimer(selectedChat.id, hours) },
                        onDeleteChat = { viewModel.deleteChat(selectedChat.id) },
                        onStartCall = { type ->
                            val peerUid = selectedChat.memberUids.firstOrNull { it != firebaseUser.uid }.orEmpty()
                            if (peerUid.isNotBlank()) {
                                runWithCallPermission {
                                    viewModel.startCall(peerUid, selectedChat.title, selectedChat.peerPhotoUrl, type)
                                }
                            } else {
                                scope.launch {
                                    snackbarHostState.showSnackbar("لا يمكن بدء مكالمة داخل هذه المحادثة.")
                                }
                            }
                        },
                        onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                        isUploadingPdf = isUploadingPdf,
                        downloadingPdfIds = downloadingPdfIds,
                        onSendPdf = { uri, replyTo ->
                            viewModel.sendPdfMessage(context, selectedChat, uri, replyTo)
                        },
                        onOpenPdf = { msg, share ->
                            viewModel.openOrSharePdf(context, selectedChat.id, msg, share)
                        },
                        isUploadingVoice = isUploadingVoice,
                        downloadingVoiceIds = downloadingVoiceIds,
                        onSendVoice = { clip, replyTo ->
                            viewModel.sendVoiceMessage(context, selectedChat, clip, replyTo)
                        },
                        onResolveVoice = { msg, onReady ->
                            viewModel.resolveVoiceFile(context, selectedChat.id, msg, onReady)
                        },
                        isUploadingMedia = isUploadingMedia,
                        uploadingMediaLabel = uploadingMediaLabel,
                        downloadingMediaIds = downloadingMediaIds,
                        onSendImage = { uri, replyTo ->
                            viewModel.sendImageMessage(context, selectedChat, uri, replyTo)
                        },
                        onSendVideo = { uri, replyTo ->
                            viewModel.sendVideoMessage(context, selectedChat, uri, replyTo)
                        },
                        onResolveMedia = { msg, silent, onReady ->
                            viewModel.resolveMediaFile(context, selectedChat.id, msg, silent, onReady)
                        },
                        onSaveMedia = { msg ->
                            viewModel.saveMediaToGallery(context, selectedChat.id, msg)
                        },
                        onShareMedia = { msg ->
                            viewModel.shareMedia(context, selectedChat.id, msg)
                        },
                    )
                }
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp
                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        if (!useRail) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(
                                                    Color.Transparent,
                                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.42f),
                                                    Color.Transparent,
                                                ),
                                            ),
                                        ),
                                )
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 0.dp,
                                ) {
                                    WaslTab.entries.forEach { tab ->
                                        val selected = currentTab == tab
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { currentTab = tab },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = tab.label,
                                                )
                                            },
                                            label = {
                                                Text(
                                                    tab.label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                )
                                            },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            ),
                                            modifier = Modifier.testTag(tab.tag),
                                        )
                                    }
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .windowInsetsPadding(WindowInsets.statusBars),
                    ) {
                        if (useRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface,
                            ) {
                                WaslTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label,
                                            )
                                        },
                                        label = {
                                            Text(
                                                tab.label,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            )
                                        },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        ),
                                        modifier = Modifier.testTag(tab.tag),
                                    )
                                }
                            }
                        }

                        AnimatedContent(
                            targetState = currentTab,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                            label = "wasl_tab_transition",
                            modifier = Modifier.weight(1f),
                        ) { tab ->
                            when (tab) {
                                WaslTab.CHATS -> {
                                    ChatsListScreen(
                                        chatsState = chatsState,
                                        directoryState = directoryState,
                                        currentUserId = firebaseUser.uid,
                                        searchQuery = searchQuery,
                                        selectedFilter = selectedFilter,
                                        showArchived = showArchived,
                                        onSearchChange = viewModel::setSearchQuery,
                                        onFilterChange = viewModel::setFilter,
                                        onToggleArchived = viewModel::toggleShowArchived,
                                        onOpenChat = { item ->
                                            viewModel.clearUnread(item)
                                            viewModel.selectChat(item.chat.id)
                                        },
                                        onCreateDirectChat = { peer ->
                                            viewModel.createDirectChat(peer) { chatId ->
                                                viewModel.selectChat(chatId)
                                            }
                                        },
                                        onCreateGroupChat = { title, members, hours ->
                                            viewModel.createGroupChat(title, members, hours) { chatId ->
                                                viewModel.selectChat(chatId)
                                            }
                                        },
                                        onTogglePin = viewModel::toggleChatPin,
                                        onToggleMute = viewModel::toggleChatMute,
                                        onToggleArchive = viewModel::toggleChatArchive,
                                        onToggleUnread = viewModel::toggleChatUnread,
                                        onDeleteChat = { item -> viewModel.deleteChat(item.chat.id) },
                                        isAddingContact = isAddingContact,
                                        isMatchingContacts = isMatchingContacts,
                                        defaultCountryCode = viewModel.preferredCountryCode,
                                        onAddContact = { query, countryCode, onDone ->
                                            viewModel.addContactByQuery(query, countryCode) { onDone() }
                                        },
                                        onMatchPhoneContacts = { countryCode ->
                                            viewModel.matchDeviceContacts(context, countryCode)
                                        },
                                        onRemoveContact = viewModel::removeContact,
                                        onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                                    )
                                }
                                WaslTab.STATUSES -> {
                                    StatusesScreen(
                                        statusesState = statusesState,
                                        currentUserId = firebaseUser.uid,
                                        currentDisplayName = viewModel.currentDisplayName,
                                        currentPhotoUrl = viewModel.currentPhotoUrl,
                                        onPostStatus = { caption, palette -> viewModel.postStatus(caption, palette) },
                                        onToggleLike = viewModel::toggleStatusLike,
                                        onDeleteStatus = viewModel::deleteStatus,
                                    )
                                }
                                WaslTab.CALLS -> {
                                    CallsScreen(
                                        callsState = callsState,
                                        directoryState = directoryState,
                                        onStartCall = { peerId, peerName, peerPhoto, type ->
                                            runWithCallPermission {
                                                viewModel.startCall(peerId, peerName, peerPhoto, type)
                                            }
                                        },
                                        onDeleteCall = viewModel::deleteCall,
                                    )
                                }
                                WaslTab.SETTINGS -> {
                                    SettingsScreen(
                                        profileState = profileState,
                                        fallbackName = viewModel.currentDisplayName,
                                        fallbackPhoto = viewModel.currentPhotoUrl,
                                        googlePhotoUrl = viewModel.googlePhotoUrl,
                                        isSavingProfile = isSavingProfile,
                                        themeMode = themeMode,
                                        wallpaperStyle = wallpaperStyle,
                                        notificationSoundEnabled = notificationSoundEnabled,
                                        onSetThemeMode = viewModel::setThemeMode,
                                        onSetWallpaperStyle = viewModel::setWallpaperStyle,
                                        onSetNotificationSoundEnabled = viewModel::setNotificationSoundEnabled,
                                        onTestNotificationSound = viewModel::testNotificationSound,
                                        onEncodeAvatar = { uri -> viewModel.encodeAvatarUri(context, uri) },
                                        onUpdateProfile = { name, bio, handle, lastSeen, readReceipts, disappear, photoUrl, phoneNumber, countryCode, onDone ->
                                            viewModel.updateProfile(
                                                displayName = name,
                                                bio = bio,
                                                handle = handle,
                                                showLastSeen = lastSeen,
                                                showReadReceipts = readReceipts,
                                                defaultDisappearHours = disappear,
                                                photoUrl = photoUrl,
                                                phoneNumber = phoneNumber,
                                                defaultCountryCode = countryCode,
                                                onDone = onDone,
                                            )
                                        },
                                        onSignOut = {
                                            viewModel.stopPresenceHeartbeat(markOffline = true)
                                            WaslBackgroundService.stop(context)
                                            WaslNotificationHelper.clearAllNotifications(context)
                                            performSignOut(credentialManager, scope, onSignedOut)
                                        },
                                        currentUserId = firebaseUser.uid,
                                        onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val incoming = incomingCall
        val currentCall = activeCall
        if (currentCall != null) {
            ActiveCallOverlay(
                session = currentCall,
                onToggleMute = viewModel::toggleCallMute,
                onToggleSpeaker = viewModel::toggleCallSpeaker,
                onEndCall = viewModel::endCall,
            )
        } else if (incoming != null) {
            IncomingCallOverlay(
                signal = incoming,
                onAccept = {
                    runWithCallPermission {
                        viewModel.acceptIncomingCall()
                    }
                },
                onDecline = viewModel::declineIncomingCall,
            )
        }
    }
}
