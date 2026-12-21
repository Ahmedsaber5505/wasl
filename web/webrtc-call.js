import {
  observeIncomingCalls,
  observeLiveCall,
  observeIceCandidates,
  createLiveCall,
  updateLiveCall,
  sendIceCandidate,
} from './firebase-service.js';

const ICE_SERVERS = [
  { urls: 'stun:stun.l.google.com:19302' },
  { urls: 'stun:stun1.l.google.com:19302' },
  { urls: 'stun:stun2.l.google.com:19302' },
];

export class WebRtcCallController {
  constructor({ audioElement, onIncomingCall, onActiveCallChange, onToast }) {
    this.audioEl = audioElement;
    this.onIncomingCall = onIncomingCall;
    this.onActiveCallChange = onActiveCallChange;
    this.onToast = onToast;

    this.me = null;
    this.pc = null;
    this.localStream = null;
    this.activeCall = null;
    this.incomingCall = null;
    this.muted = false;
    this.durationSec = 0;
    this.durationTimer = null;
    this.ringTimeout = null;
    this.ringtoneTimer = null;
    this.audioCtx = null;

    this.unsubIncoming = null;
    this.unsubCallDoc = null;
    this.unsubCandidates = null;
    this.seenCandidateIds = new Set();
    this.pendingRemoteCandidates = [];
    this.remoteDescSet = false;
    this.handledOfferOrAnswer = false;
    this.endedCallIds = new Set();
  }

  startListening(me) {
    this.stopListening();
    this.me = me;
    this.unsubIncoming = observeIncomingCalls(
      me.userId,
      (calls) => {
        const now = Date.now();
        const ringing = calls.find(
          (c) =>
            c.calleeId === me.userId &&
            c.status === 'RINGING' &&
            !this.endedCallIds.has(c.id) &&
            (c.createdAtMs === 0 || now - c.createdAtMs < 60_000)
        );
        if (!this.activeCall && ringing) {
          if (!this.incomingCall || this.incomingCall.id !== ringing.id) {
            this.incomingCall = ringing;
            this.startRingtone();
            this.onIncomingCall?.(ringing);
          } else {
            this.incomingCall = ringing;
          }
        } else if (this.incomingCall) {
          const updated = calls.find((c) => c.id === this.incomingCall.id);
          if (!updated || updated.status !== 'RINGING') {
            this.incomingCall = null;
            this.stopRingtone();
            this.onIncomingCall?.(null);
          }
        }
      },
      (err) => {
        console.warn('Incoming calls listener warning:', err?.message);
      }
    );
  }

  updateMe(me) {
    this.me = me;
  }

  stopListening() {
    this.unsubIncoming?.();
    this.unsubIncoming = null;
    this.cleanupCall();
  }

  startRingtone() {
    this.stopRingtone();
    const playBeep = () => {
      try {
        const AudioCtx = window.AudioContext || window.webkitAudioContext;
        if (!AudioCtx) return;
        if (!this.audioCtx) this.audioCtx = new AudioCtx();
        if (this.audioCtx.state === 'suspended') {
          this.audioCtx.resume().catch(() => {});
        }
        const now = this.audioCtx.currentTime;
        [0, 0.25].forEach((offset, idx) => {
          const osc = this.audioCtx.createOscillator();
          const gain = this.audioCtx.createGain();
          osc.type = 'sine';
          osc.frequency.setValueAtTime(idx === 0 ? 587 : 740, now + offset);
          gain.gain.setValueAtTime(0.001, now + offset);
          gain.gain.exponentialRampToValueAtTime(0.12, now + offset + 0.03);
          gain.gain.exponentialRampToValueAtTime(0.001, now + offset + 0.22);
          osc.connect(gain);
          gain.connect(this.audioCtx.destination);
          osc.start(now + offset);
          osc.stop(now + offset + 0.24);
        });
      } catch {
        // Autoplay restriction before interaction
      }
    };
    playBeep();
    this.ringtoneTimer = setInterval(playBeep, 2400);
  }

  stopRingtone() {
    if (this.ringtoneTimer) {
      clearInterval(this.ringtoneTimer);
      this.ringtoneTimer = null;
    }
  }

  async ensureMicStream() {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      throw new Error('المتصفح لا يدعم الوصول إلى الميكروفون أو الصفحة ليست عبر HTTPS.');
    }
    this.localStream = await navigator.mediaDevices.getUserMedia({ audio: true, video: false });
    return this.localStream;
  }

  buildPeerConnection(callId, memberUids) {
    const pc = new RTCPeerConnection({ iceServers: ICE_SERVERS });
    this.localStream.getTracks().forEach((track) => pc.addTrack(track, this.localStream));

    pc.ontrack = (event) => {
      if (this.audioEl && event.streams && event.streams[0]) {
        this.audioEl.srcObject = event.streams[0];
        this.audioEl.play().catch(() => {});
      }
    };

    pc.onicecandidate = (event) => {
      if (event.candidate && this.me && callId) {
        sendIceCandidate(callId, this.me.userId, memberUids, event.candidate).catch((err) =>
          console.warn('ICE send error:', err?.message)
        );
      }
    };

    pc.onconnectionstatechange = () => {
      if (!this.activeCall) return;
      if (pc.connectionState === 'connected') {
        this.startDurationTimer();
        this.emitActiveState('متصل • صوت مباشر');
      } else if (pc.connectionState === 'failed' || pc.connectionState === 'disconnected') {
        this.emitActiveState('جارٍ إعادة الاتصال…');
      }
    };

    return pc;
  }

  async flushPendingCandidates() {
    if (!this.pc || !this.remoteDescSet) return;
    while (this.pendingRemoteCandidates.length > 0) {
      const cand = this.pendingRemoteCandidates.shift();
      try {
        await this.pc.addIceCandidate(new RTCIceCandidate(cand));
      } catch (err) {
        console.warn('Failed to add buffered ICE:', err?.message);
      }
    }
  }

  attachSignalingListeners(callId) {
    this.unsubCandidates?.();
    this.seenCandidateIds.clear();
    this.unsubCandidates = observeIceCandidates(
      this.me.userId,
      callId,
      async (candId, data) => {
        if (this.seenCandidateIds.has(candId)) return;
        this.seenCandidateIds.add(candId);
        if (data.senderId === this.me.userId) return;
        const init = {
          candidate: data.sdp,
          sdpMid: data.sdpMid,
          sdpMLineIndex: data.sdpMLineIndex,
        };
        if (this.remoteDescSet && this.pc) {
          try {
            await this.pc.addIceCandidate(new RTCIceCandidate(init));
          } catch (err) {
            console.warn('addIceCandidate error:', err?.message);
          }
        } else {
          this.pendingRemoteCandidates.push(init);
        }
      },
      (err) => console.warn('ICE listener error:', err?.message)
    );
  }

  async startOutgoingCall(callee) {
    if (!this.me || this.activeCall) return;
    if (!callee?.userId || callee.userId === this.me.userId) {
      this.onToast?.('لا يمكن إجراء مكالمة مع هذا الحساب.');
      return;
    }

    try {
      await this.ensureMicStream();
    } catch {
      this.onToast?.('يرجى السماح بالوصول إلى الميكروفون لإجراء المكالمة.');
      return;
    }

    const memberUids = [this.me.userId, callee.userId];
    this.muted = false;
    this.durationSec = 0;
    this.remoteDescSet = false;
    this.handledOfferOrAnswer = false;
    this.pendingRemoteCandidates = [];

    this.activeCall = {
      id: null,
      peerName: callee.displayName || 'مستخدم وصل',
      peerPhotoUrl: callee.photoUrl || '',
      isOutgoing: true,
      statusText: 'جارٍ الاتصال…',
    };
    this.onActiveCallChange?.({ ...this.activeCall, muted: this.muted });

    try {
      const rand =
        typeof crypto !== 'undefined' && crypto.randomUUID
          ? crypto.randomUUID().replace(/-/g, '').slice(0, 16)
          : Math.random().toString(36).slice(2, 14) + Date.now().toString(36);
      const callId = `call_${rand}`.replace(/[^a-zA-Z0-9_-]/g, '_').slice(0, 64);

      this.activeCall.id = callId;
      this.pc = this.buildPeerConnection(callId, memberUids);
      const offer = await this.pc.createOffer({ offerToReceiveAudio: true, offerToReceiveVideo: false });

      await createLiveCall({
        callId,
        me: this.me,
        callee,
        offerSdp: offer.sdp,
      });

      this.attachSignalingListeners(callId);
      await this.pc.setLocalDescription(offer);

      this.emitActiveState('يرن الآن…');

      this.ringTimeout = setTimeout(() => {
        if (this.activeCall && this.durationSec === 0 && !this.remoteDescSet) {
          this.onToast?.('لم يتم الرد على المكالمة.');
          this.endCall('MISSED');
        }
      }, 45_000);

      this.unsubCallDoc = observeLiveCall(callId, async (callDoc) => {
        if (!callDoc) {
          this.cleanupCall();
          return;
        }
        if (['DECLINED', 'ENDED', 'BUSY', 'MISSED'].includes(callDoc.status)) {
          const msg =
            callDoc.status === 'DECLINED'
              ? 'تم رفض المكالمة.'
              : callDoc.status === 'BUSY'
                ? 'المستخدم مشغول حالياً.'
                : 'انتهت المكالمة.';
          this.onToast?.(msg);
          this.endedCallIds.add(callId);
          this.cleanupCall();
          return;
        }
        if (callDoc.status === 'ACCEPTED' && callDoc.answerSdp && !this.handledOfferOrAnswer && this.pc) {
          this.handledOfferOrAnswer = true;
          clearTimeout(this.ringTimeout);
          try {
            await this.pc.setRemoteDescription(new RTCSessionDescription({ type: 'answer', sdp: callDoc.answerSdp }));
            this.remoteDescSet = true;
            await this.flushPendingCandidates();
            this.emitActiveState('جارٍ توصيل الصوت…');
          } catch (err) {
            console.warn('setRemoteDescription answer error:', err?.message);
            this.endCall('ENDED');
          }
        }
      });
    } catch (err) {
      console.error('Outgoing call failed:', err);
      this.onToast?.('تعذّر بدء المكالمة الصوتية.');
      this.cleanupCall();
    }
  }

  async acceptIncomingCall() {
    if (!this.incomingCall || !this.me) return;
    const call = this.incomingCall;
    this.incomingCall = null;
    this.stopRingtone();
    this.onIncomingCall?.(null);

    try {
      await this.ensureMicStream();
    } catch {
      this.onToast?.('يرجى السماح بالوصول إلى الميكروفون للرد على المكالمة.');
      this.endedCallIds.add(call.id);
      updateLiveCall(call.id, { status: 'DECLINED' }).catch(() => {});
      return;
    }

    this.muted = false;
    this.durationSec = 0;
    this.remoteDescSet = false;
    this.handledOfferOrAnswer = true;
    this.pendingRemoteCandidates = [];

    this.activeCall = {
      id: call.id,
      peerName: call.callerName || 'مستخدم وصل',
      peerPhotoUrl: call.callerPhotoUrl || '',
      isOutgoing: false,
      statusText: 'جارٍ توصيل الصوت…',
    };
    this.onActiveCallChange?.({ ...this.activeCall, muted: this.muted });

    try {
      this.pc = this.buildPeerConnection(call.id, call.memberUids);
      this.attachSignalingListeners(call.id);

      await this.pc.setRemoteDescription(new RTCSessionDescription({ type: 'offer', sdp: call.offerSdp }));
      this.remoteDescSet = true;
      await this.flushPendingCandidates();

      const answer = await this.pc.createAnswer();
      await this.pc.setLocalDescription(answer);
      await updateLiveCall(call.id, {
        status: 'ACCEPTED',
        answerSdp: answer.sdp,
      });

      this.unsubCallDoc = observeLiveCall(call.id, (callDoc) => {
        if (!callDoc || ['DECLINED', 'ENDED', 'BUSY', 'MISSED'].includes(callDoc.status)) {
          this.endedCallIds.add(call.id);
          this.onToast?.('انتهت المكالمة.');
          this.cleanupCall();
        }
      });
    } catch (err) {
      console.error('Accept call failed:', err);
      this.onToast?.('تعذّر إتمام الاتصال الصوتي.');
      await this.endCall('ENDED');
    }
  }

  async declineIncomingCall() {
    if (!this.incomingCall) return;
    const callId = this.incomingCall.id;
    this.endedCallIds.add(callId);
    this.incomingCall = null;
    this.stopRingtone();
    this.onIncomingCall?.(null);
    try {
      await updateLiveCall(callId, { status: 'DECLINED' });
    } catch {
      // ignore
    }
  }

  toggleMute() {
    if (!this.localStream) return;
    this.muted = !this.muted;
    this.localStream.getAudioTracks().forEach((t) => {
      t.enabled = !this.muted;
    });
    this.onActiveCallChange?.(this.activeCall ? { ...this.activeCall, muted: this.muted } : null);
  }

  async endCall(reason = 'ENDED') {
    const callId = this.activeCall?.id;
    if (callId) {
      this.endedCallIds.add(callId);
      try {
        await updateLiveCall(callId, { status: reason });
      } catch {
        // ignore
      }
    }
    this.cleanupCall();
  }

  startDurationTimer() {
    if (this.durationTimer) return;
    this.durationTimer = setInterval(() => {
      this.durationSec += 1;
      const mm = String(Math.floor(this.durationSec / 60)).padStart(2, '0');
      const ss = String(this.durationSec % 60).padStart(2, '0');
      this.emitActiveState(`${mm}:${ss}`);
    }, 1000);
  }

  emitActiveState(statusText) {
    if (!this.activeCall) return;
    this.activeCall.statusText = statusText;
    this.onActiveCallChange?.({ ...this.activeCall, muted: this.muted });
  }

  cleanupCall() {
    clearTimeout(this.ringTimeout);
    this.ringTimeout = null;
    if (this.durationTimer) {
      clearInterval(this.durationTimer);
      this.durationTimer = null;
    }
    this.stopRingtone();

    this.unsubCallDoc?.();
    this.unsubCallDoc = null;
    this.unsubCandidates?.();
    this.unsubCandidates = null;

    if (this.pc) {
      try {
        this.pc.close();
      } catch {
        // ignore
      }
      this.pc = null;
    }
    if (this.localStream) {
      this.localStream.getTracks().forEach((t) => t.stop());
      this.localStream = null;
    }
    if (this.audioEl) {
      this.audioEl.srcObject = null;
    }
    this.activeCall = null;
    this.muted = false;
    this.durationSec = 0;
    this.remoteDescSet = false;
    this.handledOfferOrAnswer = false;
    this.pendingRemoteCandidates = [];
    this.onActiveCallChange?.(null);
  }
}
