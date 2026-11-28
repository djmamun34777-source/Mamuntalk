package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.PhoneHashUtil
import com.example.data.firebase.handleFirestoreError
import com.example.data.firebase.unwrapFirestoreError
import com.example.data.model.ChatMessage
import com.example.data.model.ChatRoom
import com.example.data.model.MessageStatus
import com.example.data.model.MessageType
import com.example.data.model.SavedContact
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ChatRepository(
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
            ?: throw IllegalStateException("User must be signed in with Google before accessing chats.")

    fun observeChats(userId: String): Flow<List<ChatRoom>> = flow {
        val path = "chats"
        emitAll(
            db.collection("chats")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.lastMessageAt ?: it.updatedAt ?: Timestamp(0, 0) }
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

    fun observeMessages(chatId: String, userId: String): Flow<List<ChatMessage>> = flow {
        val path = "chats/$chatId/messages"
        emitAll(
            db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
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

    suspend fun getOrCreateDirectChat(
        myName: String,
        peerUid: String,
        peerName: String
    ): Result<ChatRoom> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val chatId = PhoneHashUtil.directChatId(uid, peerUid)
        val path = "chats/$chatId"
        return try {
            val ref = db.collection("chats").document(chatId)
            val snap = ref.get().await()
            if (snap.exists()) {
                val room = snap.toObject(ChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: ChatRoom(id = chatId, chatType = "direct", memberUids = listOf(uid, peerUid))
                return Result.success(room)
            }
            val members = listOf(uid, peerUid).sorted()
            val names = mapOf(
                uid to myName.trim().take(60).ifBlank { "Me" },
                peerUid to peerName.trim().take(60).ifBlank { "Contact" }
            )
            ref.set(
                mapOf(
                    "chatType" to "direct",
                    "memberUids" to members,
                    "memberNames" to names,
                    "lastMessageText" to "",
                    "lastMessageType" to "SYSTEM",
                    "lastMessageSenderId" to uid,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "createdBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(
                ChatRoom(
                    id = chatId,
                    chatType = "direct",
                    memberUids = members,
                    memberNames = names,
                    createdBy = uid
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createGroupChat(
        groupName: String,
        myName: String,
        selectedContacts: List<SavedContact>
    ): Result<ChatRoom> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanGroup = groupName.trim().take(80)
        if (cleanGroup.isEmpty()) return Result.failure(IllegalArgumentException("Group name is required"))
        if (selectedContacts.isEmpty()) return Result.failure(IllegalArgumentException("Select at least 1 member"))

        val ref = db.collection("chats").document()
        val memberUids = (listOf(uid) + selectedContacts.map { it.contactUid }).distinct().take(50)
        val memberNames = buildMap {
            put(uid, myName.trim().take(60).ifBlank { "Me" })
            selectedContacts.forEach { put(it.contactUid, it.displayName.trim().take(60)) }
        }
        return try {
            ref.set(
                mapOf(
                    "chatType" to "group",
                    "memberUids" to memberUids,
                    "memberNames" to memberNames,
                    "groupName" to cleanGroup,
                    "lastMessageText" to "Group created",
                    "lastMessageType" to "SYSTEM",
                    "lastMessageSenderId" to uid,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "createdBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(
                ChatRoom(
                    id = ref.id,
                    chatType = "group",
                    memberUids = memberUids,
                    memberNames = memberNames,
                    groupName = cleanGroup,
                    lastMessageText = "Group created",
                    createdBy = uid
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun updateGroupInfo(
        room: ChatRoom,
        newGroupName: String,
        additionalMembers: List<SavedContact>
    ): Result<ChatRoom> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (room.chatType != "group") return Result.failure(IllegalArgumentException("Not a group chat"))
        val cleanName = newGroupName.trim().take(80).ifBlank { room.groupName }
        val updatedUids = (room.memberUids + additionalMembers.map { it.contactUid }).distinct().take(50)
        val updatedNames = buildMap {
            putAll(room.memberNames)
            additionalMembers.forEach { put(it.contactUid, it.displayName.trim().take(60)) }
        }
        if (uid !in updatedUids) return Result.failure(IllegalArgumentException("Current user must remain a member"))
        val path = "chats/${room.id}"
        return try {
            db.collection("chats").document(room.id).update(
                mapOf(
                    "groupName" to cleanName,
                    "memberUids" to updatedUids,
                    "memberNames" to updatedNames,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(
                room.copy(
                    groupName = cleanName,
                    memberUids = updatedUids,
                    memberNames = updatedNames
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendMessage(
        chatRoom: ChatRoom,
        senderName: String,
        type: MessageType,
        text: String = "",
        mediaPayload: String? = null,
        mediaDurationMs: Long? = null,
        stickerId: String? = null
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val chatId = chatRoom.id
        val msgRef = db.collection("chats").document(chatId).collection("messages").document()
        val cleanText = text.trim().take(4000)
        val preview = when (type) {
            MessageType.TEXT -> cleanText.take(280)
            MessageType.IMAGE -> "Photo"
            MessageType.VIDEO -> "Video"
            MessageType.VOICE -> "Voice message"
            MessageType.STICKER -> "Sticker"
        }

        val payload = buildMap<String, Any> {
            put("chatId", chatId)
            put("memberUids", chatRoom.memberUids)
            put("senderId", uid)
            put("senderName", senderName.trim().take(60).ifBlank { "User" })
            put("messageType", type.name)
            put("text", cleanText)
            if (!mediaPayload.isNullOrBlank()) {
                put("mediaPayload", mediaPayload.take(350_000))
            }
            if (mediaDurationMs != null && mediaDurationMs in 0..600_000) {
                put("mediaDurationMs", mediaDurationMs)
            }
            if (!stickerId.isNullOrBlank()) {
                put("stickerId", stickerId.take(64))
            }
            put("status", MessageStatus.SENT.name)
            put("readBy", listOf(uid))
            put("deleted", false)
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }

        return try {
            msgRef.set(payload).await()
            db.collection("chats").document(chatId).update(
                mapOf(
                    "lastMessageText" to preview,
                    "lastMessageType" to type.name,
                    "lastMessageSenderId" to uid,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun markMessagesStatus(
        chatId: String,
        messages: List<ChatMessage>,
        sendReadReceipts: Boolean
    ) {
        val uid = auth.currentUser?.uid ?: return
        val targetStatus = if (sendReadReceipts) MessageStatus.READ else MessageStatus.DELIVERED
        val toUpdate = messages.filter { msg ->
            msg.senderId != uid && !msg.deleted && (
                (targetStatus == MessageStatus.READ && !msg.readBy.contains(uid)) ||
                (targetStatus == MessageStatus.DELIVERED && msg.status == MessageStatus.SENT.name)
            )
        }.take(25)

        for (msg in toUpdate) {
            val newReadBy = if (targetStatus == MessageStatus.READ && !msg.readBy.contains(uid)) {
                (msg.readBy + uid).distinct().take(50)
            } else msg.readBy
            try {
                db.collection("chats").document(chatId)
                    .collection("messages").document(msg.id)
                    .update(
                        mapOf(
                            "status" to targetStatus.name,
                            "readBy" to newReadBy,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun deleteMessageForEveryone(chatId: String, messageId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "chats/$chatId/messages/$messageId"
        return try {
            db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "deleted" to true,
                        "text" to "",
                        "mediaPayload" to "",
                        "stickerId" to "",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
