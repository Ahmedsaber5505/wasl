import {
  initFirebase,
  watchAuthState,
  signInGoogle,
  signOutUser,
  ensureUserInitialized,
  setPresence,
  observeProfile,
  updateProfile,
  observeContacts,
  lookupAndAddContact,
  removeContact,
  getDirectoryEntry,
  observeDirectoryEntry,
  observeChats,
  observeChatPrefs,
  toggleChatPref,
  markChatRead,
  createDirectChat,
  createGroupChat,
  updateDisappearTimer,
  observeMessages,
  sendMessage,
  sendChunkedFileMessage,
  downloadFileChunks,
  toggleReaction,
  votePoll,
  toggleChecklistItem,
  togglePinMessage,
  editMessage,
  softDeleteMessage,
  observeStatuses,
  postStatus,
  toggleStatusLike,
  deleteStatus,
  getCurrentGooglePhotoUrl,
  PHONE_COUNTRIES,
  formatPhoneE164,
  detectPhoneCountryCode,
  stripPhoneCountryCode,
  MAX_FILE_BYTES,
  MAX_VIDEO_BYTES,
  MAX_PHOTO_URL_LEN,
} from './firebase-service.js';
import { WebRtcCallController } from './webrtc-call.js';

const $ = (id) => document.getElementById(id);

const REACTIONS = ['❤️', '👍', '😂', '🙏', '🔥', '👏'];
const STATUS_PALETTES = [
  'linear-gradient(135deg, #0D4F46, #1F8A70)',
  'linear-gradient(135deg, #163A5F, #2E6F95)',
  'linear-gradient(135deg, #6B2D5C, #A64D79)',
  'linear-gradient(135deg, #7C4D12, #C98A2B)',
  'linear-gradient(135deg, #2C3E50, #4CA1AF)',
  'linear-gradient(135deg, #1E4620, #3B7A57)',
];

const LS_KEYS = {
  theme: 'wasl_web_theme',
  wallpaper: 'wasl_web_wallpaper',
  sound: 'wasl_web_sound',
};

const state = {
  me: null,
  directory: [],
  directoryMap: new Map(),
  chatPeersMap: new Map(),
  requestedPeerUids: new Set(),
  chats: [],
  chatPrefs: {},
  statuses: [],
  activeChatId: null,
  activeMessages: [],
  filter: 'ALL',
  searchQuery: '',
  replyTo: null,
  editingMsg: null,
  statusPalette: 0,
  theme: localStorage.getItem(LS_KEYS.theme) || 'light',
  wallpaper: localStorage.getItem(LS_KEYS.wallpaper) || 'arabesque',
  soundEnabled: localStorage.getItem(LS_KEYS.sound) !== 'false',
  chatsSeeded: false,
  lastSeenChatUpdated: new Map(),
  blobUrlCache: new Map(),
  unsubs: [],
  peerUnsubs: new Map(),
  heartbeatTimer: null,
  presenceTickTimer: null,
  unsubMessages: null,
  mediaRecorder: null,
  recordChunks: [],
  recordStartedAt: 0,
  recordTimerId: null,
  recordCancelled: false,
};

const PRESENCE_TTL_MS = 120_000;
const HEARTBEAT_INTERVAL_MS = 45_000;
const MAX_LIVE_PEER_OBSERVERS = 30;

let callController = null;
let chimeCtx = null;

// ---- Safe DOM helpers (zero innerHTML with user data) ----
function el(tag, attrs = {}, children = []) {
  const node = document.createElement(tag);
  for (const [key, val] of Object.entries(attrs)) {
    if (val === null || val === undefined || val === false) continue;
    if (key === 'className') node.className = val;
    else if (key === 'text') node.textContent = String(val);
    else if (key.startsWith('on') && typeof val === 'function') {
      node.addEventListener(key.slice(2).toLowerCase(), val);
    } else {
      node.setAttribute(key, String(val));
    }
  }
  const list = Array.isArray(children) ? children : [children];
  for (const child of list) {
    if (child === null || child === undefined || child === false) continue;
    if (typeof child === 'string' || typeof child === 'number') {
      node.appendChild(document.createTextNode(String(child)));
    } else {
      node.appendChild(child);
    }
  }
  return node;
}

function clearEl(node) {
  while (node.firstChild) node.removeChild(node.firstChild);
}

function safeHttpUrl(url) {
  if (!url || typeof url !== 'string') return '';
  try {
    const parsed = new URL(url.trim());
    if (parsed.protocol === 'https:' || parsed.protocol === 'http:') {
      return parsed.href;
    }
    return '';
  } catch {
    return '';
  }
}

function safeAvatarSrc(url) {
  if (!url || typeof url !== 'string') return '';
  const trimmed = url.trim();
  if (/^data:image\/(jpeg|jpg|png|webp);base64,[A-Za-z0-9+/=]+$/.test(trimmed)) {
    return trimmed;
  }
  return safeHttpUrl(trimmed);
}

function renderAvatar(container, name, photoUrl) {
  clearEl(container);
  const safeUrl = safeAvatarSrc(photoUrl);
  if (safeUrl) {
    const img = el('img', {
      src: safeUrl,
      alt: name || 'صورة',
      referrerpolicy: 'no-referrer',
    });
    img.addEventListener('error', () => {
      clearEl(container);
      container.textContent = getInitials(name);
    });
    container.appendChild(img);
  } else {
    container.textContent = getInitials(name);
  }
}

function getInitials(name) {
  const s = String(name || 'و').trim();
  return s ? s.charAt(0).toUpperCase() : 'و';
}

function formatTime(ms) {
  if (!ms) return '';
  const d = new Date(ms);
  return d.toLocaleTimeString('ar-EG', { hour: '2-digit', minute: '2-digit' });
}

function formatDateLabel(ms) {
  if (!ms) return '';
  const d = new Date(ms);
  const now = new Date();
  if (d.toDateString() === now.toDateString()) return formatTime(ms);
  return d.toLocaleDateString('ar-EG', { month: 'short', day: 'numeric' });
}

function formatDuration(sec) {
  const s = Math.max(0, Math.round(sec || 0));
  const mm = String(Math.floor(s / 60)).padStart(2, '0');
  const ss = String(s % 60).padStart(2, '0');
  return `${mm}:${ss}`;
}

function formatBytes(bytes) {
  if (!bytes) return '';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

function showToast(message) {
  const container = $('toast-container');
  const toast = el('div', { className: 'toast', text: message });
  container.appendChild(toast);
  setTimeout(() => {
    toast.classList.add('fade-out');
    setTimeout(() => toast.remove(), 300);
  }, 3200);
}

// ---- Theme & Wallpaper ----
function applyAppearance() {
  document.body.classList.toggle('theme-dark', state.theme === 'dark');
  document.body.classList.toggle('theme-light', state.theme !== 'dark');
  document.body.classList.remove('wallpaper-arabesque', 'wallpaper-emerald', 'wallpaper-minimal');
  document.body.classList.add(`wallpaper-${state.wallpaper}`);
  $('btn-theme-toggle').textContent = state.theme === 'dark' ? '☀️' : '🌙';
}

// ---- Sound & Desktop Notifications ----
function playNotificationChime() {
  if (!state.soundEnabled) return;
  try {
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) return;
    if (!chimeCtx) chimeCtx = new AudioCtx();
    if (chimeCtx.state === 'suspended') chimeCtx.resume().catch(() => {});
    const now = chimeCtx.currentTime;
    const tones = [
      { freq: 659.25, t: 0, dur: 0.14 },
      { freq: 880, t: 0.12, dur: 0.22 },
    ];
    for (const tone of tones) {
      const osc = chimeCtx.createOscillator();
      const gain = chimeCtx.createGain();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(tone.freq, now + tone.t);
      gain.gain.setValueAtTime(0.001, now + tone.t);
      gain.gain.exponentialRampToValueAtTime(0.11, now + tone.t + 0.02);
      gain.gain.exponentialRampToValueAtTime(0.001, now + tone.t + tone.dur);
      osc.connect(gain);
      gain.connect(chimeCtx.destination);
      osc.start(now + tone.t);
      osc.stop(now + tone.t + tone.dur + 0.02);
    }
  } catch {
    // Ignore autoplay restrictions
  }
}

function maybeNotifyNewMessage(chat) {
  const prefs = state.chatPrefs[chat.id] || {};
  if (prefs.muted) return;
  if (chat.lastMessageSenderId === state.me?.userId) return;
  if (chat.id === state.activeChatId && document.visibilityState === 'visible') return;

  playNotificationChime();
  const title = resolveChatDisplay(chat).title;
  const body = chat.lastMessageText || 'رسالة جديدة';

  if ('Notification' in window && Notification.permission === 'granted' && document.visibilityState !== 'visible') {
    const n = new Notification(title, { body, tag: chat.id });
    n.onclick = () => {
      window.focus();
      selectChat(chat.id);
      n.close();
    };
  }
}

function requestDesktopNotificationPermission() {
  if ('Notification' in window && Notification.permission === 'default') {
    Notification.requestPermission().catch(() => {});
  }
}

// ---- Presence freshness helpers (matches Android PresenceUtils) ----
function isPeerOnlineNow(peer) {
  if (!peer || !peer.online || !peer.updatedAtMs) return false;
  const diff = Date.now() - Number(peer.updatedAtMs);
  return diff >= -60_000 && diff <= PRESENCE_TTL_MS;
}

function formatPeerStatusLabel(peer) {
  if (isPeerOnlineNow(peer)) return 'متصل الآن';
  if (!peer || !peer.updatedAtMs) return 'غير متصل';
  const diffMs = Math.max(0, Date.now() - Number(peer.updatedAtMs));
  const diffMin = Math.floor(diffMs / 60_000);
  if (diffMin < 2) return 'آخر ظهور الآن';
  if (diffMin < 60) return `آخر ظهور منذ ${diffMin} د`;
  const d = new Date(Number(peer.updatedAtMs));
  const timeStr = `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
  if (diffMin < 24 * 60) {
    const now = new Date();
    return now.toDateString() === d.toDateString()
      ? `آخر ظهور اليوم ${timeStr}`
      : `آخر ظهور أمس ${timeStr}`;
  }
  if (diffMin < 48 * 60) return 'آخر ظهور أمس';
  return `آخر ظهور ${d.getDate()}/${d.getMonth() + 1}`;
}

// ---- Peer resolution (matches Android WaslViewModel) ----
function ensureChatPeerLoaded(peerUid) {
  if (!peerUid || (state.me && peerUid === state.me.userId)) return;
  if (state.peerUnsubs.has(peerUid) || state.requestedPeerUids.has(peerUid)) return;
  state.requestedPeerUids.add(peerUid);

  if (state.peerUnsubs.size >= MAX_LIVE_PEER_OBSERVERS) {
    getDirectoryEntry(peerUid).then((entry) => {
      if (!entry) return;
      state.chatPeersMap.set(peerUid, entry);
      renderChatsList();
      updateActiveChatHeader();
    });
    return;
  }

  const unsub = observeDirectoryEntry(peerUid, (entry) => {
    if (!entry) return;
    state.chatPeersMap.set(peerUid, entry);
    renderChatsList();
    updateActiveChatHeader();
  });
  state.peerUnsubs.set(peerUid, unsub);
}

function resolveChatDisplay(chat) {
  if (!chat) return { title: 'محادثة', photoUrl: '', peerUid: null, peerOnline: false, peer: null };
  if (chat.chatType === 'DIRECT' && state.me) {
    const peerUid = (chat.memberUids || []).find((uid) => uid !== state.me.userId) || null;
    if (peerUid) {
      ensureChatPeerLoaded(peerUid);
    }
    const peer = peerUid ? state.chatPeersMap.get(peerUid) || state.directoryMap.get(peerUid) : null;
    const createdByOther = chat.createdBy && chat.createdBy !== state.me.userId;
    return {
      title: peer?.displayName || (createdByOther ? 'مستخدم وصل' : chat.peerName || chat.title || 'محادثة'),
      photoUrl: peer?.photoUrl || (createdByOther ? '' : chat.peerPhotoUrl || ''),
      peerUid,
      peerOnline: isPeerOnlineNow(peer),
      peer,
    };
  }
  return {
    title: chat.title || 'مجموعة وصل',
    photoUrl: chat.peerPhotoUrl || '',
    peerUid: null,
    peerOnline: false,
    peer: null,
  };
}

function parseLocationText(text) {
  const raw = String(text || '').trim();
  const urlMatch = raw.match(/https?:\/\/\S+/);
  const coordsMatch = raw.match(/(-?\d{1,3}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)/);
  const lat = coordsMatch ? parseFloat(coordsMatch[1]) : null;
  const lng = coordsMatch ? parseFloat(coordsMatch[2]) : null;
  const validCoords =
    lat !== null && lng !== null && lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180;
  const label = raw
    .split('\n')
    .map((line) => (urlMatch ? line.replace(urlMatch[0], '') : line))
    .join(' ')
    .trim();
  const safeUrl =
    (urlMatch && safeHttpUrl(urlMatch[0])) ||
    (validCoords ? `https://maps.google.com/?q=${lat.toFixed(6)},${lng.toFixed(6)}` : '');
  return {
    label: label || (validCoords ? 'موقع مشترك على الخرائط' : raw),
    coords: validCoords ? `${lat.toFixed(5)}, ${lng.toFixed(5)}` : '',
    url: safeUrl,
  };
}

// ---- Modals ----
function openModal(title, contentNode) {
  $('modal-title').textContent = title;
  const body = $('modal-body');
  clearEl(body);
  body.appendChild(contentNode);
  $('modal-backdrop').classList.remove('hidden');
}

function closeModal() {
  $('modal-backdrop').classList.add('hidden');
  clearEl($('modal-body'));
}

// ---- Rendering: Chats List ----
function renderChatsList() {
  const listEl = $('chats-list');
  clearEl(listEl);

  const q = state.searchQuery.trim().toLowerCase();
  const filtered = state.chats
    .filter((chat) => {
      const prefs = state.chatPrefs[chat.id] || {};
      if (state.filter === 'PINNED' && !prefs.pinned) return false;
      if (state.filter === 'GROUPS' && chat.chatType !== 'GROUP') return false;
      if (state.filter === 'DISAPPEARING' && !chat.disappearHours) return false;
      if (q) {
        const display = resolveChatDisplay(chat);
        const hay = `${display.title} ${chat.lastMessageText || ''}`.toLowerCase();
        if (!hay.includes(q)) return false;
      }
      return true;
    })
    .sort((a, b) => {
      const ap = state.chatPrefs[a.id]?.pinned ? 1 : 0;
      const bp = state.chatPrefs[b.id]?.pinned ? 1 : 0;
      if (ap !== bp) return bp - ap;
      return (b.updatedAtMs || 0) - (a.updatedAtMs || 0);
    });

  if (filtered.length === 0) {
    listEl.appendChild(
      el('div', {
        className: 'empty-state',
        text: q ? 'لا توجد محادثات مطابقة للبحث.' : 'لا توجد محادثات بعد. اضغط ➕ لبدء محادثة جديدة.',
      })
    );
    return;
  }

  for (const chat of filtered) {
    const display = resolveChatDisplay(chat);
    const prefs = state.chatPrefs[chat.id] || {};
    const avatarEl = el('div', { className: 'avatar avatar-md' });
    renderAvatar(avatarEl, display.title, display.photoUrl);

    const badges = [];
    if (prefs.pinned) badges.push(el('span', { className: 'badge', text: '📌' }));
    if (prefs.muted) badges.push(el('span', { className: 'badge', text: '🔇' }));
    if (chat.disappearHours) badges.push(el('span', { className: 'badge', text: '⏱️' }));

    const row = el(
      'div',
      {
        role: 'button',
        tabindex: '0',
        className: `chat-row ${chat.id === state.activeChatId ? 'active' : ''}`,
        onClick: () => selectChat(chat.id),
        onKeydown: (e) => {
          if (e.key === 'Enter' || e.key === ' ') {
            e.preventDefault();
            selectChat(chat.id);
          }
        },
      },
      [
        avatarEl,
        el('div', { className: 'chat-row-main' }, [
          el('div', { className: 'chat-row-top' }, [
            el('span', { className: 'chat-row-title', text: display.title }),
            el('span', { className: 'chat-row-time', text: formatDateLabel(chat.updatedAtMs) }),
          ]),
          el('div', { className: 'chat-row-bottom' }, [
            el('span', {
              className: 'chat-row-preview',
              text: chat.lastMessageText || 'ابدأ المحادثة…',
            }),
            el('span', { className: 'chat-row-badges' }, badges),
          ]),
        ]),
      ]
    );
    listEl.appendChild(row);
  }
}

// ---- Rendering: Active Chat ----
function getActiveChat() {
  return state.chats.find((c) => c.id === state.activeChatId) || null;
}

function updateActiveChatHeader() {
  const chat = getActiveChat();
  if (!chat) return;
  const display = resolveChatDisplay(chat);
  const prefs = state.chatPrefs[chat.id] || {};
  renderAvatar($('active-chat-avatar'), display.title, display.photoUrl);
  $('active-chat-title').textContent = display.title;

  let sub = 'محادثة عبر وصل';
  if (chat.chatType === 'DIRECT') {
    sub = formatPeerStatusLabel(display.peer);
  } else if (chat.chatType === 'GROUP') {
    sub = `${(chat.memberUids || []).length} أعضاء`;
  }
  if (chat.disappearHours === 24) sub += ' • مؤقتة 24 ساعة';
  if (chat.disappearHours === 168) sub += ' • مؤقتة 7 أيام';
  $('active-chat-subtitle').textContent = sub;

  const canCall = chat.chatType === 'DIRECT' && !!display.peerUid;
  $('btn-call-peer').classList.toggle('hidden', !canCall);
  $('btn-pin-toggle').textContent = prefs.pinned ? '📍' : '📌';
  $('btn-mute-toggle').textContent = prefs.muted ? '🔇' : '🔔';

  if (chat.pinnedMessageText) {
    $('pinned-banner').classList.remove('hidden');
    $('pinned-banner-text').textContent = chat.pinnedMessageText;
  } else {
    $('pinned-banner').classList.add('hidden');
  }
}

function selectChat(chatId) {
  state.activeChatId = chatId;
  state.replyTo = null;
  state.editingMsg = null;
  updateReplyEditBar();
  renderChatsList();

  $('chat-empty-state').classList.add('hidden');
  $('chat-room').classList.remove('hidden');
  $('app-view').classList.add('mobile-chat-open');

  updateActiveChatHeader();
  const prefs = state.chatPrefs[chatId];
  if (prefs?.unread && state.me) {
    markChatRead(state.me.userId, chatId, prefs).catch(() => {});
  }

  state.unsubMessages?.();
  state.activeMessages = [];
  clearEl($('messages-list'));
  $('messages-list').appendChild(el('div', { className: 'empty-state', text: 'جارٍ تحميل الرسائل…' }));

  state.unsubMessages = observeMessages(
    state.me.userId,
    chatId,
    (msgs) => {
      state.activeMessages = msgs;
      renderMessages();
    },
    (err) => {
      console.error('Messages listener error:', err);
      showToast('تعذّر تحميل الرسائل. تحقق من الاتصال.');
    }
  );
}

function renderVoiceBubble(chat, msg) {
  const wrap = el('div', { className: 'voice-bubble-card' });
  const btn = el('button', {
    type: 'button',
    className: 'voice-play-btn',
    title: 'تشغيل الصوت',
    text: '▶',
  });
  const meta = el('div', { className: 'media-sub', text: `رسالة صوتية • ${formatDuration(msg.voiceDurationSec || 0)}` });
  const audioHolder = el('div', { className: 'audio-holder' });

  const cacheKey = `${chat.id}_${msg.id}`;
  const loadAndPlay = async () => {
    try {
      let url = state.blobUrlCache.get(cacheKey);
      if (!url) {
        btn.disabled = true;
        btn.textContent = '…';
        const bytes = await downloadFileChunks(state.me.userId, chat.id, msg.id);
        const fname = String(msg.fileName || '').toLowerCase();
        let mime = 'audio/mp4';
        if (fname.endsWith('.webm')) mime = 'audio/webm';
        else if (fname.endsWith('.ogg')) mime = 'audio/ogg';
        else if (fname.endsWith('.mp3')) mime = 'audio/mpeg';
        const blob = new Blob([bytes], { type: mime });
        url = URL.createObjectURL(blob);
        state.blobUrlCache.set(cacheKey, url);
      }
      clearEl(audioHolder);
      const audio = el('audio', {
        className: 'voice-audio',
        controls: 'controls',
        autoplay: 'autoplay',
        src: url,
      });
      audioHolder.appendChild(audio);
      btn.classList.add('hidden');
    } catch (err) {
      console.error('Voice load error:', err);
      btn.disabled = false;
      btn.textContent = '↻';
      showToast('تعذّر تحميل المقطع الصوتي.');
    }
  };
  btn.addEventListener('click', loadAndPlay);

  wrap.appendChild(el('div', { className: 'voice-row' }, [btn, meta]));
  wrap.appendChild(audioHolder);
  return wrap;
}

function renderPdfBubble(chat, msg) {
  const cacheKey = `${chat.id}_${msg.id}`;
  const sub = el('div', { className: 'media-sub', text: `${formatBytes(msg.fileSizeBytes || 0)} • اضغط للتحميل والفتح` });
  const btn = el(
    'button',
    {
      type: 'button',
      className: 'media-card',
      onClick: async () => {
        try {
          let url = state.blobUrlCache.get(cacheKey);
          if (!url) {
            btn.disabled = true;
            sub.textContent = 'جارٍ تحميل الملف…';
            const bytes = await downloadFileChunks(state.me.userId, chat.id, msg.id);
            const blob = new Blob([bytes], { type: 'application/pdf' });
            url = URL.createObjectURL(blob);
            state.blobUrlCache.set(cacheKey, url);
          }
          const a = el('a', {
            href: url,
            download: msg.fileName || 'document.pdf',
            target: '_blank',
            rel: 'noopener noreferrer',
          });
          document.body.appendChild(a);
          a.click();
          a.remove();
          btn.disabled = false;
          sub.textContent = `${formatBytes(msg.fileSizeBytes || 0)} • جاهز للفتح`;
        } catch (err) {
          console.error('PDF load error:', err);
          btn.disabled = false;
          sub.textContent = 'تعذّر التحميل — اضغط لإعادة المحاولة';
          showToast('تعذّر تحميل ملف PDF.');
        }
      },
    },
    [
      el('div', { className: 'media-icon pdf', text: '📄' }),
      el('div', { className: 'media-info' }, [
        el('div', { className: 'media-title', text: msg.fileName || 'ملف PDF' }),
        sub,
      ]),
    ]
  );
  return btn;
}

function renderLocationBubble(msg) {
  const loc = parseLocationText(msg.text);
  const content = el(
    'div',
    { className: 'media-card loc-card-wrap' },
    [
      el('div', { className: 'media-icon loc', text: '📍' }),
      el('div', { className: 'media-info' }, [
        el('div', { className: 'media-title', text: loc.label }),
        loc.coords ? el('div', { className: 'media-sub', text: loc.coords }) : null,
      ]),
    ]
  );
  if (loc.url) {
    return el(
      'a',
      {
        href: loc.url,
        target: '_blank',
        rel: 'noopener noreferrer',
        className: 'media-card link-card',
      },
      [
        el('div', { className: 'media-icon loc', text: '📍' }),
        el('div', { className: 'media-info' }, [
          el('div', { className: 'media-title', text: loc.label }),
          el('div', { className: 'media-sub', text: loc.coords ? `${loc.coords} • فتح في الخرائط ↗` : 'فتح في خرائط Google ↗' }),
        ]),
      ]
    );
  }
  return content;
}

function renderPollBubble(chat, msg) {
  const opts = Array.isArray(msg.pollOptions) ? msg.pollOptions : [];
  const votes = msg.pollVotes || {};
  const totalVotes = Object.keys(votes).length;
  const myVote = votes[state.me.userId];

  const card = el('div', { className: 'poll-box' }, [
    el('div', { className: 'media-title', text: `📊 ${msg.text || 'تصويت'}` }),
  ]);

  opts.forEach((opt, idx) => {
    const count = Object.values(votes).filter((v) => String(v) === String(idx)).length;
    const pct = totalVotes > 0 ? Math.round((count / totalVotes) * 100) : 0;
    const chosen = String(myVote) === String(idx);
    const fill = el('div', { className: 'poll-fill' });
    fill.style.width = `${pct}%`;

    const btn = el(
      'button',
      {
        type: 'button',
        className: `poll-opt ${chosen ? 'chosen' : ''}`,
        onClick: () => votePoll(chat.id, msg, state.me.userId, idx).catch(() => showToast('تعذّر التصويت.')),
      },
      [
        fill,
        el('span', { text: chosen ? `✓ ${opt}` : opt }),
        el('span', { className: 'media-sub', text: `${count} (${pct}%)` }),
      ]
    );
    card.appendChild(btn);
  });
  return card;
}

function renderChecklistBubble(chat, msg) {
  const items = Array.isArray(msg.checklistItems) ? msg.checklistItems : [];
  const doneSet = new Set(Array.isArray(msg.checklistDone) ? msg.checklistDone : []);
  const card = el('div', { className: 'checklist-box' }, [
    el('div', { className: 'media-title', text: `☑️ ${msg.text || 'قائمة مهام'}` }),
  ]);
  items.forEach((item, idx) => {
    const checked = doneSet.has(String(idx));
    const row = el(
      'button',
      {
        type: 'button',
        className: `check-item ${checked ? 'done' : ''}`,
        onClick: () =>
          toggleChecklistItem(chat.id, msg, idx).catch(() => showToast('تعذّر تحديث المهمة.')),
      },
      [el('span', { text: checked ? '✅' : '⬜' }), el('span', { text: item })]
    );
    card.appendChild(row);
  });
  return card;
}

function renderMessages() {
  const listEl = $('messages-list');
  const area = $('messages-area');
  const wasNearBottom = area.scrollHeight - area.scrollTop - area.clientHeight < 140;
  clearEl(listEl);

  const chat = getActiveChat();
  if (!chat) return;

  if (state.activeMessages.length === 0) {
    listEl.appendChild(
      el('div', { className: 'empty-state', text: 'لا توجد رسائل بعد. أرسل أول رسالة الآن!' })
    );
    return;
  }

  for (const msg of state.activeMessages) {
    const isMe = msg.senderId === state.me.userId;
    const bubble = el('div', { className: 'msg-bubble' });

    if (!isMe && chat.chatType === 'GROUP') {
      bubble.appendChild(el('div', { className: 'msg-sender', text: msg.senderName || 'عضو' }));
    }

    if (msg.replyToText) {
      bubble.appendChild(
        el('div', { className: 'msg-reply-quote' }, [
          el('div', { className: 'media-title', text: msg.replyToSender || 'رسالة' }),
          el('div', { className: 'media-sub', text: msg.replyToText }),
        ])
      );
    }

    if (msg.deleted) {
      bubble.appendChild(el('div', { className: 'msg-text deleted', text: '🚫 تم حذف هذه الرسالة' }));
    } else if (msg.messageType === 'VOICE') {
      bubble.appendChild(renderVoiceBubble(chat, msg));
    } else if (msg.messageType === 'PDF') {
      bubble.appendChild(renderPdfBubble(chat, msg));
    } else if (msg.messageType === 'IMAGE') {
      bubble.appendChild(renderImageBubble(chat, msg));
    } else if (msg.messageType === 'VIDEO') {
      bubble.appendChild(renderVideoBubble(chat, msg));
    } else if (msg.messageType === 'LOCATION') {
      bubble.appendChild(renderLocationBubble(msg));
    } else if (msg.messageType === 'POLL') {
      bubble.appendChild(renderPollBubble(chat, msg));
    } else if (msg.messageType === 'CHECKLIST') {
      bubble.appendChild(renderChecklistBubble(chat, msg));
    } else if (msg.messageType === 'EVENT') {
      bubble.appendChild(
        el('div', { className: 'media-card' }, [
          el('div', { className: 'media-icon event', text: '📅' }),
          el('div', { className: 'media-info' }, [
            el('div', { className: 'media-title', text: 'موعد وتذكير' }),
            el('div', { className: 'msg-text', text: msg.text || '' }),
          ]),
        ])
      );
    } else {
      bubble.appendChild(el('div', { className: 'msg-text', text: msg.text || '' }));
    }

    const metaParts = [];
    if (msg.pinned) metaParts.push('📌');
    if (msg.edited) metaParts.push('معدّلة');
    if (msg.createdAtMs) metaParts.push(formatTime(msg.createdAtMs));
    bubble.appendChild(el('div', { className: 'msg-meta', text: metaParts.join(' • ') }));

    const wrap = el('div', { className: `msg-wrap ${isMe ? 'mine' : 'theirs'}` }, [bubble]);

    // Reactions row
    const reactionMap = msg.reactions || {};
    const reactionCounts = {};
    Object.values(reactionMap).forEach((em) => {
      reactionCounts[em] = (reactionCounts[em] || 0) + 1;
    });
    const reactionEntries = Object.entries(reactionCounts);
    if (reactionEntries.length > 0 && !msg.deleted) {
      wrap.appendChild(
        el(
          'div',
          { className: 'reactions-row' },
          reactionEntries.map(([em, count]) =>
            el('button', {
              type: 'button',
              className: `reaction-pill ${reactionMap[state.me.userId] === em ? 'mine' : ''}`,
              text: count > 1 ? `${em} ${count}` : em,
              onClick: () =>
                toggleReaction(chat.id, msg, state.me.userId, em).catch(() =>
                  showToast('تعذّر تحديث التفاعل.')
                ),
            })
          )
        )
      );
    }

    // Quick hover toolbar
    if (!msg.deleted) {
      const toolbar = el('div', { className: 'msg-toolbar' }, [
        el('button', {
          type: 'button',
          className: 'msg-action-btn',
          title: 'تفاعل',
          text: '😊',
          onClick: () => openReactionsModal(chat, msg),
        }),
        el('button', {
          type: 'button',
          className: 'msg-action-btn',
          title: 'رد',
          text: '↩',
          onClick: () => {
            state.editingMsg = null;
            state.replyTo = msg;
            updateReplyEditBar();
            $('message-input').focus();
          },
        }),
        el('button', {
          type: 'button',
          className: 'msg-action-btn',
          title: msg.pinned ? 'إلغاء التثبيت' : 'تثبيت',
          text: '📌',
          onClick: () =>
            togglePinMessage(chat.id, msg).catch(() => showToast('تعذّر تثبيت الرسالة.')),
        }),
      ]);
      if (isMe && !['PDF', 'VOICE'].includes(msg.messageType)) {
        toolbar.appendChild(
          el('button', {
            type: 'button',
            className: 'msg-action-btn',
            title: 'تعديل',
            text: '✏️',
            onClick: () => {
              state.replyTo = null;
              state.editingMsg = msg;
              $('message-input').value = msg.text || '';
              updateReplyEditBar();
              syncComposerSendButton();
              $('message-input').focus();
            },
          })
        );
      }
      if (isMe) {
        toolbar.appendChild(
          el('button', {
            type: 'button',
            className: 'msg-action-btn',
            title: 'حذف',
            text: '🗑️',
            onClick: () => {
              if (confirm('هل تريد حذف هذه الرسالة؟')) {
                softDeleteMessage(chat.id, msg.id).catch(() => showToast('تعذّر حذف الرسالة.'));
              }
            },
          })
        );
      }
      wrap.appendChild(toolbar);
    }

    listEl.appendChild(wrap);
  }

  if (wasNearBottom || state.activeMessages.length <= 10) {
    area.scrollTop = area.scrollHeight;
  }
}

function openReactionsModal(chat, msg) {
  const grid = el(
    'div',
    { className: 'reaction-picker' },
    REACTIONS.map((em) =>
      el('button', {
        type: 'button',
        className: 'reaction-choice',
        text: em,
        onClick: async () => {
          closeModal();
          await toggleReaction(chat.id, msg, state.me.userId, em).catch(() =>
            showToast('تعذّر إرسال التفاعل.')
          );
        },
      })
    )
  );
  openModal('اختر تفاعلاً', grid);
}

// ---- Composer ----
function updateReplyEditBar() {
  const bar = $('reply-edit-bar');
  if (state.editingMsg) {
    bar.classList.remove('hidden');
    $('reply-bar-title').textContent = 'تعديل الرسالة';
    $('reply-bar-text').textContent = state.editingMsg.text || '';
  } else if (state.replyTo) {
    bar.classList.remove('hidden');
    $('reply-bar-title').textContent = `رد على ${state.replyTo.senderName || 'رسالة'}`;
    $('reply-bar-text').textContent =
      state.replyTo.text || state.replyTo.fileName || 'مرفق';
  } else {
    bar.classList.add('hidden');
  }
}

function syncComposerSendButton() {
  const hasText = $('message-input').value.trim().length > 0;
  $('btn-send-message').classList.toggle('hidden', !hasText);
  $('btn-record-voice').classList.toggle('hidden', hasText);
}

async function handleSendText() {
  const chat = getActiveChat();
  const input = $('message-input');
  const text = input.value.trim();
  if (!chat || !text) return;

  input.value = '';
  syncComposerSendButton();
  requestDesktopNotificationPermission();

  try {
    if (state.editingMsg) {
      const targetId = state.editingMsg.id;
      state.editingMsg = null;
      updateReplyEditBar();
      await editMessage(chat.id, targetId, text);
    } else {
      const replyTo = state.replyTo;
      state.replyTo = null;
      updateReplyEditBar();
      await sendMessage({ chat, me: state.me, messageType: 'TEXT', text, replyTo });
    }
  } catch (err) {
    console.error('Send text failed:', err);
    showToast('تعذّر إرسال الرسالة.');
    input.value = text;
    syncComposerSendButton();
  }
}

// ---- Voice Recording ----
async function startVoiceRecording() {
  const chat = getActiveChat();
  if (!chat) return;
  if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
    showToast('متصفحك لا يدعم تسجيل الصوت أو الصفحة ليست عبر HTTPS.');
    return;
  }
  try {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    let mimeType = '';
    for (const candidate of ['audio/mp4', 'audio/webm;codecs=opus', 'audio/webm', 'audio/ogg;codecs=opus']) {
      if (MediaRecorder.isTypeSupported(candidate)) {
        mimeType = candidate;
        break;
      }
    }
    state.recordChunks = [];
    state.recordCancelled = false;
    state.mediaRecorder = mimeType ? new MediaRecorder(stream, { mimeType }) : new MediaRecorder(stream);

    state.mediaRecorder.ondataavailable = (ev) => {
      if (ev.data && ev.data.size > 0) state.recordChunks.push(ev.data);
    };
    state.mediaRecorder.onstop = async () => {
      stream.getTracks().forEach((t) => t.stop());
      clearInterval(state.recordTimerId);
      $('composer-recording').classList.add('hidden');
      $('composer-normal').classList.remove('hidden');

      if (state.recordCancelled || state.recordChunks.length === 0) return;
      const durationSec = Math.max(1, Math.round((Date.now() - state.recordStartedAt) / 1000));
      const finalMime = state.mediaRecorder.mimeType || mimeType || 'audio/webm';
      const ext = finalMime.includes('mp4') ? 'm4a' : finalMime.includes('ogg') ? 'ogg' : 'webm';
      const blob = new Blob(state.recordChunks, { type: finalMime });
      if (blob.size > MAX_FILE_BYTES) {
        showToast('التسجيل الصوتي أكبر من الحد المسموح (3.5 MB).');
        return;
      }

      const bytes = new Uint8Array(await blob.arrayBuffer());
      showUploadBanner('جارٍ رفع وإرسال الرسالة الصوتية…');
      try {
        await sendChunkedFileMessage({
          chat,
          me: state.me,
          messageType: 'VOICE',
          bytes,
          fileName: `voice_${durationSec}s.${ext}`,
          text: `رسالة صوتية (${formatDuration(durationSec)})`,
          voiceDurationSec: durationSec,
          replyTo: state.replyTo,
          onProgress: (done, total) =>
            showUploadBanner(`جارٍ رفع الصوت (${done}/${total})…`),
        });
        state.replyTo = null;
        updateReplyEditBar();
      } catch (err) {
        console.error('Voice upload error:', err);
        showToast(err?.message || 'تعذّر إرسال الرسالة الصوتية.');
      } finally {
        hideUploadBanner();
      }
    };

    state.recordStartedAt = Date.now();
    $('record-timer').textContent = '00:00';
    $('composer-normal').classList.add('hidden');
    $('composer-recording').classList.remove('hidden');
    state.recordTimerId = setInterval(() => {
      const sec = Math.round((Date.now() - state.recordStartedAt) / 1000);
      $('record-timer').textContent = formatDuration(sec);
      if (sec >= 180) state.mediaRecorder?.stop();
    }, 500);
    state.mediaRecorder.start();
  } catch {
    showToast('يرجى السماح بالوصول إلى الميكروفون.');
  }
}

function showUploadBanner(text) {
  $('upload-banner-text').textContent = text;
  $('upload-banner').classList.remove('hidden');
}

function hideUploadBanner() {
  $('upload-banner').classList.add('hidden');
}

// ---- PDF Upload ----
async function handlePdfPicked(event) {
  const file = event.target.files?.[0];
  event.target.value = '';
  const chat = getActiveChat();
  if (!file || !chat) return;
  if (file.size > MAX_FILE_BYTES) {
    showToast('الحد الأقصى لحجم ملف PDF هو 3.5 ميجابايت.');
    return;
  }
  showUploadBanner('جارٍ رفع ملف PDF…');
  try {
    const bytes = new Uint8Array(await file.arrayBuffer());
    await sendChunkedFileMessage({
      chat,
      me: state.me,
      messageType: 'PDF',
      bytes,
      fileName: file.name,
      text: file.name,
      replyTo: state.replyTo,
      onProgress: (done, total) => showUploadBanner(`جارٍ رفع PDF (${done}/${total})…`),
    });
    state.replyTo = null;
    updateReplyEditBar();
    showToast('تم إرسال ملف PDF بنجاح.');
  } catch (err) {
    console.error('PDF upload failed:', err);
    showToast(err?.message || 'تعذّر إرسال ملف PDF.');
  } finally {
    hideUploadBanner();
  }
}

function guessMediaMime(fileName, isVideo) {
  const lower = String(fileName || '').toLowerCase();
  if (lower.endsWith('.png')) return 'image/png';
  if (lower.endsWith('.webp')) return 'image/webp';
  if (lower.endsWith('.gif')) return 'image/gif';
  if (lower.endsWith('.webm')) return 'video/webm';
  if (lower.endsWith('.mov')) return 'video/quicktime';
  if (lower.endsWith('.3gp')) return 'video/3gpp';
  return isVideo ? 'video/mp4' : 'image/jpeg';
}

function openMediaLightbox(type, url, fileName) {
  const lb = $('media-lightbox');
  const content = $('lightbox-content');
  clearEl(content);
  $('lightbox-title').textContent = fileName || (type === 'VIDEO' ? 'فيديو' : 'صورة');
  const dl = $('lightbox-download');
  dl.href = url;
  dl.download = fileName || (type === 'VIDEO' ? 'wasl-video.mp4' : 'wasl-photo.jpg');

  if (type === 'VIDEO') {
    content.appendChild(
      el('video', { src: url, controls: 'controls', autoplay: 'autoplay', playsinline: 'playsinline' })
    );
  } else {
    content.appendChild(el('img', { src: url, alt: fileName || 'صورة' }));
  }
  lb.classList.remove('hidden');
}

function closeMediaLightbox() {
  const lb = $('media-lightbox');
  const content = $('lightbox-content');
  const video = content.querySelector('video');
  if (video) video.pause();
  clearEl(content);
  lb.classList.add('hidden');
}

function renderImageBubble(chat, msg) {
  const cacheKey = `${chat.id}_${msg.id}`;
  const fileName = msg.fileName || 'photo.jpg';
  const wrap = el('div', { className: 'msg-media-wrap' });
  const box = el('div', { className: 'msg-image-box' });
  const actions = el('div', { className: 'msg-media-actions' });
  const sizeLabel = el('span', { className: 'media-sub', text: `صورة • ${formatBytes(msg.fileSizeBytes || 0)}` });
  const dlLink = el('a', {
    className: 'media-dl-btn hidden',
    download: fileName,
    text: '⬇ تحميل',
  });
  actions.appendChild(sizeLabel);
  actions.appendChild(dlLink);

  const showImg = (url) => {
    clearEl(box);
    box.appendChild(el('img', { className: 'msg-image-thumb', src: url, alt: fileName }));
    dlLink.href = url;
    dlLink.classList.remove('hidden');
  };

  const loadImage = async (openAfter = false) => {
    let url = state.blobUrlCache.get(cacheKey);
    if (!url) {
      clearEl(box);
      box.appendChild(el('span', { className: 'media-sub', text: 'جارٍ تحميل الصورة…' }));
      try {
        const bytes = await downloadFileChunks(state.me.userId, chat.id, msg.id);
        const blob = new Blob([bytes], { type: guessMediaMime(fileName, false) });
        url = URL.createObjectURL(blob);
        state.blobUrlCache.set(cacheKey, url);
      } catch (err) {
        console.error('Image load error:', err);
        clearEl(box);
        box.appendChild(el('span', { className: 'media-sub', text: 'تعذّر التحميل — اضغط للمحاولة' }));
        return;
      }
    }
    showImg(url);
    if (openAfter) openMediaLightbox('IMAGE', url, fileName);
  };

  const cached = state.blobUrlCache.get(cacheKey);
  if (cached) showImg(cached);
  else loadImage(false);

  box.addEventListener('click', () => {
    const url = state.blobUrlCache.get(cacheKey);
    if (url) openMediaLightbox('IMAGE', url, fileName);
    else loadImage(true);
  });

  wrap.appendChild(box);
  wrap.appendChild(actions);
  return wrap;
}

function renderVideoBubble(chat, msg) {
  const cacheKey = `${chat.id}_${msg.id}`;
  const fileName = msg.fileName || 'video.mp4';
  const wrap = el('div', { className: 'msg-media-wrap' });
  const box = el('div', { className: 'msg-video-box' });
  const loadBtn = el('button', {
    type: 'button',
    className: 'media-card',
    text: '',
  });
  loadBtn.appendChild(el('div', { className: 'media-icon event', text: '▶' }));
  const loadSub = el('div', {
    className: 'media-sub',
    text: `${formatBytes(msg.fileSizeBytes || 0)} • اضغط للتحميل والتشغيل`,
  });
  loadBtn.appendChild(
    el('div', { className: 'media-info' }, [
      el('div', { className: 'media-title', text: fileName }),
      loadSub,
    ])
  );

  const actions = el('div', { className: 'msg-media-actions' });
  const metaLabel = el('span', { className: 'media-sub', text: `فيديو • ${formatBytes(msg.fileSizeBytes || 0)}` });
  const dlLink = el('a', { className: 'media-dl-btn hidden', download: fileName, text: '⬇ تحميل' });
  const fullBtn = el('button', { type: 'button', className: 'media-dl-btn hidden', text: '⛶ تكبير' });
  actions.appendChild(metaLabel);
  actions.appendChild(el('div', { style: 'display:flex; gap:6px;' }, [fullBtn, dlLink]));

  const showVideo = (url) => {
    clearEl(box);
    box.appendChild(
      el('video', { className: 'msg-video-player', src: url, controls: 'controls', playsinline: 'playsinline' })
    );
    dlLink.href = url;
    dlLink.classList.remove('hidden');
    fullBtn.classList.remove('hidden');
    fullBtn.onclick = () => openMediaLightbox('VIDEO', url, fileName);
  };

  const cached = state.blobUrlCache.get(cacheKey);
  if (cached) {
    showVideo(cached);
  } else {
    loadBtn.addEventListener('click', async () => {
      loadBtn.disabled = true;
      loadSub.textContent = 'جارٍ تحميل الفيديو…';
      try {
        const bytes = await downloadFileChunks(state.me.userId, chat.id, msg.id);
        const blob = new Blob([bytes], { type: guessMediaMime(fileName, true) });
        const url = URL.createObjectURL(blob);
        state.blobUrlCache.set(cacheKey, url);
        showVideo(url);
      } catch (err) {
        console.error('Video load error:', err);
        loadBtn.disabled = false;
        loadSub.textContent = 'تعذّر التحميل — اضغط للمحاولة';
        showToast('تعذّر تحميل الفيديو.');
      }
    });
    box.appendChild(loadBtn);
  }

  wrap.appendChild(box);
  wrap.appendChild(actions);
  return wrap;
}

async function compressImageFile(file) {
  const dataUrl = await new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result);
    reader.onerror = () => reject(new Error('تعذّر قراءة الصورة.'));
    reader.readAsDataURL(file);
  });

  const img = await new Promise((resolve, reject) => {
    const image = new Image();
    image.onload = () => resolve(image);
    image.onerror = () => reject(new Error('تنسيق الصورة غير مدعوم.'));
    image.src = dataUrl;
  });

  const renderBlob = (maxDim, quality) =>
    new Promise((resolve, reject) => {
      const ratio = Math.min(1, maxDim / Math.max(img.naturalWidth || 1, img.naturalHeight || 1));
      const w = Math.max(1, Math.round((img.naturalWidth || 1) * ratio));
      const h = Math.max(1, Math.round((img.naturalHeight || 1) * ratio));
      const canvas = document.createElement('canvas');
      canvas.width = w;
      canvas.height = h;
      canvas.getContext('2d').drawImage(img, 0, 0, w, h);
      canvas.toBlob(
        (b) => (b ? resolve(b) : reject(new Error('تعذّر ضغط الصورة.'))),
        'image/jpeg',
        quality
      );
    });

  let blob = await renderBlob(1600, 0.82);
  if (blob.size > MAX_FILE_BYTES) blob = await renderBlob(1280, 0.7);
  if (blob.size > MAX_FILE_BYTES) blob = await renderBlob(1024, 0.6);
  if (blob.size > MAX_FILE_BYTES) {
    throw new Error('حجم الصورة كبير جداً حتى بعد الضغط.');
  }
  return new Uint8Array(await blob.arrayBuffer());
}

async function handleImagePicked(event) {
  const file = event.target.files?.[0];
  event.target.value = '';
  const chat = getActiveChat();
  if (!file || !chat) return;
  showUploadBanner('جارٍ ضغط ورفع الصورة…');
  try {
    const bytes = await compressImageFile(file);
    const baseName = (file.name || 'photo').replace(/\.[^.]+$/, '') || 'photo';
    await sendChunkedFileMessage({
      chat,
      me: state.me,
      messageType: 'IMAGE',
      bytes,
      fileName: `${baseName}.jpg`,
      text: 'صورة',
      replyTo: state.replyTo,
      onProgress: (done, total) => showUploadBanner(`جارٍ رفع الصورة (${done}/${total})…`),
    });
    state.replyTo = null;
    updateReplyEditBar();
  } catch (err) {
    console.error('Image upload failed:', err);
    showToast(err?.message || 'تعذّر إرسال الصورة.');
  } finally {
    hideUploadBanner();
  }
}

async function handleVideoPicked(event) {
  const file = event.target.files?.[0];
  event.target.value = '';
  const chat = getActiveChat();
  if (!file || !chat) return;
  if (file.size > MAX_VIDEO_BYTES) {
    showToast('الحد الأقصى لحجم الفيديو هو 8 ميجابايت (اختر مقطعاً أقصر أو بدقة أقل).');
    return;
  }
  showUploadBanner('جارٍ رفع وإرسال الفيديو…');
  try {
    const bytes = new Uint8Array(await file.arrayBuffer());
    await sendChunkedFileMessage({
      chat,
      me: state.me,
      messageType: 'VIDEO',
      bytes,
      fileName: file.name || 'video.mp4',
      text: 'فيديو',
      replyTo: state.replyTo,
      onProgress: (done, total) => showUploadBanner(`جارٍ رفع الفيديو (${done}/${total})…`),
    });
    state.replyTo = null;
    updateReplyEditBar();
    showToast('تم إرسال الفيديو بنجاح.');
  } catch (err) {
    console.error('Video upload failed:', err);
    showToast(err?.message || 'تعذّر إرسال الفيديو.');
  } finally {
    hideUploadBanner();
  }
}

// ---- Attachment Modals ----
function openLocationModal() {
  const chat = getActiveChat();
  if (!chat) return;
  const noteInput = el('input', {
    type: 'text',
    className: 'modal-input',
    placeholder: 'وصف الموقع (اختياري)…',
  });
  const linkInput = el('input', {
    type: 'url',
    className: 'modal-input',
    placeholder: 'أو الصق رابط خرائط Google هنا…',
  });
  const gpsBtn = el('button', {
    type: 'button',
    className: 'btn-primary',
    text: '📍 إرسال موقعي الحالي (GPS)',
    onClick: () => {
      if (!navigator.geolocation) {
        showToast('المتصفح لا يدعم تحديد الموقع.');
        return;
      }
      gpsBtn.disabled = true;
      gpsBtn.textContent = 'جارٍ تحديد موقعك…';
      navigator.geolocation.getCurrentPosition(
        async (pos) => {
          const { latitude, longitude } = pos.coords;
          const label = noteInput.value.trim() || 'موقعي الحالي';
          const url = `https://maps.google.com/?q=${latitude.toFixed(6)},${longitude.toFixed(6)}`;
          closeModal();
          await sendMessage({
            chat,
            me: state.me,
            messageType: 'LOCATION',
            text: `${label}\n${url}`,
          }).catch(() => showToast('تعذّر إرسال الموقع.'));
        },
        () => {
          gpsBtn.disabled = false;
          gpsBtn.textContent = '📍 إرسال موقعي الحالي (GPS)';
          showToast('تعذّر جلب موقعك. يمكنك لصق رابط من خرائط Google بالأسفل.');
        },
        { enableHighAccuracy: true, timeout: 10000 }
      );
    },
  });

  const sendLinkBtn = el('button', {
    type: 'button',
    className: 'btn-outline',
    text: 'إرسال رابط الخرائط',
    onClick: async () => {
      const safe = safeHttpUrl(linkInput.value);
      if (!safe) {
        showToast('يرجى إدخال رابط صحيح يبدأ بـ https://');
        return;
      }
      const label = noteInput.value.trim() || 'موقع مشترك على الخرائط';
      closeModal();
      await sendMessage({
        chat,
        me: state.me,
        messageType: 'LOCATION',
        text: `${label}\n${safe}`,
      }).catch(() => showToast('تعذّر إرسال الموقع.'));
    },
  });

  openModal(
    'مشاركة الموقع من الخرائط',
    el('div', { className: 'modal-form' }, [noteInput, gpsBtn, el('hr', { className: 'modal-hr' }), linkInput, sendLinkBtn])
  );
}

function openPollModal() {
  const chat = getActiveChat();
  if (!chat) return;
  const qInput = el('input', { type: 'text', className: 'field-input', placeholder: 'سؤال التصويت…' });
  const optInputs = [1, 2, 3, 4].map((n) =>
    el('input', {
      type: 'text',
      className: 'field-input',
      placeholder: `الخيار ${n}${n > 2 ? ' (اختياري)' : ''}`,
    })
  );
  const submit = el('button', {
    type: 'button',
    className: 'btn-primary',
    text: 'نشر التصويت',
    onClick: async () => {
      const question = qInput.value.trim();
      const options = optInputs.map((i) => i.value.trim()).filter(Boolean);
      if (!question || options.length < 2) {
        showToast('أدخل السؤال وخيارين على الأقل.');
        return;
      }
      closeModal();
      await sendMessage({
        chat,
        me: state.me,
        messageType: 'POLL',
        text: question,
        extra: { pollOptions: options },
      }).catch(() => showToast('تعذّر إرسال التصويت.'));
    },
  });
  openModal('إنشاء تصويت حي', el('div', { className: 'modal-form' }, [qInput, ...optInputs, submit]));
}

function openChecklistModal() {
  const chat = getActiveChat();
  if (!chat) return;
  const titleInput = el('input', { type: 'text', className: 'field-input', placeholder: 'عنوان القائمة…' });
  const itemsInput = el('textarea', {
    rows: '4',
    className: 'field-input',
    placeholder: 'اكتب كل مهمة في سطر منفصل (حتى 8 مهام)…',
  });
  const submit = el('button', {
    type: 'button',
    className: 'btn-primary',
    text: 'إرسال قائمة المهام',
    onClick: async () => {
      const title = titleInput.value.trim() || 'قائمة مهام';
      const items = itemsInput.value
        .split('\n')
        .map((s) => s.trim())
        .filter(Boolean)
        .slice(0, 8);
      if (items.length === 0) {
        showToast('أضف مهمة واحدة على الأقل.');
        return;
      }
      closeModal();
      await sendMessage({
        chat,
        me: state.me,
        messageType: 'CHECKLIST',
        text: title,
        extra: { checklistItems: items },
      }).catch(() => showToast('تعذّر إرسال القائمة.'));
    },
  });
  openModal('إنشاء قائمة مهام', el('div', { className: 'modal-form' }, [titleInput, itemsInput, submit]));
}

function openEventModal() {
  const chat = getActiveChat();
  if (!chat) return;
  const titleInput = el('input', { type: 'text', className: 'field-input', placeholder: 'عنوان الموعد…' });
  const whenInput = el('input', { type: 'text', className: 'field-input', placeholder: 'التاريخ والوقت (مثال: الأحد 8 مساءً)' });
  const noteInput = el('input', { type: 'text', className: 'field-input', placeholder: 'ملاحظات (اختياري)…' });
  const submit = el('button', {
    type: 'button',
    className: 'btn-primary',
    text: 'إرسال الموعد',
    onClick: async () => {
      const title = titleInput.value.trim();
      if (!title) {
        showToast('أدخل عنوان الموعد.');
        return;
      }
      const lines = [title];
      if (whenInput.value.trim()) lines.push(`🕒 ${whenInput.value.trim()}`);
      if (noteInput.value.trim()) lines.push(noteInput.value.trim());
      closeModal();
      await sendMessage({
        chat,
        me: state.me,
        messageType: 'EVENT',
        text: lines.join('\n'),
      }).catch(() => showToast('تعذّر إرسال الموعد.'));
    },
  });
  openModal('إرسال موعد وتذكير', el('div', { className: 'modal-form' }, [titleInput, whenInput, noteInput, submit]));
}

function openDisappearModal() {
  const chat = getActiveChat();
  if (!chat) return;
  const opts = [
    { label: 'إيقاف (تبقى الرسائل محفوظة)', hours: 0 },
    { label: '24 ساعة', hours: 24 },
    { label: '7 أيام', hours: 168 },
  ];
  const form = el(
    'div',
    { className: 'modal-form' },
    opts.map((o) =>
      el('button', {
        type: 'button',
        className: chat.disappearHours === o.hours ? 'btn-primary' : 'btn-outline',
        text: o.label,
        onClick: async () => {
          closeModal();
          await updateDisappearTimer(chat.id, o.hours).catch(() =>
            showToast('تعذّر تحديث إعداد المؤقت.')
          );
          showToast('تم تحديث مدة الرسائل المؤقتة.');
        },
      })
    )
  );
  openModal('الرسائل المؤقتة', form);
}

// ---- New Chat / Group Modal ----
function openNewChatModal() {
  const peers = state.directory.filter((u) => u.userId !== state.me?.userId);
  const preferredCode = detectPhoneCountryCode(state.me?.phoneNumber || '', '966');
  const countrySelect = el(
    'select',
    {
      className: 'field-input',
      style: 'width:auto; min-width:128px;',
      title: 'رمز الدولة',
    },
    PHONE_COUNTRIES.map((c) => {
      const opt = el('option', { value: c.code, text: c.label });
      if (c.code === preferredCode) opt.selected = true;
      return opt;
    })
  );
  const addInput = el('input', {
    type: 'text',
    className: 'field-input',
    placeholder: 'رقم الجوال أو @المعرّف أو رمز الدعوة…',
  });
  const addBtn = el('button', {
    type: 'button',
    className: 'btn-primary btn-sm',
    text: 'إضافة',
  });
  const addHint = el('div', {
    className: 'media-sub',
    text: 'لا تظهر قائمة المشتركين لأحد حفاظاً على الخصوصية. أضف أصدقاءك برقم الجوال (مشفّر) أو @المعرّف أو رمز الدعوة.',
  });

  const handleAddContact = async () => {
    const q = addInput.value.trim();
    if (!q) {
      showToast('أدخل رقم الجوال أو @المعرّف أو رمز الدعوة أولاً.');
      return;
    }
    addBtn.disabled = true;
    addBtn.textContent = '…';
    try {
      const added = await lookupAndAddContact(state.me.userId, q, countrySelect.value);
      addInput.value = '';
      if (!state.directoryMap.has(added.userId)) {
        state.directory = [...state.directory, added].sort((a, b) =>
          (a.displayName || '').localeCompare(b.displayName || '', 'ar')
        );
        state.directoryMap.set(added.userId, added);
      }
      showToast(`تمت إضافة ${added.displayName} إلى جهات اتصالك الخاصة.`);
      openNewChatModal();
    } catch (err) {
      console.error('Add contact error:', err);
      showToast(err?.message || 'تعذّر العثور على المستخدم.');
    } finally {
      addBtn.disabled = false;
      addBtn.textContent = 'إضافة';
    }
  };

  addBtn.addEventListener('click', handleAddContact);
  addInput.addEventListener('keydown', (e) => {
    if (e.key === 'Enter') {
      e.preventDefault();
      handleAddContact();
    }
  });

  const addRow = el(
    'div',
    {
      style: 'display:flex; gap:8px; align-items:center; flex-wrap:wrap;',
    },
    [
      countrySelect,
      (() => {
        addInput.style.flex = '1';
        addInput.style.minWidth = '160px';
        return addInput;
      })(),
      addBtn,
    ]
  );

  const groupTitleInput = el('input', {
    type: 'text',
    className: 'field-input',
    placeholder: 'اسم المجموعة الجديدة…',
  });
  const selected = new Set();

  const peerList = el('div', { className: 'directory-list' });
  if (peers.length === 0) {
    peerList.appendChild(
      el('div', {
        className: 'empty-state',
        text: 'قائمة جهات اتصالك الخاصة فارغة حالياً. أضف أصدقاءك بالأعلى باستخدام @المعرّف أو رمز الدعوة.',
      })
    );
  } else {
    for (const peer of peers) {
      const av = el('div', { className: 'avatar avatar-sm' });
      renderAvatar(av, peer.displayName, peer.photoUrl);
      const checkbox = el('input', { type: 'checkbox' });
      checkbox.addEventListener('change', () => {
        if (checkbox.checked) selected.add(peer.userId);
        else selected.delete(peer.userId);
      });
      const startDmBtn = el('button', {
        type: 'button',
        className: 'btn-primary btn-sm',
        text: 'محادثة',
        onClick: async () => {
          try {
            const chatId = await createDirectChat(state.me, peer);
            closeModal();
            selectChat(chatId);
          } catch (err) {
            console.error('Create DM error:', err);
            showToast('تعذّر إنشاء المحادثة.');
          }
        },
      });
      const removeBtn = el('button', {
        type: 'button',
        className: 'btn-outline btn-sm',
        title: 'حذف من جهات الاتصال',
        text: '🗑️',
        onClick: async () => {
          if (!confirm(`هل تريد حذف ${peer.displayName || 'هذا المستخدم'} من جهات اتصالك الخاصة؟`)) {
            return;
          }
          try {
            await removeContact(state.me.userId, peer.userId);
            state.directory = state.directory.filter((d) => d.userId !== peer.userId);
            state.directoryMap.delete(peer.userId);
            showToast('تمت الإزالة من جهات اتصالك الخاصة.');
            openNewChatModal();
          } catch (err) {
            console.error('Remove contact error:', err);
            showToast('تعذّر حذف جهة الاتصال.');
          }
        },
      });
      peerList.appendChild(
        el('div', { className: 'dir-row' }, [
          checkbox,
          av,
          el('div', { className: 'dir-row-info' }, [
            el('div', { className: 'dir-name', text: peer.displayName || 'مستخدم' }),
            el('div', { className: 'dir-handle', text: peer.handle || '' }),
          ]),
          startDmBtn,
          removeBtn,
        ])
      );
    }
  }

  const createGrpBtn = el('button', {
    type: 'button',
    className: 'btn-outline',
    text: 'إنشاء مجموعة بالمحددين',
    onClick: async () => {
      const title = groupTitleInput.value.trim();
      if (!title || selected.size === 0) {
        showToast('أدخل اسم المجموعة واختر عضواً واحداً على الأقل.');
        return;
      }
      try {
        const chatId = await createGroupChat(state.me, title, Array.from(selected));
        closeModal();
        selectChat(chatId);
      } catch (err) {
        console.error('Create group error:', err);
        showToast('تعذّر إنشاء المجموعة.');
      }
    },
  });

  openModal(
    'محادثة أو مجموعة جديدة',
    el('div', { className: 'modal-form' }, [
      el('label', { className: 'field-label', text: 'إضافة جهة اتصال خاصة' }),
      addRow,
      addHint,
      el('hr', { className: 'modal-hr' }),
      el('label', { className: 'field-label', text: 'جهات اتصالي الخاصة' }),
      peerList,
      el('hr', { className: 'modal-hr' }),
      groupTitleInput,
      createGrpBtn,
    ])
  );
}

const QUICK_BIO_PRESETS = [
  'متاح على وصل',
  'مشغول حالياً',
  'في العمل',
  'لا أستقبل مكالمات الآن',
];

function normalizeHandlePreview(raw) {
  return String(raw || '')
    .trim()
    .replace(/^@+/, '')
    .toLowerCase()
    .replace(/[^a-z0-9_-]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 40);
}

async function compressAvatarFile(file) {
  const dataUrl = await new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result);
    reader.onerror = () => reject(new Error('تعذّر قراءة الصورة.'));
    reader.readAsDataURL(file);
  });

  const img = await new Promise((resolve, reject) => {
    const image = new Image();
    image.onload = () => resolve(image);
    image.onerror = () => reject(new Error('تنسيق الصورة غير مدعوم.'));
    image.src = dataUrl;
  });

  const renderSquare = (size, quality) => {
    const canvas = document.createElement('canvas');
    canvas.width = size;
    canvas.height = size;
    const ctx = canvas.getContext('2d');
    const iw = img.naturalWidth || 1;
    const ih = img.naturalHeight || 1;
    const side = Math.min(iw, ih);
    const sx = Math.floor((iw - side) / 2);
    const sy = Math.floor((ih - side) / 2);
    ctx.drawImage(img, sx, sy, side, side, 0, 0, size, size);
    return canvas.toDataURL('image/jpeg', quality);
  };

  let out = renderSquare(256, 0.78);
  if (out.length > 52_000) out = renderSquare(200, 0.62);
  if (out.length > Math.min(58_000, MAX_PHOTO_URL_LEN)) {
    throw new Error('حجم الصورة كبير جداً، جرّب صورة أخرى.');
  }
  return out;
}

// ---- Settings Modal ----
function openSettingsModal() {
  const initialPhoto = typeof state.me?.photoUrl === 'string' ? state.me.photoUrl : '';
  const googlePhoto = getCurrentGooglePhotoUrl();
  let draftPhoto = initialPhoto;

  const avatarPreview = el('div', {
    className: 'avatar avatar-xl',
    style: 'width:84px; height:84px; font-size:30px; cursor:pointer;',
    title: 'اضغط لتغيير الصورة الشخصية',
  });
  renderAvatar(avatarPreview, state.me?.displayName || 'مستخدم وصل', draftPhoto);

  const fileInput = el('input', {
    type: 'file',
    accept: 'image/*',
    className: 'hidden',
  });

  const removePhotoBtn = el('button', {
    type: 'button',
    className: 'btn-outline btn-sm',
    text: 'إزالة',
  });

  const restoreGoogleBtn = el('button', {
    type: 'button',
    className: 'btn-outline btn-sm',
    text: 'صورة Google',
  });

  const syncAvatarActions = () => {
    renderAvatar(avatarPreview, nameInput.value.trim() || state.me?.displayName || 'و', draftPhoto);
    removePhotoBtn.classList.toggle('hidden', !draftPhoto);
    restoreGoogleBtn.classList.toggle('hidden', !googlePhoto || draftPhoto === googlePhoto);
  };

  avatarPreview.addEventListener('click', () => fileInput.click());

  const pickPhotoBtn = el('button', {
    type: 'button',
    className: 'btn-outline btn-sm',
    text: 'تغيير الصورة',
    onClick: () => fileInput.click(),
  });

  removePhotoBtn.addEventListener('click', () => {
    draftPhoto = '';
    syncAvatarActions();
  });

  restoreGoogleBtn.addEventListener('click', () => {
    if (!googlePhoto) return;
    draftPhoto = googlePhoto;
    syncAvatarActions();
  });

  fileInput.addEventListener('change', async () => {
    const file = fileInput.files?.[0];
    fileInput.value = '';
    if (!file) return;
    pickPhotoBtn.disabled = true;
    pickPhotoBtn.textContent = 'جارٍ التجهيز…';
    try {
      draftPhoto = await compressAvatarFile(file);
      syncAvatarActions();
    } catch (err) {
      showToast(err?.message || 'تعذّر تجهيز الصورة الشخصية.');
    } finally {
      pickPhotoBtn.disabled = false;
      pickPhotoBtn.textContent = 'تغيير الصورة';
    }
  });

  const nameCounter = el('span', { className: 'media-sub', text: '' });
  const nameInput = el('input', {
    type: 'text',
    className: 'field-input',
    value: state.me?.displayName || '',
    maxlength: '60',
    placeholder: 'اسمك الظاهر',
  });

  const handleHint = el('div', { className: 'media-sub', text: '' });
  const handleInput = el('input', {
    type: 'text',
    className: 'field-input',
    dir: 'ltr',
    value: String(state.me?.handle || '').replace(/^@+/, ''),
    maxlength: '40',
    placeholder: 'wasl_user',
  });

  const bioCounter = el('span', { className: 'media-sub', text: '' });
  const bioInput = el('textarea', {
    className: 'field-input',
    rows: '2',
    maxlength: '180',
    placeholder: 'النبذة التعريفية',
    style: 'resize:vertical;',
  });
  bioInput.value = state.me?.bio || '';

  const refreshCounters = () => {
    nameCounter.textContent = `${nameInput.value.length}/60`;
    bioCounter.textContent = `${bioInput.value.length}/180`;
    const norm = normalizeHandlePreview(handleInput.value);
    handleHint.textContent =
      norm.length >= 2
        ? `سيُحفظ كـ @${norm} (أحرف إنجليزية وأرقام و _ و -)`
        : 'يجب إدخال حرفين إنجليزيين أو أرقام على الأقل.';
    renderAvatar(avatarPreview, nameInput.value.trim() || state.me?.displayName || 'و', draftPhoto);
  };
  nameInput.addEventListener('input', refreshCounters);
  handleInput.addEventListener('input', refreshCounters);
  bioInput.addEventListener('input', refreshCounters);
  syncAvatarActions();
  refreshCounters();

  const bioPresetsRow = el(
    'div',
    { className: 'wp-row', style: 'flex-wrap:wrap;' },
    QUICK_BIO_PRESETS.map((preset) =>
      el('button', {
        type: 'button',
        className: 'chip',
        text: preset,
        onClick: () => {
          bioInput.value = preset;
          refreshCounters();
        },
      })
    )
  );

  const avatarSection = el(
    'div',
    { style: 'display:flex; flex-direction:column; align-items:center; gap:10px; padding:4px 0 8px;' },
    [
      avatarPreview,
      fileInput,
      el('div', { style: 'display:flex; flex-wrap:wrap; justify-content:center; gap:8px;' }, [
        pickPhotoBtn,
        removePhotoBtn,
        restoreGoogleBtn,
      ]),
    ]
  );

  const initialPhone = typeof state.me?.phoneNumber === 'string' ? state.me.phoneNumber : '';
  const initialCountry = detectPhoneCountryCode(initialPhone, '966');
  const phoneCountrySelect = el(
    'select',
    {
      className: 'field-input',
      style: 'width:auto; min-width:130px;',
    },
    PHONE_COUNTRIES.map((c) => {
      const opt = el('option', { value: c.code, text: c.label });
      if (c.code === initialCountry) opt.selected = true;
      return opt;
    })
  );
  const phoneInput = el('input', {
    type: 'tel',
    className: 'field-input',
    dir: 'ltr',
    style: 'flex:1;',
    value: initialPhone ? stripPhoneCountryCode(initialPhone, initialCountry) : '',
    maxlength: '20',
    placeholder: '5xxxxxxxx',
  });
  const phoneHint = el('div', {
    className: 'media-sub',
    text: 'يُشفّر الرقم (SHA-256) للمطابقة فقط ولا يظهر للغرباء.',
  });
  const refreshPhoneHint = () => {
    const raw = phoneInput.value.trim();
    if (!raw) {
      phoneHint.textContent = 'اختياري: أضف رقمك ليجدك أصدقاؤك بالرقم (يُشفّر بـ SHA-256 ولا يظهر للغرباء).';
    } else {
      const e164 = formatPhoneE164(raw, phoneCountrySelect.value);
      phoneHint.textContent = e164
        ? `سيُربط الرقم ${e164} بشكل مشفّر.`
        : 'تأكد من إدخال رقم جوال صحيح.';
    }
  };
  phoneInput.addEventListener('input', refreshPhoneHint);
  phoneCountrySelect.addEventListener('change', refreshPhoneHint);
  refreshPhoneHint();

  const phoneRow = el('div', { style: 'display:flex; gap:8px; align-items:center;' }, [
    phoneCountrySelect,
    phoneInput,
  ]);

  const saveBtn = el('button', {
    type: 'button',
    className: 'btn-primary',
    text: 'حفظ الملف الشخصي',
    onClick: async () => {
      const displayName = nameInput.value.trim();
      if (!displayName) {
        showToast('يرجى إدخال اسم ظاهر.');
        return;
      }
      const normHandle = normalizeHandlePreview(handleInput.value);
      if (normHandle.length < 2) {
        showToast('المعرّف يجب أن يتكوّن من حرفين إنجليزيين أو أرقام على الأقل.');
        return;
      }
      const rawPhone = phoneInput.value.trim();
      const nextPhoneE164 = rawPhone ? formatPhoneE164(rawPhone, phoneCountrySelect.value) : '';
      if (rawPhone && !nextPhoneE164) {
        showToast('رقم الجوال غير صالح. تأكد من الرقم ورمز الدولة.');
        return;
      }
      saveBtn.disabled = true;
      saveBtn.textContent = 'جارٍ الحفظ…';
      try {
        const updates = {
          displayName,
          bio: bioInput.value.trim(),
          handle: normHandle,
        };
        if (draftPhoto !== initialPhoto) {
          updates.photoUrl = draftPhoto;
        }
        if (nextPhoneE164 !== initialPhone) {
          updates.phoneNumber = nextPhoneE164;
          updates.defaultCountryCode = phoneCountrySelect.value;
        }
        await updateProfile(state.me.userId, updates);
        showToast('تم حفظ ملفك الشخصي بنجاح.');
        closeModal();
      } catch (err) {
        showToast(err?.message || 'تعذّر حفظ التعديلات.');
      } finally {
        saveBtn.disabled = false;
        saveBtn.textContent = 'حفظ الملف الشخصي';
      }
    },
  });

  const soundToggleBtn = el('button', {
    type: 'button',
    className: state.soundEnabled ? 'btn-primary' : 'btn-outline',
    text: state.soundEnabled ? '🔔 نغمة الإشعارات: مفعّلة' : '🔕 نغمة الإشعارات: مكتومة',
    onClick: () => {
      state.soundEnabled = !state.soundEnabled;
      localStorage.setItem(LS_KEYS.sound, String(state.soundEnabled));
      soundToggleBtn.className = state.soundEnabled ? 'btn-primary' : 'btn-outline';
      soundToggleBtn.textContent = state.soundEnabled
        ? '🔔 نغمة الإشعارات: مفعّلة'
        : '🔕 نغمة الإشعارات: مكتومة';
      if (state.soundEnabled) playNotificationChime();
    },
  });

  const testToneBtn = el('button', {
    type: 'button',
    className: 'btn-outline',
    text: 'تشغيل نغمة تجريبية',
    onClick: () => {
      requestDesktopNotificationPermission();
      const prev = state.soundEnabled;
      state.soundEnabled = true;
      playNotificationChime();
      state.soundEnabled = prev;
    },
  });

  const wpRow = el(
    'div',
    { className: 'wp-row' },
    [
      { id: 'arabesque', label: 'أرابيسك' },
      { id: 'emerald', label: 'زمردي' },
      { id: 'minimal', label: 'بسيط' },
    ].map((wp) =>
      el('button', {
        type: 'button',
        className: state.wallpaper === wp.id ? 'chip active' : 'chip',
        text: wp.label,
        onClick: () => {
          state.wallpaper = wp.id;
          localStorage.setItem(LS_KEYS.wallpaper, wp.id);
          applyAppearance();
          openSettingsModal();
        },
      })
    )
  );

  const logoutBtn = el('button', {
    type: 'button',
    className: 'btn-danger',
    text: 'تسجيل الخروج من وصل للويب',
    onClick: async () => {
      closeModal();
      await signOutUser();
    },
  });

  const copyText = async (value, label) => {
    try {
      await navigator.clipboard.writeText(value);
      showToast(`تم نسخ ${label}.`);
    } catch {
      showToast(`تعذّر النسخ التلقائي. القيمة: ${value}`);
    }
  };

  const myHandle = state.me?.handle || '';
  const myUid = state.me?.userId || '';

  const shareSection = el('div', { style: 'display:flex; flex-direction:column; gap:8px;' }, [
    el('label', { className: 'field-label', text: 'إضافتك عبر جهات الاتصال الخاصة' }),
    el('div', {
      className: 'media-sub',
      text: 'لا يظهر حسابك في قائمة عامة. شارك معرّفك أو رمز دعوتك فقط مع من تريد مراسلته.',
    }),
    myHandle
      ? el('div', { style: 'display:flex; gap:8px; align-items:center;' }, [
          el('input', {
            type: 'text',
            className: 'field-input',
            value: myHandle,
            readonly: 'readonly',
            dir: 'ltr',
            style: 'flex:1;',
          }),
          el('button', {
            type: 'button',
            className: 'btn-outline btn-sm',
            text: 'نسخ المعرّف',
            onClick: () => copyText(myHandle, 'المعرّف'),
          }),
        ])
      : null,
    myUid
      ? el('div', { style: 'display:flex; gap:8px; align-items:center;' }, [
          el('input', {
            type: 'text',
            className: 'field-input',
            value: myUid,
            readonly: 'readonly',
            dir: 'ltr',
            style: 'flex:1;',
          }),
          el('button', {
            type: 'button',
            className: 'btn-outline btn-sm',
            text: 'نسخ رمز الدعوة',
            onClick: () => copyText(myUid, 'رمز الدعوة'),
          }),
        ])
      : null,
  ]);

  openModal(
    'الإعدادات والملف الشخصي',
    el('div', { className: 'modal-form' }, [
      avatarSection,
      el('div', { style: 'display:flex; justify-content:space-between; align-items:center;' }, [
        el('label', { className: 'field-label', text: 'الاسم الظاهر' }),
        nameCounter,
      ]),
      nameInput,
      el('label', { className: 'field-label', text: 'المعرّف الخاص (@handle)' }),
      handleInput,
      handleHint,
      el('div', { style: 'display:flex; justify-content:space-between; align-items:center;' }, [
        el('label', { className: 'field-label', text: 'النبذة' }),
        bioCounter,
      ]),
      bioInput,
      bioPresetsRow,
      el('label', { className: 'field-label', text: 'رقم الجوال للمطابقة (خاص واختياري)' }),
      phoneRow,
      phoneHint,
      saveBtn,
      el('hr', { className: 'modal-hr' }),
      shareSection,
      el('hr', { className: 'modal-hr' }),
      el('label', { className: 'field-label', text: 'خلفية المحادثة' }),
      wpRow,
      soundToggleBtn,
      testToneBtn,
      el('hr', { className: 'modal-hr' }),
      logoutBtn,
    ])
  );
}

// ---- Statuses ----
function renderStatusPalette() {
  const wrap = $('status-palette');
  clearEl(wrap);
  STATUS_PALETTES.forEach((grad, idx) => {
    const dot = el('button', {
      type: 'button',
      className: `palette-dot ${state.statusPalette === idx ? 'active' : ''}`,
      title: `لون ${idx + 1}`,
      onClick: () => {
        state.statusPalette = idx;
        renderStatusPalette();
      },
    });
    dot.style.background = grad;
    wrap.appendChild(dot);
  });
}

function renderStatusesList() {
  const listEl = $('statuses-list');
  clearEl(listEl);
  if (state.statuses.length === 0) {
    listEl.appendChild(el('div', { className: 'empty-state', text: 'لا توجد حالات بعد.' }));
    return;
  }
  for (const st of state.statuses) {
    const likes = Array.isArray(st.likedBy) ? st.likedBy : [];
    const liked = likes.includes(state.me?.userId);
    const card = el('div', { className: 'status-card' });
    card.style.background = STATUS_PALETTES[st.paletteIndex % STATUS_PALETTES.length];
    card.appendChild(
      el('div', { className: 'status-card-header' }, [
        el('span', { className: 'status-author', text: st.authorName || 'عضو' }),
        el('span', { className: 'status-time', text: formatDateLabel(st.createdAtMs) }),
      ])
    );
    card.appendChild(el('p', { className: 'status-caption', text: st.caption || '' }));

    const footer = el('div', { className: 'status-actions' }, [
      el('button', {
        type: 'button',
        className: 'status-like-btn',
        text: `${liked ? '❤️' : '🤍'} ${likes.length}`,
        onClick: () =>
          toggleStatusLike(st, state.me.userId).catch(() => showToast('تعذّر تحديث الإعجاب.')),
      }),
    ]);
    if (st.authorId === state.me?.userId) {
      footer.appendChild(
        el('button', {
          type: 'button',
          className: 'status-like-btn',
          text: '🗑️ حذف',
          onClick: () => deleteStatus(st.id).catch(() => showToast('تعذّر حذف الحالة.')),
        })
      );
    }
    card.appendChild(footer);
    listEl.appendChild(card);
  }
}

// ---- Auth & Listeners ----
function stopPresenceTimers() {
  if (state.heartbeatTimer) {
    clearInterval(state.heartbeatTimer);
    state.heartbeatTimer = null;
  }
  if (state.presenceTickTimer) {
    clearInterval(state.presenceTickTimer);
    state.presenceTickTimer = null;
  }
}

function startPresenceTimers(uid) {
  stopPresenceTimers();
  if (!uid) return;
  if (document.visibilityState === 'visible') {
    setPresence(uid, true);
  }
  state.heartbeatTimer = setInterval(() => {
    if (state.me && document.visibilityState === 'visible') {
      setPresence(state.me.userId, true);
    }
  }, HEARTBEAT_INTERVAL_MS);
  state.presenceTickTimer = setInterval(() => {
    if (state.me) {
      updateActiveChatHeader();
      renderChatsList();
    }
  }, 20_000);
}

function cleanupSession() {
  stopPresenceTimers();
  state.unsubs.forEach((fn) => fn?.());
  state.unsubs = [];
  state.peerUnsubs.forEach((fn) => fn?.());
  state.peerUnsubs.clear();
  state.unsubMessages?.();
  state.unsubMessages = null;
  callController?.stopListening();
  state.chatsSeeded = false;
  state.lastSeenChatUpdated.clear();
  state.activeChatId = null;
  state.directory = [];
  state.directoryMap = new Map();
  state.chatPeersMap = new Map();
  state.requestedPeerUids = new Set();
  state.chats = [];
  state.activeMessages = [];
  state.statuses = [];
  state.me = null;
}

async function startUserSession(user) {
  cleanupSession();
  $('auth-view').classList.add('hidden');
  $('app-view').classList.remove('hidden');

  try {
    await ensureUserInitialized(user);
  } catch (err) {
    console.error('Init user error:', err);
    showToast('حدث خطأ أثناء مزامنة حسابك.');
  }

  state.me = {
    userId: user.uid,
    displayName: user.displayName || 'مستخدم وصل',
    photoUrl: user.photoURL || '',
    bio: '',
    defaultDisappearHours: 0,
  };
  $('me-name').textContent = state.me.displayName;
  renderAvatar($('me-avatar'), state.me.displayName, state.me.photoUrl);

  startPresenceTimers(user.uid);
  callController.startListening(state.me);

  state.unsubs.push(
    observeProfile(user.uid, (prof) => {
      state.me = { ...state.me, ...prof };
      $('me-name').textContent = state.me.displayName || 'مستخدم وصل';
      renderAvatar($('me-avatar'), state.me.displayName, state.me.photoUrl);
      callController.updateMe(state.me);
    })
  );

  state.unsubs.push(
    observeContacts(
      user.uid,
      (contacts) => {
        state.directory = contacts;
        state.directoryMap = new Map(contacts.map((d) => [d.userId, d]));
        renderChatsList();
        updateActiveChatHeader();
      },
      (err) => {
        console.error('Contacts listener error:', err);
      }
    )
  );

  state.unsubs.push(
    observeChatPrefs(user.uid, (prefs) => {
      state.chatPrefs = prefs;
      renderChatsList();
      updateActiveChatHeader();
    })
  );

  state.unsubs.push(
    observeChats(
      user.uid,
      (chats) => {
        if (!state.chatsSeeded) {
          chats.forEach((c) => state.lastSeenChatUpdated.set(c.id, c.updatedAtMs || 0));
          state.chatsSeeded = true;
        } else {
          for (const c of chats) {
            const prev = state.lastSeenChatUpdated.get(c.id) || 0;
            if ((c.updatedAtMs || 0) > prev) {
              state.lastSeenChatUpdated.set(c.id, c.updatedAtMs || 0);
              maybeNotifyNewMessage(c);
            }
          }
        }
        state.chats = chats;
        renderChatsList();
        updateActiveChatHeader();
      },
      (err) => {
        console.error('Chats listener error:', err);
        showToast('تعذّر تحميل المحادثات. تحقق من اتصال الإنترنت.');
      }
    )
  );

  state.unsubs.push(
    observeStatuses((items) => {
      state.statuses = items;
      renderStatusesList();
    })
  );
}

// ---- Wire Events ----
function bindEvents() {
  $('google-signin-btn').addEventListener('click', async () => {
    const errEl = $('auth-error');
    errEl.classList.add('hidden');
    const btn = $('google-signin-btn');
    btn.disabled = true;
    try {
      await signInGoogle();
      requestDesktopNotificationPermission();
    } catch (err) {
      console.error('Sign in failed:', err);
      const code = err?.code || '';
      if (code === 'auth/unauthorized-domain') {
        errEl.textContent =
          'النطاق غير مصرح به في Firebase Console. أضف ahmedsaber5505.github.io في Authorized domains.';
      } else if (code === 'auth/popup-closed-by-user') {
        errEl.textContent = 'تم إغلاق نافذة تسجيل الدخول قبل الإتمام.';
      } else {
        errEl.textContent = 'تعذّر تسجيل الدخول بحساب Google. حاول مرة أخرى.';
      }
      errEl.classList.remove('hidden');
    } finally {
      btn.disabled = false;
    }
  });

  $('btn-tab-chats').addEventListener('click', () => {
    $('btn-tab-chats').classList.add('active');
    $('btn-tab-statuses').classList.remove('active');
    $('sidebar-chats-panel').classList.remove('hidden');
    $('sidebar-statuses-panel').classList.add('hidden');
  });

  $('btn-tab-statuses').addEventListener('click', () => {
    $('btn-tab-statuses').classList.add('active');
    $('btn-tab-chats').classList.remove('active');
    $('sidebar-statuses-panel').classList.remove('hidden');
    $('sidebar-chats-panel').classList.add('hidden');
  });

  $('btn-new-chat').addEventListener('click', openNewChatModal);
  $('btn-settings').addEventListener('click', openSettingsModal);
  $('open-settings-trigger').addEventListener('click', openSettingsModal);

  $('btn-theme-toggle').addEventListener('click', () => {
    state.theme = state.theme === 'dark' ? 'light' : 'dark';
    localStorage.setItem(LS_KEYS.theme, state.theme);
    applyAppearance();
  });

  $('search-input').addEventListener('input', (e) => {
    state.searchQuery = e.target.value;
    renderChatsList();
  });

  $('filter-chips').addEventListener('click', (e) => {
    const chip = e.target.closest('[data-filter]');
    if (!chip) return;
    state.filter = chip.dataset.filter;
    document.querySelectorAll('#filter-chips .chip').forEach((c) => c.classList.remove('active'));
    chip.classList.add('active');
    renderChatsList();
  });

  $('btn-post-status').addEventListener('click', async () => {
    const text = $('status-input').value.trim();
    if (!text) return;
    try {
      await postStatus(state.me, text, state.statusPalette);
      $('status-input').value = '';
      showToast('تم نشر حالتك بنجاح.');
    } catch {
      showToast('تعذّر نشر الحالة.');
    }
  });

  $('btn-back-mobile').addEventListener('click', () => {
    $('app-view').classList.remove('mobile-chat-open');
  });

  $('btn-call-peer').addEventListener('click', () => {
    const chat = getActiveChat();
    const display = resolveChatDisplay(chat);
    if (!display.peerUid) return;
    callController.startOutgoingCall(
      display.peer || {
        userId: display.peerUid,
        displayName: display.title,
        photoUrl: display.photoUrl,
      }
    );
  });

  $('btn-pin-toggle').addEventListener('click', () => {
    const chat = getActiveChat();
    if (!chat) return;
    toggleChatPref(state.me.userId, chat.id, 'pinned', state.chatPrefs[chat.id]).catch(() =>
      showToast('تعذّر تحديث التثبيت.')
    );
  });

  $('btn-mute-toggle').addEventListener('click', () => {
    const chat = getActiveChat();
    if (!chat) return;
    toggleChatPref(state.me.userId, chat.id, 'muted', state.chatPrefs[chat.id]).catch(() =>
      showToast('تعذّر تحديث الكتم.')
    );
  });

  $('btn-disappear-menu').addEventListener('click', openDisappearModal);

  $('btn-cancel-reply').addEventListener('click', () => {
    state.replyTo = null;
    state.editingMsg = null;
    updateReplyEditBar();
  });

  $('message-input').addEventListener('input', syncComposerSendButton);
  $('message-input').addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      handleSendText();
    }
  });
  $('btn-send-message').addEventListener('click', handleSendText);
  $('btn-record-voice').addEventListener('click', startVoiceRecording);
  $('btn-cancel-record').addEventListener('click', () => {
    state.recordCancelled = true;
    state.mediaRecorder?.stop();
  });
  $('btn-stop-send-record').addEventListener('click', () => {
    state.recordCancelled = false;
    state.mediaRecorder?.stop();
  });

  $('btn-attach').addEventListener('click', (e) => {
    e.stopPropagation();
    $('attach-menu').classList.toggle('hidden');
  });
  document.addEventListener('click', () => $('attach-menu').classList.add('hidden'));
  $('attach-menu').addEventListener('click', (e) => {
    const btn = e.target.closest('[data-attach]');
    if (!btn) return;
    $('attach-menu').classList.add('hidden');
    const action = btn.dataset.attach;
    if (action === 'image') $('image-file-input').click();
    else if (action === 'video') $('video-file-input').click();
    else if (action === 'pdf') $('pdf-file-input').click();
    else if (action === 'location') openLocationModal();
    else if (action === 'poll') openPollModal();
    else if (action === 'checklist') openChecklistModal();
    else if (action === 'event') openEventModal();
  });
  $('image-file-input').addEventListener('change', handleImagePicked);
  $('video-file-input').addEventListener('change', handleVideoPicked);
  $('pdf-file-input').addEventListener('change', handlePdfPicked);
  $('lightbox-close').addEventListener('click', closeMediaLightbox);
  $('media-lightbox').addEventListener('click', (e) => {
    if (e.target === $('media-lightbox')) closeMediaLightbox();
  });

  $('modal-close').addEventListener('click', closeModal);
  $('modal-backdrop').addEventListener('click', (e) => {
    if (e.target === $('modal-backdrop')) closeModal();
  });

  $('btn-accept-call').addEventListener('click', () => callController.acceptIncomingCall());
  $('btn-decline-call').addEventListener('click', () => callController.declineIncomingCall());
  $('btn-toggle-mute').addEventListener('click', () => callController.toggleMute());
  $('btn-end-call').addEventListener('click', () => callController.endCall('ENDED'));

  document.addEventListener('visibilitychange', () => {
    if (!state.me) return;
    setPresence(state.me.userId, document.visibilityState === 'visible');
  });
  window.addEventListener('pagehide', () => {
    if (state.me) setPresence(state.me.userId, false);
  });
  window.addEventListener('beforeunload', () => {
    if (state.me) setPresence(state.me.userId, false);
  });
}

// ---- Boot ----
function boot() {
  applyAppearance();
  renderStatusPalette();
  bindEvents();

  callController = new WebRtcCallController({
    audioElement: $('remote-audio'),
    onToast: showToast,
    onIncomingCall: (call) => {
      if (call) {
        $('incoming-caller-name').textContent = call.callerName || 'مستخدم وصل';
        renderAvatar($('incoming-caller-avatar'), call.callerName, call.callerPhotoUrl);
        $('incoming-call-overlay').classList.remove('hidden');
      } else {
        $('incoming-call-overlay').classList.add('hidden');
      }
    },
    onActiveCallChange: (call) => {
      if (call) {
        $('active-call-peer-name').textContent = call.peerName || 'مستخدم وصل';
        renderAvatar($('active-call-avatar'), call.peerName, call.peerPhotoUrl);
        $('active-call-status').textContent = call.statusText || 'جارٍ الاتصال…';
        $('btn-toggle-mute').textContent = call.muted ? '🔇' : '🎤';
        $('btn-toggle-mute').classList.toggle('active', !!call.muted);
        $('active-call-overlay').classList.remove('hidden');
      } else {
        $('active-call-overlay').classList.add('hidden');
      }
    },
  });

  const fb = initFirebase();
  if (!fb.ready) {
    $('google-signin-btn').disabled = true;
    const errEl = $('auth-error');
    errEl.textContent =
      'ملف إعدادات Firebase للويب (config.js) غير موجود بعد. يتم توليده تلقائياً عند النشر عبر GitHub Actions.';
    errEl.classList.remove('hidden');
    return;
  }

  watchAuthState((user) => {
    if (user) {
      startUserSession(user);
    } else {
      cleanupSession();
      $('app-view').classList.add('hidden');
      $('auth-view').classList.remove('hidden');
    }
  });
}

boot();
