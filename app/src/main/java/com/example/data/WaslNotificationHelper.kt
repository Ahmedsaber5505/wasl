package com.example.data

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.util.concurrent.ConcurrentHashMap

object WaslNotificationHelper {
    const val CHANNEL_MESSAGES_ID = "wasl_messages_sound_v2"
    private const val CHANNEL_MESSAGES_NAME = "رسائل وصل"
    private const val CHANNEL_MESSAGES_DESC = "إشعارات ونغمة الرسائل الواردة في تطبيق وصل"

    const val CHANNEL_CALLS_ID = "wasl_calls_ring_v2"
    private const val CHANNEL_CALLS_NAME = "مكالمات وصل"
    private const val CHANNEL_CALLS_DESC = "تنبيه ورنين المكالمات الواردة في تطبيق وصل"

    const val CHANNEL_SERVICE_ID = "wasl_background_service_v1"
    private const val CHANNEL_SERVICE_NAME = "حالة الاتصال بالخلفية"
    private const val CHANNEL_SERVICE_DESC = "إبقاء وصل جاهزاً لاستقبال الرسائل والمكالمات فوراً"

    const val SERVICE_NOTIFICATION_ID = 9001
    private const val CALL_NOTIFICATION_ID = 9002

    const val EXTRA_CHAT_ID = "chat_id"
    const val EXTRA_CALL_ID = "call_id"
    const val EXTRA_CALL_ACTION = "call_action"
    const val ACTION_ACCEPT_CALL = "accept"
    const val ACTION_DECLINE_CALL = "com.example.wasl.DECLINE_CALL"

    private const val TAG = "WaslNotify"

    @Volatile
    var isAppInForeground: Boolean = true

    @Volatile
    private var activeRingingCallId: String? = null

    @Volatile
    private var activeRingtone: Ringtone? = null

    // Process-wide deduplication shared between WaslViewModel and WaslBackgroundService
    private val lastNotifiedChatSignatures = ConcurrentHashMap<String, String>()

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            if (manager.getNotificationChannel(CHANNEL_MESSAGES_ID) == null) {
                val msgSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val msgAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val msgChannel = NotificationChannel(
                    CHANNEL_MESSAGES_ID,
                    CHANNEL_MESSAGES_NAME,
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = CHANNEL_MESSAGES_DESC
                    enableLights(true)
                    lightColor = Color.parseColor("#2CE5B3")
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0L, 200L, 100L, 200L)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    setShowBadge(true)
                    setSound(msgSound, msgAttrs)
                }
                manager.createNotificationChannel(msgChannel)
            }

            if (manager.getNotificationChannel(CHANNEL_CALLS_ID) == null) {
                val ringSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val callAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val callChannel = NotificationChannel(
                    CHANNEL_CALLS_ID,
                    CHANNEL_CALLS_NAME,
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = CHANNEL_CALLS_DESC
                    enableLights(true)
                    lightColor = Color.parseColor("#DDA94B")
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0L, 800L, 600L, 800L, 600L)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    setShowBadge(true)
                    setSound(ringSound, callAttrs)
                }
                manager.createNotificationChannel(callChannel)
            }

            if (manager.getNotificationChannel(CHANNEL_SERVICE_ID) == null) {
                val serviceChannel = NotificationChannel(
                    CHANNEL_SERVICE_ID,
                    CHANNEL_SERVICE_NAME,
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = CHANNEL_SERVICE_DESC
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                }
                manager.createNotificationChannel(serviceChannel)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to create notification channels", e)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun seedMessageSignature(chatId: String, timestampMs: Long, text: String) {
        lastNotifiedChatSignatures[chatId] = "$timestampMs|$text"
    }

    fun clearSignatures() {
        lastNotifiedChatSignatures.clear()
    }

    private fun markMessageNotified(chatId: String, timestampMs: Long, text: String): Boolean {
        val signature = "$timestampMs|$text"
        val prev = lastNotifiedChatSignatures.put(chatId, signature)
        return prev != signature
    }

    fun playIncomingMessageTone(context: Context) {
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: return
            val ringtone = RingtoneManager.getRingtone(context.applicationContext, uri) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                ringtone.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            }
            ringtone.play()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to play notification tone", e)
        }
    }

    fun notifyIncomingMessage(
        context: Context,
        chatId: String,
        title: String,
        preview: String,
        soundEnabled: Boolean,
        isSameChatOpen: Boolean,
        timestampMs: Long = System.currentTimeMillis(),
    ) {
        if (!soundEnabled) return
        if (!markMessageNotified(chatId, timestampMs, preview)) return

        val appCtx = context.applicationContext
        ensureChannels(appCtx)

        if (isAppInForeground && isSameChatOpen) {
            playIncomingMessageTone(appCtx)
            return
        }

        if (!hasNotificationPermission(appCtx)) {
            if (isAppInForeground) playIncomingMessageTone(appCtx)
            return
        }

        try {
            val launchIntent = Intent(appCtx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(EXTRA_CHAT_ID, chatId)
            }
            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pendingIntent = PendingIntent.getActivity(
                appCtx,
                chatId.hashCode(),
                launchIntent,
                pendingFlags,
            )

            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val builder = NotificationCompat.Builder(appCtx, CHANNEL_MESSAGES_ID)
                .setSmallIcon(R.drawable.ic_stat_wasl)
                .setColor(Color.parseColor("#0B4B45"))
                .setContentTitle(title.ifBlank { "رسالة جديدة على وصل" })
                .setContentText(preview.ifBlank { "لديك رسالة جديدة" })
                .setStyle(NotificationCompat.BigTextStyle().bigText(preview.ifBlank { "لديك رسالة جديدة" }))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setWhen(if (timestampMs > 0L) timestampMs else System.currentTimeMillis())
                .setShowWhen(true)
                .setContentIntent(pendingIntent)

            if (isAppInForeground) {
                builder.setSilent(true)
                NotificationManagerCompat.from(appCtx).notify(chatId.hashCode(), builder.build())
                playIncomingMessageTone(appCtx)
            } else {
                builder.setSound(soundUri)
                builder.setVibrate(longArrayOf(0L, 200L, 100L, 200L))
                builder.setDefaults(NotificationCompat.DEFAULT_LIGHTS)
                NotificationManagerCompat.from(appCtx).notify(chatId.hashCode(), builder.build())
            }
        } catch (e: SecurityException) {
            if (isAppInForeground) playIncomingMessageTone(appCtx)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to post message notification", e)
            if (isAppInForeground) playIncomingMessageTone(appCtx)
        }
    }

    fun notifyIncomingCall(
        context: Context,
        callId: String,
        callerName: String,
        soundEnabled: Boolean = true,
    ) {
        if (callId.isBlank()) return
        if (activeRingingCallId == callId) return
        val appCtx = context.applicationContext
        ensureChannels(appCtx)
        activeRingingCallId = callId

        if (soundEnabled) {
            startCallRingtoneAndVibration(appCtx)
        }

        if (!hasNotificationPermission(appCtx)) return

        try {
            val openIntent = Intent(appCtx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(EXTRA_CALL_ID, callId)
            }
            val openPendingIntent = PendingIntent.getActivity(
                appCtx,
                CALL_NOTIFICATION_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val acceptIntent = Intent(appCtx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(EXTRA_CALL_ID, callId)
                putExtra(EXTRA_CALL_ACTION, ACTION_ACCEPT_CALL)
            }
            val acceptPendingIntent = PendingIntent.getActivity(
                appCtx,
                CALL_NOTIFICATION_ID + 1,
                acceptIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val declineIntent = Intent(appCtx, CallActionReceiver::class.java).apply {
                action = ACTION_DECLINE_CALL
                putExtra(EXTRA_CALL_ID, callId)
            }
            val declinePendingIntent = PendingIntent.getBroadcast(
                appCtx,
                CALL_NOTIFICATION_ID + 2,
                declineIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val safeName = callerName.ifBlank { "مستخدم وصل" }
            val notification = NotificationCompat.Builder(appCtx, CHANNEL_CALLS_ID)
                .setSmallIcon(R.drawable.ic_stat_wasl)
                .setColor(Color.parseColor("#0B4B45"))
                .setContentTitle(safeName)
                .setContentText("مكالمة صوتية واردة عبر وصل…")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setTimeoutAfter(50_000L)
                .setContentIntent(openPendingIntent)
                .setFullScreenIntent(openPendingIntent, true)
                .setSilent(true) // Managed looping ringtone & vibration below avoids double audio
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "رفض", declinePendingIntent)
                .addAction(android.R.drawable.ic_menu_call, "رد", acceptPendingIntent)
                .build()

            NotificationManagerCompat.from(appCtx).notify(CALL_NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Missing notification permission for incoming call", e)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to post incoming call notification", e)
        }
    }

    fun cancelIncomingCallNotification(context: Context, callId: String? = null) {
        if (callId != null && activeRingingCallId != null && activeRingingCallId != callId) return
        val hadActiveCall = activeRingingCallId != null || activeRingtone != null
        if (!hadActiveCall && callId == null) return
        activeRingingCallId = null
        stopCallRingtoneAndVibration(context.applicationContext)
        try {
            NotificationManagerCompat.from(context.applicationContext).cancel(CALL_NOTIFICATION_ID)
        } catch (_: Exception) {
        }
    }

    fun startCallRingtoneAndVibration(context: Context) {
        val appCtx = context.applicationContext
        stopCallRingtoneAndVibration(appCtx)
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            if (uri != null) {
                val ringtone = RingtoneManager.getRingtone(appCtx, uri)
                if (ringtone != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        ringtone.audioAttributes = AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        ringtone.isLooping = true
                    }
                    ringtone.play()
                    activeRingtone = ringtone
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start background ringtone", e)
        }

        try {
            val vibrator = getVibrator(appCtx)
            if (vibrator?.hasVibrator() == true) {
                val pattern = longArrayOf(0L, 700L, 600L)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(pattern, 0)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start call vibration", e)
        }
    }

    fun stopCallRingtoneAndVibration(context: Context) {
        val hadRingtone = activeRingtone != null
        try {
            activeRingtone?.stop()
        } catch (_: Exception) {
        } finally {
            activeRingtone = null
        }
        if (!hadRingtone && activeRingingCallId == null) return
        try {
            getVibrator(context.applicationContext)?.cancel()
        } catch (_: Exception) {
        }
    }

    private fun getVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun buildServiceNotification(context: Context): Notification {
        val appCtx = context.applicationContext
        ensureChannels(appCtx)
        val launchIntent = Intent(appCtx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            appCtx,
            SERVICE_NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(appCtx, CHANNEL_SERVICE_ID)
            .setSmallIcon(R.drawable.ic_stat_wasl)
            .setColor(Color.parseColor("#0B4B45"))
            .setContentTitle("وصل نشط في الخلفية")
            .setContentText("جاهز لاستقبال الرسائل والمكالمات فوراً")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setContentIntent(pendingIntent)
            .build()
    }

    fun clearAllNotifications(context: Context) {
        activeRingingCallId = null
        stopCallRingtoneAndVibration(context.applicationContext)
        clearSignatures()
        try {
            NotificationManagerCompat.from(context.applicationContext).cancelAll()
        } catch (_: Exception) {
        }
    }
}
