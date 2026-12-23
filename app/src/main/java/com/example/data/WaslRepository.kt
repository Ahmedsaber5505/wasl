package com.example.data

import android.content.Context
import android.provider.ContactsContract
import android.util.Base64
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs

class WaslRepository(private val db: FirebaseFirestore) {

    private val auth get() = Firebase.auth

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) { "User must be signed in with Google before accessing Firestore." }
        return uid
    }

    private fun <T> Flow<T>.logFirestoreErrors(
        operationType: OperationType,
        path: String,
        expectedUid: String,
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }

    // ---- User Bootstrap & Profile ----

    suspend fun ensureUserInitialized(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        if (uid.isBlank()) return Result.failure(IllegalStateException("Missing authenticated UID"))
        val userRef = db.collection("users").document(uid)
        val dirRef = db.collection("directory").document(uid)
        var currentPath = userRef.path
        var currentOp = OperationType.WRITE
        return try {
            currentOp = OperationType.GET
            val snapshot = userRef.get().await()
            val cleanName = (user.displayName?.takeIf { it.isNotBlank() } ?: "مستخدم وصل").take(60)
            val safeHandle = buildHandle(user.email, uid)
            val photoUrl = user.photoUrl?.toString().orEmpty().take(500)
            val email = user.email.orEmpty().take(120)

            if (!snapshot.exists()) {
                currentPath = userRef.path
                currentOp = OperationType.CREATE
                val profilePayload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "handle" to safeHandle,
                    "bio" to "متاح على تطبيق وصل",
                    "email" to email,
                    "photoUrl" to photoUrl,
                    "online" to true,
                    "showLastSeen" to true,
                    "showReadReceipts" to true,
                    "defaultDisappearHours" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                userRef.set(profilePayload).await()

                currentPath = dirRef.path
                currentOp = OperationType.CREATE
                val dirPayload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "handle" to safeHandle,
                    "bio" to "متاح على تطبيق وصل",
                    "photoUrl" to photoUrl,
                    "online" to true,
                    "discoverable" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                dirRef.set(dirPayload).await()
            } else {
                currentPath = userRef.path
                currentOp = OperationType.UPDATE
                userRef.update(
                    mapOf(
                        "online" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
                currentPath = dirRef.path
                currentOp = OperationType.GET
                val dirSnap = dirRef.get().await()
                if (dirSnap.exists()) {
                    currentOp = OperationType.UPDATE
                    dirRef.update(
                        mapOf(
                            "online" to true,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                } else {
                    currentOp = OperationType.CREATE
                    val dirPayload = mapOf(
                        "userId" to uid,
                        "displayName" to cleanName,
                        "handle" to safeHandle,
                        "bio" to "متاح على تطبيق وصل",
                        "photoUrl" to photoUrl,
                        "online" to true,
                        "discoverable" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ).filterValues { it != null }
                    dirRef.set(dirPayload).await()
                }
            }

            currentPath = "handles/${normalizeHandleKey(safeHandle)}"
            claimHandleSafely(uid, safeHandle)

            currentPath = "chats/self_${uid.take(40)}"
            currentOp = OperationType.WRITE
            ensureSelfNotesChat(uid, cleanName)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, currentOp, currentPath)
            Result.failure(e)
        }
    }

    private suspend fun ensureSelfNotesChat(uid: String, displayName: String) {
        val chatId = "self_${uid.take(40)}"
        val chatRef = db.collection("chats").document(chatId)
        val snap = chatRef.get().await()
        if (!snap.exists()) {
            val chatPayload = mapOf(
                "title" to "ملاحظاتي المحفوظة",
                "chatType" to ChatType.SELF.name,
                "memberUids" to listOf(uid),
                "peerName" to displayName,
                "createdBy" to uid,
                "lastMessageText" to "مرحباً بك في وصل! دوّن ملاحظاتك وروابطك هنا.",
                "lastMessageSenderId" to uid,
                "disappearHours" to 0L,
                "accentIndex" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            chatRef.set(chatPayload).await()

            val welcomeMsgRef = chatRef.collection("messages").document("welcome_1")
            val welcomePayload = mapOf(
                "chatId" to chatId,
                "senderId" to uid,
                "senderName" to "وصل",
                "memberUids" to listOf(uid),
                "messageType" to MessageType.TEXT.name,
                "text" to "أهلاً بك في مساحتك الخاصة على وصل! يمكنك كتابة ملاحظاتك، تسجيل رسائل صوتية، أو إنشاء قوائم مهام وتصويتات سريعة.",
                "pinned" to true,
                "edited" to false,
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            welcomeMsgRef.set(welcomePayload).await()

            chatRef.update(
                mapOf(
                    "pinnedMessageId" to "welcome_1",
                    "pinnedMessageText" to "أهلاً بك في مساحتك الخاصة على وصل!",
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            db.collection("users").document(uid).collection("chatPrefs").document(chatId).set(
                mapOf(
                    "pinned" to true,
                    "muted" to false,
                    "archived" to false,
                    "unread" to false,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
    }

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Profile stream mismatch" }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap -> snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(OperationType.GET, path, uid)
        )
    }

    suspend fun updateProfile(
        displayName: String,
        bio: String,
        handle: String,
        showLastSeen: Boolean,
        showReadReceipts: Boolean,
        defaultDisappearHours: Long,
        photoUrl: String? = null,
        phoneNumber: String? = null,
        defaultCountryCode: String = "966",
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        val safeName = displayName.trim().take(60).ifEmpty { "مستخدم وصل" }
        val safeBio = bio.trim().take(180)
        val safeHandle = handle.trim().removePrefix("@").lowercase().replace(Regex("[^a-z0-9_\\-]+"), "_").trim('_').take(40)
        if (safeHandle.length < 2) {
            return Result.failure(IllegalArgumentException("المعرّف يجب أن يتكون من حرفين إنجليزيين أو رقمين على الأقل."))
        }
        val safeDisappear = if (defaultDisappearHours in listOf(0L, 24L, 168L)) defaultDisappearHours else 0L
        val safePhotoUrl = photoUrl?.trim()?.take(60_000)

        var nextPhoneE164: String? = null
        var nextPhoneHash: String? = null
        if (phoneNumber != null) {
            val rawPhone = phoneNumber.trim()
            if (rawPhone.isEmpty()) {
                nextPhoneE164 = ""
                nextPhoneHash = ""
            } else {
                val digits = PhoneUtils.normalizePhoneDigits(rawPhone, defaultCountryCode)
                if (digits.isEmpty()) {
                    return Result.failure(
                        IllegalArgumentException("رقم الجوال غير صالح. تأكد من إدخال الرقم مع رمز الدولة الصحيح.")
                    )
                }
                nextPhoneE164 = "+$digits".take(24)
                nextPhoneHash = PhoneUtils.hashPhoneKey(digits)
            }
        }

        val userRef = db.collection("users").document(uid)
        val dirRef = db.collection("directory").document(uid)
        return try {
            val currentSnap = userRef.get().await()
            val oldHandleKey = normalizeHandleKey(currentSnap.getString("handle").orEmpty())
            val oldPhoneHash = currentSnap.getString("phoneHash").orEmpty().trim()

            // Verify handle availability if changed
            val handleRef = db.collection("handles").document(safeHandle)
            if (safeHandle != oldHandleKey) {
                val targetHandleSnap = handleRef.get().await()
                if (targetHandleSnap.exists() && targetHandleSnap.getString("userId") != uid) {
                    return Result.failure(
                        IllegalArgumentException("هذا المعرّف (@$safeHandle) مستخدم بالفعل، اختر معرّفاً آخر.")
                    )
                }
            }

            // Verify phone hash availability if changed to a non-empty number
            if (!nextPhoneHash.isNullOrEmpty() && nextPhoneHash != oldPhoneHash) {
                val phoneRef = db.collection("phoneLookup").document(nextPhoneHash)
                val existingPhoneSnap = phoneRef.get().await()
                if (existingPhoneSnap.exists() && existingPhoneSnap.getString("userId") != uid) {
                    return Result.failure(
                        IllegalArgumentException("رقم الجوال هذا مرتبط بحساب آخر بالفعل.")
                    )
                }
            }

            val userUpdates = mutableMapOf<String, Any>(
                "displayName" to safeName,
                "bio" to safeBio,
                "handle" to safeHandle,
                "showLastSeen" to showLastSeen,
                "showReadReceipts" to showReadReceipts,
                "defaultDisappearHours" to safeDisappear,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val dirUpdates = mutableMapOf<String, Any>(
                "displayName" to safeName,
                "bio" to safeBio,
                "handle" to safeHandle,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (safePhotoUrl != null) {
                userUpdates["photoUrl"] = safePhotoUrl
                dirUpdates["photoUrl"] = safePhotoUrl
            }
            if (nextPhoneE164 != null && nextPhoneHash != null) {
                userUpdates["phoneNumber"] = nextPhoneE164
                userUpdates["phoneHash"] = nextPhoneHash
            }

            userRef.update(userUpdates).await()
            dirRef.update(dirUpdates).await()

            // Claim new handle and release previous handle if changed
            val claimSnap = handleRef.get().await()
            if (!claimSnap.exists()) {
                handleRef.set(
                    mapOf(
                        "userId" to uid,
                        "handle" to safeHandle,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            if (oldHandleKey.length >= 2 && oldHandleKey != safeHandle) {
                try {
                    val oldRef = db.collection("handles").document(oldHandleKey)
                    val oldSnap = oldRef.get().await()
                    if (oldSnap.exists() && oldSnap.getString("userId") == uid) {
                        oldRef.delete().await()
                    }
                } catch (_: Exception) {
                    // Non-fatal cleanup
                }
            }

            // Claim new phone hash and release previous hash if changed or cleared
            if (nextPhoneHash != null) {
                if (nextPhoneHash.isNotEmpty()) {
                    val phoneRef = db.collection("phoneLookup").document(nextPhoneHash)
                    val pSnap = phoneRef.get().await()
                    if (!pSnap.exists()) {
                        phoneRef.set(
                            mapOf(
                                "userId" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                            )
                        ).await()
                    }
                }
                if (oldPhoneHash.matches(Regex("^[a-f0-9]{64}$")) && oldPhoneHash != nextPhoneHash) {
                    try {
                        val oldPhoneRef = db.collection("phoneLookup").document(oldPhoneHash)
                        val oldPhoneSnap = oldPhoneRef.get().await()
                        if (oldPhoneSnap.exists() && oldPhoneSnap.getString("userId") == uid) {
                            oldPhoneRef.delete().await()
                        }
                    } catch (_: Exception) {
                        // Non-fatal cleanup
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, userRef.path)
            Result.failure(e)
        }
    }

    private fun normalizeHandleKey(raw: String): String =
        raw.trim()
            .removePrefix("@")
            .lowercase()
            .replace(Regex("[^a-z0-9_-]+"), "_")
            .trim('_')
            .take(40)

    private suspend fun claimHandleSafely(uid: String, rawHandle: String) {
        val key = normalizeHandleKey(rawHandle)
        if (key.length < 2) return
        try {
            val handleRef = db.collection("handles").document(key)
            val snap = handleRef.get().await()
            if (!snap.exists()) {
                handleRef.set(
                    mapOf(
                        "userId" to uid,
                        "handle" to key,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else if (snap.getString("userId") == uid) {
                handleRef.update(
                    mapOf("handle" to key)
                ).await()
            }
        } catch (_: Exception) {
            // Best-effort: never fail sign-in or profile save if handle is already taken
        }
    }

    // ---- Private Per-User Contacts (No global subscriber listing) ----

    fun observeContacts(userId: String): Flow<List<DirectoryEntry>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/contacts"
        emitAll(
            db.collection("users").document(uid).collection("contacts")
                .snapshots()
                .map { snap ->
                    snap.toObjects(DirectoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.userId.isNotBlank() && it.userId != uid }
                        .sortedBy { it.displayName }
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun lookupAndAddContact(
        rawQuery: String,
        defaultCountryCode: String = "966",
    ): Result<DirectoryEntry> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("يجب تسجيل الدخول أولاً."))
        val trimmed = rawQuery.trim()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("أدخل رقم الجوال أو المعرّف (@handle) أو رمز الدعوة."))
        }

        return try {
            var targetUid: String? = null
            val looksLikePhone = PhoneUtils.looksLikePhoneQuery(trimmed)

            // 1. Exact hashed phone lookup via /phoneLookup/{sha256}
            if (looksLikePhone) {
                val digits = PhoneUtils.normalizePhoneDigits(trimmed, defaultCountryCode)
                if (digits.isNotEmpty()) {
                    val phoneHash = PhoneUtils.hashPhoneKey(digits)
                    val phoneSnap = try {
                        db.collection("phoneLookup").document(phoneHash).get().await()
                    } catch (_: Exception) {
                        null
                    }
                    if (phoneSnap != null && phoneSnap.exists()) {
                        targetUid = phoneSnap.getString("userId")
                    }
                }
            }

            // 2. Exact handle lookup via /handles/{handleKey}
            if (targetUid.isNullOrBlank()) {
                val handleKey = normalizeHandleKey(trimmed)
                if (handleKey.length in 2..40 && Regex("^[a-zA-Z0-9_\\-]+$").matches(handleKey)) {
                    val handleSnap = try {
                        db.collection("handles").document(handleKey).get().await()
                    } catch (_: Exception) {
                        null
                    }
                    if (handleSnap != null && handleSnap.exists()) {
                        targetUid = handleSnap.getString("userId")
                    }
                }
            }

            // 3. Direct exact UID fallback (invite code copied from Settings)
            if (targetUid.isNullOrBlank() && !looksLikePhone && Regex("^[a-zA-Z0-9_\\-]{6,128}$").matches(trimmed)) {
                targetUid = trimmed
            }

            if (targetUid.isNullOrBlank()) {
                val message = if (looksLikePhone) {
                    "لم يتم العثور على مشترك مسجّل بهذا الرقم. تأكد من رمز الدولة أو أن صديقك أضاف رقمه في الإعدادات."
                } else {
                    "لم يتم العثور على مستخدم بهذا المعرّف. تأكد من كتابته بشكل صحيح أو استخدم رقم الجوال أو رمز الدعوة."
                }
                return Result.failure(IllegalArgumentException(message))
            }
            if (targetUid == uid) {
                return Result.failure(IllegalArgumentException("لا يمكنك إضافة حسابك الشخصي إلى جهات الاتصال."))
            }

            val saved = saveContactFromDirectory(uid, targetUid)
                ?: return Result.failure(
                    IllegalArgumentException("لم يتم العثور على هذا المستخدم. تأكد من صحة البيانات المدخلة.")
                )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "directory")
            Result.failure(e)
        }
    }

    private suspend fun saveContactFromDirectory(ownerUid: String, targetUid: String): DirectoryEntry? {
        val dirSnap = db.collection("directory").document(targetUid).get().await()
        if (!dirSnap.exists()) return null
        val entry = dirSnap.toObject(DirectoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: return null

        val safeName = entry.displayName.trim().take(60).ifBlank { "مستخدم وصل" }
        val safeHandle = normalizeHandleKey(entry.handle).let { if (it.length >= 2) it else "wasl_user" }
        val safeBio = entry.bio.trim().take(180)
        val safePhoto = entry.photoUrl.trim().take(60_000)

        val contactRef = db.collection("users").document(ownerUid).collection("contacts").document(targetUid)
        val existingContact = contactRef.get().await()
        if (existingContact.exists()) {
            contactRef.update(
                mapOf(
                    "displayName" to safeName,
                    "handle" to safeHandle,
                    "bio" to safeBio,
                    "photoUrl" to safePhoto,
                )
            ).await()
        } else {
            contactRef.set(
                mapOf(
                    "userId" to targetUid,
                    "displayName" to safeName,
                    "handle" to safeHandle,
                    "bio" to safeBio,
                    "photoUrl" to safePhoto,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }

        return entry.copy(
            userId = targetUid,
            displayName = safeName,
            handle = safeHandle,
            bio = safeBio,
            photoUrl = safePhoto,
        )
    }

    /**
     * Reads device phone numbers locally, hashes them with SHA-256 on device,
     * and checks only hashed keys against /phoneLookup. Raw contacts never leave the device.
     */
    suspend fun matchDeviceContacts(
        context: Context,
        defaultCountryCode: String = "966",
    ): Result<Int> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("يجب تسجيل الدخول أولاً."))

        return try {
            val hashedKeys = withContext(Dispatchers.IO) {
                val hashes = LinkedHashSet<String>()
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    val idx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    while (cursor.moveToNext() && hashes.size < 250) {
                        val raw = if (idx >= 0) cursor.getString(idx).orEmpty() else ""
                        val digits = PhoneUtils.normalizePhoneDigits(raw, defaultCountryCode)
                        if (digits.isNotEmpty()) {
                            hashes.add(PhoneUtils.hashPhoneKey(digits))
                        }
                    }
                }
                hashes.toList()
            }

            if (hashedKeys.isEmpty()) {
                return Result.success(0)
            }

            val matchedUids = LinkedHashSet<String>()
            hashedKeys.chunked(12).forEach { chunk ->
                val chunkMatches = coroutineScope {
                    chunk.map { hash ->
                        async {
                            try {
                                val snap = db.collection("phoneLookup").document(hash).get().await()
                                if (snap.exists()) snap.getString("userId") else null
                            } catch (_: Exception) {
                                null
                            }
                        }
                    }.awaitAll()
                }
                chunkMatches.forEach { candidate ->
                    if (!candidate.isNullOrBlank() && candidate != uid) {
                        matchedUids.add(candidate)
                    }
                }
            }

            var addedCount = 0
            matchedUids.forEach { targetUid ->
                try {
                    if (saveContactFromDirectory(uid, targetUid) != null) {
                        addedCount++
                    }
                } catch (_: Exception) {
                    // Skip unreachable directory entry
                }
            }
            Result.success(addedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Result.failure(IllegalStateException("يلزم منح إذن جهات الاتصال لإتمام المطابقة."))
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "phoneLookup")
            Result.failure(e)
        }
    }

    suspend fun removeContact(contactUid: String): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not authenticated"))
        return try {
            db.collection("users").document(uid).collection("contacts").document(contactUid)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/contacts/$contactUid")
            Result.failure(e)
        }
    }

    suspend fun getDirectoryEntry(userId: String): DirectoryEntry? {
        if (userId.isBlank()) return null
        return try {
            val snap = db.collection("directory").document(userId).get().await()
            if (!snap.exists()) return null
            snap.toObject(DirectoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    fun observeDirectoryEntry(userId: String): Flow<DirectoryEntry?> = flow {
        val uid = requireUserId()
        if (userId.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "directory/$userId"
        emitAll(
            db.collection("directory").document(userId)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(DirectoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    if (error is CancellationException) throw error
                    emit(null)
                }
                .logFirestoreErrors(OperationType.GET, path, uid)
        )
    }

    suspend fun setPresence(userId: String, online: Boolean) {
        if (userId.isBlank() || auth.currentUser?.uid != userId) return
        val payload = mapOf(
            "online" to online,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        try {
            db.collection("users").document(userId).update(payload).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        try {
            db.collection("directory").document(userId).update(payload).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    // ---- Chats & Per-User Prefs ----

    fun observeChats(userId: String): Flow<List<ChatThread>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        emitAll(
            db.collection("chats")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatThread::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .logFirestoreErrors(OperationType.LIST, "chats", uid)
        )
    }

    fun observeChatPrefs(userId: String): Flow<Map<String, ChatPref>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/chatPrefs"
        emitAll(
            db.collection("users").document(uid).collection("chatPrefs")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(ChatPref::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.let { doc.id to it }
                    }.toMap()
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun toggleChatPref(
        chatId: String,
        current: ChatPref,
        pinned: Boolean = current.pinned,
        muted: Boolean = current.muted,
        archived: Boolean = current.archived,
        unread: Boolean = current.unread,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val ref = db.collection("users").document(uid).collection("chatPrefs").document(chatId)
        return try {
            val payload = mapOf(
                "pinned" to pinned,
                "muted" to muted,
                "archived" to archived,
                "unread" to unread,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            ref.set(payload, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun createDirectChat(
        peer: DirectoryEntry,
        disappearHours: Long = 0L,
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val sortedPair = listOf(uid, peer.userId).sorted()
        val chatId = "dm_${abs((sortedPair[0] + "_" + sortedPair[1]).hashCode())}_${sortedPair[0].take(6)}${sortedPair[1].take(6)}"
        val chatRef = db.collection("chats").document(chatId)
        return try {
            val existing = chatRef.get().await()
            if (existing.exists()) {
                return Result.success(chatId)
            }
            val safeDisappear = if (disappearHours in listOf(0L, 24L, 168L)) disappearHours else 0L
            val accent = (abs(peer.userId.hashCode()) % 6).toLong()
            val payload = mapOf(
                "title" to peer.displayName.take(80).ifEmpty { "محادثة" },
                "chatType" to ChatType.DIRECT.name,
                "memberUids" to sortedPair,
                "peerName" to peer.displayName.take(60),
                "peerPhotoUrl" to peer.photoUrl.take(500),
                "createdBy" to uid,
                "lastMessageText" to "محادثة جديدة على وصل",
                "lastMessageSenderId" to uid,
                "disappearHours" to safeDisappear,
                "accentIndex" to accent,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            chatRef.set(payload).await()
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, chatRef.path)
            Result.failure(e)
        }
    }

    suspend fun createGroupChat(
        title: String,
        selectedMemberUids: List<String>,
        disappearHours: Long = 0L,
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val cleanTitle = title.trim().take(80)
        if (cleanTitle.isEmpty()) return Result.failure(IllegalArgumentException("يرجى إدخال اسم المجموعة"))
        val members = (selectedMemberUids + uid).distinct().take(20)
        val chatRef = db.collection("chats").document()
        val safeDisappear = if (disappearHours in listOf(0L, 24L, 168L)) disappearHours else 0L
        return try {
            val payload = mapOf(
                "title" to cleanTitle,
                "chatType" to ChatType.GROUP.name,
                "memberUids" to members,
                "createdBy" to uid,
                "lastMessageText" to "تم إنشاء المجموعة",
                "lastMessageSenderId" to uid,
                "disappearHours" to safeDisappear,
                "accentIndex" to (abs(cleanTitle.hashCode()) % 6).toLong(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            chatRef.set(payload).await()
            Result.success(chatRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, chatRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateChatDisappearTimer(chatId: String, hours: Long): Result<Unit> {
        val safeHours = if (hours in listOf(0L, 24L, 168L)) hours else 0L
        val chatRef = db.collection("chats").document(chatId)
        return try {
            requireUserId()
            chatRef.update(
                mapOf(
                    "disappearHours" to safeHours,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, chatRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteChat(chatId: String): Result<Unit> {
        val chatRef = db.collection("chats").document(chatId)
        return try {
            requireUserId()
            chatRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, chatRef.path)
            Result.failure(e)
        }
    }

    // ---- Messages ----

    fun observeMessages(chatId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        val path = "chats/$chatId/messages"
        emitAll(
            db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(Long.MAX_VALUE / 2, 0) }
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun sendMessage(
        chat: ChatThread,
        senderName: String,
        messageType: MessageType,
        text: String,
        replyTo: ChatMessage? = null,
        voiceDurationSec: Long = 0L,
        localAudioPath: String = "",
        pollOptions: List<String> = emptyList(),
        checklistItems: List<String> = emptyList(),
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val cleanText = text.trim().take(1500)
        if (cleanText.isEmpty() && messageType == MessageType.TEXT) {
            return Result.failure(IllegalArgumentException("الرسالة فارغة"))
        }
        val msgRef = db.collection("chats").document(chat.id).collection("messages").document()
        val chatRef = db.collection("chats").document(chat.id)
        val safeMembers = if (uid in chat.memberUids) chat.memberUids else (chat.memberUids + uid).distinct().take(20)
        val preview = when (messageType) {
            MessageType.VOICE -> "رسالة صوتية (${voiceDurationSec} ث)"
            MessageType.POLL -> "تصويت: $cleanText"
            MessageType.CHECKLIST -> "قائمة مهام: $cleanText"
            MessageType.LOCATION -> "موقع: $cleanText"
            MessageType.EVENT -> "موعد: $cleanText"
            MessageType.PDF -> "ملف PDF: $cleanText"
            MessageType.IMAGE -> "📷 صورة"
            MessageType.VIDEO -> "🎬 فيديو"
            MessageType.TEXT -> cleanText
        }.take(300)

        return try {
            val payload = mutableMapOf<String, Any>(
                "chatId" to chat.id,
                "senderId" to uid,
                "senderName" to senderName.take(60).ifEmpty { "مستخدم وصل" },
                "memberUids" to safeMembers,
                "messageType" to messageType.name,
                "text" to cleanText.ifEmpty { preview },
                "pinned" to false,
                "edited" to false,
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (replyTo != null) {
                payload["replyToId"] = replyTo.id.take(128)
                payload["replyToSender"] = replyTo.senderName.take(60)
                payload["replyToText"] = replyTo.text.take(200)
            }
            if (messageType == MessageType.VOICE) {
                payload["voiceDurationSec"] = voiceDurationSec.coerceIn(0L, 600L)
                if (localAudioPath.isNotBlank()) {
                    payload["localAudioPath"] = localAudioPath.take(500)
                }
            }
            if (messageType == MessageType.POLL && pollOptions.isNotEmpty()) {
                payload["pollOptions"] = pollOptions.map { it.trim().take(80) }.filter { it.isNotEmpty() }.take(4)
                payload["pollVotes"] = emptyMap<String, String>()
            }
            if (messageType == MessageType.CHECKLIST && checklistItems.isNotEmpty()) {
                payload["checklistItems"] = checklistItems.map { it.trim().take(120) }.filter { it.isNotEmpty() }.take(8)
                payload["checklistDone"] = emptyList<String>()
            }

            msgRef.set(payload).await()
            chatRef.update(
                mapOf(
                    "lastMessageText" to preview,
                    "lastMessageSenderId" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }

    suspend fun sendPdfMessage(
        context: Context,
        chat: ChatThread,
        senderName: String,
        pickedPdf: PickedPdf,
        replyTo: ChatMessage? = null,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        if (pickedPdf.sizeBytes <= 0L || pickedPdf.sizeBytes > PdfFileManager.MAX_PDF_BYTES) {
            return Result.failure(IllegalArgumentException("الحد الأقصى لحجم ملف PDF هو 3.5 ميجابايت"))
        }
        val msgRef = db.collection("chats").document(chat.id).collection("messages").document()
        val chatRef = db.collection("chats").document(chat.id)
        val safeMembers = if (uid in chat.memberUids) chat.memberUids else (chat.memberUids + uid).distinct().take(20)
        val safeFileName = pickedPdf.fileName.take(150).ifBlank { "document.pdf" }
        val preview = "ملف PDF: $safeFileName".take(300)

        val chunks = withContext(Dispatchers.Default) {
            val bytes = pickedPdf.bytes
            val step = PdfFileManager.CHUNK_RAW_BYTES
            val encoded = mutableListOf<String>()
            var offset = 0
            while (offset < bytes.size) {
                val end = (offset + step).coerceAtMost(bytes.size)
                val slice = bytes.copyOfRange(offset, end)
                encoded.add(Base64.encodeToString(slice, Base64.NO_WRAP))
                offset = end
            }
            encoded
        }
        if (chunks.size > 7) {
            return Result.failure(IllegalArgumentException("الحد الأقصى لحجم ملف PDF هو 3.5 ميجابايت"))
        }

        val uploadedChunkRefs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
        var currentOp = OperationType.CREATE
        var currentPath = msgRef.path
        return try {
            chunks.forEachIndexed { idx, base64 ->
                val chunkRef = msgRef.collection("fileChunks").document(idx.toString())
                currentPath = chunkRef.path
                currentOp = OperationType.CREATE
                val chunkPayload = mapOf(
                    "chatId" to chat.id,
                    "messageId" to msgRef.id,
                    "senderId" to uid,
                    "memberUids" to safeMembers,
                    "chunkIndex" to idx.toLong(),
                    "dataBase64" to base64,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
                chunkRef.set(chunkPayload).await()
                uploadedChunkRefs.add(chunkRef)
            }

            val cachedFile = withContext(Dispatchers.IO) {
                PdfFileManager.saveToCache(context, msgRef.id, pickedPdf.bytes)
            }

            val payload = mutableMapOf<String, Any>(
                "chatId" to chat.id,
                "senderId" to uid,
                "senderName" to senderName.take(60).ifEmpty { "مستخدم وصل" },
                "memberUids" to safeMembers,
                "messageType" to MessageType.PDF.name,
                "text" to safeFileName,
                "fileName" to safeFileName,
                "fileSizeBytes" to pickedPdf.sizeBytes,
                "fileChunkCount" to chunks.size.toLong(),
                "localFilePath" to cachedFile.absolutePath.take(500),
                "pinned" to false,
                "edited" to false,
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (replyTo != null) {
                payload["replyToId"] = replyTo.id.take(128)
                payload["replyToSender"] = replyTo.senderName.take(60)
                payload["replyToText"] = replyTo.text.take(200)
            }

            currentPath = msgRef.path
            currentOp = OperationType.CREATE
            msgRef.set(payload).await()

            currentPath = chatRef.path
            currentOp = OperationType.UPDATE
            chatRef.update(
                mapOf(
                    "lastMessageText" to preview,
                    "lastMessageSenderId" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best-effort cleanup of orphaned chunks on failure
            uploadedChunkRefs.forEach { ref ->
                try { ref.delete().await() } catch (_: Exception) { }
            }
            handleFirestoreError(e, currentOp, currentPath)
            Result.failure(e)
        }
    }

    suspend fun sendVoiceMessage(
        context: Context,
        chat: ChatThread,
        senderName: String,
        clip: RecordedVoiceClip,
        replyTo: ChatMessage? = null,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val sourceFile = File(clip.filePath)
        val audioBytes = withContext(Dispatchers.IO) {
            if (!sourceFile.exists() || sourceFile.length() <= 0L) null else sourceFile.readBytes()
        } ?: return Result.failure(IllegalStateException("تعذّر قراءة التسجيل الصوتي"))

        if (audioBytes.size.toLong() > VoiceAudioManager.MAX_VOICE_BYTES) {
            return Result.failure(IllegalArgumentException("التسجيل الصوتي أطول من الحد المسموح (3.5 ميجابايت)"))
        }

        val msgRef = db.collection("chats").document(chat.id).collection("messages").document()
        val chatRef = db.collection("chats").document(chat.id)
        val safeMembers = if (uid in chat.memberUids) chat.memberUids else (chat.memberUids + uid).distinct().take(20)
        val safeDuration = clip.durationSec.toLong().coerceIn(1L, 600L)
        val preview = "رسالة صوتية (${safeDuration} ث)".take(300)

        val chunks = withContext(Dispatchers.Default) {
            val step = VoiceAudioManager.CHUNK_RAW_BYTES
            val encoded = mutableListOf<String>()
            var offset = 0
            while (offset < audioBytes.size) {
                val end = (offset + step).coerceAtMost(audioBytes.size)
                val slice = audioBytes.copyOfRange(offset, end)
                encoded.add(Base64.encodeToString(slice, Base64.NO_WRAP))
                offset = end
            }
            encoded
        }
        if (chunks.size > 7) {
            return Result.failure(IllegalArgumentException("التسجيل الصوتي أطول من الحد المسموح (3.5 ميجابايت)"))
        }

        val uploadedChunkRefs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
        var currentOp = OperationType.CREATE
        var currentPath = msgRef.path
        return try {
            chunks.forEachIndexed { idx, base64 ->
                val chunkRef = msgRef.collection("fileChunks").document(idx.toString())
                currentPath = chunkRef.path
                currentOp = OperationType.CREATE
                val chunkPayload = mapOf(
                    "chatId" to chat.id,
                    "messageId" to msgRef.id,
                    "senderId" to uid,
                    "memberUids" to safeMembers,
                    "chunkIndex" to idx.toLong(),
                    "dataBase64" to base64,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
                chunkRef.set(chunkPayload).await()
                uploadedChunkRefs.add(chunkRef)
            }

            val cachedFile = withContext(Dispatchers.IO) {
                val saved = VoiceAudioManager.saveToCache(context, msgRef.id, audioBytes)
                try { sourceFile.delete() } catch (_: Exception) { }
                saved
            }

            val payload = mutableMapOf<String, Any>(
                "chatId" to chat.id,
                "senderId" to uid,
                "senderName" to senderName.take(60).ifEmpty { "مستخدم وصل" },
                "memberUids" to safeMembers,
                "messageType" to MessageType.VOICE.name,
                "text" to "رسالة صوتية",
                "voiceDurationSec" to safeDuration,
                "localAudioPath" to cachedFile.absolutePath.take(500),
                "fileName" to "voice_${safeDuration}s.m4a",
                "fileSizeBytes" to audioBytes.size.toLong(),
                "fileChunkCount" to chunks.size.toLong(),
                "pinned" to false,
                "edited" to false,
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (replyTo != null) {
                payload["replyToId"] = replyTo.id.take(128)
                payload["replyToSender"] = replyTo.senderName.take(60)
                payload["replyToText"] = replyTo.text.take(200)
            }

            currentPath = msgRef.path
            currentOp = OperationType.CREATE
            msgRef.set(payload).await()

            currentPath = chatRef.path
            currentOp = OperationType.UPDATE
            chatRef.update(
                mapOf(
                    "lastMessageText" to preview,
                    "lastMessageSenderId" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            uploadedChunkRefs.forEach { ref ->
                try { ref.delete().await() } catch (_: Exception) { }
            }
            handleFirestoreError(e, currentOp, currentPath)
            Result.failure(e)
        }
    }

    suspend fun sendMediaMessage(
        context: Context,
        chat: ChatThread,
        senderName: String,
        pickedMedia: PickedMedia,
        replyTo: ChatMessage? = null,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val isVideo = pickedMedia.type == MessageType.VIDEO
        val maxBytes = if (isVideo) MediaFileManager.MAX_VIDEO_BYTES else MediaFileManager.MAX_IMAGE_BYTES
        if (pickedMedia.sizeBytes <= 0L || pickedMedia.sizeBytes > maxBytes) {
            val msg = if (isVideo) {
                "الحد الأقصى لحجم الفيديو هو 8 ميجابايت."
            } else {
                "الحد الأقصى لحجم الصورة هو 3.5 ميجابايت."
            }
            return Result.failure(IllegalArgumentException(msg))
        }

        val msgRef = db.collection("chats").document(chat.id).collection("messages").document()
        val chatRef = db.collection("chats").document(chat.id)
        val safeMembers = if (uid in chat.memberUids) chat.memberUids else (chat.memberUids + uid).distinct().take(20)
        val safeFileName = pickedMedia.fileName.take(150).ifBlank { if (isVideo) "video.mp4" else "photo.jpg" }
        val preview = if (isVideo) "🎬 فيديو" else "📷 صورة"

        val chunks = withContext(Dispatchers.Default) {
            val bytes = pickedMedia.bytes
            val step = MediaFileManager.CHUNK_RAW_BYTES
            val encoded = mutableListOf<String>()
            var offset = 0
            while (offset < bytes.size) {
                val end = (offset + step).coerceAtMost(bytes.size)
                val slice = bytes.copyOfRange(offset, end)
                encoded.add(Base64.encodeToString(slice, Base64.NO_WRAP))
                offset = end
            }
            encoded
        }
        if (chunks.size > MediaFileManager.MAX_CHUNKS) {
            return Result.failure(IllegalArgumentException("حجم الملف يتجاوز الحد المسموح به."))
        }

        val uploadedChunkRefs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
        var currentOp = OperationType.CREATE
        var currentPath = msgRef.path
        return try {
            chunks.forEachIndexed { idx, base64 ->
                val chunkRef = msgRef.collection("fileChunks").document(idx.toString())
                currentPath = chunkRef.path
                currentOp = OperationType.CREATE
                val chunkPayload = mapOf(
                    "chatId" to chat.id,
                    "messageId" to msgRef.id,
                    "senderId" to uid,
                    "memberUids" to safeMembers,
                    "chunkIndex" to idx.toLong(),
                    "dataBase64" to base64,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
                chunkRef.set(chunkPayload).await()
                uploadedChunkRefs.add(chunkRef)
            }

            val cachedFile = withContext(Dispatchers.IO) {
                MediaFileManager.saveToCache(context, msgRef.id, safeFileName, isVideo, pickedMedia.bytes)
            }

            val payload = mutableMapOf<String, Any>(
                "chatId" to chat.id,
                "senderId" to uid,
                "senderName" to senderName.take(60).ifEmpty { "مستخدم وصل" },
                "memberUids" to safeMembers,
                "messageType" to pickedMedia.type.name,
                "text" to if (isVideo) "فيديو" else "صورة",
                "fileName" to safeFileName,
                "fileSizeBytes" to pickedMedia.sizeBytes,
                "fileChunkCount" to chunks.size.toLong(),
                "localFilePath" to cachedFile.absolutePath.take(500),
                "pinned" to false,
                "edited" to false,
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (replyTo != null) {
                payload["replyToId"] = replyTo.id.take(128)
                payload["replyToSender"] = replyTo.senderName.take(60)
                payload["replyToText"] = replyTo.text.take(200)
            }

            currentPath = msgRef.path
            currentOp = OperationType.CREATE
            msgRef.set(payload).await()

            currentPath = chatRef.path
            currentOp = OperationType.UPDATE
            chatRef.update(
                mapOf(
                    "lastMessageText" to preview,
                    "lastMessageSenderId" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            uploadedChunkRefs.forEach { ref ->
                try { ref.delete().await() } catch (_: Exception) { }
            }
            handleFirestoreError(e, currentOp, currentPath)
            Result.failure(e)
        }
    }

    suspend fun downloadMediaBytes(chatId: String, messageId: String, isVideo: Boolean): Result<ByteArray> =
        downloadFileBytes(
            chatId = chatId,
            messageId = messageId,
            emptyMessage = if (isVideo) "ملف الفيديو غير متاح حالياً" else "الصورة غير متاحة حالياً",
        )

    suspend fun downloadFileBytes(
        chatId: String,
        messageId: String,
        emptyMessage: String = "الملف غير متاح حالياً",
    ): Result<ByteArray> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val path = "chats/$chatId/messages/$messageId/fileChunks"
        return try {
            val snap = db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .collection("fileChunks")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()

            if (snap.isEmpty) {
                return Result.failure(IllegalStateException(emptyMessage))
            }

            val bytes = withContext(Dispatchers.Default) {
                val sortedDocs = snap.documents.sortedBy { it.getLong("chunkIndex") ?: 0L }
                val out = ByteArrayOutputStream()
                sortedDocs.forEach { doc ->
                    val b64 = doc.getString("dataBase64").orEmpty()
                    if (b64.isNotEmpty()) {
                        out.write(Base64.decode(b64, Base64.DEFAULT))
                    }
                }
                out.toByteArray()
            }
            if (bytes.isEmpty()) {
                Result.failure(IllegalStateException("تعذّر فك ترميز الملف"))
            } else {
                Result.success(bytes)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun downloadPdfBytes(chatId: String, messageId: String): Result<ByteArray> =
        downloadFileBytes(chatId, messageId, emptyMessage = "ملف PDF غير متاح حالياً")

    suspend fun downloadVoiceBytes(chatId: String, messageId: String): Result<ByteArray> =
        downloadFileBytes(chatId, messageId, emptyMessage = "الرسالة الصوتية غير متاحة على السحابة.")

    suspend fun toggleReaction(chatId: String, message: ChatMessage, emoji: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val ref = db.collection("chats").document(chatId).collection("messages").document(message.id)
        return try {
            val updated = message.reactions.toMutableMap()
            if (updated[uid] == emoji) {
                updated.remove(uid)
            } else {
                updated[uid] = emoji
            }
            val bounded = updated.entries.take(20).associate { it.key to it.value }
            ref.update(
                mapOf(
                    "reactions" to bounded,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun votePoll(chatId: String, message: ChatMessage, optionIndex: Int): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val ref = db.collection("chats").document(chatId).collection("messages").document(message.id)
        return try {
            val updated = message.pollVotes.toMutableMap()
            updated[uid] = optionIndex.toString()
            val bounded = updated.entries.take(20).associate { it.key to it.value }
            ref.update(
                mapOf(
                    "pollVotes" to bounded,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun toggleChecklistItem(chatId: String, message: ChatMessage, itemIndex: Int): Result<Unit> {
        requireUserId()
        val ref = db.collection("chats").document(chatId).collection("messages").document(message.id)
        return try {
            val key = itemIndex.toString()
            val updated = message.checklistDone.toMutableList()
            if (key in updated) updated.remove(key) else updated.add(key)
            ref.update(
                mapOf(
                    "checklistDone" to updated.distinct().take(8),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun togglePinMessage(chatId: String, message: ChatMessage): Result<Unit> {
        requireUserId()
        val msgRef = db.collection("chats").document(chatId).collection("messages").document(message.id)
        val chatRef = db.collection("chats").document(chatId)
        val nextPinned = !message.pinned
        return try {
            msgRef.update(
                mapOf(
                    "pinned" to nextPinned,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            chatRef.update(
                mapOf(
                    "pinnedMessageId" to if (nextPinned) message.id else "",
                    "pinnedMessageText" to if (nextPinned) message.text.take(200) else "",
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, msgRef.path)
            Result.failure(e)
        }
    }

    suspend fun editMessage(chatId: String, messageId: String, newText: String): Result<Unit> {
        requireUserId()
        val clean = newText.trim().take(1500)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("النص فارغ"))
        val ref = db.collection("chats").document(chatId).collection("messages").document(messageId)
        return try {
            ref.update(
                mapOf(
                    "text" to clean,
                    "edited" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun softDeleteMessage(chatId: String, messageId: String): Result<Unit> {
        requireUserId()
        val ref = db.collection("chats").document(chatId).collection("messages").document(messageId)
        return try {
            ref.update(
                mapOf(
                    "text" to "تم حذف هذه الرسالة",
                    "deleted" to true,
                    "pinned" to false,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    // ---- Statuses ----

    fun observeStatuses(): Flow<List<StatusPost>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("statuses")
                .whereEqualTo("visible", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(StatusPost::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logFirestoreErrors(OperationType.LIST, "statuses", uid)
        )
    }

    suspend fun postStatus(
        authorName: String,
        authorPhotoUrl: String,
        caption: String,
        paletteIndex: Int,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val clean = caption.trim().take(280)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("اكتب نص الحالة أولاً"))
        val ref = db.collection("statuses").document()
        return try {
            val payload = mapOf(
                "authorId" to uid,
                "authorName" to authorName.take(60).ifEmpty { "مستخدم وصل" },
                "authorPhotoUrl" to authorPhotoUrl.take(500),
                "caption" to clean,
                "paletteIndex" to paletteIndex.coerceIn(0, 5).toLong(),
                "visible" to true,
                "likedBy" to emptyList<String>(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun toggleStatusLike(status: StatusPost): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val ref = db.collection("statuses").document(status.id)
        return try {
            val updated = status.likedBy.toMutableList()
            if (uid in updated) updated.remove(uid) else updated.add(uid)
            ref.update(
                mapOf(
                    "likedBy" to updated.distinct().take(100),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun deleteStatus(statusId: String): Result<Unit> {
        requireUserId()
        val ref = db.collection("statuses").document(statusId)
        return try {
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            Result.failure(e)
        }
    }

    // ---- Calls Log ----

    fun observeCalls(userId: String): Flow<List<CallLogEntry>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$uid/calls"
        emitAll(
            db.collection("users").document(uid).collection("calls")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CallLogEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun logCall(
        peerId: String,
        peerName: String,
        peerPhotoUrl: String,
        callType: CallType,
        direction: CallDirection,
        durationSec: Long,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val ref = db.collection("users").document(uid).collection("calls").document()
        return try {
            val payload = mapOf(
                "peerId" to peerId.take(128),
                "peerName" to peerName.take(60).ifEmpty { "مكالمة وصل" },
                "peerPhotoUrl" to peerPhotoUrl.take(500),
                "callType" to callType.name,
                "direction" to direction.name,
                "durationSec" to durationSec.coerceIn(0L, 86400L),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun deleteCall(callId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val ref = db.collection("users").document(uid).collection("calls").document(callId)
        return try {
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            Result.failure(e)
        }
    }

    // ---- Live WebRTC Call Signaling (/liveCalls) ----

    fun observeIncomingCalls(userId: String): Flow<List<LiveCallSignal>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        emitAll(
            db.collection("liveCalls")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    val nowSec = Timestamp.now().seconds
                    snap.toObjects(LiveCallSignal::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { call ->
                            call.calleeId == uid &&
                                call.statusEnum == LiveCallStatus.RINGING &&
                                (nowSec - (call.createdAt?.seconds ?: nowSec)) <= 90L
                        }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, "liveCalls", uid)
        )
    }

    fun observeLiveCall(callId: String): Flow<LiveCallSignal?> = flow {
        val uid = requireUserId()
        val path = "liveCalls/$callId"
        emitAll(
            db.collection("liveCalls").document(callId)
                .snapshots()
                .map { snap ->
                    snap.toObject(LiveCallSignal::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logFirestoreErrors(OperationType.GET, path, uid)
        )
    }

    fun observeIceCandidates(callId: String): Flow<List<IceCandidateSignal>> = flow {
        val uid = requireUserId()
        val path = "liveCalls/$callId/candidates"
        emitAll(
            db.collection("liveCalls").document(callId)
                .collection("candidates")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(IceCandidateSignal::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun createLiveCall(
        callerName: String,
        callerPhotoUrl: String,
        calleeId: String,
        calleeName: String,
        calleePhotoUrl: String,
        callType: CallType,
    ): Result<LiveCallSignal> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        if (calleeId.isBlank() || calleeId == uid) {
            return Result.failure(IllegalArgumentException("معرّف الطرف الآخر غير صالح للمكالمة"))
        }
        val ref = db.collection("liveCalls").document()
        val members = listOf(uid, calleeId).sorted()
        return try {
            val payload = mapOf(
                "callId" to ref.id,
                "callerId" to uid,
                "callerName" to callerName.take(60).ifEmpty { "مستخدم وصل" },
                "callerPhotoUrl" to callerPhotoUrl.take(500),
                "calleeId" to calleeId.take(128),
                "calleeName" to calleeName.take(60).ifEmpty { "مستخدم وصل" },
                "calleePhotoUrl" to calleePhotoUrl.take(500),
                "memberUids" to members,
                "callType" to callType.name,
                "status" to LiveCallStatus.RINGING.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            ref.set(payload).await()
            Result.success(
                LiveCallSignal(
                    id = ref.id,
                    callId = ref.id,
                    callerId = uid,
                    callerName = callerName.take(60).ifEmpty { "مستخدم وصل" },
                    callerPhotoUrl = callerPhotoUrl.take(500),
                    calleeId = calleeId.take(128),
                    calleeName = calleeName.take(60).ifEmpty { "مستخدم وصل" },
                    calleePhotoUrl = calleePhotoUrl.take(500),
                    memberUids = members,
                    callType = callType.name,
                    status = LiveCallStatus.RINGING.name,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun updateLiveCall(
        callId: String,
        status: LiveCallStatus? = null,
        offerSdp: String? = null,
        answerSdp: String? = null,
    ): Result<Unit> {
        requireUserId()
        val ref = db.collection("liveCalls").document(callId)
        return try {
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (status != null) updates["status"] = status.name
            if (offerSdp != null) updates["offerSdp"] = offerSdp.take(30000)
            if (answerSdp != null) updates["answerSdp"] = answerSdp.take(30000)
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun sendIceCandidate(
        callId: String,
        memberUids: List<String>,
        sdpMid: String,
        sdpMLineIndex: Int,
        sdp: String,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val ref = db.collection("liveCalls").document(callId).collection("candidates").document()
        return try {
            val payload = mapOf(
                "callId" to callId,
                "senderId" to uid,
                "memberUids" to memberUids.distinct().take(2),
                "sdpMid" to sdpMid.take(64),
                "sdpMLineIndex" to sdpMLineIndex.toLong().coerceIn(0L, 16L),
                "sdp" to sdp.take(2000),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    private fun buildHandle(email: String?, uid: String): String {
        val prefix = email?.substringBefore('@')
            ?.lowercase()
            ?.replace(Regex("[^a-z0-9_]+"), "_")
            ?.trim('_')
            .orEmpty()
        return if (prefix.length >= 2) {
            prefix.take(32)
        } else {
            "wasl_${abs(uid.hashCode()) % 100000}"
        }
    }
}
