package com.example.ui

import android.content.Context
import android.util.Log
import com.example.data.ActiveCallSession
import com.example.data.CallDirection
import com.example.data.CallType
import com.example.data.LiveCallSignal
import com.example.data.LiveCallStatus
import com.example.data.WaslNotificationHelper
import com.example.data.WaslRepository
import com.example.data.WebRtcCallEngine
import com.example.data.friendlyErrorMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

class LiveCallController(
    private val context: Context,
    private val repository: WaslRepository,
    private val currentUserId: String,
    private val scope: CoroutineScope,
    private val events: MutableSharedFlow<String>,
) {
    private val appContext = context.applicationContext
    private var engine: WebRtcCallEngine? = null

    private val _activeCall = MutableStateFlow<ActiveCallSession?>(null)
    val activeCall: StateFlow<ActiveCallSession?> = _activeCall.asStateFlow()

    private val _incomingCall = MutableStateFlow<LiveCallSignal?>(null)
    val incomingCall: StateFlow<LiveCallSignal?> = _incomingCall.asStateFlow()

    private val handledCallIds = mutableSetOf<String>()
    private val addedCandidateIds = mutableSetOf<String>()

    private var incomingJob: Job? = null
    private var callDocJob: Job? = null
    private var candidatesJob: Job? = null
    private var ringTimeoutJob: Job? = null
    private var disconnectJob: Job? = null
    private var currentMemberUids: List<String> = emptyList()
    private var remoteAnswerApplied = false

    init {
        startObservingIncomingCalls()
    }

    private fun startObservingIncomingCalls() {
        incomingJob?.cancel()
        incomingJob = scope.launch {
            repository.observeIncomingCalls(currentUserId)
                .catch { error -> Log.w(TAG, "Incoming calls stream error", error) }
                .collect { calls ->
                    val next = calls.firstOrNull { it.callId !in handledCallIds }
                    val showIncoming = if (_activeCall.value == null) next else null
                    _incomingCall.value = showIncoming
                    if (showIncoming != null) {
                        if (!WaslNotificationHelper.isAppInForeground) {
                            WaslNotificationHelper.notifyIncomingCall(
                                context = appContext,
                                callId = showIncoming.callId,
                                callerName = showIncoming.callerName,
                                soundEnabled = true,
                            )
                        }
                    } else {
                        WaslNotificationHelper.cancelIncomingCallNotification(appContext)
                    }
                }
        }
    }

    fun startOutgoingCall(
        callerName: String,
        callerPhotoUrl: String,
        peerId: String,
        peerName: String,
        peerPhotoUrl: String,
        callType: CallType,
    ) {
        if (_activeCall.value != null) {
            events.tryEmit("أنت بالفعل داخل مكالمة جارية.")
            return
        }
        if (peerId.isBlank() || peerId == currentUserId || peerId.startsWith("dm_") || peerId == "wasl_echo") {
            events.tryEmit("اختر حساب مستخدم حقيقي لبدء المكالمة.")
            return
        }

        val effectiveType = CallType.AUDIO
        if (callType == CallType.VIDEO) {
            events.tryEmit("تم تحويل الاتصال إلى مكالمة صوتية مباشرة.")
        }

        scope.launch {
            val result = repository.createLiveCall(
                callerName = callerName,
                callerPhotoUrl = callerPhotoUrl,
                calleeId = peerId,
                calleeName = peerName,
                calleePhotoUrl = peerPhotoUrl,
                callType = effectiveType,
            )
            val signal = result.getOrElse { error ->
                events.tryEmit(friendlyErrorMessage(error))
                return@launch
            }

            handledCallIds.add(signal.callId)
            addedCandidateIds.clear()
            remoteAnswerApplied = false
            currentMemberUids = signal.memberUids
            _incomingCall.value = null

            _activeCall.value = ActiveCallSession(
                callId = signal.callId,
                peerId = peerId,
                peerName = peerName,
                peerPhotoUrl = peerPhotoUrl,
                callType = effectiveType,
                isIncoming = false,
                status = LiveCallStatus.RINGING,
                isConnected = false,
                statusLabel = "جارٍ الاتصال…",
            )

            val rtcEngine = WebRtcCallEngine(appContext)
            engine = rtcEngine

            rtcEngine.startOutgoing(
                onOfferCreated = { offerSdp ->
                    scope.launch {
                        repository.updateLiveCall(
                            callId = signal.callId,
                            status = LiveCallStatus.RINGING,
                            offerSdp = offerSdp,
                        )
                    }
                },
                onIceCandidate = { candidate ->
                    scope.launch {
                        repository.sendIceCandidate(
                            callId = signal.callId,
                            memberUids = signal.memberUids,
                            sdpMid = candidate.sdpMid ?: "0",
                            sdpMLineIndex = candidate.sdpMLineIndex,
                            sdp = candidate.sdp,
                        )
                    }
                },
                onConnected = { markCallConnected() },
                onDisconnected = { scheduleDisconnectEnd(signal.callId) },
                onError = { message ->
                    scope.launch(Dispatchers.Main) {
                        events.tryEmit(message)
                        finishSession(remoteStatus = LiveCallStatus.ENDED, direction = CallDirection.MISSED)
                    }
                },
            )

            observeActiveCallDoc(signal.callId)
            observeRemoteCandidates(signal.callId)

            ringTimeoutJob?.cancel()
            ringTimeoutJob = scope.launch {
                delay(RING_TIMEOUT_MS)
                val current = _activeCall.value
                if (current != null && current.callId == signal.callId && !current.isConnected && current.status == LiveCallStatus.RINGING) {
                    events.tryEmit("لا يوجد رد حالياً.")
                    finishSession(remoteStatus = LiveCallStatus.MISSED, direction = CallDirection.MISSED)
                }
            }
        }
    }

    fun acceptIncomingCallById(callId: String) {
        if (callId.isBlank() || _activeCall.value != null) return
        val currentIncoming = _incomingCall.value
        if (currentIncoming != null && currentIncoming.callId == callId) {
            acceptIncomingCall()
            return
        }
        scope.launch {
            val signal = repository.observeLiveCall(callId)
                .catch { emit(null) }
                .firstOrNull { it != null }
            if (signal != null && signal.calleeId == currentUserId && signal.statusEnum == LiveCallStatus.RINGING) {
                _incomingCall.value = signal
                acceptIncomingCall()
            } else {
                WaslNotificationHelper.cancelIncomingCallNotification(appContext, callId)
            }
        }
    }

    fun acceptIncomingCall() {
        val signal = _incomingCall.value ?: return
        if (_activeCall.value != null) return

        WaslNotificationHelper.cancelIncomingCallNotification(appContext, signal.callId)
        handledCallIds.add(signal.callId)
        addedCandidateIds.clear()
        remoteAnswerApplied = false
        currentMemberUids = signal.memberUids
        _incomingCall.value = null

        _activeCall.value = ActiveCallSession(
            callId = signal.callId,
            peerId = signal.callerId,
            peerName = signal.callerName.ifBlank { "مستخدم وصل" },
            peerPhotoUrl = signal.callerPhotoUrl,
            callType = CallType.AUDIO,
            isIncoming = true,
            status = LiveCallStatus.ACCEPTED,
            isConnected = false,
            statusLabel = "جارٍ توصيل الصوت…",
        )

        scope.launch {
            val offerSdp = signal.offerSdp.ifBlank {
                repository.observeLiveCall(signal.callId)
                    .catch { emit(null) }
                    .firstOrNull { !it?.offerSdp.isNullOrBlank() || (it != null && it.statusEnum != LiveCallStatus.RINGING) }
                    ?.offerSdp
                    .orEmpty()
            }

            if (offerSdp.isBlank()) {
                events.tryEmit("انتهت المكالمة قبل الرد.")
                finishSession(remoteStatus = LiveCallStatus.ENDED, direction = CallDirection.MISSED)
                return@launch
            }

            val rtcEngine = WebRtcCallEngine(appContext)
            engine = rtcEngine

            rtcEngine.answerIncoming(
                offerSdp = offerSdp,
                onAnswerCreated = { answerSdp ->
                    scope.launch {
                        repository.updateLiveCall(
                            callId = signal.callId,
                            status = LiveCallStatus.ACCEPTED,
                            answerSdp = answerSdp,
                        )
                    }
                },
                onIceCandidate = { candidate ->
                    scope.launch {
                        repository.sendIceCandidate(
                            callId = signal.callId,
                            memberUids = signal.memberUids,
                            sdpMid = candidate.sdpMid ?: "0",
                            sdpMLineIndex = candidate.sdpMLineIndex,
                            sdp = candidate.sdp,
                        )
                    }
                },
                onConnected = { markCallConnected() },
                onDisconnected = { scheduleDisconnectEnd(signal.callId) },
                onError = { message ->
                    scope.launch(Dispatchers.Main) {
                        events.tryEmit(message)
                        finishSession(remoteStatus = LiveCallStatus.ENDED, direction = CallDirection.MISSED)
                    }
                },
            )

            observeActiveCallDoc(signal.callId)
            observeRemoteCandidates(signal.callId)
        }
    }

    fun declineIncomingCall() {
        val signal = _incomingCall.value ?: return
        WaslNotificationHelper.cancelIncomingCallNotification(appContext, signal.callId)
        handledCallIds.add(signal.callId)
        _incomingCall.value = null
        scope.launch {
            repository.updateLiveCall(callId = signal.callId, status = LiveCallStatus.DECLINED)
            repository.logCall(
                peerId = signal.callerId,
                peerName = signal.callerName.ifBlank { "مستخدم وصل" },
                peerPhotoUrl = signal.callerPhotoUrl,
                callType = CallType.AUDIO,
                direction = CallDirection.MISSED,
                durationSec = 0L,
            )
        }
    }

    fun toggleMute() {
        val current = _activeCall.value ?: return
        val next = !current.muted
        engine?.setMuted(next)
        _activeCall.value = current.copy(muted = next)
    }

    fun toggleSpeakerphone() {
        val current = _activeCall.value ?: return
        val next = !current.speakerOn
        engine?.setSpeakerphone(next)
        _activeCall.value = current.copy(speakerOn = next)
    }

    fun endCall() {
        val current = _activeCall.value ?: return
        val remoteStatus = if (!current.isConnected && !current.isIncoming) {
            LiveCallStatus.MISSED
        } else {
            LiveCallStatus.ENDED
        }
        val direction = when {
            current.isConnected && current.isIncoming -> CallDirection.INCOMING
            current.isConnected -> CallDirection.OUTGOING
            else -> CallDirection.MISSED
        }
        finishSession(remoteStatus = remoteStatus, direction = direction)
    }

    private fun observeActiveCallDoc(callId: String) {
        callDocJob?.cancel()
        callDocJob = scope.launch {
            repository.observeLiveCall(callId)
                .catch { error -> Log.w(TAG, "Call doc stream error", error) }
                .collect { doc ->
                    val current = _activeCall.value ?: return@collect
                    if (current.callId != callId) return@collect
                    if (doc == null) {
                        finishSession(remoteStatus = null, direction = if (current.isConnected) CallDirection.OUTGOING else CallDirection.MISSED)
                        return@collect
                    }

                    when (doc.statusEnum) {
                        LiveCallStatus.RINGING -> {
                            if (!current.isIncoming && current.statusLabel != "يرن الآن…") {
                                _activeCall.value = current.copy(statusLabel = "يرن الآن…")
                            }
                        }
                        LiveCallStatus.ACCEPTED -> {
                            ringTimeoutJob?.cancel()
                            if (!current.isIncoming && doc.answerSdp.isNotBlank() && !remoteAnswerApplied) {
                                remoteAnswerApplied = true
                                _activeCall.value = current.copy(
                                    status = LiveCallStatus.ACCEPTED,
                                    statusLabel = "جارٍ توصيل الصوت…",
                                )
                                engine?.applyRemoteAnswer(doc.answerSdp) { err ->
                                    scope.launch(Dispatchers.Main) {
                                        events.tryEmit(err)
                                    }
                                }
                            }
                        }
                        LiveCallStatus.DECLINED -> {
                            events.tryEmit("تم رفض المكالمة.")
                            finishSession(remoteStatus = null, direction = CallDirection.MISSED)
                        }
                        LiveCallStatus.BUSY -> {
                            events.tryEmit("الطرف الآخر مشغول حالياً.")
                            finishSession(remoteStatus = null, direction = CallDirection.MISSED)
                        }
                        LiveCallStatus.MISSED -> {
                            if (!current.isConnected) {
                                events.tryEmit("لم يتم الرد على المكالمة.")
                            }
                            finishSession(remoteStatus = null, direction = CallDirection.MISSED)
                        }
                        LiveCallStatus.ENDED -> {
                            val dir = when {
                                current.isConnected && current.isIncoming -> CallDirection.INCOMING
                                current.isConnected -> CallDirection.OUTGOING
                                else -> CallDirection.MISSED
                            }
                            finishSession(remoteStatus = null, direction = dir)
                        }
                    }
                }
        }
    }

    private fun observeRemoteCandidates(callId: String) {
        candidatesJob?.cancel()
        candidatesJob = scope.launch {
            repository.observeIceCandidates(callId)
                .catch { error -> Log.w(TAG, "ICE stream error", error) }
                .collect { list ->
                    list.forEach { candidate ->
                        if (candidate.senderId != currentUserId && addedCandidateIds.add(candidate.id)) {
                            engine?.addRemoteIceCandidate(
                                sdpMid = candidate.sdpMid,
                                sdpMLineIndex = candidate.sdpMLineIndex.toInt(),
                                sdp = candidate.sdp,
                            )
                        }
                    }
                }
        }
    }

    private fun markCallConnected() {
        disconnectJob?.cancel()
        ringTimeoutJob?.cancel()
        val current = _activeCall.value ?: return
        if (current.isConnected) return
        _activeCall.value = current.copy(
            status = LiveCallStatus.ACCEPTED,
            isConnected = true,
            statusLabel = "متصل الآن",
            connectedAtMillis = System.currentTimeMillis(),
        )
    }

    private fun scheduleDisconnectEnd(callId: String) {
        disconnectJob?.cancel()
        disconnectJob = scope.launch {
            val current = _activeCall.value ?: return@launch
            if (current.callId != callId) return@launch
            if (current.isConnected) {
                _activeCall.value = current.copy(statusLabel = "جارٍ إعادة الاتصال…")
            }
            delay(DISCONNECT_GRACE_MS)
            val stillHere = _activeCall.value
            if (stillHere != null && stillHere.callId == callId) {
                events.tryEmit("انقطع الاتصال الصوتي. تحقق من اتصال الشبكة.")
                finishSession(
                    remoteStatus = LiveCallStatus.ENDED,
                    direction = if (stillHere.isIncoming) CallDirection.INCOMING else CallDirection.OUTGOING,
                )
            }
        }
    }

    private fun finishSession(remoteStatus: LiveCallStatus?, direction: CallDirection) {
        val session = _activeCall.value ?: return
        _activeCall.value = null
        ringTimeoutJob?.cancel()
        disconnectJob?.cancel()
        callDocJob?.cancel()
        candidatesJob?.cancel()
        remoteAnswerApplied = false
        addedCandidateIds.clear()

        try {
            engine?.close()
        } catch (_: Exception) {
        }
        engine = null

        val durationSec = session.connectedAtMillis?.let {
            ((System.currentTimeMillis() - it) / 1000L).coerceAtLeast(1L)
        } ?: 0L

        scope.launch {
            if (remoteStatus != null) {
                repository.updateLiveCall(callId = session.callId, status = remoteStatus)
            }
            repository.logCall(
                peerId = session.peerId,
                peerName = session.peerName,
                peerPhotoUrl = session.peerPhotoUrl,
                callType = session.callType,
                direction = direction,
                durationSec = durationSec,
            ).onFailure { events.tryEmit(friendlyErrorMessage(it)) }
        }
    }

    fun dispose() {
        incomingJob?.cancel()
        ringTimeoutJob?.cancel()
        disconnectJob?.cancel()
        callDocJob?.cancel()
        candidatesJob?.cancel()
        val session = _activeCall.value
        if (session != null) {
            scope.launch {
                repository.updateLiveCall(callId = session.callId, status = LiveCallStatus.ENDED)
            }
        }
        try {
            engine?.close()
        } catch (_: Exception) {
        }
        engine = null
        _activeCall.value = null
        _incomingCall.value = null
        WaslNotificationHelper.cancelIncomingCallNotification(appContext)
    }

    private companion object {
        const val TAG = "LiveCallCtrl"
        const val RING_TIMEOUT_MS = 45_000L
        const val DISCONNECT_GRACE_MS = 8_000L
    }
}
