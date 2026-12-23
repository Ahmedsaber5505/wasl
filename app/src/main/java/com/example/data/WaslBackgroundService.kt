package com.example.data

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight remoteMessaging foreground service that keeps Firestore listeners alive
 * while Wasl is minimized or locked so messages & incoming calls alert immediately.
 */
class WaslBackgroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var chatsListener: ListenerRegistration? = null
    private var prefsListener: ListenerRegistration? = null
    private var callsListener: ListenerRegistration? = null
    private var attachedUid: String? = null

    private val seenChatTimestamps = ConcurrentHashMap<String, Long>()
    private val mutedChatIds = ConcurrentHashMap.newKeySet<String>()
    private val peerNameCache = ConcurrentHashMap<String, String>()
    private val handledCallIds = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var chatsSeeded = false

    @Volatile
    private var soundEnabled = true

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        WaslNotificationHelper.ensureChannels(applicationContext)
        serviceScope.launch {
            try {
                WaslPreferences(applicationContext).notificationSoundEnabled.collect { enabled ->
                    soundEnabled = enabled
                }
            } catch (_: Exception) {
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            detachListeners()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        val currentUser = Firebase.auth.currentUser
        if (currentUser == null) {
            detachListeners()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundCompat()

        if (attachedUid != currentUser.uid) {
            detachListeners()
            attachedUid = currentUser.uid
            attachListeners(currentUser.uid)
        }
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val notification = WaslNotificationHelper.buildServiceNotification(applicationContext)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    WaslNotificationHelper.SERVICE_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING,
                )
            } else {
                startForeground(WaslNotificationHelper.SERVICE_NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to enter foreground mode", e)
            stopSelf()
        }
    }

    private fun stopForegroundCompat() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
    }

    private fun attachListeners(uid: String) {
        val databaseId = getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(databaseId)

        serviceScope.launch {
            try {
                soundEnabled = WaslPreferences(applicationContext).notificationSoundEnabled.first()
            } catch (_: Exception) {
            }
        }

        prefsListener = db.collection("users").document(uid).collection("chatPrefs")
            .addSnapshotListener { snap, error ->
                if (error != null || snap == null) return@addSnapshotListener
                mutedChatIds.clear()
                snap.documents.forEach { doc ->
                    val muted = doc.getBoolean("muted") == true
                    if (muted) mutedChatIds.add(doc.id)
                }
            }

        chatsListener = db.collection("chats")
            .whereArrayContains("memberUids", uid)
            .addSnapshotListener { snap, error ->
                if (error != null || snap == null) return@addSnapshotListener
                val threads = snap.toObjects(
                    ChatThread::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )

                if (!chatsSeeded) {
                    threads.forEach { chat ->
                        val ts = chat.updatedAt?.let { it.seconds * 1000L + it.nanoseconds / 1_000_000L } ?: 0L
                        seenChatTimestamps[chat.id] = ts
                        WaslNotificationHelper.seedMessageSignature(chat.id, ts, chat.lastMessageText)
                    }
                    chatsSeeded = true
                    return@addSnapshotListener
                }

                threads.forEach { chat ->
                    val ts = chat.updatedAt?.let { it.seconds * 1000L + it.nanoseconds / 1_000_000L } ?: 0L
                    val prev = seenChatTimestamps.put(chat.id, ts)
                    val isNew = prev == null || ts > prev
                    val fromOther = chat.lastMessageSenderId.isNotBlank() && chat.lastMessageSenderId != uid
                    val isMuted = mutedChatIds.contains(chat.id)

                    if (isNew && fromOther && !isMuted && !WaslNotificationHelper.isAppInForeground) {
                        serviceScope.launch {
                            val title = resolveDisplayTitle(db, uid, chat)
                            WaslNotificationHelper.notifyIncomingMessage(
                                context = applicationContext,
                                chatId = chat.id,
                                title = title,
                                preview = chat.lastMessageText,
                                soundEnabled = soundEnabled,
                                isSameChatOpen = false,
                                timestampMs = ts,
                            )
                        }
                    }
                }
            }

        callsListener = db.collection("liveCalls")
            .whereArrayContains("memberUids", uid)
            .addSnapshotListener { snap, error ->
                if (error != null || snap == null) return@addSnapshotListener
                val nowSec = Timestamp.now().seconds
                val ringingCalls = snap.toObjects(
                    LiveCallSignal::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                ).filter { call ->
                    call.calleeId == uid &&
                        call.statusEnum == LiveCallStatus.RINGING &&
                        (nowSec - (call.createdAt?.seconds ?: nowSec)) <= 90L &&
                        call.callId !in handledCallIds
                }.sortedByDescending { it.createdAt?.seconds ?: 0L }

                val incoming = ringingCalls.firstOrNull()
                if (incoming != null) {
                    if (!WaslNotificationHelper.isAppInForeground) {
                        WaslNotificationHelper.notifyIncomingCall(
                            context = applicationContext,
                            callId = incoming.callId,
                            callerName = incoming.callerName,
                            soundEnabled = soundEnabled,
                        )
                    }
                } else {
                    WaslNotificationHelper.cancelIncomingCallNotification(applicationContext)
                }
            }
    }

    private fun resolveDisplayTitle(db: FirebaseFirestore, uid: String, chat: ChatThread): String {
        if (chat.typeEnum != ChatType.DIRECT) {
            return chat.title.ifBlank { "مجموعة وصل" }
        }
        val peerUid = chat.memberUids.firstOrNull { it != uid } ?: return chat.title.ifBlank { "رسالة جديدة" }
        peerNameCache[peerUid]?.let { return it }
        val fallback = if (chat.createdBy.isNotBlank() && chat.createdBy != uid) {
            "رسالة جديدة على وصل"
        } else {
            chat.peerName.ifBlank { chat.title.ifBlank { "رسالة جديدة على وصل" } }
        }
        try {
            val contactTask = db.collection("users").document(uid).collection("contacts").document(peerUid).get()
            contactTask.addOnSuccessListener { snap ->
                val name = snap.getString("displayName")
                if (!name.isNullOrBlank()) peerNameCache[peerUid] = name
            }
        } catch (_: Exception) {
        }
        return fallback
    }

    private fun detachListeners() {
        chatsListener?.remove()
        chatsListener = null
        prefsListener?.remove()
        prefsListener = null
        callsListener?.remove()
        callsListener = null
        attachedUid = null
        chatsSeeded = false
        seenChatTimestamps.clear()
        mutedChatIds.clear()
        handledCallIds.clear()
    }

    override fun onDestroy() {
        detachListeners()
        WaslNotificationHelper.stopCallRingtoneAndVibration(applicationContext)
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "WaslBgService"
        private const val ACTION_STOP = "com.example.wasl.STOP_BG_SERVICE"

        fun start(context: Context) {
            if (Firebase.auth.currentUser == null) return
            try {
                val intent = Intent(context.applicationContext, WaslBackgroundService::class.java)
                ContextCompat.startForegroundService(context.applicationContext, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to start background service", e)
            }
        }

        fun stop(context: Context) {
            try {
                val intent = Intent(context.applicationContext, WaslBackgroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.applicationContext.startService(intent)
            } catch (_: Exception) {
                try {
                    context.applicationContext.stopService(
                        Intent(context.applicationContext, WaslBackgroundService::class.java)
                    )
                } catch (_: Exception) {
                }
            }
        }
    }
}
