package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class CallStatus {
    CALLING,
    RINGING,
    CONNECTED,
    RECONNECTING,
    BUSY,
    CALL_ENDED,
    CALL_FAILED;

    companion object {
        fun fromRaw(raw: String?): CallStatus =
            entries.firstOrNull { it.name == raw } ?: CALL_FAILED
    }
}

enum class CallType {
    AUDIO,
    VIDEO;

    companion object {
        fun fromRaw(raw: String?): CallType =
            entries.firstOrNull { it.name == raw } ?: AUDIO
    }
}

enum class CallDirection {
    INCOMING,
    OUTGOING,
    MISSED;

    companion object {
        fun fromRaw(raw: String?): CallDirection =
            entries.firstOrNull { it.name == raw } ?: OUTGOING
    }
}

enum class MessageType {
    TEXT,
    IMAGE,
    VIDEO,
    VOICE,
    STICKER;

    companion object {
        fun fromRaw(raw: String?): MessageType =
            entries.firstOrNull { it.name == raw } ?: TEXT
    }
}

enum class MessageStatus {
    SENT,
    DELIVERED,
    READ;

    companion object {
        fun fromRaw(raw: String?): MessageStatus =
            entries.firstOrNull { it.name == raw } ?: SENT
    }
}

enum class NetworkQuality {
    EXCELLENT,
    GOOD,
    POOR,
    RECONNECTING
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userHandle: String = "",
    val displayName: String = "",
    val phoneNumber: String = "",
    val phoneHash: String = "",
    val phoneVerified: Boolean = false,
    val avatarData: String = "",
    val bio: String = "",
    val online: Boolean = true,
    val showOnlineStatus: Boolean = true,
    val sendReadReceipts: Boolean = true,
    val contactSyncEnabled: Boolean = true,
    val fcmToken: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PhoneHashEntry(
    @DocumentId val id: String = "",
    val uid: String = "",
    val phoneHash: String = "",
    val displayName: String = "",
    val userHandle: String = "",
    val avatarData: String = "",
    val online: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserHandleEntry(
    @DocumentId val id: String = "",
    val uid: String = "",
    val userHandle: String = "",
    val displayName: String = "",
    val avatarData: String = "",
    val online: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedContact(
    @DocumentId val id: String = "",
    val contactUid: String = "",
    val displayName: String = "",
    val userHandle: String = "",
    val phoneLabel: String = "",
    val avatarData: String = "",
    val online: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BlockedUser(
    @DocumentId val id: String = "",
    val blockedUid: String = "",
    val displayName: String = "",
    val reason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallHistoryEntry(
    @DocumentId val id: String = "",
    val callId: String = "",
    val peerUid: String = "",
    val peerName: String = "",
    val peerHandle: String = "",
    val peerAvatar: String = "",
    val callType: String = CallType.AUDIO.name,
    val direction: String = CallDirection.OUTGOING.name,
    val status: String = CallStatus.CALL_ENDED.name,
    val durationSeconds: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun parsedCallType(): CallType = CallType.fromRaw(callType)
    fun parsedDirection(): CallDirection = CallDirection.fromRaw(direction)
    fun parsedStatus(): CallStatus = CallStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class ChatRoom(
    @DocumentId val id: String = "",
    val chatType: String = "direct",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val groupName: String = "",
    val lastMessageText: String = "",
    val lastMessageType: String = "TEXT",
    val lastMessageSenderId: String = "",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun titleFor(currentUid: String): String {
        if (chatType == "group" && groupName.isNotBlank()) return groupName
        val peerUid = memberUids.firstOrNull { it != currentUid }
        return peerUid?.let { memberNames[it] }?.takeIf { it.isNotBlank() } ?: "Mamun Talk User"
    }

    fun peerUidFor(currentUid: String): String? =
        if (chatType == "direct") memberUids.firstOrNull { it != currentUid } else null
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val memberUids: List<String> = emptyList(),
    val senderId: String = "",
    val senderName: String = "",
    val messageType: String = MessageType.TEXT.name,
    val text: String = "",
    val mediaPayload: String = "",
    val mediaDurationMs: Long = 0L,
    val stickerId: String = "",
    val status: String = MessageStatus.SENT.name,
    val readBy: List<String> = emptyList(),
    val deleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedType(): MessageType = MessageType.fromRaw(messageType)
    fun parsedStatus(): MessageStatus = MessageStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class CallSession(
    @DocumentId val id: String = "",
    val callerUid: String = "",
    val callerName: String = "",
    val callerHandle: String = "",
    val callerAvatar: String = "",
    val calleeUid: String = "",
    val calleeName: String = "",
    val calleeHandle: String = "",
    val participantUids: List<String> = emptyList(),
    val callType: String = CallType.AUDIO.name,
    val status: String = CallStatus.CALLING.name,
    val offerSdp: String = "",
    val answerSdp: String = "",
    @ServerTimestamp val connectedAt: Timestamp? = null,
    @ServerTimestamp val endedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedStatus(): CallStatus = CallStatus.fromRaw(status)
    fun parsedType(): CallType = CallType.fromRaw(callType)
}

@Keep
@IgnoreExtraProperties
data class IceCandidateDoc(
    @DocumentId val id: String = "",
    val callId: String = "",
    val senderUid: String = "",
    val participantUids: List<String> = emptyList(),
    val sdpMid: String = "",
    val sdpMLineIndex: Int = 0,
    val sdp: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class TurnServerConfig(
    val url: String = "",
    val username: String = "",
    val credential: String = ""
)
