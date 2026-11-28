package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.unwrapFirestoreError
import com.example.data.model.ChatMessage
import com.example.data.model.ChatRoom
import com.example.data.model.MessageType
import com.example.data.model.SavedContact
import com.example.data.model.UiState
import com.example.data.repository.ChatRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val chatRepository: ChatRepository,
    private val currentUserId: String
) : ViewModel() {

    val chatsState: StateFlow<UiState<List<ChatRoom>>> = chatRepository.observeChats(currentUserId)
        .map<List<ChatRoom>, UiState<List<ChatRoom>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreError(error)
            Log.w(TAG, "Chats observe error", root)
            emit(UiState.Error(root.message ?: "Failed to load chats"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _activeChatRoom = MutableStateFlow<ChatRoom?>(null)
    val activeChatRoom: StateFlow<ChatRoom?> = _activeChatRoom.asStateFlow()

    val activeMessagesState: StateFlow<UiState<List<ChatMessage>>> = _activeChatRoom
        .flatMapLatest { room ->
            if (room == null || room.id.isBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                chatRepository.observeMessages(room.id, currentUserId)
                    .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
                    .catch { error ->
                        val root = unwrapFirestoreError(error)
                        Log.w(TAG, "Messages observe error", root)
                        emit(UiState.Error(root.message ?: "Failed to load messages"))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    fun clearError() {
        _chatError.value = null
    }

    fun openChat(room: ChatRoom) {
        _activeChatRoom.value = room
    }

    fun closeChat() {
        _activeChatRoom.value = null
    }

    fun openOrCreateDirectChat(
        myName: String,
        peerUid: String,
        peerName: String,
        onOpened: (ChatRoom) -> Unit
    ) {
        viewModelScope.launch {
            val res = chatRepository.getOrCreateDirectChat(myName, peerUid, peerName)
            res.onSuccess { room ->
                _activeChatRoom.value = room
                onOpened(room)
            }.onFailure { err ->
                _chatError.value = err.message ?: "Unable to open chat"
            }
        }
    }

    fun createGroupChat(
        groupName: String,
        myName: String,
        members: List<SavedContact>,
        onCreated: (ChatRoom) -> Unit
    ) {
        viewModelScope.launch {
            val res = chatRepository.createGroupChat(groupName, myName, members)
            res.onSuccess { room ->
                _activeChatRoom.value = room
                onCreated(room)
            }.onFailure { err ->
                _chatError.value = err.message ?: "Unable to create group"
            }
        }
    }

    fun updateGroupInfo(newGroupName: String, additionalMembers: List<SavedContact>) {
        val room = _activeChatRoom.value ?: return
        viewModelScope.launch {
            val res = chatRepository.updateGroupInfo(room, newGroupName, additionalMembers)
            res.onSuccess { updated ->
                _activeChatRoom.value = updated
            }.onFailure { err ->
                _chatError.value = err.message ?: "Unable to update group"
            }
        }
    }

    fun sendTextMessage(senderName: String, text: String) {
        val room = _activeChatRoom.value ?: return
        if (text.isBlank()) return
        viewModelScope.launch {
            chatRepository.sendMessage(room, senderName, MessageType.TEXT, text = text)
                .onFailure { _chatError.value = it.message ?: "Failed to send message" }
        }
    }

    fun sendSticker(senderName: String, stickerId: String) {
        val room = _activeChatRoom.value ?: return
        viewModelScope.launch {
            chatRepository.sendMessage(room, senderName, MessageType.STICKER, stickerId = stickerId)
                .onFailure { _chatError.value = it.message ?: "Failed to send sticker" }
        }
    }

    fun sendImageMessage(senderName: String, base64Image: String, caption: String = "") {
        val room = _activeChatRoom.value ?: return
        viewModelScope.launch {
            chatRepository.sendMessage(
                chatRoom = room,
                senderName = senderName,
                type = MessageType.IMAGE,
                text = caption,
                mediaPayload = base64Image
            ).onFailure { _chatError.value = it.message ?: "Failed to send image" }
        }
    }

    fun sendVideoMessage(senderName: String, thumbnailBase64: String?, durationMs: Long, caption: String = "") {
        val room = _activeChatRoom.value ?: return
        viewModelScope.launch {
            chatRepository.sendMessage(
                chatRoom = room,
                senderName = senderName,
                type = MessageType.VIDEO,
                text = caption,
                mediaPayload = thumbnailBase64,
                mediaDurationMs = durationMs
            ).onFailure { _chatError.value = it.message ?: "Failed to send video" }
        }
    }

    fun sendVoiceMessage(senderName: String, base64Audio: String, durationMs: Long) {
        val room = _activeChatRoom.value ?: return
        viewModelScope.launch {
            chatRepository.sendMessage(
                chatRoom = room,
                senderName = senderName,
                type = MessageType.VOICE,
                mediaPayload = base64Audio,
                mediaDurationMs = durationMs
            ).onFailure { _chatError.value = it.message ?: "Failed to send voice note" }
        }
    }

    fun acknowledgeReceivedMessages(messages: List<ChatMessage>, sendReadReceipts: Boolean) {
        val room = _activeChatRoom.value ?: return
        if (messages.isEmpty()) return
        viewModelScope.launch {
            chatRepository.markMessagesStatus(room.id, messages, sendReadReceipts)
        }
    }

    fun deleteMessage(messageId: String) {
        val room = _activeChatRoom.value ?: return
        viewModelScope.launch {
            chatRepository.deleteMessageForEveryone(room.id, messageId)
                .onFailure { _chatError.value = it.message ?: "Failed to delete message" }
        }
    }

    private companion object {
        const val TAG = "ChatVM"
    }
}
