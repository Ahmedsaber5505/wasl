package com.example.data

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule

class WebRtcCallEngine(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var peerConnectionFactory: PeerConnectionFactory? = null
    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var remoteDescriptionSet = false
    private val pendingRemoteCandidates = mutableListOf<IceCandidate>()
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var previousSpeakerphone: Boolean = false
    private var audioConfigured = false

    fun startOutgoing(
        onOfferCreated: (String) -> Unit,
        onIceCandidate: (IceCandidate) -> Unit,
        onConnected: () -> Unit,
        onDisconnected: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (!setupPeerConnection(onIceCandidate, onConnected, onDisconnected, onError)) return
        val pc = peerConnection ?: return
        val constraints = audioOfferConstraints()
        pc.createOffer(object : SimpleSdpObserver("createOffer") {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc == null) {
                    onError("تعذّر تجهيز اتصال الصوت")
                    return
                }
                pc.setLocalDescription(object : SimpleSdpObserver("setLocalOffer") {
                    override fun onSetSuccess() {
                        onOfferCreated(desc.description)
                    }

                    override fun onSetFailure(error: String?) {
                        onError(error ?: "تعذّر تهيئة عرض الصوت")
                    }
                }, desc)
            }

            override fun onCreateFailure(error: String?) {
                onError(error ?: "تعذّر إنشاء طلب المكالمة")
            }
        }, constraints)
    }

    fun answerIncoming(
        offerSdp: String,
        onAnswerCreated: (String) -> Unit,
        onIceCandidate: (IceCandidate) -> Unit,
        onConnected: () -> Unit,
        onDisconnected: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (!setupPeerConnection(onIceCandidate, onConnected, onDisconnected, onError)) return
        val pc = peerConnection ?: return
        val remoteOffer = SessionDescription(SessionDescription.Type.OFFER, offerSdp)
        pc.setRemoteDescription(object : SimpleSdpObserver("setRemoteOffer") {
            override fun onSetSuccess() {
                remoteDescriptionSet = true
                flushPendingCandidates()
                pc.createAnswer(object : SimpleSdpObserver("createAnswer") {
                    override fun onCreateSuccess(desc: SessionDescription?) {
                        if (desc == null) {
                            onError("تعذّر الرد على المكالمة")
                            return
                        }
                        pc.setLocalDescription(object : SimpleSdpObserver("setLocalAnswer") {
                            override fun onSetSuccess() {
                                onAnswerCreated(desc.description)
                            }

                            override fun onSetFailure(error: String?) {
                                onError(error ?: "تعذّر تهيئة إجابة المكالمة")
                            }
                        }, desc)
                    }

                    override fun onCreateFailure(error: String?) {
                        onError(error ?: "تعذّر إنشاء إجابة المكالمة")
                    }
                }, audioOfferConstraints())
            }

            override fun onSetFailure(error: String?) {
                onError(error ?: "تعذّر قراءة بيانات المكالمة الواردة")
            }
        }, remoteOffer)
    }

    fun applyRemoteAnswer(answerSdp: String, onError: (String) -> Unit = {}) {
        val pc = peerConnection ?: return
        if (remoteDescriptionSet) return
        val remoteAnswer = SessionDescription(SessionDescription.Type.ANSWER, answerSdp)
        pc.setRemoteDescription(object : SimpleSdpObserver("setRemoteAnswer") {
            override fun onSetSuccess() {
                remoteDescriptionSet = true
                flushPendingCandidates()
            }

            override fun onSetFailure(error: String?) {
                onError(error ?: "تعذّر ربط مسار الصوت")
            }
        }, remoteAnswer)
    }

    fun addRemoteIceCandidate(sdpMid: String, sdpMLineIndex: Int, sdp: String) {
        val candidate = IceCandidate(sdpMid, sdpMLineIndex, sdp)
        synchronized(pendingRemoteCandidates) {
            if (!remoteDescriptionSet || peerConnection == null) {
                pendingRemoteCandidates.add(candidate)
            } else {
                try {
                    peerConnection?.addIceCandidate(candidate)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to add ICE candidate", e)
                }
            }
        }
    }

    fun setMuted(muted: Boolean) {
        try {
            localAudioTrack?.setEnabled(!muted)
            audioDeviceModule?.setMicrophoneMute(muted)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to toggle mute", e)
        }
    }

    fun setSpeakerphone(enabled: Boolean) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (enabled) {
                    val speaker = audioManager.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (speaker != null) {
                        audioManager.setCommunicationDevice(speaker)
                        return
                    }
                } else {
                    val earpiece = audioManager.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                    if (earpiece != null) {
                        audioManager.setCommunicationDevice(earpiece)
                        return
                    }
                    audioManager.clearCommunicationDevice()
                    return
                }
            }
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = enabled
        } catch (e: Exception) {
            Log.w(TAG, "Failed to switch audio route", e)
        }
    }

    fun close() {
        synchronized(pendingRemoteCandidates) {
            pendingRemoteCandidates.clear()
            remoteDescriptionSet = false
        }
        try {
            localAudioTrack?.setEnabled(false)
            localAudioTrack?.dispose()
        } catch (_: Exception) {
        }
        localAudioTrack = null
        try {
            audioSource?.dispose()
        } catch (_: Exception) {
        }
        audioSource = null
        try {
            peerConnection?.close()
            peerConnection?.dispose()
        } catch (_: Exception) {
        }
        peerConnection = null
        try {
            peerConnectionFactory?.dispose()
        } catch (_: Exception) {
        }
        peerConnectionFactory = null
        try {
            audioDeviceModule?.release()
        } catch (_: Exception) {
        }
        audioDeviceModule = null
        restoreAudioMode()
    }

    private fun setupPeerConnection(
        onIceCandidate: (IceCandidate) -> Unit,
        onConnected: () -> Unit,
        onDisconnected: () -> Unit,
        onError: (String) -> Unit,
    ): Boolean {
        return try {
            close()
            configureAudioMode()
            ensureFactoryInitialized(appContext)

            val adm = JavaAudioDeviceModule.builder(appContext)
                .setUseHardwareAcousticEchoCanceler(true)
                .setUseHardwareNoiseSuppressor(true)
                .createAudioDeviceModule()
            audioDeviceModule = adm

            val factory = PeerConnectionFactory.builder()
                .setAudioDeviceModule(adm)
                .createPeerConnectionFactory()
            peerConnectionFactory = factory

            val iceServers = listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer(),
            )
            val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            }

            val pc = factory.createPeerConnection(
                rtcConfig,
                object : PeerConnection.Observer {
                    override fun onIceCandidate(candidate: IceCandidate?) {
                        if (candidate != null) onIceCandidate(candidate)
                    }

                    override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                        Log.d(TAG, "ICE state: $state")
                        when (state) {
                            PeerConnection.IceConnectionState.CONNECTED,
                            PeerConnection.IceConnectionState.COMPLETED,
                            -> onConnected()
                            PeerConnection.IceConnectionState.FAILED,
                            PeerConnection.IceConnectionState.DISCONNECTED,
                            PeerConnection.IceConnectionState.CLOSED,
                            -> onDisconnected()
                            else -> Unit
                        }
                    }

                    override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
                        Log.d(TAG, "PC state: $newState")
                        when (newState) {
                            PeerConnection.PeerConnectionState.CONNECTED -> onConnected()
                            PeerConnection.PeerConnectionState.FAILED -> onDisconnected()
                            else -> Unit
                        }
                    }

                    override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit
                    override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
                    override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit
                    override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
                    override fun onAddStream(stream: MediaStream?) = Unit
                    override fun onRemoveStream(stream: MediaStream?) = Unit
                    override fun onDataChannel(channel: DataChannel?) = Unit
                    override fun onRenegotiationNeeded() = Unit
                    override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                        try {
                            receiver?.track()?.setEnabled(true)
                        } catch (_: Exception) {
                        }
                    }
                },
            ) ?: throw IllegalStateException("PeerConnection creation returned null")

            peerConnection = pc

            val audioConstraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
            }
            val source = factory.createAudioSource(audioConstraints)
            val track = factory.createAudioTrack("wasl_audio_0", source).apply {
                setEnabled(true)
            }
            audioSource = source
            localAudioTrack = track
            pc.addTrack(track, listOf("wasl_stream"))
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize WebRTC call", e)
            close()
            onError("تعذّر تجهيز محرك المكالمة الصوتية")
            false
        }
    }

    private fun flushPendingCandidates() {
        val pc = peerConnection ?: return
        val toAdd = synchronized(pendingRemoteCandidates) {
            val copy = pendingRemoteCandidates.toList()
            pendingRemoteCandidates.clear()
            copy
        }
        toAdd.forEach { candidate ->
            try {
                pc.addIceCandidate(candidate)
            } catch (e: Exception) {
                Log.w(TAG, "Failed adding queued ICE candidate", e)
            }
        }
    }

    private fun configureAudioMode() {
        if (audioConfigured) return
        try {
            previousAudioMode = audioManager.mode
            @Suppress("DEPRECATION")
            previousSpeakerphone = audioManager.isSpeakerphoneOn
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            setSpeakerphone(false)
            audioConfigured = true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to configure AudioManager", e)
        }
    }

    private fun restoreAudioMode() {
        if (!audioConfigured) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = previousSpeakerphone
            }
            audioManager.mode = previousAudioMode
        } catch (_: Exception) {
        } finally {
            audioConfigured = false
        }
    }

    private fun audioOfferConstraints() = MediaConstraints().apply {
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
    }

    private open class SimpleSdpObserver(private val label: String) : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String?) {
            Log.w(TAG, "$label create failure: $error")
        }

        override fun onSetFailure(error: String?) {
            Log.w(TAG, "$label set failure: $error")
        }
    }

    companion object {
        private const val TAG = "WaslWebRTC"

        @Volatile
        private var factoryInitialized = false

        private fun ensureFactoryInitialized(context: Context) {
            if (factoryInitialized) return
            synchronized(this) {
                if (factoryInitialized) return
                val initOptions = PeerConnectionFactory.InitializationOptions.builder(context)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
                PeerConnectionFactory.initialize(initOptions)
                factoryInitialized = true
            }
        }
    }
}
