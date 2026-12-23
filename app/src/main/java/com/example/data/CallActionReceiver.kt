package com.example.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Handles Decline actions directly from the incoming call notification without launching UI. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != WaslNotificationHelper.ACTION_DECLINE_CALL) return
        val callId = intent.getStringExtra(WaslNotificationHelper.EXTRA_CALL_ID).orEmpty()
        WaslNotificationHelper.cancelIncomingCallNotification(context, callId.ifBlank { null })
        if (callId.isBlank()) return
        if (Firebase.auth.currentUser == null) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val databaseId = appContext.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                WaslRepository(db).updateLiveCall(
                    callId = callId,
                    status = LiveCallStatus.DECLINED,
                )
            } catch (e: Exception) {
                Log.w("CallActionReceiver", "Failed to decline call from notification", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
