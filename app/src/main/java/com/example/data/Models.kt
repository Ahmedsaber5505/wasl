package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ChatType { DIRECT, GROUP, SELF }

enum class MessageType { TEXT, VOICE, POLL, CHECKLIST, LOCATION, EVENT, PDF, IMAGE, VIDEO }

enum class CallType { AUDIO, VIDEO }

enum class CallDirection { OUTGOING, INCOMING, MISSED }

enum class LiveCallStatus { RINGING, ACCEPTED, DECLINED, ENDED, BUSY, MISSED }

enum class ChatFilter { ALL, UNREAD, PINNED, GROUPS, DISAPPEARING }

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class WallpaperStyle { ARABESQUE, MINIMAL, SOFT_EMERALD }

inline fun <reified T : Enum<T>> safeEnumValueOf(raw: String?, default: T): T =
    enumValues<T>().firstOrNull { it.name == raw } ?: default

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val handle: String = "",
    val bio: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val phoneNumber: String = "",
    val phoneHash: String = "",
    val online: Boolean = false,
    val showLastSeen: Boolean = true,
    val showReadReceipts: Boolean = true,
    val defaultDisappearHours: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class DirectoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val handle: String = "",
    val bio: String = "",
    val photoUrl: String = "",
    val online: Boolean = false,
    val discoverable: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatThread(
    @DocumentId val id: String = "",
    val title: String = "",
    val chatType: String = ChatType.DIRECT.name,
    val memberUids: List<String> = emptyList(),
    val peerName: String = "",
    val peerPhotoUrl: String = "",
    val createdBy: String = "",
    val lastMessageText: String = "",
    val lastMessageSenderId: String = "",
    val pinnedMessageId: String = "",
    val pinnedMessageText: String = "",
    val disappearHours: Long = 0L,
    val accentIndex: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val typeEnum: ChatType get() = safeEnumValueOf(chatType, ChatType.DIRECT)
}

@Keep
@IgnoreExtraProperties
data class ChatPref(
    @DocumentId val id: String = "",
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val archived: Boolean = false,
    val unread: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val messageType: String = MessageType.TEXT.name,
    val text: String = "",
    val replyToId: String = "",
    val replyToSender: String = "",
    val replyToText: String = "",
    val voiceDurationSec: Long = 0L,
    val localAudioPath: String = "",
    val fileName: String = "",
    val fileSizeBytes: Long = 0L,
    val fileChunkCount: Long = 0L,
    val localFilePath: String = "",
    val pollOptions: List<String> = emptyList(),
    val pollVotes: Map<String, String> = emptyMap(),
    val checklistItems: List<String> = emptyList(),
    val checklistDone: List<String> = emptyList(),
    val reactions: Map<String, String> = emptyMap(),
    val pinned: Boolean = false,
    val edited: Boolean = false,
    val deleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val typeEnum: MessageType get() = safeEnumValueOf(messageType, MessageType.TEXT)
}

@Keep
@IgnoreExtraProperties
data class StatusPost(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val authorPhotoUrl: String = "",
    val caption: String = "",
    val paletteIndex: Long = 0L,
    val visible: Boolean = true,
    val likedBy: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CallLogEntry(
    @DocumentId val id: String = "",
    val peerId: String = "",
    val peerName: String = "",
    val peerPhotoUrl: String = "",
    val callType: String = CallType.AUDIO.name,
    val direction: String = CallDirection.OUTGOING.name,
    val durationSec: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    val callTypeEnum: CallType get() = safeEnumValueOf(callType, CallType.AUDIO)
    val directionEnum: CallDirection get() = safeEnumValueOf(direction, CallDirection.OUTGOING)
}

data class ChatListItem(
    val chat: ChatThread,
    val pref: ChatPref = ChatPref(),
    val peerOnline: Boolean = false,
    val peerLastSeen: Timestamp? = null,
)

object PresenceUtils {
    const val PRESENCE_TTL_MS = 120_000L
    const val HEARTBEAT_INTERVAL_MS = 45_000L

    fun isOnlineNow(
        online: Boolean,
        updatedAt: Timestamp?,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!online || updatedAt == null) return false
        val updatedMillis = updatedAt.seconds * 1000L + updatedAt.nanoseconds / 1_000_000L
        return (nowMillis - updatedMillis) in -60_000L..PRESENCE_TTL_MS
    }

    fun formatStatusLabel(
        online: Boolean,
        updatedAt: Timestamp?,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        if (isOnlineNow(online, updatedAt, nowMillis)) return "متصل الآن"
        if (updatedAt == null) return "غير متصل"
        val updatedMillis = updatedAt.seconds * 1000L + updatedAt.nanoseconds / 1_000_000L
        val diffMs = (nowMillis - updatedMillis).coerceAtLeast(0L)
        val diffMin = diffMs / 60_000L
        return when {
            diffMin < 2L -> "آخر ظهور الآن"
            diffMin < 60L -> "آخر ظهور منذ $diffMin د"
            diffMin < 24L * 60L -> {
                val calNow = java.util.Calendar.getInstance().apply { timeInMillis = nowMillis }
                val calSeen = java.util.Calendar.getInstance().apply { timeInMillis = updatedMillis }
                val timeStr = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(calSeen.time)
                if (calNow.get(java.util.Calendar.DAY_OF_YEAR) == calSeen.get(java.util.Calendar.DAY_OF_YEAR)) {
                    "آخر ظهور اليوم $timeStr"
                } else {
                    "آخر ظهور أمس $timeStr"
                }
            }
            diffMin < 48L * 60L -> "آخر ظهور أمس"
            else -> {
                val dateStr = java.text.SimpleDateFormat("d/M", java.util.Locale.US)
                    .format(java.util.Date(updatedMillis))
                "آخر ظهور $dateStr"
            }
        }
    }
}

@Keep
@IgnoreExtraProperties
data class LiveCallSignal(
    @DocumentId val id: String = "",
    val callId: String = "",
    val callerId: String = "",
    val callerName: String = "",
    val callerPhotoUrl: String = "",
    val calleeId: String = "",
    val calleeName: String = "",
    val calleePhotoUrl: String = "",
    val memberUids: List<String> = emptyList(),
    val callType: String = CallType.AUDIO.name,
    val status: String = LiveCallStatus.RINGING.name,
    val offerSdp: String = "",
    val answerSdp: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val callTypeEnum: CallType get() = safeEnumValueOf(callType, CallType.AUDIO)
    val statusEnum: LiveCallStatus get() = safeEnumValueOf(status, LiveCallStatus.ENDED)
}

@Keep
@IgnoreExtraProperties
data class IceCandidateSignal(
    @DocumentId val id: String = "",
    val callId: String = "",
    val senderId: String = "",
    val memberUids: List<String> = emptyList(),
    val sdpMid: String = "",
    val sdpMLineIndex: Long = 0L,
    val sdp: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

data class ActiveCallSession(
    val callId: String,
    val peerId: String,
    val peerName: String,
    val peerPhotoUrl: String,
    val callType: CallType,
    val isIncoming: Boolean = false,
    val status: LiveCallStatus = LiveCallStatus.RINGING,
    val isConnected: Boolean = false,
    val statusLabel: String = "جارٍ الاتصال…",
    val startTimeMillis: Long = System.currentTimeMillis(),
    val connectedAtMillis: Long? = null,
    val muted: Boolean = false,
    val speakerOn: Boolean = false,
)
