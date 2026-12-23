import { initializeApp } from 'https://www.gstatic.com/firebasejs/11.6.1/firebase-app.js';
import {
  getAuth,
  GoogleAuthProvider,
  onAuthStateChanged,
  signInWithPopup,
  signInWithRedirect,
  getRedirectResult,
  signOut,
} from 'https://www.gstatic.com/firebasejs/11.6.1/firebase-auth.js';
import {
  getFirestore,
  collection,
  doc,
  getDoc,
  getDocs,
  setDoc,
  updateDoc,
  deleteDoc,
  query,
  where,
  onSnapshot,
  serverTimestamp,
} from 'https://www.gstatic.com/firebasejs/11.6.1/firebase-firestore.js';

export const CHUNK_RAW_BYTES = 500_000;
export const MAX_FILE_BYTES = 3_500_000;
export const MAX_VIDEO_BYTES = 8_000_000;
export const MAX_PHOTO_URL_LEN = 60_000;
export const DEFAULT_DATABASE_ID = 'ai-studio-android-wasl-e2e1f94c-7251-4df7-973c-a98560c5bc86';

let app = null;
let auth = null;
let db = null;

export function getFirebaseConfig() {
  const cfg = window.__WASL_CONFIG__;
  if (!cfg || !cfg.apiKey || !cfg.projectId) {
    return null;
  }
  return {
    apiKey: cfg.apiKey,
    authDomain: cfg.authDomain || `${cfg.projectId}.firebaseapp.com`,
    projectId: cfg.projectId,
    storageBucket: cfg.storageBucket || `${cfg.projectId}.firebasestorage.app`,
    messagingSenderId: cfg.messagingSenderId || '',
    appId: cfg.appId || '',
    databaseId: cfg.databaseId || DEFAULT_DATABASE_ID,
  };
}

export function initFirebase() {
  const cfg = getFirebaseConfig();
  if (!cfg) {
    return { ready: false, error: 'MISSING_CONFIG' };
  }
  if (!app) {
    const appCfg = {
      apiKey: cfg.apiKey,
      authDomain: cfg.authDomain,
      projectId: cfg.projectId,
      storageBucket: cfg.storageBucket,
      messagingSenderId: cfg.messagingSenderId,
    };
    if (cfg.appId) {
      appCfg.appId = cfg.appId;
    }
    app = initializeApp(appCfg);
    auth = getAuth(app);
    auth.languageCode = 'ar';
    db = getFirestore(app, cfg.databaseId);
  }
  return { ready: true, app, auth, db };
}

export function getCurrentUser() {
  return auth ? auth.currentUser : null;
}

export function watchAuthState(callback) {
  if (!auth) return () => {};
  getRedirectResult(auth).catch((err) => {
    console.warn('Redirect sign-in notice:', err?.code || err?.message);
  });
  return onAuthStateChanged(auth, callback);
}

export async function signInGoogle() {
  if (!auth) throw new Error('Firebase غير مهيأ بعد.');
  const provider = new GoogleAuthProvider();
  provider.setCustomParameters({ prompt: 'select_account' });
  try {
    return await signInWithPopup(auth, provider);
  } catch (err) {
    const code = err?.code || '';
    if (
      code === 'auth/popup-blocked' ||
      code === 'auth/operation-not-supported-in-this-environment'
    ) {
      await signInWithRedirect(auth, provider);
      return null;
    }
    throw err;
  }
}

export function getCurrentGooglePhotoUrl() {
  return auth?.currentUser?.photoURL || '';
}

export async function signOutUser() {
  if (!auth) return;
  const user = auth.currentUser;
  if (user && db) {
    try {
      await Promise.allSettled([
        updateDoc(doc(db, 'users', user.uid), {
          online: false,
          updatedAt: serverTimestamp(),
        }),
        updateDoc(doc(db, 'directory', user.uid), {
          online: false,
          updatedAt: serverTimestamp(),
        }),
      ]);
    } catch {
      // Ignore offline errors during sign-out
    }
  }
  await signOut(auth);
}

function makeId(prefix = 'id') {
  const rand =
    typeof crypto !== 'undefined' && crypto.randomUUID
      ? crypto.randomUUID().replace(/-/g, '').slice(0, 16)
      : Math.random().toString(36).slice(2, 14) + Date.now().toString(36);
  return `${prefix}_${rand}`.replace(/[^a-zA-Z0-9_-]/g, '_').slice(0, 64);
}

function clampStr(str, maxLen, fallback = '') {
  const s = typeof str === 'string' ? str.trim() : '';
  return (s || fallback).slice(0, maxLen);
}

function safeTimestampMillis(ts) {
  if (!ts) return 0;
  if (typeof ts.toMillis === 'function') return ts.toMillis();
  if (typeof ts.seconds === 'number') return ts.seconds * 1000;
  if (typeof ts === 'number') return ts;
  return 0;
}

function deriveHandle(user) {
  const emailLocal = (user.email || '').split('@')[0] || '';
  const cleaned = emailLocal.replace(/[^a-zA-Z0-9_.]/g, '').toLowerCase();
  const base = cleaned.length >= 2 ? cleaned : `wasl_${user.uid.slice(0, 6).toLowerCase()}`;
  return `@${base}`.slice(0, 38);
}

export const PHONE_COUNTRIES = [
  { code: '966', label: 'السعودية +966' },
  { code: '20', label: 'مصر +20' },
  { code: '971', label: 'الإمارات +971' },
  { code: '965', label: 'الكويت +965' },
  { code: '974', label: 'قطر +974' },
  { code: '973', label: 'البحرين +973' },
  { code: '968', label: 'عُمان +968' },
  { code: '962', label: 'الأردن +962' },
  { code: '964', label: 'العراق +964' },
  { code: '963', label: 'سوريا +963' },
  { code: '961', label: 'لبنان +961' },
  { code: '970', label: 'فلسطين +970' },
  { code: '967', label: 'اليمن +967' },
  { code: '249', label: 'السودان +249' },
  { code: '212', label: 'المغرب +212' },
  { code: '213', label: 'الجزائر +213' },
  { code: '216', label: 'تونس +216' },
  { code: '218', label: 'ليبيا +218' },
  { code: '90', label: 'تركيا +90' },
  { code: '1', label: 'أمريكا/كندا +1' },
  { code: '44', label: 'بريطانيا +44' },
];

const PHONE_HASH_SALT = 'wasl:phone:v1:';

export function toAsciiDigits(raw) {
  return String(raw || '')
    .replace(/[٠-٩]/g, (d) => String(d.charCodeAt(0) - 0x0660))
    .replace(/[۰-۹]/g, (d) => String(d.charCodeAt(0) - 0x06f0));
}

export function normalizePhoneDigits(raw, defaultCountryCode = '966') {
  const ascii = toAsciiDigits(raw).trim();
  if (!ascii) return '';
  const hasPlus = ascii.startsWith('+');
  const digitsOnly = ascii.replace(/\D+/g, '');
  if (!digitsOnly) return '';
  const cleanedDefault = toAsciiDigits(defaultCountryCode).replace(/\D+/g, '') || '966';

  let fullDigits = digitsOnly;
  if (hasPlus) {
    fullDigits = digitsOnly;
  } else if (digitsOnly.startsWith('00') && digitsOnly.length > 4) {
    fullDigits = digitsOnly.slice(2);
  } else if (digitsOnly.startsWith('0')) {
    fullDigits = cleanedDefault + digitsOnly.replace(/^0+/, '');
  } else if (digitsOnly.startsWith(cleanedDefault) && digitsOnly.length >= cleanedDefault.length + 7) {
    fullDigits = digitsOnly;
  } else if (digitsOnly.length >= 7 && digitsOnly.length <= 10) {
    fullDigits = cleanedDefault + digitsOnly;
  }
  return fullDigits.length >= 8 && fullDigits.length <= 15 ? fullDigits : '';
}

export function formatPhoneE164(raw, defaultCountryCode = '966') {
  const digits = normalizePhoneDigits(raw, defaultCountryCode);
  return digits ? `+${digits}` : '';
}

export function detectPhoneCountryCode(storedE164, fallback = '966') {
  const digits = toAsciiDigits(storedE164).replace(/\D+/g, '');
  if (!digits) return fallback;
  const sorted = [...PHONE_COUNTRIES].map((c) => c.code).sort((a, b) => b.length - a.length);
  return sorted.find((code) => digits.startsWith(code)) || fallback;
}

export function stripPhoneCountryCode(storedE164, countryCode) {
  const digits = toAsciiDigits(storedE164).replace(/\D+/g, '');
  const cleanCode = toAsciiDigits(countryCode).replace(/\D+/g, '');
  return digits.startsWith(cleanCode) && digits.length > cleanCode.length
    ? digits.slice(cleanCode.length)
    : digits;
}

export function looksLikePhoneQuery(raw) {
  const ascii = toAsciiDigits(raw).trim();
  if (!ascii || ascii.startsWith('@')) return false;
  if (/[a-zA-Z\u0600-\u06FF]/.test(ascii)) return false;
  return ascii.replace(/\D+/g, '').length >= 7;
}

export async function hashPhoneKey(normalizedDigits) {
  if (!normalizedDigits) return '';
  const bytes = new TextEncoder().encode(`${PHONE_HASH_SALT}${normalizedDigits}`);
  const digest = await crypto.subtle.digest('SHA-256', bytes);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

export function normalizeHandleKey(raw) {
  return String(raw || '')
    .trim()
    .replace(/^@+/, '')
    .toLowerCase()
    .replace(/[^a-z0-9_-]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 40);
}

async function claimHandleSafely(uid, rawHandle) {
  const key = normalizeHandleKey(rawHandle);
  if (!uid || key.length < 2 || key.length > 40) return;
  const displayHandle = clampStr(rawHandle.startsWith('@') ? rawHandle : `@${rawHandle}`, 40, `@${key}`);
  const ref = doc(db, 'handles', key);
  try {
    const snap = await getDoc(ref);
    if (!snap.exists()) {
      await setDoc(ref, {
        userId: uid,
        handle: displayHandle,
        createdAt: serverTimestamp(),
      });
    }
  } catch {
    // Handle may already be claimed by another subscriber; never block sign-in/profile update.
  }
}

export function buildDirectChatId(uidA, uidB) {
  const sorted = [uidA, uidB].sort();
  return `dm_${sorted[0]}_${sorted[1]}`.replace(/[^a-zA-Z0-9_-]/g, '_').slice(0, 120);
}

export function bytesToBase64(bytes) {
  const chunkSize = 0x8000;
  let binary = '';
  for (let i = 0; i < bytes.length; i += chunkSize) {
    const sub = bytes.subarray(i, i + chunkSize);
    binary += String.fromCharCode.apply(null, sub);
  }
  return btoa(binary);
}

export function base64ToBytes(b64) {
  const binary = atob(b64);
  const len = binary.length;
  const out = new Uint8Array(len);
  for (let i = 0; i < len; i += 1) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}

export async function ensureUserInitialized(user) {
  const uid = user.uid;
  const userRef = doc(db, 'users', uid);
  const dirRef = doc(db, 'directory', uid);
  const displayName = clampStr(user.displayName, 60, 'مستخدم وصل');
  const handle = deriveHandle(user);
  const email = clampStr(user.email, 120, '');
  const photoUrl = clampStr(user.photoURL, MAX_PHOTO_URL_LEN, '');

  const userSnap = await getDoc(userRef);
  if (!userSnap.exists()) {
    await setDoc(userRef, {
      userId: uid,
      displayName,
      handle,
      bio: 'متاح على وصل للويب والموبايل',
      email,
      photoUrl,
      online: true,
      showLastSeen: true,
      showReadReceipts: true,
      defaultDisappearHours: 0,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  } else {
    const existing = userSnap.data();
    const preservedPhoto =
      typeof existing.photoUrl === 'string'
        ? existing.photoUrl.trim().slice(0, MAX_PHOTO_URL_LEN)
        : photoUrl;
    await updateDoc(userRef, {
      displayName: clampStr(existing.displayName, 60, displayName),
      photoUrl: preservedPhoto,
      email: email || clampStr(existing.email, 120, ''),
      online: true,
      updatedAt: serverTimestamp(),
    });
  }

  const dirSnap = await getDoc(dirRef);
  const profileData = (await getDoc(userRef)).data() || {};
  const resolvedPhoto =
    typeof profileData.photoUrl === 'string'
      ? profileData.photoUrl.trim().slice(0, MAX_PHOTO_URL_LEN)
      : photoUrl;
  if (!dirSnap.exists()) {
    await setDoc(dirRef, {
      userId: uid,
      displayName: clampStr(profileData.displayName, 60, displayName),
      handle: clampStr(profileData.handle, 40, handle),
      bio: clampStr(profileData.bio, 180, 'متاح على وصل'),
      photoUrl: resolvedPhoto,
      online: true,
      discoverable: true,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  } else {
    await updateDoc(dirRef, {
      displayName: clampStr(profileData.displayName, 60, displayName),
      handle: clampStr(profileData.handle, 40, handle),
      bio: clampStr(profileData.bio, 180, 'متاح على وصل'),
      photoUrl: resolvedPhoto,
      online: true,
      discoverable: true,
      updatedAt: serverTimestamp(),
    });
  }
  await claimHandleSafely(uid, clampStr(profileData.handle, 40, handle));
}

export async function setPresence(uid, online) {
  if (!uid || !db) return;
  try {
    await Promise.allSettled([
      updateDoc(doc(db, 'users', uid), { online: !!online, updatedAt: serverTimestamp() }),
      updateDoc(doc(db, 'directory', uid), { online: !!online, updatedAt: serverTimestamp() }),
    ]);
  } catch {
    // Best effort
  }
}

export function observeProfile(uid, onData, onError) {
  return onSnapshot(
    doc(db, 'users', uid),
    (snap) => {
      if (snap.exists()) onData(snap.data());
    },
    (err) => onError?.(err)
  );
}

function sanitizeProfilePhotoUrl(raw) {
  if (typeof raw !== 'string') return '';
  const trimmed = raw.trim();
  if (!trimmed) return '';
  if (trimmed.length > MAX_PHOTO_URL_LEN) {
    throw new Error('حجم الصورة الشخصية كبير جداً.');
  }
  if (/^data:image\/(jpeg|jpg|png|webp);base64,[A-Za-z0-9+/=]+$/.test(trimmed)) {
    return trimmed;
  }
  try {
    const parsed = new URL(trimmed);
    if (parsed.protocol === 'https:' || parsed.protocol === 'http:') {
      return parsed.href.slice(0, MAX_PHOTO_URL_LEN);
    }
  } catch {
    // invalid URL
  }
  throw new Error('رابط أو صيغة الصورة الشخصية غير صالحة.');
}

export async function updateProfile(uid, updates) {
  const displayName = typeof updates.displayName === 'string' ? updates.displayName.trim().slice(0, 60) : '';
  if (!displayName) {
    throw new Error('يرجى إدخال اسم ظاهر.');
  }
  const bio = typeof updates.bio === 'string' ? updates.bio.trim().slice(0, 180) : '';

  const userRef = doc(db, 'users', uid);
  const dirRef = doc(db, 'directory', uid);
  const currentSnap = await getDoc(userRef);
  const currentData = currentSnap.exists() ? currentSnap.data() : {};
  const oldHandleKey = normalizeHandleKey(currentData.handle || '');
  const oldPhoneHash = String(currentData.phoneHash || '').trim();

  let nextHandle = null;
  let newHandleKey = '';
  if (typeof updates.handle === 'string' && updates.handle.trim()) {
    newHandleKey = normalizeHandleKey(updates.handle);
    if (newHandleKey.length < 2 || newHandleKey.length > 40) {
      throw new Error('المعرّف يجب أن يتكوّن من حرفين إلى 40 حرفاً إنجليزياً أو رقماً أو _ أو -.');
    }
    nextHandle = `@${newHandleKey}`.slice(0, 40);
    if (newHandleKey !== oldHandleKey) {
      const targetHandleSnap = await getDoc(doc(db, 'handles', newHandleKey));
      if (targetHandleSnap.exists() && targetHandleSnap.data()?.userId !== uid) {
        throw new Error('هذا المعرّف مستخدم بالفعل من قِبل مشترك آخر.');
      }
    }
  }

  let nextPhoneE164 = null;
  let nextPhoneHash = null;
  if (typeof updates.phoneNumber === 'string') {
    const rawPhone = updates.phoneNumber.trim();
    if (!rawPhone) {
      nextPhoneE164 = '';
      nextPhoneHash = '';
    } else {
      const digits = normalizePhoneDigits(rawPhone, updates.defaultCountryCode || '966');
      if (!digits) {
        throw new Error('رقم الجوال غير صالح. تأكد من إدخال الرقم مع رمز الدولة الصحيح.');
      }
      nextPhoneE164 = `+${digits}`.slice(0, 24);
      nextPhoneHash = await hashPhoneKey(digits);
      if (nextPhoneHash !== oldPhoneHash) {
        const existingPhoneSnap = await getDoc(doc(db, 'phoneLookup', nextPhoneHash));
        if (existingPhoneSnap.exists() && existingPhoneSnap.data()?.userId !== uid) {
          throw new Error('رقم الجوال هذا مرتبط بحساب آخر بالفعل.');
        }
      }
    }
  }

  const userPayload = {
    displayName,
    bio,
    updatedAt: serverTimestamp(),
  };
  const dirPayload = {
    displayName,
    bio,
    updatedAt: serverTimestamp(),
  };

  if (nextHandle) {
    userPayload.handle = nextHandle;
    dirPayload.handle = nextHandle;
  }
  if (typeof updates.photoUrl === 'string') {
    const cleanPhoto = sanitizeProfilePhotoUrl(updates.photoUrl);
    userPayload.photoUrl = cleanPhoto;
    dirPayload.photoUrl = cleanPhoto;
  }
  if (nextPhoneE164 !== null && nextPhoneHash !== null) {
    userPayload.phoneNumber = nextPhoneE164;
    userPayload.phoneHash = nextPhoneHash;
  }
  if (typeof updates.showLastSeen === 'boolean') userPayload.showLastSeen = updates.showLastSeen;
  if (typeof updates.showReadReceipts === 'boolean') userPayload.showReadReceipts = updates.showReadReceipts;
  if ([0, 24, 168].includes(updates.defaultDisappearHours)) {
    userPayload.defaultDisappearHours = updates.defaultDisappearHours;
  }

  await updateDoc(userRef, userPayload);
  await updateDoc(dirRef, dirPayload);

  if (newHandleKey && nextHandle) {
    const newHandleRef = doc(db, 'handles', newHandleKey);
    const newHandleSnap = await getDoc(newHandleRef);
    if (!newHandleSnap.exists()) {
      await setDoc(newHandleRef, {
        userId: uid,
        handle: nextHandle,
        createdAt: serverTimestamp(),
      });
    }
    if (oldHandleKey && oldHandleKey !== newHandleKey) {
      try {
        const oldHandleRef = doc(db, 'handles', oldHandleKey);
        const oldHandleSnap = await getDoc(oldHandleRef);
        if (oldHandleSnap.exists() && oldHandleSnap.data()?.userId === uid) {
          await deleteDoc(oldHandleRef);
        }
      } catch {
        // Best effort release of previous handle
      }
    }
  }

  if (nextPhoneHash !== null) {
    if (nextPhoneHash) {
      const phoneRef = doc(db, 'phoneLookup', nextPhoneHash);
      const pSnap = await getDoc(phoneRef);
      if (!pSnap.exists()) {
        await setDoc(phoneRef, {
          userId: uid,
          createdAt: serverTimestamp(),
        });
      }
    }
    if (/^[a-f0-9]{64}$/.test(oldPhoneHash) && oldPhoneHash !== nextPhoneHash) {
      try {
        const oldPhoneRef = doc(db, 'phoneLookup', oldPhoneHash);
        const oldPhoneSnap = await getDoc(oldPhoneRef);
        if (oldPhoneSnap.exists() && oldPhoneSnap.data()?.userId === uid) {
          await deleteDoc(oldPhoneRef);
        }
      } catch {
        // Best effort release of previous phone hash
      }
    }
  }
}

export function observeContacts(uid, onData, onError) {
  return onSnapshot(
    collection(db, 'users', uid, 'contacts'),
    (snap) => {
      const items = snap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => (a.displayName || '').localeCompare(b.displayName || '', 'ar'));
      onData(items);
    },
    (err) => onError?.(err)
  );
}

export async function lookupAndAddContact(meUid, rawQuery, defaultCountryCode = '966') {
  const cleaned = String(rawQuery || '').trim();
  if (!cleaned) {
    throw new Error('أدخل رقم الجوال أو اسم المستخدم (@handle) أو رمز الدعوة.');
  }
  const withoutAt = cleaned.replace(/^@+/, '');
  const handleKey = normalizeHandleKey(cleaned);
  const looksPhone = looksLikePhoneQuery(cleaned);
  let targetProfile = null;
  let targetUid = '';

  if (looksPhone) {
    const digits = normalizePhoneDigits(cleaned, defaultCountryCode);
    if (digits) {
      try {
        const phoneHash = await hashPhoneKey(digits);
        const pSnap = await getDoc(doc(db, 'phoneLookup', phoneHash));
        if (pSnap.exists()) {
          const uidCandidate = String(pSnap.data()?.userId || '').trim();
          if (uidCandidate) targetUid = uidCandidate;
        }
      } catch {
        // Fallback below
      }
    }
  }

  if (!targetUid && handleKey.length >= 2 && handleKey.length <= 40) {
    try {
      const hSnap = await getDoc(doc(db, 'handles', handleKey));
      if (hSnap.exists()) {
        const uidCandidate = String(hSnap.data()?.userId || '').trim();
        if (uidCandidate) targetUid = uidCandidate;
      }
    } catch {
      // Fallback to direct UID lookup below
    }
  }

  if (targetUid) {
    if (targetUid === meUid) {
      throw new Error('لا يمكنك إضافة حسابك الشخصي كجهة اتصال.');
    }
    const dirSnap = await getDoc(doc(db, 'directory', targetUid));
    if (dirSnap.exists()) {
      targetProfile = dirSnap.data();
    }
  }

  if (!targetProfile && !looksPhone && /^[a-zA-Z0-9_-]{1,128}$/.test(withoutAt)) {
    if (withoutAt === meUid) {
      throw new Error('لا يمكنك إضافة حسابك الشخصي كجهة اتصال.');
    }
    try {
      const directSnap = await getDoc(doc(db, 'directory', withoutAt));
      if (directSnap.exists()) {
        targetUid = withoutAt;
        targetProfile = directSnap.data();
      }
    } catch {
      // Not found or not discoverable
    }
  }

  if (!targetProfile || !targetUid) {
    throw new Error(
      looksPhone
        ? 'لم يتم العثور على مشترك بهذا الرقم. تأكد من رمز الدولة أو أن صديقك أضاف رقمه في الإعدادات.'
        : 'لم يتم العثور على هذا المستخدم. تأكد من رقم الجوال أو @المعرّف أو رمز الدعوة.'
    );
  }

  const contactRef = doc(db, 'users', meUid, 'contacts', targetUid);
  const existingSnap = await getDoc(contactRef);
  const displayName = clampStr(targetProfile.displayName, 60, 'مستخدم وصل');
  const handle = clampStr(targetProfile.handle, 40, `@${normalizeHandleKey(targetUid) || 'wasl'}`);
  const bio = clampStr(targetProfile.bio, 180, '');
  const photoUrl = clampStr(targetProfile.photoUrl, MAX_PHOTO_URL_LEN, '');

  if (existingSnap.exists()) {
    await updateDoc(contactRef, { displayName, handle, bio, photoUrl });
  } else {
    await setDoc(contactRef, {
      userId: targetUid,
      displayName,
      handle,
      bio,
      photoUrl,
      createdAt: serverTimestamp(),
    });
  }

  return {
    userId: targetUid,
    displayName,
    handle,
    bio,
    photoUrl,
  };
}

export async function removeContact(meUid, contactUid) {
  await deleteDoc(doc(db, 'users', meUid, 'contacts', contactUid));
}

export async function getDirectoryEntry(uid) {
  if (!uid || !db) return null;
  try {
    const snap = await getDoc(doc(db, 'directory', uid));
    if (!snap.exists()) return null;
    const data = snap.data();
    return { id: snap.id, ...data, updatedAtMs: safeTimestampMillis(data.updatedAt) };
  } catch {
    return null;
  }
}

export function observeDirectoryEntry(uid, onData) {
  if (!uid || !db) return () => {};
  return onSnapshot(
    doc(db, 'directory', uid),
    (snap) => {
      if (!snap.exists()) {
        onData(null);
        return;
      }
      const data = snap.data();
      onData({ id: snap.id, ...data, updatedAtMs: safeTimestampMillis(data.updatedAt) });
    },
    () => onData(null)
  );
}

export function observeChats(uid, onData, onError) {
  const q = query(collection(db, 'chats'), where('memberUids', 'array-contains', uid));
  return onSnapshot(
    q,
    (snap) => {
      const chats = snap.docs
        .map((d) => ({ id: d.id, ...d.data(), updatedAtMs: safeTimestampMillis(d.data().updatedAt) }))
        .sort((a, b) => b.updatedAtMs - a.updatedAtMs);
      onData(chats);
    },
    (err) => onError?.(err)
  );
}

export function observeChatPrefs(uid, onData, onError) {
  return onSnapshot(
    collection(db, 'users', uid, 'chatPrefs'),
    (snap) => {
      const prefs = {};
      snap.docs.forEach((d) => {
        prefs[d.id] = d.data();
      });
      onData(prefs);
    },
    (err) => onError?.(err)
  );
}

export async function toggleChatPref(uid, chatId, field, currentPrefs = {}) {
  const prefRef = doc(db, 'users', uid, 'chatPrefs', chatId);
  const next = {
    pinned: !!currentPrefs.pinned,
    muted: !!currentPrefs.muted,
    archived: !!currentPrefs.archived,
    unread: !!currentPrefs.unread,
    updatedAt: serverTimestamp(),
  };
  next[field] = !next[field];
  await setDoc(prefRef, next);
  return next;
}

export async function markChatRead(uid, chatId, currentPrefs = {}) {
  if (!currentPrefs.unread) return;
  const prefRef = doc(db, 'users', uid, 'chatPrefs', chatId);
  await setDoc(prefRef, {
    pinned: !!currentPrefs.pinned,
    muted: !!currentPrefs.muted,
    archived: !!currentPrefs.archived,
    unread: false,
    updatedAt: serverTimestamp(),
  });
}

export async function createDirectChat(me, peer) {
  const chatId = buildDirectChatId(me.userId, peer.userId);
  const chatRef = doc(db, 'chats', chatId);
  const snap = await getDoc(chatRef);
  if (snap.exists()) {
    return chatId;
  }
  const memberUids = [me.userId, peer.userId].sort();
  await setDoc(chatRef, {
    title: clampStr(peer.displayName, 80, 'محادثة وصل'),
    chatType: 'DIRECT',
    memberUids,
    peerName: clampStr(peer.displayName, 60, 'مستخدم وصل'),
    peerPhotoUrl: clampStr(peer.photoUrl, 500, ''),
    createdBy: me.userId,
    lastMessageText: 'بدأت المحادثة عبر وصل للويب',
    lastMessageSenderId: me.userId,
    pinnedMessageId: '',
    pinnedMessageText: '',
    disappearHours: [0, 24, 168].includes(me.defaultDisappearHours) ? me.defaultDisappearHours : 0,
    accentIndex: Math.abs(chatId.length) % 6,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  return chatId;
}

export async function createGroupChat(me, title, memberUidsInput) {
  const chatId = makeId('grp');
  const uniqueMembers = Array.from(new Set([me.userId, ...memberUidsInput])).slice(0, 20);
  await setDoc(doc(db, 'chats', chatId), {
    title: clampStr(title, 80, 'مجموعة وصل'),
    chatType: 'GROUP',
    memberUids: uniqueMembers,
    peerName: '',
    peerPhotoUrl: '',
    createdBy: me.userId,
    lastMessageText: `تم إنشاء المجموعة بواسطة ${clampStr(me.displayName, 30, 'عضو')}`,
    lastMessageSenderId: me.userId,
    pinnedMessageId: '',
    pinnedMessageText: '',
    disappearHours: [0, 24, 168].includes(me.defaultDisappearHours) ? me.defaultDisappearHours : 0,
    accentIndex: Math.floor(Math.random() * 6),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  return chatId;
}

export async function updateDisappearTimer(chatId, hours) {
  const valid = [0, 24, 168].includes(hours) ? hours : 0;
  await updateDoc(doc(db, 'chats', chatId), {
    disappearHours: valid,
    updatedAt: serverTimestamp(),
  });
}

export function observeMessages(uid, chatId, onData, onError) {
  const q = query(
    collection(db, 'chats', chatId, 'messages'),
    where('memberUids', 'array-contains', uid)
  );
  return onSnapshot(
    q,
    (snap) => {
      const msgs = snap.docs
        .map((d) => ({
          id: d.id,
          ...d.data(),
          createdAtMs: safeTimestampMillis(d.data().createdAt),
        }))
        .sort((a, b) => a.createdAtMs - b.createdAtMs);
      onData(msgs);
    },
    (err) => onError?.(err)
  );
}

function buildPreviewText(messageType, text, extra = {}) {
  switch (messageType) {
    case 'VOICE':
      return `🎙️ رسالة صوتية (${extra.voiceDurationSec || 0} ث)`;
    case 'PDF':
      return `📄 ${clampStr(extra.fileName, 100, 'ملف PDF')}`;
    case 'IMAGE':
      return '📷 صورة';
    case 'VIDEO':
      return '🎬 فيديو';
    case 'LOCATION':
      return `📍 ${clampStr(text.split('\n')[0], 100, 'موقع مشترك')}`;
    case 'POLL':
      return `📊 تصويت: ${clampStr(text, 100, '')}`;
    case 'CHECKLIST':
      return `☑️ قائمة مهام: ${clampStr(text, 100, '')}`;
    case 'EVENT':
      return `📅 موعد: ${clampStr(text.split('\n')[0], 100, '')}`;
    default:
      return clampStr(text, 280, '');
  }
}

export async function sendMessage({ chat, me, messageType = 'TEXT', text = '', replyTo = null, extra = {} }) {
  const messageId = makeId('msg');
  const cleanText = clampStr(text, 1500, '');
  const payload = {
    chatId: chat.id,
    senderId: me.userId,
    senderName: clampStr(me.displayName, 60, 'مستخدم وصل'),
    memberUids: chat.memberUids,
    messageType,
    text: cleanText,
    replyToId: replyTo ? clampStr(replyTo.id, 128, '') : '',
    replyToSender: replyTo ? clampStr(replyTo.senderName, 60, '') : '',
    replyToText: replyTo ? clampStr(replyTo.text, 200, '') : '',
    reactions: {},
    pinned: false,
    edited: false,
    deleted: false,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };

  if (messageType === 'POLL' && Array.isArray(extra.pollOptions)) {
    payload.pollOptions = extra.pollOptions.map((o) => clampStr(o, 80, '')).filter(Boolean).slice(0, 4);
    payload.pollVotes = {};
  }
  if (messageType === 'CHECKLIST' && Array.isArray(extra.checklistItems)) {
    payload.checklistItems = extra.checklistItems.map((o) => clampStr(o, 120, '')).filter(Boolean).slice(0, 8);
    payload.checklistDone = [];
  }

  await setDoc(doc(db, 'chats', chat.id, 'messages', messageId), payload);
  await updateDoc(doc(db, 'chats', chat.id), {
    lastMessageText: clampStr(buildPreviewText(messageType, cleanText, extra), 300, 'رسالة جديدة'),
    lastMessageSenderId: me.userId,
    updatedAt: serverTimestamp(),
  });
  return messageId;
}

export async function sendChunkedFileMessage({
  chat,
  me,
  messageType,
  bytes,
  fileName,
  text = '',
  voiceDurationSec = 0,
  replyTo = null,
  onProgress = null,
}) {
  const isVideo = messageType === 'VIDEO';
  const maxAllowed = isVideo ? MAX_VIDEO_BYTES : MAX_FILE_BYTES;
  if (!(bytes instanceof Uint8Array) || bytes.length === 0) {
    throw new Error('الملف فارغ.');
  }
  if (bytes.length > maxAllowed) {
    throw new Error(
      isVideo
        ? 'الحد الأقصى لحجم الفيديو هو 8 ميجابايت.'
        : 'الحد الأقصى لحجم الملف أو الصوت أو الصورة هو 3.5 ميجابايت.'
    );
  }

  const prefix =
    messageType === 'VOICE'
      ? 'aud'
      : messageType === 'IMAGE'
        ? 'img'
        : messageType === 'VIDEO'
          ? 'vid'
          : 'pdf';
  const messageId = makeId(prefix);
  const chunkCount = Math.ceil(bytes.length / CHUNK_RAW_BYTES);
  if (chunkCount > 16) {
    throw new Error('حجم الملف يتجاوز الحد المسموح به.');
  }

  for (let i = 0; i < chunkCount; i += 1) {
    const start = i * CHUNK_RAW_BYTES;
    const end = Math.min(start + CHUNK_RAW_BYTES, bytes.length);
    const slice = bytes.subarray(start, end);
    const dataBase64 = bytesToBase64(slice);
    const chunkId = `chunk_${i}`;
    await setDoc(doc(db, 'chats', chat.id, 'messages', messageId, 'fileChunks', chunkId), {
      chatId: chat.id,
      messageId,
      senderId: me.userId,
      memberUids: chat.memberUids,
      chunkIndex: i,
      dataBase64,
      createdAt: serverTimestamp(),
    });
    onProgress?.(i + 1, chunkCount);
  }

  const safeName = clampStr(fileName, 160, messageType === 'VOICE' ? 'voice.webm' : 'document.pdf');
  const payload = {
    chatId: chat.id,
    senderId: me.userId,
    senderName: clampStr(me.displayName, 60, 'مستخدم وصل'),
    memberUids: chat.memberUids,
    messageType,
    text: clampStr(text, 1500, ''),
    replyToId: replyTo ? clampStr(replyTo.id, 128, '') : '',
    replyToSender: replyTo ? clampStr(replyTo.senderName, 60, '') : '',
    replyToText: replyTo ? clampStr(replyTo.text, 200, '') : '',
    fileName: safeName,
    fileSizeBytes: bytes.length,
    fileChunkCount: chunkCount,
    localFilePath: '',
    reactions: {},
    pinned: false,
    edited: false,
    deleted: false,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };

  if (messageType === 'VOICE') {
    payload.voiceDurationSec = Math.max(1, Math.min(600, Math.round(voiceDurationSec || 1)));
    payload.localAudioPath = '';
  }

  await setDoc(doc(db, 'chats', chat.id, 'messages', messageId), payload);
  await updateDoc(doc(db, 'chats', chat.id), {
    lastMessageText: clampStr(
      buildPreviewText(messageType, text, { fileName: safeName, voiceDurationSec: payload.voiceDurationSec }),
      300,
      'مرفق جديد'
    ),
    lastMessageSenderId: me.userId,
    updatedAt: serverTimestamp(),
  });
  return messageId;
}

export async function downloadFileChunks(uid, chatId, messageId) {
  const q = query(
    collection(db, 'chats', chatId, 'messages', messageId, 'fileChunks'),
    where('memberUids', 'array-contains', uid)
  );
  const snap = await getDocs(q);
  if (snap.empty) {
    throw new Error('لم يتم العثور على بيانات الملف على الخادم.');
  }
  const chunks = snap.docs
    .map((d) => d.data())
    .sort((a, b) => (a.chunkIndex || 0) - (b.chunkIndex || 0));

  const decodedParts = chunks.map((c) => base64ToBytes(c.dataBase64));
  const totalLen = decodedParts.reduce((acc, part) => acc + part.length, 0);
  const combined = new Uint8Array(totalLen);
  let offset = 0;
  for (const part of decodedParts) {
    combined.set(part, offset);
    offset += part.length;
  }
  return combined;
}

export async function toggleReaction(chatId, message, uid, emoji) {
  const next = { ...(message.reactions || {}) };
  if (next[uid] === emoji) {
    delete next[uid];
  } else {
    next[uid] = emoji;
  }
  await updateDoc(doc(db, 'chats', chatId, 'messages', message.id), {
    reactions: next,
    updatedAt: serverTimestamp(),
  });
}

export async function votePoll(chatId, message, uid, optionIndex) {
  const next = { ...(message.pollVotes || {}) };
  next[uid] = String(optionIndex);
  await updateDoc(doc(db, 'chats', chatId, 'messages', message.id), {
    pollVotes: next,
    updatedAt: serverTimestamp(),
  });
}

export async function toggleChecklistItem(chatId, message, itemIndex) {
  const key = String(itemIndex);
  const current = new Set(Array.isArray(message.checklistDone) ? message.checklistDone : []);
  if (current.has(key)) current.delete(key);
  else current.add(key);
  await updateDoc(doc(db, 'chats', chatId, 'messages', message.id), {
    checklistDone: Array.from(current).slice(0, 8),
    updatedAt: serverTimestamp(),
  });
}

export async function togglePinMessage(chatId, message) {
  const nextPinned = !message.pinned;
  await updateDoc(doc(db, 'chats', chatId, 'messages', message.id), {
    pinned: nextPinned,
    updatedAt: serverTimestamp(),
  });
  await updateDoc(doc(db, 'chats', chatId), {
    pinnedMessageId: nextPinned ? message.id : '',
    pinnedMessageText: nextPinned ? clampStr(message.text || message.fileName || 'رسالة مثبتة', 200, '') : '',
    updatedAt: serverTimestamp(),
  });
}

export async function editMessage(chatId, messageId, newText) {
  await updateDoc(doc(db, 'chats', chatId, 'messages', messageId), {
    text: clampStr(newText, 1500, ''),
    edited: true,
    updatedAt: serverTimestamp(),
  });
}

export async function softDeleteMessage(chatId, messageId) {
  await updateDoc(doc(db, 'chats', chatId, 'messages', messageId), {
    text: 'تم حذف هذه الرسالة',
    deleted: true,
    pinned: false,
    updatedAt: serverTimestamp(),
  });
}

export function observeStatuses(onData, onError) {
  const q = query(collection(db, 'statuses'), where('visible', '==', true));
  return onSnapshot(
    q,
    (snap) => {
      const items = snap.docs
        .map((d) => ({
          id: d.id,
          ...d.data(),
          createdAtMs: safeTimestampMillis(d.data().createdAt),
        }))
        .sort((a, b) => b.createdAtMs - a.createdAtMs);
      onData(items);
    },
    (err) => onError?.(err)
  );
}

export async function postStatus(me, caption, paletteIndex = 0) {
  const statusId = makeId('st');
  await setDoc(doc(db, 'statuses', statusId), {
    authorId: me.userId,
    authorName: clampStr(me.displayName, 60, 'مستخدم وصل'),
    authorPhotoUrl: clampStr(me.photoUrl, 500, ''),
    caption: clampStr(caption, 280, ''),
    paletteIndex: Math.max(0, Math.min(5, paletteIndex)),
    visible: true,
    likedBy: [],
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
}

export async function toggleStatusLike(status, uid) {
  const current = new Set(Array.isArray(status.likedBy) ? status.likedBy : []);
  if (current.has(uid)) current.delete(uid);
  else current.add(uid);
  await updateDoc(doc(db, 'statuses', status.id), {
    likedBy: Array.from(current).slice(0, 100),
    updatedAt: serverTimestamp(),
  });
}

export async function deleteStatus(statusId) {
  await deleteDoc(doc(db, 'statuses', statusId));
}

// ---- WebRTC Live Calls Signaling ----
export function observeIncomingCalls(uid, onData, onError) {
  const q = query(collection(db, 'liveCalls'), where('memberUids', 'array-contains', uid));
  return onSnapshot(
    q,
    (snap) => {
      const calls = snap.docs
        .map((d) => ({
          id: d.id,
          ...d.data(),
          createdAtMs: safeTimestampMillis(d.data().createdAt),
        }))
        .sort((a, b) => b.createdAtMs - a.createdAtMs);
      onData(calls);
    },
    (err) => onError?.(err)
  );
}

export function observeLiveCall(callId, onData, onError) {
  return onSnapshot(
    doc(db, 'liveCalls', callId),
    (snap) => {
      if (snap.exists()) onData({ id: snap.id, ...snap.data() });
      else onData(null);
    },
    (err) => onError?.(err)
  );
}

export function observeIceCandidates(uid, callId, onAdded, onError) {
  const q = query(
    collection(db, 'liveCalls', callId, 'candidates'),
    where('memberUids', 'array-contains', uid)
  );
  return onSnapshot(
    q,
    (snap) => {
      snap.docChanges().forEach((change) => {
        if (change.type === 'added') {
          onAdded(change.doc.id, change.doc.data());
        }
      });
    },
    (err) => onError?.(err)
  );
}

export async function createLiveCall({ callId: providedCallId, me, callee, offerSdp }) {
  const callId = providedCallId || makeId('call');
  const memberUids = [me.userId, callee.userId];
  await setDoc(doc(db, 'liveCalls', callId), {
    callId,
    callerId: me.userId,
    callerName: clampStr(me.displayName, 60, 'مستخدم وصل'),
    callerPhotoUrl: clampStr(me.photoUrl, 500, ''),
    calleeId: callee.userId,
    calleeName: clampStr(callee.displayName, 60, 'مستخدم وصل'),
    calleePhotoUrl: clampStr(callee.photoUrl, 500, ''),
    memberUids,
    callType: 'AUDIO',
    status: 'RINGING',
    offerSdp: String(offerSdp || '').slice(0, 30000),
    answerSdp: '',
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  return callId;
}

export async function updateLiveCall(callId, fields) {
  const allowed = { updatedAt: serverTimestamp() };
  if (fields.status) allowed.status = fields.status;
  if (typeof fields.offerSdp === 'string') allowed.offerSdp = fields.offerSdp.slice(0, 30000);
  if (typeof fields.answerSdp === 'string') allowed.answerSdp = fields.answerSdp.slice(0, 30000);
  await updateDoc(doc(db, 'liveCalls', callId), allowed);
}

export async function sendIceCandidate(callId, senderId, memberUids, candidate) {
  if (!candidate || !candidate.candidate) return;
  const candidateId = makeId('ice');
  await setDoc(doc(db, 'liveCalls', callId, 'candidates', candidateId), {
    callId,
    senderId,
    memberUids,
    sdpMid: String(candidate.sdpMid ?? '0').slice(0, 64),
    sdpMLineIndex: Math.max(0, Math.min(16, Number(candidate.sdpMLineIndex ?? 0))),
    sdp: String(candidate.candidate).slice(0, 2000),
    createdAt: serverTimestamp(),
  });
}
