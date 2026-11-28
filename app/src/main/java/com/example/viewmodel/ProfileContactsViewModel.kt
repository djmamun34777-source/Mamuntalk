package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.unwrapFirestoreError
import com.example.data.model.BlockedUser
import com.example.data.model.CallHistoryEntry
import com.example.data.model.SavedContact
import com.example.data.model.TurnServerConfig
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.repository.AppPreferences
import com.example.data.repository.PreferencesRepository
import com.example.data.repository.UserRepository
import com.example.localization.AppLanguage
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProfileContactsViewModel(
    private val userRepository: UserRepository,
    private val preferencesRepository: PreferencesRepository,
    private val currentUserId: String
) : ViewModel() {

    val preferences: StateFlow<AppPreferences> = preferencesRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppPreferences())

    val profileState: StateFlow<UiState<UserProfile?>> = userRepository.observeMyProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreError(error)
            Log.w(TAG, "Profile observe error", root)
            emit(UiState.Error(root.message ?: "Failed to load profile"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val contactsState: StateFlow<UiState<List<SavedContact>>> = userRepository.observeContacts(currentUserId)
        .map<List<SavedContact>, UiState<List<SavedContact>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreError(error)
            Log.w(TAG, "Contacts observe error", root)
            emit(UiState.Error(root.message ?: "Failed to load contacts"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val blockedUsers: StateFlow<List<BlockedUser>> = userRepository.observeBlockedUsers(currentUserId)
        .catch { error ->
            val root = unwrapFirestoreError(error)
            Log.w(TAG, "Blocked list error", root)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val callHistoryState: StateFlow<UiState<List<CallHistoryEntry>>> = userRepository.observeCallHistory(currentUserId)
        .map<List<CallHistoryEntry>, UiState<List<CallHistoryEntry>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreError(error)
            Log.w(TAG, "Call history error", root)
            emit(UiState.Error(root.message ?: "Failed to load call history"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun saveProfile(
        displayName: String,
        rawPhone: String,
        countryCode: String,
        avatarData: String?,
        bio: String = "",
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            _busy.value = true
            val existing = (profileState.value as? UiState.Success)?.data
            val res = userRepository.saveOrUpdateProfile(
                displayName = displayName,
                rawPhoneNumber = rawPhone,
                countryCode = countryCode,
                avatarData = avatarData,
                bio = bio,
                existingProfile = existing
            )
            _busy.value = false
            res.onSuccess {
                _statusBanner.value = "Profile saved"
                onComplete(true)
            }.onFailure { err ->
                _statusBanner.value = err.message ?: "Failed to save profile"
                onComplete(false)
            }
        }
    }

    fun syncDeviceContacts(context: Context) {
        viewModelScope.launch {
            _busy.value = true
            val res = userRepository.syncDeviceContacts(context)
            _busy.value = false
            res.onSuccess { count ->
                _statusBanner.value = if (count > 0) {
                    "Synced $count Mamun Talk contact(s) privately"
                } else {
                    "Contact sync complete — no additional registered contacts found"
                }
            }.onFailure { err ->
                _statusBanner.value = err.message ?: "Contact sync failed"
            }
        }
    }

    fun findAndAddContact(query: String, onFound: (SavedContact) -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            val res = userRepository.findAndAddContact(query)
            _busy.value = false
            res.onSuccess { contact ->
                _statusBanner.value = "Added ${contact.displayName} (${contact.userHandle})"
                onFound(contact)
            }.onFailure { err ->
                _statusBanner.value = err.message ?: "User not found"
            }
        }
    }

    fun updatePrivacy(showOnline: Boolean, sendReadReceipts: Boolean, contactSync: Boolean) {
        viewModelScope.launch {
            val current = (profileState.value as? UiState.Success)?.data
            val res = userRepository.updatePrivacySettings(showOnline, sendReadReceipts, contactSync, current)
            res.onFailure { _statusBanner.value = it.message ?: "Failed to update privacy settings" }
        }
    }

    fun blockUser(uid: String, displayName: String, reason: String = "Blocked by user") {
        viewModelScope.launch {
            val res = userRepository.blockUser(uid, displayName, reason)
            res.onSuccess { _statusBanner.value = "Blocked $displayName" }
                .onFailure { _statusBanner.value = it.message ?: "Failed to block user" }
        }
    }

    fun unblockUser(uid: String) {
        viewModelScope.launch {
            val res = userRepository.unblockUser(uid)
            res.onSuccess { _statusBanner.value = "User unblocked" }
                .onFailure { _statusBanner.value = it.message ?: "Failed to unblock user" }
        }
    }

    fun reportUser(reportedUid: String, reason: String, details: String) {
        viewModelScope.launch {
            val res = userRepository.reportUser(reportedUid, reason, details)
            res.onSuccess { _statusBanner.value = "Report submitted securely" }
                .onFailure { _statusBanner.value = it.message ?: "Failed to submit report" }
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { preferencesRepository.setLanguage(language) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setNotificationsEnabled(enabled) }
    }

    fun setCallVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setCallVibrationEnabled(enabled) }
    }

    fun deleteCallHistoryEntry(entryId: String) {
        viewModelScope.launch {
            userRepository.deleteCallHistoryEntry(entryId)
                .onFailure { _statusBanner.value = it.message ?: "Failed to delete call entry" }
        }
    }

    fun showBanner(message: String) {
        _statusBanner.value = message
    }

    fun setTurnConfig(config: TurnServerConfig) {
        viewModelScope.launch {
            preferencesRepository.setTurnConfig(config)
            _statusBanner.value = "STUN / TURN configuration saved"
        }
    }

    suspend fun markOfflineBeforeSignOut() {
        val current = (profileState.value as? UiState.Success)?.data
        userRepository.setOnlineStatus(false, current)
    }

    fun deleteAccount(onDeleted: () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            val current = (profileState.value as? UiState.Success)?.data
            val res = userRepository.deleteAccountData(current)
            _busy.value = false
            res.onSuccess { onDeleted() }
                .onFailure { _statusBanner.value = it.message ?: "Account deletion failed" }
        }
    }

    private companion object {
        const val TAG = "ProfileContactsVM"
    }
}
