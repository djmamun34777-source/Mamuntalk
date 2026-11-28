package com.example.data.repository

import android.content.Context
import android.provider.ContactsContract
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.PhoneHashUtil
import com.example.data.firebase.handleFirestoreError
import com.example.data.firebase.unwrapFirestoreError
import com.example.data.model.BlockedUser
import com.example.data.model.CallHistoryEntry
import com.example.data.model.PhoneHashEntry
import com.example.data.model.SavedContact
import com.example.data.model.UserHandleEntry
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class UserRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun observeMyProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val root = unwrapFirestoreError(error)
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(root, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveOrUpdateProfile(
        displayName: String,
        rawPhoneNumber: String,
        countryCode: String,
        avatarData: String?,
        bio: String = "",
        existingProfile: UserProfile? = null
    ): Result<UserProfile> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanName = displayName.trim().take(60)
        if (cleanName.isEmpty()) return Result.failure(IllegalArgumentException("Display name is required"))

        val normalizedPhone = if (rawPhoneNumber.isBlank()) "" else PhoneHashUtil.normalizePhoneNumber(rawPhoneNumber, countryCode)
        val phoneHash = if (normalizedPhone.isNotEmpty()) PhoneHashUtil.sha256Hex(normalizedPhone) else ""
        val handle = existingProfile?.userHandle?.takeIf { it.isNotBlank() }
            ?: PhoneHashUtil.generateUserHandle(uid)
        val handleKey = PhoneHashUtil.sanitizeHandleKey(handle)
        val safeAvatar = avatarData?.takeIf { it.length <= 250_000 } ?: existingProfile?.avatarData.orEmpty()
        val safeBio = bio.trim().take(200)

        val userPath = "users/$uid"
        return try {
            val userRef = db.collection("users").document(uid)
            val snap = userRef.get().await()
            val oldPhoneHash = snap.getString("phoneHash").orEmpty()

            if (!snap.exists()) {
                val createPayload = mapOf(
                    "userId" to uid,
                    "userHandle" to handle,
                    "displayName" to cleanName,
                    "phoneNumber" to normalizedPhone,
                    "phoneHash" to phoneHash,
                    "phoneVerified" to false, // Strictly UNVERIFIED (no SMS OTP)
                    "avatarData" to safeAvatar,
                    "bio" to safeBio,
                    "online" to true,
                    "showOnlineStatus" to true,
                    "sendReadReceipts" to true,
                    "contactSyncEnabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf(
                    "displayName" to cleanName,
                    "phoneNumber" to normalizedPhone,
                    "phoneHash" to phoneHash,
                    "phoneVerified" to false,
                    "avatarData" to safeAvatar,
                    "bio" to safeBio,
                    "online" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userRef.update(updatePayload).await()
            }

            // Update exact handle directory
            if (handleKey.isNotBlank()) {
                val handleRef = db.collection("user_handles").document(handleKey)
                val existingHandle = handleRef.get().await()
                if (!existingHandle.exists()) {
                    handleRef.set(
                        mapOf(
                            "uid" to uid,
                            "userHandle" to handle,
                            "displayName" to cleanName,
                            "avatarData" to safeAvatar,
                            "online" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else if (existingHandle.getString("uid") == uid) {
                    handleRef.update(
                        mapOf(
                            "userHandle" to handle,
                            "displayName" to cleanName,
                            "avatarData" to safeAvatar,
                            "online" to true,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            // Clean up old phone hash if changed
            if (oldPhoneHash.isNotBlank() && oldPhoneHash != phoneHash && oldPhoneHash.length == 64) {
                try {
                    val oldHashDoc = db.collection("phone_hashes").document(oldPhoneHash).get().await()
                    if (oldHashDoc.exists() && oldHashDoc.getString("uid") == uid) {
                        db.collection("phone_hashes").document(oldPhoneHash).delete().await()
                    }
                } catch (_: Exception) {
                }
            }

            // Register privacy-preserving SHA-256 phone hash entry (NO raw phone PII stored here)
            if (phoneHash.length == 64) {
                val hashRef = db.collection("phone_hashes").document(phoneHash)
                val existingHash = hashRef.get().await()
                if (!existingHash.exists()) {
                    hashRef.set(
                        mapOf(
                            "uid" to uid,
                            "phoneHash" to phoneHash,
                            "displayName" to cleanName,
                            "userHandle" to handle,
                            "avatarData" to safeAvatar,
                            "online" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else if (existingHash.getString("uid") == uid) {
                    hashRef.update(
                        mapOf(
                            "displayName" to cleanName,
                            "userHandle" to handle,
                            "avatarData" to safeAvatar,
                            "online" to true,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            val updatedProfile = UserProfile(
                id = uid,
                userId = uid,
                userHandle = handle,
                displayName = cleanName,
                phoneNumber = normalizedPhone,
                phoneHash = phoneHash,
                phoneVerified = false,
                avatarData = safeAvatar,
                bio = safeBio,
                online = true
            )
            Result.success(updatedProfile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userPath)
            Result.failure(e)
        }
    }

    suspend fun updatePrivacySettings(
        showOnlineStatus: Boolean,
        sendReadReceipts: Boolean,
        contactSyncEnabled: Boolean,
        currentProfile: UserProfile?
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "showOnlineStatus" to showOnlineStatus,
                    "sendReadReceipts" to sendReadReceipts,
                    "contactSyncEnabled" to contactSyncEnabled,
                    "online" to showOnlineStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Mirror online visibility to discovery records
            currentProfile?.phoneHash?.takeIf { it.length == 64 }?.let { hash ->
                val hashRef = db.collection("phone_hashes").document(hash)
                if (!contactSyncEnabled) {
                    try {
                        hashRef.delete().await()
                    } catch (_: Exception) {
                    }
                } else {
                    val doc = hashRef.get().await()
                    if (doc.exists() && doc.getString("uid") == uid) {
                        hashRef.update(
                            mapOf("online" to showOnlineStatus, "updatedAt" to FieldValue.serverTimestamp())
                        ).await()
                    } else if (!doc.exists() && currentProfile.displayName.isNotBlank() && currentProfile.userHandle.isNotBlank()) {
                        hashRef.set(
                            mapOf(
                                "uid" to uid,
                                "phoneHash" to hash,
                                "displayName" to currentProfile.displayName.take(60),
                                "userHandle" to currentProfile.userHandle.take(32),
                                "avatarData" to currentProfile.avatarData.take(250_000),
                                "online" to showOnlineStatus,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setOnlineStatus(online: Boolean, profile: UserProfile?) {
        val uid = auth.currentUser?.uid ?: return
        val visibleOnline = online && (profile?.showOnlineStatus ?: true)
        try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf("online" to visibleOnline, "updatedAt" to FieldValue.serverTimestamp())
                ).await()
            }
            profile?.phoneHash?.takeIf { it.length == 64 }?.let { hash ->
                val hashRef = db.collection("phone_hashes").document(hash)
                val hSnap = hashRef.get().await()
                if (hSnap.exists() && hSnap.getString("uid") == uid) {
                    hashRef.update(mapOf("online" to visibleOnline, "updatedAt" to FieldValue.serverTimestamp())).await()
                }
            }
        } catch (_: Exception) {
        }
    }

    // --- CONTACTS ---

    fun observeContacts(userId: String): Flow<List<SavedContact>> = flow {
        val path = "users/$userId/contacts"
        emitAll(
            db.collection("users").document(userId).collection("contacts")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(SavedContact::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.displayName.lowercase() }
                }
                .catch { error ->
                    val root = unwrapFirestoreError(error)
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(root, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    /**
     * Privacy-preserving contact synchronization:
     * Reads phone numbers locally on device, hashes each with SHA-256, and performs exact document
     * lookups against /phone_hashes/{hash}. Raw contact lists NEVER leave the device.
     */
    suspend fun syncDeviceContacts(context: Context): Result<Int> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        try {
            val localCandidates = mutableMapOf<String, Pair<String, String>>() // hash -> (localName, normalizedPhone)
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                null
            )
            cursor?.use { c ->
                val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                var scanned = 0
                while (c.moveToNext() && scanned < 250) {
                    val name = if (nameIdx >= 0) c.getString(nameIdx).orEmpty() else ""
                    val rawNum = if (numIdx >= 0) c.getString(numIdx).orEmpty() else ""
                    val normalized = PhoneHashUtil.normalizePhoneNumber(rawNum)
                    if (normalized.length >= 8) {
                        val hash = PhoneHashUtil.sha256Hex(normalized)
                        if (hash.length == 64 && !localCandidates.containsKey(hash)) {
                            localCandidates[hash] = name.ifBlank { normalized } to normalized
                            scanned++
                        }
                    }
                }
            }

            var matchedCount = 0
            for ((hash, info) in localCandidates) {
                val (localName, normalizedPhone) = info
                val doc = db.collection("phone_hashes").document(hash).get().await()
                if (doc.exists()) {
                    val entry = doc.toObject(PhoneHashEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    if (entry != null && entry.uid.isNotBlank() && entry.uid != uid) {
                        saveMatchedContact(
                            ownerUid = uid,
                            contactUid = entry.uid,
                            displayName = entry.displayName.ifBlank { localName },
                            userHandle = entry.userHandle,
                            phoneLabel = normalizedPhone,
                            avatarData = entry.avatarData,
                            online = entry.online
                        )
                        matchedCount++
                    }
                }
            }
            Result.success(matchedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "phone_hashes")
            Result.failure(e)
        }
    }

    /**
     * Exact search by phone number (hashed locally to SHA-256) OR Mamun Talk User ID (MT-XXXXXX).
     */
    suspend fun findAndAddContact(query: String): Result<SavedContact> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Enter a phone number or User ID"))

        return try {
            // Try Handle lookup first if it starts with MT or contains letters
            val handleKey = PhoneHashUtil.sanitizeHandleKey(trimmed)
            if (trimmed.any { it.isLetter() } && handleKey.length >= 4) {
                val handleDoc = db.collection("user_handles").document(handleKey).get().await()
                if (handleDoc.exists()) {
                    val entry = handleDoc.toObject(UserHandleEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    if (entry != null && entry.uid.isNotBlank()) {
                        if (entry.uid == uid) return Result.failure(IllegalArgumentException("You cannot add yourself"))
                        val saved = saveMatchedContact(
                            ownerUid = uid,
                            contactUid = entry.uid,
                            displayName = entry.displayName,
                            userHandle = entry.userHandle,
                            phoneLabel = "",
                            avatarData = entry.avatarData,
                            online = entry.online
                        )
                        return Result.success(saved)
                    }
                }
            }

            // Privacy-preserving exact phone hash lookup
            val normalized = PhoneHashUtil.normalizePhoneNumber(trimmed)
            val hash = PhoneHashUtil.sha256Hex(normalized)
            if (hash.length == 64) {
                val hashDoc = db.collection("phone_hashes").document(hash).get().await()
                if (hashDoc.exists()) {
                    val entry = hashDoc.toObject(PhoneHashEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    if (entry != null && entry.uid.isNotBlank()) {
                        if (entry.uid == uid) return Result.failure(IllegalArgumentException("You cannot add yourself"))
                        val saved = saveMatchedContact(
                            ownerUid = uid,
                            contactUid = entry.uid,
                            displayName = entry.displayName,
                            userHandle = entry.userHandle,
                            phoneLabel = normalized,
                            avatarData = entry.avatarData,
                            online = entry.online
                        )
                        return Result.success(saved)
                    }
                }
            }
            Result.failure(NoSuchElementException("No registered Mamun Talk user found for \"$trimmed\""))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "phone_hashes/user_handles")
            Result.failure(e)
        }
    }

    private suspend fun saveMatchedContact(
        ownerUid: String,
        contactUid: String,
        displayName: String,
        userHandle: String,
        phoneLabel: String,
        avatarData: String,
        online: Boolean
    ): SavedContact {
        val ref = db.collection("users").document(ownerUid).collection("contacts").document(contactUid)
        val snap = ref.get().await()
        val safeName = displayName.trim().take(60).ifBlank { "Mamun Talk User" }
        val safeHandle = userHandle.trim().take(32)
        val safePhone = phoneLabel.trim().take(24)
        val safeAvatar = avatarData.take(250_000)

        if (!snap.exists()) {
            ref.set(
                mapOf(
                    "contactUid" to contactUid,
                    "displayName" to safeName,
                    "userHandle" to safeHandle,
                    "phoneLabel" to safePhone,
                    "avatarData" to safeAvatar,
                    "online" to online,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            ref.update(
                mapOf(
                    "displayName" to safeName,
                    "userHandle" to safeHandle,
                    "phoneLabel" to safePhone,
                    "avatarData" to safeAvatar,
                    "online" to online,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
        return SavedContact(
            id = contactUid,
            contactUid = contactUid,
            displayName = safeName,
            userHandle = safeHandle,
            phoneLabel = safePhone,
            avatarData = safeAvatar,
            online = online
        )
    }

    // --- BLOCKED USERS & REPORTING ---

    fun observeBlockedUsers(userId: String): Flow<List<BlockedUser>> = flow {
        val path = "users/$userId/blocked"
        emitAll(
            db.collection("users").document(userId).collection("blocked")
                .snapshots()
                .map { it.toObjects(BlockedUser::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val root = unwrapFirestoreError(error)
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(root, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun blockUser(targetUid: String, displayName: String, reason: String = "Blocked by user"): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/blocked/$targetUid"
        return try {
            val ref = db.collection("users").document(uid).collection("blocked").document(targetUid)
            if (!ref.get().await().exists()) {
                ref.set(
                    mapOf(
                        "blockedUid" to targetUid,
                        "displayName" to displayName.trim().take(60).ifBlank { "User" },
                        "reason" to reason.trim().take(200),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun unblockUser(targetUid: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/blocked/$targetUid"
        return try {
            db.collection("users").document(uid).collection("blocked").document(targetUid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun reportUser(reportedUid: String, reason: String, details: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (reportedUid == uid) {
            return Result.failure(IllegalArgumentException("Cannot report your own account"))
        }
        val docRef = db.collection("reports").document()
        return try {
            docRef.set(
                mapOf(
                    "reporterUid" to uid,
                    "reportedUid" to reportedUid,
                    "reason" to reason.trim().take(80).ifBlank { "Abuse" },
                    "details" to details.trim().take(1000),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    // --- CALL HISTORY ---

    fun observeCallHistory(userId: String): Flow<List<CallHistoryEntry>> = flow {
        val path = "users/$userId/call_history"
        emitAll(
            db.collection("users").document(userId).collection("call_history")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { it.toObjects(CallHistoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val root = unwrapFirestoreError(error)
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(root, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun deleteCallHistoryEntry(entryId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/call_history/$entryId"
        return try {
            db.collection("users").document(uid).collection("call_history").document(entryId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- ACCOUNT DELETION ---

    suspend fun deleteAccountData(profile: UserProfile?): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            // 1. Delete discovery directory entries
            profile?.phoneHash?.takeIf { it.length == 64 }?.let { hash ->
                try { db.collection("phone_hashes").document(hash).delete().await() } catch (_: Exception) {}
            }
            profile?.userHandle?.takeIf { it.isNotBlank() }?.let { handle ->
                val key = PhoneHashUtil.sanitizeHandleKey(handle)
                if (key.isNotBlank()) {
                    try { db.collection("user_handles").document(key).delete().await() } catch (_: Exception) {}
                }
            }
            // 2. Delete user subcollections
            for (sub in listOf("contacts", "blocked", "call_history")) {
                val docs = db.collection("users").document(uid).collection(sub).get().await()
                for (d in docs.documents) {
                    d.reference.delete().await()
                }
            }
            // 3. Delete profile document
            db.collection("users").document(uid).delete().await()
            // 4. Attempt Firebase Auth account removal (may require recent login; still succeeds cleanup)
            try {
                auth.currentUser?.delete()?.await()
            } catch (_: Exception) {
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            Result.failure(e)
        }
    }
}
