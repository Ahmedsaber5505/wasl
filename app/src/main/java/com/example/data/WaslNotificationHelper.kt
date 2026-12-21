package com.example.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object WaslNotificationHelper {
    const val CHANNEL_MESSAGES_ID = "wasl_messages_sound_v1"
    private const val CHANNEL_MESSAGES_NAME = "رسائل وصل"
    private const val CHANNEL_MESSAGES_DESC = "إشعارات ونغمة الرسائل الواردة في تطبيق وصل"
    private const val TAG = "WaslNotify"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = manager.getNotificationChannel(CHANNEL_MESSAGES_ID)
            if (existing != null) return

            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val channel = NotificationChannel(
                CHANNEL_MESSAGES_ID,
                CHANNEL_MESSAGES_NAME,
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = CHANNEL_MESSAGES_DESC
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 180L, 90L, 180L)
                setSound(soundUri, audioAttributes)
            }
            manager.createNotificationChannel(channel)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to create notification channel", e)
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

    @Volatile
    var isAppInForeground: Boolean = true

    fun notifyIncomingMessage(
        context: Context,
        chatId: String,
        title: String,
        preview: String,
        soundEnabled: Boolean,
        isSameChatOpen: Boolean,
    ) {
        if (!soundEnabled) return
        val appCtx = context.applicationContext
        ensureChannels(appCtx)

        // When viewing the exact same chat in foreground, play the crisp chime directly
        if (isAppInForeground && isSameChatOpen) {
            playIncomingMessageTone(appCtx)
            return
        }

        // If notifications permission isn't granted, still play foreground chime
        if (!hasNotificationPermission(appCtx)) {
            playIncomingMessageTone(appCtx)
            return
        }

        try {
            val launchIntent = Intent(appCtx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("chat_id", chatId)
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
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title.ifBlank { "رسالة جديدة على وصل" })
                .setContentText(preview.ifBlank { "لديك رسالة جديدة" })
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)

            if (isAppInForeground) {
                // Play tone once manually and keep notification banner silent to avoid double chime
                builder.setSilent(true)
                NotificationManagerCompat.from(appCtx).notify(chatId.hashCode(), builder.build())
                playIncomingMessageTone(appCtx)
            } else {
                builder.setSound(soundUri)
                builder.setVibrate(longArrayOf(0L, 180L, 90L, 180L))
                NotificationManagerCompat.from(appCtx).notify(chatId.hashCode(), builder.build())
            }
        } catch (e: SecurityException) {
            playIncomingMessageTone(appCtx)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to post notification", e)
            playIncomingMessageTone(appCtx)
        }
    }
}
