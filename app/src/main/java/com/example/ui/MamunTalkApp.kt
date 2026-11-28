package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.firebase.authStateFlow
import com.example.data.firebase.signOutUser
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.UiState
import com.example.data.repository.AppPreferences
import com.example.data.repository.CallRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.PreferencesRepository
import com.example.data.repository.UserRepository
import com.example.localization.LocalMamunStrings
import com.example.localization.stringsFor
import com.example.ui.components.MamunBrandWordmark
import com.example.ui.screens.AboutMamunTalkScreen
import com.example.ui.screens.AuthWelcomeScreen
import com.example.ui.screens.CallOverlayHost
import com.example.ui.screens.CallsTabScreen
import com.example.ui.screens.ChatDetailScreen
import com.example.ui.screens.ChatsTabScreen
import com.example.ui.screens.ContactsTabScreen
import com.example.ui.screens.PrivacySettingsScreen
import com.example.ui.screens.ProfileSetupScreen
import com.example.ui.screens.SettingsTabScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.theme.MamunBluePrimary
import com.example.ui.theme.MamunTalkTheme
import com.example.viewmodel.CallViewModel
import com.example.viewmodel.ChatViewModel
import com.example.viewmodel.ProfileContactsViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class SecondaryRoute {
    NONE,
    CHAT_DETAIL,
    EDIT_PROFILE,
    PRIVACY,
    ABOUT
}

@Composable
fun MamunTalkRoot(
    pendingCallIntent: Pair<String, String>? = null,
    onConsumedCallIntent: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefsRepo = remember(context) { PreferencesRepository(context.applicationContext) }
    val preferences by prefsRepo.preferencesFlow.collectAsStateWithLifecycle(initialValue = AppPreferences())

    val currentUser by Firebase.auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    var splashDone by remember { mutableStateOf(false) }

    CompositionLocalProvider(LocalMamunStrings provides stringsFor(preferences.language)) {
        MamunTalkTheme(themeMode = preferences.themeMode) {
            when {
                !splashDone -> {
                    SplashScreen(onFinished = { splashDone = true })
                }
                currentUser == null -> {
                    AuthWelcomeScreen(onAuthSuccess = {})
                }
                else -> {
                    val uid = currentUser!!.uid
                    key(uid) {
                        AuthenticatedMamunTalkShell(
                            currentUserId = uid,
                            prefsRepo = prefsRepo,
                            pendingCallIntent = pendingCallIntent,
                            onConsumedCallIntent = onConsumedCallIntent
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedMamunTalkShell(
    currentUserId: String,
    prefsRepo: PreferencesRepository,
    pendingCallIntent: Pair<String, String>?,
    onConsumedCallIntent: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = LocalMamunStrings.current
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val profileVm: ProfileContactsViewModel = viewModel(
        key = "profile_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                ProfileContactsViewModel(UserRepository(db), prefsRepo, currentUserId)
            }
        }
    )

    val chatVm: ChatViewModel = viewModel(
        key = "chat_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                ChatViewModel(ChatRepository(db), currentUserId)
            }
        }
    )

    val callVm: CallViewModel = viewModel(
        key = "call_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                CallViewModel(app.applicationContext, CallRepository(db), currentUserId)
            }
        }
    )

    val preferences by profileVm.preferences.collectAsStateWithLifecycle()
    val profileState by profileVm.profileState.collectAsStateWithLifecycle()
    val contactsState by profileVm.contactsState.collectAsStateWithLifecycle()
    val blockedUsers by profileVm.blockedUsers.collectAsStateWithLifecycle()
    val callHistoryState by profileVm.callHistoryState.collectAsStateWithLifecycle()
    val busy by profileVm.busy.collectAsStateWithLifecycle()
    val statusBanner by profileVm.statusBanner.collectAsStateWithLifecycle()

    val chatsState by chatVm.chatsState.collectAsStateWithLifecycle()
    val activeChatRoom by chatVm.activeChatRoom.collectAsStateWithLifecycle()
    val activeMessagesState by chatVm.activeMessagesState.collectAsStateWithLifecycle()
    val chatError by chatVm.chatError.collectAsStateWithLifecycle()

    val callState by callVm.callState.collectAsStateWithLifecycle()
    val callError by callVm.callError.collectAsStateWithLifecycle()

    val blockedUidSet = remember(blockedUsers) { blockedUsers.map { it.blockedUid }.toSet() }
    val contactsList = (contactsState as? UiState.Success)?.data ?: emptyList()

    LaunchedEffect(blockedUidSet, preferences) {
        callVm.configureProviders(
            blockedUids = { blockedUidSet },
            turnConfig = { preferences.turnConfig },
            vibrationEnabled = { preferences.callVibrationEnabled }
        )
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        callVm.refreshIncomingCalls()
    }

    // Request POST_NOTIFICATIONS on Android 13+ once signed in
    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Runtime permission gate before launching WebRTC outgoing calls
    var pendingCallRequest by remember { mutableStateOf<Triple<String, Pair<String, String>, CallType>?>(null) }
    val callPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val req = pendingCallRequest
        pendingCallRequest = null
        val micOk = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val camOk = req?.third != CallType.VIDEO ||
            grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (req != null && micOk && camOk) {
            val myProfile = (profileState as? UiState.Success)?.data
            callVm.startOutgoingCall(myProfile, req.first, req.second.first, req.second.second, req.third)
        } else if (req != null) {
            profileVm.showBanner(strings.permissionRequiredCall)
        }
    }

    // Runtime permission gate before accepting incoming WebRTC calls
    val acceptCallPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val session = callState.session
        val isVideo = session?.parsedType() == CallType.VIDEO
        val micOk = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val camOk = !isVideo ||
            grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (micOk && camOk) {
            callVm.acceptIncomingCall()
        } else {
            profileVm.showBanner(strings.permissionRequiredCall)
        }
    }

    fun requestAndAcceptIncomingCall() {
        val isVideo = callState.session?.parsedType() == CallType.VIDEO
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (isVideo && ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.CAMERA)
            }
        }
        if (needed.isEmpty()) {
            callVm.acceptIncomingCall()
        } else {
            acceptCallPermLauncher.launch(needed.toTypedArray())
        }
    }

    fun requestAndStartCall(peerUid: String, peerName: String, peerHandle: String, callType: CallType) {
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (callType == CallType.VIDEO && ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.CAMERA)
            }
        }
        if (needed.isEmpty()) {
            val myProfile = (profileState as? UiState.Success)?.data
            callVm.startOutgoingCall(myProfile, peerUid, peerName, peerHandle, callType)
        } else {
            pendingCallRequest = Triple(peerUid, peerName to peerHandle, callType)
            callPermLauncher.launch(needed.toTypedArray())
        }
    }

    LaunchedEffect(pendingCallIntent) {
        if (pendingCallIntent != null) {
            val (callId, action) = pendingCallIntent
            if (action == com.example.call.CallNotificationManager.ACTION_ACCEPT_CALL) {
                requestAndAcceptIncomingCall()
            } else {
                callVm.handleNotificationAction(callId, action)
            }
            onConsumedCallIntent()
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusBanner, chatError, callError) {
        val msg = statusBanner ?: chatError ?: callError
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            profileVm.clearBanner()
            chatVm.clearError()
            callVm.clearCallError()
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var secondaryRoute by remember { mutableStateOf(SecondaryRoute.NONE) }
    var searchQuery by remember { mutableStateOf("") }

    val myProfile = (profileState as? UiState.Success)?.data
    val needsProfileSetup = profileState is UiState.Success &&
        (myProfile == null || secondaryRoute == SecondaryRoute.EDIT_PROFILE)

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            profileState is UiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MamunBluePrimary)
                }
            }
            needsProfileSetup -> {
                ProfileSetupScreen(
                    currentUserId = currentUserId,
                    existingProfile = myProfile,
                    busy = busy,
                    onCancel = if (myProfile != null) {
                        { secondaryRoute = SecondaryRoute.NONE }
                    } else null,
                    onSaveProfile = { name, phone, cc, avatar, bio ->
                        profileVm.saveProfile(name, phone, cc, avatar, bio) { ok ->
                            if (ok) secondaryRoute = SecondaryRoute.NONE
                        }
                    }
                )
            }
            secondaryRoute == SecondaryRoute.CHAT_DETAIL -> {
                val room = activeChatRoom
                if (room != null) {
                    ChatDetailScreen(
                        room = room,
                        currentUserId = currentUserId,
                        myDisplayName = myProfile?.displayName ?: "Me",
                        sendReadReceipts = myProfile?.sendReadReceipts ?: true,
                        messagesState = activeMessagesState,
                        availableContacts = contactsList.filter { it.contactUid !in blockedUidSet },
                        onBack = {
                            chatVm.closeChat()
                            secondaryRoute = SecondaryRoute.NONE
                        },
                        onSendText = { chatVm.sendTextMessage(myProfile?.displayName ?: "Me", it) },
                        onSendSticker = { chatVm.sendSticker(myProfile?.displayName ?: "Me", it) },
                        onSendImage = { chatVm.sendImageMessage(myProfile?.displayName ?: "Me", it) },
                        onSendVideo = { thumb, dur -> chatVm.sendVideoMessage(myProfile?.displayName ?: "Me", thumb, dur) },
                        onSendVoice = { b64, dur -> chatVm.sendVoiceMessage(myProfile?.displayName ?: "Me", b64, dur) },
                        onAcknowledgeMessages = { msgs ->
                            chatVm.acknowledgeReceivedMessages(msgs, myProfile?.sendReadReceipts ?: true)
                        },
                        onDeleteMessage = { chatVm.deleteMessage(it) },
                        onUpdateGroupInfo = { name, added -> chatVm.updateGroupInfo(name, added) },
                        onShowMessage = { profileVm.showBanner(it) },
                        onStartCall = { peerUid, peerName, type ->
                            val peerHandle = contactsList.firstOrNull { it.contactUid == peerUid }?.userHandle.orEmpty()
                            requestAndStartCall(peerUid, peerName, peerHandle, type)
                        },
                        onBlockUser = { uid, name -> profileVm.blockUser(uid, name) },
                        onReportUser = { uid, reason, details -> profileVm.reportUser(uid, reason, details) }
                    )
                } else {
                    secondaryRoute = SecondaryRoute.NONE
                }
            }

            secondaryRoute == SecondaryRoute.PRIVACY -> {
                PrivacySettingsScreen(
                    profile = myProfile,
                    blockedUsers = blockedUsers,
                    onBack = { secondaryRoute = SecondaryRoute.NONE },
                    onUpdatePrivacy = { online, receipts, sync ->
                        profileVm.updatePrivacy(online, receipts, sync)
                    },
                    onUnblock = { profileVm.unblockUser(it) },
                    onDeleteAccount = {
                        profileVm.deleteAccount {
                            signOutUser(credentialManager, scope)
                        }
                    }
                )
            }

            secondaryRoute == SecondaryRoute.ABOUT -> {
                AboutMamunTalkScreen(onBack = { secondaryRoute = SecondaryRoute.NONE })
            }

            else -> {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 600.dp

                    val tabs = listOf(
                        Triple(strings.tabChats, Icons.AutoMirrored.Filled.Chat, Icons.Outlined.ChatBubbleOutline),
                        Triple(strings.tabCalls, Icons.Default.Call, Icons.Outlined.Call),
                        Triple(strings.tabContacts, Icons.Default.Contacts, Icons.Outlined.Contacts),
                        Triple(strings.tabSettings, Icons.Default.Settings, Icons.Outlined.Settings)
                    )

                    Row(modifier = Modifier.fillMaxSize()) {
                        if (useRail) {
                            NavigationRail {
                                tabs.forEachIndexed { idx, (label, filled, outlined) ->
                                    NavigationRailItem(
                                        selected = selectedTab == idx,
                                        onClick = { selectedTab = idx },
                                        icon = { Icon(if (selectedTab == idx) filled else outlined, contentDescription = label) },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }

                        Scaffold(
                            topBar = {
                                TopAppBar(
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = MamunBluePrimary,
                                        titleContentColor = Color.White
                                    ),
                                    title = {
                                        when (selectedTab) {
                                            0 -> MamunBrandWordmark(fontSize = 21, lightOnDark = true)
                                            1 -> Text(strings.tabCalls, style = MaterialTheme.typography.titleLarge)
                                            2 -> Text(strings.tabContacts, style = MaterialTheme.typography.titleLarge)
                                            else -> Text(strings.settingsTitle, style = MaterialTheme.typography.titleLarge)
                                        }
                                    }
                                )
                            },
                            bottomBar = {
                                if (!useRail) {
                                    NavigationBar {
                                        tabs.forEachIndexed { idx, (label, filled, outlined) ->
                                            NavigationBarItem(
                                                selected = selectedTab == idx,
                                                onClick = { selectedTab = idx },
                                                icon = { Icon(if (selectedTab == idx) filled else outlined, contentDescription = label) },
                                                label = { Text(label) }
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                when (selectedTab) {
                                    0 -> ChatsTabScreen(
                                        currentUserId = currentUserId,
                                        chatsState = chatsState,
                                        contacts = contactsList,
                                        blockedUids = blockedUidSet,
                                        searchQuery = searchQuery,
                                        onSearchChange = { searchQuery = it },
                                        onOpenChat = { room ->
                                            chatVm.openChat(room)
                                            secondaryRoute = SecondaryRoute.CHAT_DETAIL
                                        },
                                        onCreateGroup = { groupName, members ->
                                            chatVm.createGroupChat(groupName, myProfile?.displayName ?: "Me", members) {
                                                secondaryRoute = SecondaryRoute.CHAT_DETAIL
                                            }
                                        },
                                        onGoToContacts = { selectedTab = 2 }
                                    )

                                    1 -> CallsTabScreen(
                                        callHistoryState = callHistoryState,
                                        contacts = contactsList,
                                        blockedUids = blockedUidSet,
                                        onRedial = { peerUid, peerName, peerHandle, type ->
                                            requestAndStartCall(peerUid, peerName, peerHandle, type)
                                        },
                                        onDeleteEntry = { profileVm.deleteCallHistoryEntry(it) },
                                        onGoToContacts = { selectedTab = 2 }
                                    )

                                    2 -> ContactsTabScreen(
                                        contactsState = contactsState,
                                        blockedUids = blockedUidSet,
                                        busy = busy,
                                        onSyncContacts = { profileVm.syncDeviceContacts(context) },
                                        onFindAndAddContact = { profileVm.findAndAddContact(it) },
                                        onStartChat = { contact ->
                                            chatVm.openOrCreateDirectChat(
                                                myName = myProfile?.displayName ?: "Me",
                                                peerUid = contact.contactUid,
                                                peerName = contact.displayName
                                            ) {
                                                secondaryRoute = SecondaryRoute.CHAT_DETAIL
                                            }
                                        },
                                        onStartCall = { contact, type ->
                                            requestAndStartCall(contact.contactUid, contact.displayName, contact.userHandle, type)
                                        }
                                    )

                                    else -> SettingsTabScreen(
                                        profile = myProfile,
                                        preferences = preferences,
                                        blockedCount = blockedUsers.size,
                                        onEditProfile = { secondaryRoute = SecondaryRoute.EDIT_PROFILE },
                                        onOpenPrivacy = { secondaryRoute = SecondaryRoute.PRIVACY },
                                        onOpenAbout = { secondaryRoute = SecondaryRoute.ABOUT },
                                        onSetLanguage = { profileVm.setLanguage(it) },
                                        onSetThemeMode = { profileVm.setThemeMode(it) },
                                        onSetNotifications = { profileVm.setNotificationsEnabled(it) },
                                        onSetCallVibration = { profileVm.setCallVibrationEnabled(it) },
                                        onShowBanner = { profileVm.showBanner(it) },
                                        onSaveTurnConfig = { profileVm.setTurnConfig(it) },
                                        onSignOut = {
                                            signOutUser(
                                                credentialManager = credentialManager,
                                                scope = scope,
                                                beforeSignOut = { profileVm.markOfflineBeforeSignOut() }
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Full-Screen Active / Incoming / Outgoing WebRTC Call Overlay
        val activeSession = callState.session
        if (activeSession != null) {
            val needsVideoEgl = activeSession.parsedType() == CallType.VIDEO &&
                callState.status in setOf(CallStatus.CONNECTED, CallStatus.RECONNECTING)
            val eglCtx = remember(needsVideoEgl) {
                if (needsVideoEgl) callVm.getEglBaseContext() else null
            }
            CallOverlayHost(
                callState = callState,
                eglBaseContext = eglCtx,
                onAttachLocalRenderer = { callVm.attachLocalRenderer(it) },
                onDetachLocalRenderer = { callVm.detachLocalRenderer(it) },
                onAttachRemoteRenderer = { callVm.attachRemoteRenderer(it) },
                onDetachRemoteRenderer = { callVm.detachRemoteRenderer(it) },
                onAccept = { requestAndAcceptIncomingCall() },
                onDecline = { callVm.declineIncomingCall() },
                onEndCall = { callVm.endActiveCall() },
                onToggleMute = { callVm.toggleMute() },
                onToggleSpeaker = { callVm.toggleSpeaker() },
                onToggleVideoMute = { callVm.toggleVideoMute() },
                onSwitchCamera = { callVm.switchCamera() }
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 84.dp)
        )
    }
}
