package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActiveCallSession
import com.example.data.CallDirection
import com.example.data.CallLogEntry
import com.example.data.CallType
import com.example.data.ChatFilter
import com.example.data.ChatListItem
import com.example.data.ChatMessage
import com.example.data.ChatPref
import com.example.data.ChatThread
import com.example.data.DirectoryEntry
import com.example.data.LiveCallSignal
import com.example.data.MediaFileManager
import com.example.data.MessageType
import com.example.data.PdfFileManager
import com.example.data.PresenceUtils
import com.example.data.RecordedVoiceClip
import com.example.data.StatusPost
import com.example.data.ThemeMode
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.VoiceAudioManager
import com.example.data.WallpaperStyle
import com.example.data.WaslNotificationHelper
import com.example.data.WaslPreferences
import com.example.data.WaslRepository
import com.example.data.friendlyErrorMessage
import com.google.firebase.auth.FirebaseUser
import java.io.File
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

@OptIn(ExperimentalCoroutinesApi::class)
class WaslViewModel(
    private val appContext: Context,
    private val repository: WaslRepository,
    private val preferences: WaslPreferences,
    val currentUserId: String,
    private val firebaseUser: FirebaseUser,
) : ViewModel() {

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val liveCallController = LiveCallController(
        context = appContext,
        repository = repository,
        currentUserId = currentUserId,
        scope = viewModelScope,
        events = _events,
    )

    private val _selectedChatId = MutableStateFlow<String?>(null)
    val selectedChatId: StateFlow<String?> = _selectedChatId.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(ChatFilter.ALL)
    val selectedFilter: StateFlow<ChatFilter> = _selectedFilter.asStateFlow()

    private val _showArchived = MutableStateFlow(false)
    val showArchived: StateFlow<Boolean> = _showArchived.asStateFlow()

    val activeCall: StateFlow<ActiveCallSession?> = liveCallController.activeCall
    val incomingCall: StateFlow<LiveCallSignal?> = liveCallController.incomingCall

    private val _isUploadingPdf = MutableStateFlow(false)
    val isUploadingPdf: StateFlow<Boolean> = _isUploadingPdf.asStateFlow()

    private val _downloadingPdfIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadingPdfIds: StateFlow<Set<String>> = _downloadingPdfIds.asStateFlow()

    private val _isUploadingVoice = MutableStateFlow(false)
    val isUploadingVoice: StateFlow<Boolean> = _isUploadingVoice.asStateFlow()

    private val _downloadingVoiceIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadingVoiceIds: StateFlow<Set<String>> = _downloadingVoiceIds.asStateFlow()

    private val _isAddingContact = MutableStateFlow(false)
    val isAddingContact: StateFlow<Boolean> = _isAddingContact.asStateFlow()

    private val _isUploadingMedia = MutableStateFlow(false)
    val isUploadingMedia: StateFlow<Boolean> = _isUploadingMedia.asStateFlow()

    private val _uploadingMediaLabel = MutableStateFlow("")
    val uploadingMediaLabel: StateFlow<String> = _uploadingMediaLabel.asStateFlow()

    private val _downloadingMediaIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadingMediaIds: StateFlow<Set<String>> = _downloadingMediaIds.asStateFlow()

    private val _isSavingProfile = MutableStateFlow(false)
    val isSavingProfile: StateFlow<Boolean> = _isSavingProfile.asStateFlow()

    private val _isMatchingContacts = MutableStateFlow(false)
    val isMatchingContacts: StateFlow<Boolean> = _isMatchingContacts.asStateFlow()

    private val _chatPeerCache = MutableStateFlow<Map<String, DirectoryEntry>>(emptyMap())
    private val peerObserverJobs = ConcurrentHashMap<String, Job>()
    private val _presenceTick = MutableStateFlow(System.currentTimeMillis())
    private var heartbeatJob: Job? = null

    val themeMode: StateFlow<ThemeMode> = preferences.themeMode.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = ThemeMode.LIGHT,
    )

    val wallpaperStyle: StateFlow<WallpaperStyle> = preferences.wallpaperStyle.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = WallpaperStyle.ARABESQUE,
    )

    val notificationSoundEnabled: StateFlow<Boolean> = preferences.notificationSoundEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = true,
    )

    private val seenChatTimestamps = mutableMapOf<String, Long>()
    private var hasSeededChatNotifications = false

    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeProfile(currentUserId)
        .asUiState("profile")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    private val directoryFlow: Flow<List<DirectoryEntry>> = repository.observeContacts(currentUserId)
    private val chatsFlow: Flow<List<ChatThread>> = repository.observeChats(currentUserId)
    private val chatPrefsFlow: Flow<Map<String, ChatPref>> = repository.observeChatPrefs(currentUserId)

    val directoryState: StateFlow<UiState<List<DirectoryEntry>>> = combine(
        directoryFlow,
        _chatPeerCache,
        _presenceTick,
    ) { contacts, peerCache, nowMs ->
        contacts.map { contact ->
            val live = peerCache[contact.userId]
            if (live != null) {
                contact.copy(
                    displayName = live.displayName.ifBlank { contact.displayName },
                    photoUrl = live.photoUrl.ifBlank { contact.photoUrl },
                    bio = live.bio.ifBlank { contact.bio },
                    online = PresenceUtils.isOnlineNow(live.online, live.updatedAt, nowMs),
                    updatedAt = live.updatedAt,
                )
            } else {
                contact.copy(online = false)
            }
        }
    }.asUiState("contacts")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val chatsState: StateFlow<UiState<List<ChatListItem>>> = combine(
        chatsFlow,
        chatPrefsFlow,
        _chatPeerCache,
        _presenceTick,
    ) { chats, prefs, peerCache, nowMs ->
        chats.map { chat ->
            var peerOnline = false
            var peerLastSeen: com.google.firebase.Timestamp? = null
            val resolvedChat = if (chat.chatType == com.example.data.ChatType.DIRECT.name) {
                val peerUid = chat.memberUids.firstOrNull { it != currentUserId }
                val peer = peerUid?.let { peerCache[it] }
                if (peer != null) {
                    peerOnline = PresenceUtils.isOnlineNow(peer.online, peer.updatedAt, nowMs)
                    peerLastSeen = peer.updatedAt
                    chat.copy(
                        title = peer.displayName.ifBlank { chat.title },
                        peerName = peer.displayName.ifBlank { chat.peerName },
                        peerPhotoUrl = peer.photoUrl.ifBlank { chat.peerPhotoUrl },
                    )
                } else {
                    if (chat.createdBy.isNotBlank() && chat.createdBy != currentUserId) {
                        chat.copy(
                            title = "مستخدم وصل",
                            peerName = "مستخدم وصل",
                            peerPhotoUrl = "",
                        )
                    } else {
                        chat
                    }
                }
            } else {
                chat
            }
            ChatListItem(
                chat = resolvedChat,
                pref = prefs[chat.id] ?: ChatPref(),
                peerOnline = peerOnline,
                peerLastSeen = peerLastSeen,
            )
        }.sortedWith(
            compareByDescending<ChatListItem> { it.pref.pinned }
                .thenByDescending { it.chat.updatedAt?.seconds ?: it.chat.createdAt?.seconds ?: 0L }
        )
    }.asUiState("chats")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    private fun ensureChatPeerLoaded(peerUid: String) {
        if (peerUid.isBlank() || peerUid == currentUserId) return
        if (peerObserverJobs.containsKey(peerUid)) return
        val job = if (peerObserverJobs.size >= MAX_LIVE_PEER_OBSERVERS) {
            // One-shot fallback beyond cap to avoid excessive listeners
            viewModelScope.launch {
                val entry = repository.getDirectoryEntry(peerUid)
                if (entry != null) {
                    _chatPeerCache.value = _chatPeerCache.value + (peerUid to entry)
                }
            }
        } else {
            viewModelScope.launch {
                repository.observeDirectoryEntry(peerUid)
                    .catch { emit(null) }
                    .collect { entry ->
                        if (entry != null) {
                            _chatPeerCache.value = _chatPeerCache.value + (peerUid to entry)
                        }
                    }
            }
        }
        val existing = peerObserverJobs.putIfAbsent(peerUid, job)
        if (existing != null) {
            job.cancel()
        }
    }

    val statusesState: StateFlow<UiState<List<StatusPost>>> = repository.observeStatuses()
        .asUiState("statuses")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val callsState: StateFlow<UiState<List<CallLogEntry>>> = repository.observeCalls(currentUserId)
        .asUiState("calls")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val messagesState: StateFlow<UiState<List<ChatMessage>>> = _selectedChatId
        .flatMapLatest { chatId ->
            if (chatId.isNullOrBlank()) {
                flowOf<UiState<List<ChatMessage>>>(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(chatId).asUiState("messages:$chatId")
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    init {
        viewModelScope.launch {
            repository.ensureUserInitialized(firebaseUser).onFailure { error ->
                _events.tryEmit(friendlyErrorMessage(error))
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(PRESENCE_TICK_INTERVAL_MS)
                _presenceTick.value = System.currentTimeMillis()
            }
        }
        viewModelScope.launch {
            combine(
                directoryFlow.catch { emit(emptyList()) },
                chatsFlow.catch { emit(emptyList()) },
            ) { contacts, chats ->
                buildSet {
                    contacts.forEach { if (it.userId.isNotBlank() && it.userId != currentUserId) add(it.userId) }
                    chats.forEach { chat ->
                        if (chat.chatType == com.example.data.ChatType.DIRECT.name) {
                            chat.memberUids.firstOrNull { it != currentUserId }?.let { add(it) }
                        }
                    }
                }
            }
                .distinctUntilChanged()
                .collect { peerUids ->
                    peerUids.forEach { ensureChatPeerLoaded(it) }
                }
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                WaslNotificationHelper.ensureChannels(appContext)
            }
            chatsState
                .collect { state ->
                    if (state !is UiState.Success) return@collect
                    val items = state.data
                    if (!hasSeededChatNotifications) {
                        items.forEach { item ->
                            val ts = item.chat.updatedAt?.let { it.seconds * 1000L + it.nanoseconds / 1_000_000L } ?: 0L
                            seenChatTimestamps[item.chat.id] = ts
                            WaslNotificationHelper.seedMessageSignature(item.chat.id, ts, item.chat.lastMessageText)
                        }
                        hasSeededChatNotifications = true
                        return@collect
                    }

                    items.forEach { item ->
                        val ts = item.chat.updatedAt?.let { it.seconds * 1000L + it.nanoseconds / 1_000_000L } ?: 0L
                        val previous = seenChatTimestamps[item.chat.id]
                        seenChatTimestamps[item.chat.id] = ts

                        val isNewUpdate = previous == null || ts > previous
                        val fromOtherUser = item.chat.lastMessageSenderId.isNotBlank() &&
                            item.chat.lastMessageSenderId != currentUserId
                        val isMuted = item.pref.muted

                        if (isNewUpdate && fromOtherUser && !isMuted) {
                            val isSameChatOpen = _selectedChatId.value == item.chat.id
                            WaslNotificationHelper.notifyIncomingMessage(
                                context = appContext,
                                chatId = item.chat.id,
                                title = item.chat.title.ifBlank { "رسالة جديدة" },
                                preview = item.chat.lastMessageText,
                                soundEnabled = notificationSoundEnabled.value,
                                isSameChatOpen = isSameChatOpen,
                                timestampMs = ts,
                            )
                        }
                    }
                }
        }
    }

    fun startPresenceHeartbeat() {
        if (heartbeatJob?.isActive == true) return
        heartbeatJob = viewModelScope.launch {
            while (isActive) {
                repository.setPresence(currentUserId, true)
                delay(PresenceUtils.HEARTBEAT_INTERVAL_MS)
            }
        }
    }

    fun stopPresenceHeartbeat(markOffline: Boolean) {
        heartbeatJob?.cancel()
        heartbeatJob = null
        if (markOffline) {
            viewModelScope.launch {
                repository.setPresence(currentUserId, false)
            }
        }
    }

    fun setOnlinePresence(online: Boolean) {
        viewModelScope.launch {
            repository.setPresence(currentUserId, online)
        }
    }

    fun acceptIncomingCallById(callId: String) {
        liveCallController.acceptIncomingCallById(callId)
    }

    val currentDisplayName: String
        get() = (profileState.value as? UiState.Success)?.data?.displayName?.takeIf { it.isNotBlank() }
            ?: firebaseUser.displayName?.takeIf { it.isNotBlank() }
            ?: "مستخدم وصل"

    val googlePhotoUrl: String
        get() = firebaseUser.photoUrl?.toString().orEmpty()

    val currentPhotoUrl: String
        get() {
            val loaded = profileState.value
            return if (loaded is UiState.Success && loaded.data != null) {
                loaded.data.photoUrl
            } else {
                firebaseUser.photoUrl?.toString().orEmpty()
            }
        }

    val currentPhoneNumber: String
        get() = (profileState.value as? UiState.Success)?.data?.phoneNumber.orEmpty()

    val preferredCountryCode: String
        get() = com.example.data.PhoneUtils.detectCountryCode(currentPhoneNumber, "966")

    private fun <T> Flow<T>.asUiState(label: String): Flow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Stream error in $label", rootError)
                emit(UiState.Error(friendlyErrorMessage(rootError)))
            }

    fun selectChat(chatId: String?) {
        _selectedChatId.value = chatId
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setFilter(filter: ChatFilter) {
        _selectedFilter.value = filter
    }

    fun toggleShowArchived() {
        _showArchived.value = !_showArchived.value
    }

    fun createDirectChat(peer: DirectoryEntry, onOpened: (String) -> Unit) {
        viewModelScope.launch {
            val defaultHours = (profileState.value as? UiState.Success)?.data?.defaultDisappearHours ?: 0L
            repository.createDirectChat(peer, defaultHours)
                .onSuccess { chatId -> onOpened(chatId) }
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun createGroupChat(title: String, memberUids: List<String>, disappearHours: Long, onOpened: (String) -> Unit) {
        viewModelScope.launch {
            repository.createGroupChat(title, memberUids, disappearHours)
                .onSuccess { chatId -> onOpened(chatId) }
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun toggleChatPin(item: ChatListItem) {
        viewModelScope.launch {
            repository.toggleChatPref(item.chat.id, item.pref, pinned = !item.pref.pinned)
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun toggleChatMute(item: ChatListItem) {
        viewModelScope.launch {
            repository.toggleChatPref(item.chat.id, item.pref, muted = !item.pref.muted)
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun toggleChatArchive(item: ChatListItem) {
        viewModelScope.launch {
            repository.toggleChatPref(item.chat.id, item.pref, archived = !item.pref.archived)
                .onSuccess {
                    _events.tryEmit(if (!item.pref.archived) "تمت أرشفة المحادثة" else "تمت استعادة المحادثة")
                }
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun toggleChatUnread(item: ChatListItem) {
        viewModelScope.launch {
            repository.toggleChatPref(item.chat.id, item.pref, unread = !item.pref.unread)
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun clearUnread(item: ChatListItem) {
        if (!item.pref.unread) return
        viewModelScope.launch {
            repository.toggleChatPref(item.chat.id, item.pref, unread = false)
        }
    }

    fun updateDisappearTimer(chatId: String, hours: Long) {
        viewModelScope.launch {
            repository.updateChatDisappearTimer(chatId, hours)
                .onSuccess {
                    val label = when (hours) {
                        24L -> "24 ساعة"
                        168L -> "7 أيام"
                        else -> "متوقفة"
                    }
                    _events.tryEmit("الرسائل المؤقتة: $label")
                }
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun deleteChat(chatId: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteChat(chatId)
                .onSuccess {
                    if (_selectedChatId.value == chatId) _selectedChatId.value = null
                    _events.tryEmit("تم حذف المحادثة")
                    onDeleted()
                }
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun sendMessage(
        chat: ChatThread,
        messageType: MessageType,
        text: String,
        replyTo: ChatMessage? = null,
        voiceDurationSec: Long = 0L,
        localAudioPath: String = "",
        pollOptions: List<String> = emptyList(),
        checklistItems: List<String> = emptyList(),
    ) {
        viewModelScope.launch {
            repository.sendMessage(
                chat = chat,
                senderName = currentDisplayName,
                messageType = messageType,
                text = text,
                replyTo = replyTo,
                voiceDurationSec = voiceDurationSec,
                localAudioPath = localAudioPath,
                pollOptions = pollOptions,
                checklistItems = checklistItems,
            ).onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun sendPdfMessage(
        context: Context,
        chat: ChatThread,
        uri: Uri,
        replyTo: ChatMessage? = null,
    ) {
        if (_isUploadingPdf.value) {
            _events.tryEmit("جارٍ رفع ملف آخر حالياً، يرجى الانتظار.")
            return
        }
        viewModelScope.launch {
            _isUploadingPdf.value = true
            try {
                val appContext = context.applicationContext
                val picked = PdfFileManager.readPdfFromUri(appContext, uri)
                    .getOrElse { error ->
                        _events.tryEmit(error.message ?: "تعذّر قراءة ملف PDF.")
                        return@launch
                    }
                repository.sendPdfMessage(
                    context = appContext,
                    chat = chat,
                    senderName = currentDisplayName,
                    pickedPdf = picked,
                    replyTo = replyTo,
                ).onSuccess {
                    _events.tryEmit("تم إرسال ملف PDF بنجاح")
                }.onFailure {
                    _events.tryEmit(friendlyErrorMessage(it))
                }
            } finally {
                _isUploadingPdf.value = false
            }
        }
    }

    fun openOrSharePdf(
        context: Context,
        chatId: String,
        message: ChatMessage,
        share: Boolean = false,
    ) {
        if (message.id in _downloadingPdfIds.value) return
        viewModelScope.launch {
            val appContext = context.applicationContext
            val cached = withContext(Dispatchers.IO) {
                PdfFileManager.getCachedFile(appContext, message)
            }
            val file = if (cached != null) {
                cached
            } else {
                _downloadingPdfIds.value = _downloadingPdfIds.value + message.id
                try {
                    val bytes = repository.downloadPdfBytes(chatId, message.id)
                        .getOrElse { error ->
                            _events.tryEmit(friendlyErrorMessage(error))
                            return@launch
                        }
                    withContext(Dispatchers.IO) {
                        PdfFileManager.saveToCache(appContext, message.id, bytes)
                    }
                } finally {
                    _downloadingPdfIds.value = _downloadingPdfIds.value - message.id
                }
            }
            val actionResult = if (share) {
                PdfFileManager.sharePdf(appContext, file, message.fileName.ifBlank { message.text })
            } else {
                PdfFileManager.openPdf(appContext, file)
            }
            actionResult.onFailure { error ->
                _events.tryEmit(error.message ?: "تعذّر فتح ملف PDF.")
            }
        }
    }

    fun sendVoiceMessage(
        context: Context,
        chat: ChatThread,
        clip: RecordedVoiceClip,
        replyTo: ChatMessage? = null,
    ) {
        if (_isUploadingVoice.value) {
            _events.tryEmit("جارٍ رفع رسالة صوتية أخرى حالياً، يرجى الانتظار.")
            return
        }
        viewModelScope.launch {
            _isUploadingVoice.value = true
            try {
                repository.sendVoiceMessage(
                    context = context.applicationContext,
                    chat = chat,
                    senderName = currentDisplayName,
                    clip = clip,
                    replyTo = replyTo,
                ).onFailure { error ->
                    _events.tryEmit(friendlyErrorMessage(error))
                }
            } finally {
                _isUploadingVoice.value = false
            }
        }
    }

    fun resolveVoiceFile(
        context: Context,
        chatId: String,
        message: ChatMessage,
        onReady: (File) -> Unit,
    ) {
        if (message.id in _downloadingVoiceIds.value) return
        viewModelScope.launch {
            val appCtx = context.applicationContext
            val cached = withContext(Dispatchers.IO) {
                VoiceAudioManager.getCachedFile(appCtx, message)
            }
            if (cached != null) {
                onReady(cached)
                return@launch
            }
            if (message.fileChunkCount <= 0L) {
                _events.tryEmit("هذه الرسالة الصوتية أُرسلت بالنسخة القديمة ولا تتوفر على السحابة.")
                return@launch
            }
            _downloadingVoiceIds.value = _downloadingVoiceIds.value + message.id
            try {
                val bytes = repository.downloadVoiceBytes(chatId, message.id)
                    .getOrElse { error ->
                        _events.tryEmit(friendlyErrorMessage(error))
                        return@launch
                    }
                val file = withContext(Dispatchers.IO) {
                    VoiceAudioManager.saveToCache(appCtx, message.id, bytes)
                }
                onReady(file)
            } finally {
                _downloadingVoiceIds.value = _downloadingVoiceIds.value - message.id
            }
        }
    }

    fun sendImageMessage(
        context: Context,
        chat: ChatThread,
        uri: Uri,
        replyTo: ChatMessage? = null,
    ) {
        if (_isUploadingMedia.value) {
            _events.tryEmit("جارٍ رفع صورة أو فيديو آخر حالياً، يرجى الانتظار.")
            return
        }
        viewModelScope.launch {
            _isUploadingMedia.value = true
            _uploadingMediaLabel.value = "جارٍ ضغط وإرسال الصورة…"
            try {
                val appContext = context.applicationContext
                val picked = MediaFileManager.readAndCompressImageFromUri(appContext, uri)
                    .getOrElse { error ->
                        _events.tryEmit(error.message ?: "تعذّر قراءة الصورة.")
                        return@launch
                    }
                repository.sendMediaMessage(
                    context = appContext,
                    chat = chat,
                    senderName = currentDisplayName,
                    pickedMedia = picked,
                    replyTo = replyTo,
                ).onFailure { error ->
                    _events.tryEmit(friendlyErrorMessage(error))
                }
            } finally {
                _isUploadingMedia.value = false
                _uploadingMediaLabel.value = ""
            }
        }
    }

    fun sendVideoMessage(
        context: Context,
        chat: ChatThread,
        uri: Uri,
        replyTo: ChatMessage? = null,
    ) {
        if (_isUploadingMedia.value) {
            _events.tryEmit("جارٍ رفع صورة أو فيديو آخر حالياً، يرجى الانتظار.")
            return
        }
        viewModelScope.launch {
            _isUploadingMedia.value = true
            _uploadingMediaLabel.value = "جارٍ رفع وإرسال الفيديو…"
            try {
                val appContext = context.applicationContext
                val picked = MediaFileManager.readVideoFromUri(appContext, uri)
                    .getOrElse { error ->
                        _events.tryEmit(error.message ?: "تعذّر قراءة الفيديو.")
                        return@launch
                    }
                repository.sendMediaMessage(
                    context = appContext,
                    chat = chat,
                    senderName = currentDisplayName,
                    pickedMedia = picked,
                    replyTo = replyTo,
                ).onSuccess {
                    _events.tryEmit("تم إرسال الفيديو بنجاح")
                }.onFailure { error ->
                    _events.tryEmit(friendlyErrorMessage(error))
                }
            } finally {
                _isUploadingMedia.value = false
                _uploadingMediaLabel.value = ""
            }
        }
    }

    fun resolveMediaFile(
        context: Context,
        chatId: String,
        message: ChatMessage,
        silent: Boolean = false,
        onReady: (File) -> Unit,
    ) {
        if (message.id in _downloadingMediaIds.value) return
        viewModelScope.launch {
            val appCtx = context.applicationContext
            val cached = withContext(Dispatchers.IO) {
                MediaFileManager.getCachedFile(appCtx, message)
            }
            if (cached != null) {
                onReady(cached)
                return@launch
            }
            val isVideo = message.typeEnum == MessageType.VIDEO
            if (message.fileChunkCount <= 0L) {
                if (!silent) _events.tryEmit("هذا الملف غير متوفر على السحابة.")
                return@launch
            }
            _downloadingMediaIds.value = _downloadingMediaIds.value + message.id
            try {
                val bytes = repository.downloadMediaBytes(chatId, message.id, isVideo)
                    .getOrElse { error ->
                        if (!silent) _events.tryEmit(friendlyErrorMessage(error))
                        return@launch
                    }
                val file = withContext(Dispatchers.IO) {
                    MediaFileManager.saveToCache(appCtx, message.id, message.fileName, isVideo, bytes)
                }
                onReady(file)
            } finally {
                _downloadingMediaIds.value = _downloadingMediaIds.value - message.id
            }
        }
    }

    fun saveMediaToGallery(context: Context, chatId: String, message: ChatMessage) {
        val isVideo = message.typeEnum == MessageType.VIDEO
        resolveMediaFile(context, chatId, message) { file ->
            viewModelScope.launch {
                val name = message.fileName.ifBlank { if (isVideo) "wasl_video.mp4" else "wasl_photo.jpg" }
                MediaFileManager.saveToGallery(context.applicationContext, file, name, isVideo)
                    .onSuccess { msg -> _events.tryEmit(msg) }
                    .onFailure { err -> _events.tryEmit(err.message ?: "تعذّر الحفظ في المعرض.") }
            }
        }
    }

    fun shareMedia(context: Context, chatId: String, message: ChatMessage) {
        val isVideo = message.typeEnum == MessageType.VIDEO
        resolveMediaFile(context, chatId, message) { file ->
            val name = message.fileName.ifBlank { if (isVideo) "wasl_video.mp4" else "wasl_photo.jpg" }
            MediaFileManager.shareMedia(context.applicationContext, file, name, isVideo)
                .onFailure { err -> _events.tryEmit(err.message ?: "تعذّر مشاركة الملف.") }
        }
    }

    fun toggleReaction(chatId: String, message: ChatMessage, emoji: String) {
        viewModelScope.launch {
            repository.toggleReaction(chatId, message, emoji)
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun votePoll(chatId: String, message: ChatMessage, optionIndex: Int) {
        viewModelScope.launch {
            repository.votePoll(chatId, message, optionIndex)
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun toggleChecklistItem(chatId: String, message: ChatMessage, itemIndex: Int) {
        viewModelScope.launch {
            repository.toggleChecklistItem(chatId, message, itemIndex)
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun togglePinMessage(chatId: String, message: ChatMessage) {
        viewModelScope.launch {
            repository.togglePinMessage(chatId, message)
                .onSuccess {
                    _events.tryEmit(if (!message.pinned) "تم تثبيت الرسالة" else "تم إلغاء التثبيت")
                }
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun editMessage(chatId: String, messageId: String, newText: String) {
        viewModelScope.launch {
            repository.editMessage(chatId, messageId, newText)
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun deleteMessage(chatId: String, messageId: String) {
        viewModelScope.launch {
            repository.softDeleteMessage(chatId, messageId)
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun postStatus(caption: String, paletteIndex: Int, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.postStatus(currentDisplayName, currentPhotoUrl, caption, paletteIndex)
                .onSuccess {
                    _events.tryEmit("تم نشر حالتك بنجاح")
                    onDone()
                }
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun toggleStatusLike(status: StatusPost) {
        viewModelScope.launch {
            repository.toggleStatusLike(status)
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun deleteStatus(statusId: String) {
        viewModelScope.launch {
            repository.deleteStatus(statusId)
                .onSuccess { _events.tryEmit("تم حذف الحالة") }
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun startCall(peerId: String, peerName: String, peerPhotoUrl: String, callType: CallType) {
        liveCallController.startOutgoingCall(
            callerName = currentDisplayName,
            callerPhotoUrl = currentPhotoUrl,
            peerId = peerId,
            peerName = peerName,
            peerPhotoUrl = peerPhotoUrl,
            callType = callType,
        )
    }

    fun acceptIncomingCall() {
        liveCallController.acceptIncomingCall()
    }

    fun declineIncomingCall() {
        liveCallController.declineIncomingCall()
    }

    fun toggleCallMute() {
        liveCallController.toggleMute()
    }

    fun toggleCallSpeaker() {
        liveCallController.toggleSpeakerphone()
    }

    fun endCall() {
        liveCallController.endCall()
    }

    override fun onCleared() {
        heartbeatJob?.cancel()
        peerObserverJobs.values.forEach { it.cancel() }
        peerObserverJobs.clear()
        liveCallController.dispose()
        super.onCleared()
    }

    fun deleteCall(callId: String) {
        viewModelScope.launch {
            repository.deleteCall(callId)
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    suspend fun encodeAvatarUri(context: Context, uri: Uri): Result<String> =
        MediaFileManager.readAndCropAvatarDataUrl(context.applicationContext, uri)

    fun updateProfile(
        displayName: String,
        bio: String,
        handle: String,
        showLastSeen: Boolean,
        showReadReceipts: Boolean,
        defaultDisappearHours: Long,
        photoUrl: String? = null,
        phoneNumber: String? = null,
        defaultCountryCode: String = "966",
        onDone: () -> Unit = {},
    ) {
        if (_isSavingProfile.value) return
        viewModelScope.launch {
            _isSavingProfile.value = true
            try {
                repository.updateProfile(
                    displayName = displayName,
                    bio = bio,
                    handle = handle,
                    showLastSeen = showLastSeen,
                    showReadReceipts = showReadReceipts,
                    defaultDisappearHours = defaultDisappearHours,
                    photoUrl = photoUrl,
                    phoneNumber = phoneNumber,
                    defaultCountryCode = defaultCountryCode,
                ).onSuccess {
                    _events.tryEmit("تم حفظ تعديلات الملف الشخصي بنجاح")
                    onDone()
                }.onFailure { error ->
                    val msg = if (error is IllegalArgumentException) {
                        error.message ?: "تعذّر حفظ الملف الشخصي."
                    } else {
                        friendlyErrorMessage(error)
                    }
                    _events.tryEmit(msg)
                }
            } finally {
                _isSavingProfile.value = false
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun setWallpaperStyle(style: WallpaperStyle) {
        viewModelScope.launch { preferences.setWallpaperStyle(style) }
    }

    fun setNotificationSoundEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setNotificationSoundEnabled(enabled) }
    }

    fun addContactByQuery(
        rawQuery: String,
        defaultCountryCode: String = preferredCountryCode,
        onAdded: (DirectoryEntry) -> Unit = {},
    ) {
        if (_isAddingContact.value) return
        viewModelScope.launch {
            _isAddingContact.value = true
            try {
                repository.lookupAndAddContact(rawQuery, defaultCountryCode)
                    .onSuccess { entry ->
                        _events.tryEmit("تمت إضافة ${entry.displayName} إلى جهات اتصالك الخاصة")
                        onAdded(entry)
                    }
                    .onFailure { error ->
                        val msg = if (error is IllegalArgumentException) {
                            error.message ?: "لم يتم العثور على المستخدم."
                        } else {
                            friendlyErrorMessage(error)
                        }
                        _events.tryEmit(msg)
                    }
            } finally {
                _isAddingContact.value = false
            }
        }
    }

    fun matchDeviceContacts(
        context: Context,
        defaultCountryCode: String = preferredCountryCode,
    ) {
        if (_isMatchingContacts.value) return
        viewModelScope.launch {
            _isMatchingContacts.value = true
            try {
                repository.matchDeviceContacts(context.applicationContext, defaultCountryCode)
                    .onSuccess { count ->
                        val msg = when {
                            count == 0 -> "لم يتم العثور على مشتركين جدد في جهات اتصال هاتفك حالياً."
                            count == 1 -> "تمت مطابقة وإضافة جهة اتصال واحدة تستخدم وصل."
                            else -> "تمت مطابقة وإضافة $count جهات اتصال تستخدم وصل."
                        }
                        _events.tryEmit(msg)
                    }
                    .onFailure { error ->
                        val msg = if (error is IllegalStateException) {
                            error.message ?: "تعذّرت مطابقة جهات الاتصال."
                        } else {
                            friendlyErrorMessage(error)
                        }
                        _events.tryEmit(msg)
                    }
            } finally {
                _isMatchingContacts.value = false
            }
        }
    }

    fun removeContact(contactUid: String) {
        viewModelScope.launch {
            repository.removeContact(contactUid)
                .onSuccess { _events.tryEmit("تمت إزالة جهة الاتصال من قائمتك الخاصة") }
                .onFailure { _events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun testNotificationSound() {
        WaslNotificationHelper.playIncomingMessageTone(appContext)
    }

    private companion object {
        const val TAG = "WaslVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
        const val PRESENCE_TICK_INTERVAL_MS = 20_000L
        const val MAX_LIVE_PEER_OBSERVERS = 30
    }
}
