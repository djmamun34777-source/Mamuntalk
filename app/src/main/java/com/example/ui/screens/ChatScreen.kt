package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.example.call.VoiceNoteRecorder
import com.example.data.firebase.PhoneHashUtil
import com.example.data.model.CallType
import com.example.data.model.ChatMessage
import com.example.data.model.ChatRoom
import com.example.data.model.MessageStatus
import com.example.data.model.MessageType
import com.example.data.model.SavedContact
import com.example.data.model.UiState
import com.example.localization.LocalMamunStrings
import com.example.ui.components.MamunStickerPack
import com.example.ui.components.MamunStickerView
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatDurationSeconds
import com.example.ui.components.formatTimestampShort
import com.example.ui.theme.MamunBluePrimary
import com.example.ui.theme.MamunCrimson
import com.example.ui.theme.MamunCyanAccent
import com.example.ui.theme.MamunEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val QuickEmojis = listOf(
    "😀", "😂", "❤️", "👍", "🙏", "🔥", "🎉", "😍", "😊", "😢",
    "🤝", "💯", "✨", "📞", "🎥", "🤲", "🌙", "☀️", "🇧🇩", "👏"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
    room: ChatRoom,
    currentUserId: String,
    myDisplayName: String,
    sendReadReceipts: Boolean,
    messagesState: UiState<List<ChatMessage>>,
    availableContacts: List<SavedContact> = emptyList(),
    onBack: () -> Unit,
    onSendText: (String) -> Unit,
    onSendSticker: (String) -> Unit,
    onSendImage: (String) -> Unit,
    onSendVideo: (String?, Long) -> Unit,
    onSendVoice: (String, Long) -> Unit,
    onAcknowledgeMessages: (List<ChatMessage>) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onUpdateGroupInfo: (String, List<SavedContact>) -> Unit = { _, _ -> },
    onShowMessage: (String) -> Unit = {},
    onStartCall: (peerUid: String, peerName: String, callType: CallType) -> Unit,
    onBlockUser: (peerUid: String, peerName: String) -> Unit,
    onReportUser: (peerUid: String, reason: String, details: String) -> Unit
) {
    BackHandler { onBack() }

    val strings = LocalMamunStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val title = room.titleFor(currentUserId)
    val peerUid = room.peerUidFor(currentUserId)
    val isGroup = room.chatType == "group"

    var inputText by remember { mutableStateOf("") }
    var showEmojiStickerTray by remember { mutableStateOf(false) }
    var trayTab by remember { mutableIntStateOf(0) }
    var showMenu by remember { mutableStateOf(false) }
    var selectedMessageForActions by remember { mutableStateOf<ChatMessage?>(null) }
    var lightboxImageBase64 by remember { mutableStateOf<String?>(null) }
    var showGroupInfoDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }

    val voiceRecorder = remember { VoiceNoteRecorder(context) }
    var isRecordingVoice by remember { mutableStateOf(false) }
    var recordingElapsedSec by remember { mutableLongStateOf(0L) }
    var playingVoiceId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { voiceRecorder.release() }
    }

    LaunchedEffect(isRecordingVoice) {
        if (isRecordingVoice) {
            recordingElapsedSec = 0L
            while (isRecordingVoice) {
                delay(1000L)
                recordingElapsedSec += 1L
                if (recordingElapsedSec >= 44L) {
                    isRecordingVoice = false
                    voiceRecorder.stopRecording()?.let { (b64, dur) -> onSendVoice(b64, dur) }
                }
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            isRecordingVoice = voiceRecorder.startRecording()
        }
    }

    // Play-policy compliant Android Photo Picker for Images
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val encoded = withContext(Dispatchers.IO) {
                    PhoneHashUtil.compressImageToBase64(context, uri, maxDimension = 720, quality = 65, maxBase64Length = 300_000)
                }
                if (encoded != null) onSendImage(encoded)
            }
        }
    }

    // Play-policy compliant Android Photo Picker for Videos
    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val (thumb, duration) = withContext(Dispatchers.IO) {
                    PhoneHashUtil.extractVideoThumbnailAndDuration(context, uri)
                }
                onSendVideo(thumb, duration)
            }
        }
    }

    val messages = (messagesState as? UiState.Success)?.data ?: emptyList()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            onAcknowledgeMessages(messages)
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MamunBluePrimary,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        UserAvatar(name = title, size = 38.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(
                                text = if (isGroup) "${room.memberUids.size} members" else "Mamun Talk",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }
                },
                actions = {
                    if (peerUid != null) {
                        IconButton(
                            onClick = { onStartCall(peerUid, title, CallType.AUDIO) },
                            modifier = Modifier.testTag("chat_audio_call_button")
                        ) {
                            Icon(Icons.Default.Call, contentDescription = "Audio Call")
                        }
                        IconButton(
                            onClick = { onStartCall(peerUid, title, CallType.VIDEO) },
                            modifier = Modifier.testTag("chat_video_call_button")
                        ) {
                            Icon(Icons.Default.Videocam, contentDescription = "Video Call")
                        }
                        Box {
                            IconButton(onClick = { showMenu = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = strings.more)
                            }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(strings.blockUser) },
                                    leadingIcon = { Icon(Icons.Default.Block, null, tint = MamunCrimson) },
                                    onClick = {
                                        showMenu = false
                                        onBlockUser(peerUid, title)
                                        onBack()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(strings.reportUser) },
                                    leadingIcon = { Icon(Icons.Default.Report, null, tint = MamunCrimson) },
                                    onClick = {
                                        showMenu = false
                                        showReportDialog = true
                                    }
                                )
                            }
                        }
                    } else if (isGroup) {
                        IconButton(
                            onClick = { showGroupInfoDialog = true },
                            modifier = Modifier.testTag("group_info_button")
                        ) {
                            Icon(Icons.Default.Group, contentDescription = strings.groupInfo)
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .navigationBarsPadding()
                .testTag("chat_detail_screen")
        ) {
            // Message list
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (messagesState) {
                    is UiState.Loading -> {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = MamunBluePrimary)
                    }
                    is UiState.Error -> {
                        Text(
                            text = messagesState.message,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.align(Alignment.Center).padding(24.dp)
                        )
                    }
                    is UiState.Success -> {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(messages, key = { it.id }) { msg ->
                                MessageBubble(
                                    message = msg,
                                    isMine = msg.senderId == currentUserId,
                                    isGroup = isGroup,
                                    isPlayingVoice = playingVoiceId == msg.id,
                                    onTogglePlayVoice = {
                                        if (msg.mediaPayload.isNotBlank()) {
                                            playingVoiceId = if (playingVoiceId == msg.id) null else msg.id
                                            voiceRecorder.playBase64Audio(msg.id, msg.mediaPayload) {
                                                if (playingVoiceId == msg.id) playingVoiceId = null
                                            }
                                        }
                                    },
                                    onOpenImage = { payload ->
                                        lightboxImageBase64 = payload
                                    },
                                    onLongPress = {
                                        if (!msg.deleted && (msg.senderId == currentUserId || msg.text.isNotBlank())) {
                                            selectedMessageForActions = msg
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Emoji & Custom Mamun Talk Sticker Drawer
            if (showEmojiStickerTray) {
                Surface(
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth().height(230.dp)
                ) {
                    Column {
                        TabRow(selectedTabIndex = trayTab) {
                            Tab(selected = trayTab == 0, onClick = { trayTab = 0 }, text = { Text(strings.stickers) })
                            Tab(selected = trayTab == 1, onClick = { trayTab = 1 }, text = { Text(strings.emojis) })
                        }
                        if (trayTab == 0) {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(104.dp),
                                contentPadding = PaddingValues(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(MamunStickerPack, key = { it.id }) { sticker ->
                                    MamunStickerView(
                                        stickerId = sticker.id,
                                        compact = true,
                                        modifier = Modifier.clickable {
                                            onSendSticker(sticker.id)
                                            showEmojiStickerTray = false
                                        }
                                    )
                                }
                            }
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(QuickEmojis) { emoji ->
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clickable { inputText += emoji }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(emoji, fontSize = 24.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Composer bar
            Surface(tonalElevation = 4.dp, shadowElevation = 4.dp) {
                if (isRecordingVoice) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(MamunCrimson))
                            Text(
                                text = "${strings.recordingVoice} ${formatDurationSeconds(recordingElapsedSec)}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MamunCrimson
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = {
                                isRecordingVoice = false
                                voiceRecorder.stopRecording(discard = true)
                            }) {
                                Text(strings.cancel)
                            }
                            Button(
                                onClick = {
                                    isRecordingVoice = false
                                    voiceRecorder.stopRecording(discard = false)?.let { (b64, dur) ->
                                        onSendVoice(b64, dur)
                                    }
                                },
                                shape = CircleShape
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = "Send Voice")
                                Spacer(Modifier.width(4.dp))
                                Text("Send")
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { showEmojiStickerTray = !showEmojiStickerTray },
                            modifier = Modifier.testTag("sticker_emoji_toggle")
                        ) {
                            Icon(
                                Icons.Default.EmojiEmotions,
                                contentDescription = strings.stickers,
                                tint = if (showEmojiStickerTray) MamunBluePrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        ) {
                            Icon(Icons.Default.Photo, contentDescription = strings.photo, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(
                            onClick = {
                                videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            }
                        ) {
                            Icon(Icons.Default.Videocam, contentDescription = strings.videoClip, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = { Text(strings.typeMessage) },
                            shape = RoundedCornerShape(24.dp),
                            maxLines = 4,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_message_input")
                        )

                        Spacer(Modifier.width(6.dp))

                        if (inputText.isNotBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = MamunBluePrimary,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clickable {
                                        val msg = inputText.trim()
                                        inputText = ""
                                        onSendText(msg)
                                    }
                                    .testTag("send_message_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White)
                                }
                            }
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = MamunBluePrimary,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clickable {
                                        val hasMic = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (hasMic) {
                                            isRecordingVoice = voiceRecorder.startRecording()
                                        } else {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                    .testTag("record_voice_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Mic, contentDescription = strings.voiceMessage, tint = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (selectedMessageForActions != null) {
        val targetMsg = selectedMessageForActions!!
        val canCopy = targetMsg.text.isNotBlank() && !targetMsg.deleted
        val canDelete = targetMsg.senderId == currentUserId && !targetMsg.deleted
        AlertDialog(
            onDismissRequest = { selectedMessageForActions = null },
            title = { Text(if (canDelete) strings.deleteMessage else strings.copyMessage) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (canCopy) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Mamun Talk Message", targetMsg.text))
                                    selectedMessageForActions = null
                                    onShowMessage(strings.messageCopied)
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, tint = MamunBluePrimary)
                            Text(strings.copyMessage, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    if (canDelete) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val id = targetMsg.id
                                    selectedMessageForActions = null
                                    onDeleteMessage(id)
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = MamunCrimson)
                            Text(strings.deleteMessageConfirm, style = MaterialTheme.typography.bodyLarge, color = MamunCrimson)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedMessageForActions = null }) { Text(strings.cancel) }
            }
        )
    }

    if (lightboxImageBase64 != null) {
        val bmp = remember(lightboxImageBase64) {
            try {
                val bytes = Base64.decode(lightboxImageBase64!!, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
        Dialog(
            onDismissRequest = { lightboxImageBase64 = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable { lightboxImageBase64 = null },
                contentAlignment = Alignment.Center
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = strings.photo,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(16.dp)
                    )
                }
                IconButton(
                    onClick = { lightboxImageBase64 = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                ) {
                    Icon(Icons.Default.Close, contentDescription = strings.cancel, tint = Color.White)
                }
            }
        }
    }

    if (showGroupInfoDialog && isGroup) {
        var editedName by remember(room.groupName) { mutableStateOf(room.groupName) }
        val nonMembers = remember(availableContacts, room.memberUids) {
            availableContacts.filter { it.contactUid !in room.memberUids }
        }
        val toAddUids = remember { mutableStateListOf<String>() }

        AlertDialog(
            onDismissRequest = { showGroupInfoDialog = false },
            title = { Text(strings.groupInfo) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editedName,
                        onValueChange = { editedName = it.take(80) },
                        label = { Text(strings.renameGroup) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("${strings.groupMembers} (${room.memberUids.size})", style = MaterialTheme.typography.labelLarge)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        room.memberUids.take(8).forEach { uid ->
                            val memberLabel = room.memberNames[uid]?.ifBlank { uid } ?: uid
                            Text("• $memberLabel", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (nonMembers.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(strings.addMembers, style = MaterialTheme.typography.labelLarge)
                        LazyColumn(modifier = Modifier.height(120.dp)) {
                            items(nonMembers, key = { it.contactUid }) { contact ->
                                val checked = contact.contactUid in toAddUids
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (checked) toAddUids.remove(contact.contactUid)
                                            else toAddUids.add(contact.contactUid)
                                        },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = {
                                            if (it) toAddUids.add(contact.contactUid)
                                            else toAddUids.remove(contact.contactUid)
                                        }
                                    )
                                    Text(contact.displayName, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val added = nonMembers.filter { it.contactUid in toAddUids }
                        onUpdateGroupInfo(editedName.trim().ifBlank { room.groupName }, added)
                        showGroupInfoDialog = false
                    }
                ) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showGroupInfoDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showReportDialog && peerUid != null) {
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text(strings.reportUser) },
            text = {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it.take(300) },
                    label = { Text(strings.reportReasonHint) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showReportDialog = false
                        onReportUser(peerUid, "User Report", reason.ifBlank { "Reported from chat" })
                    }
                ) { Text(strings.submitReport) }
            },
            dismissButton = {
                TextButton(onClick = { showReportDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessage,
    isMine: Boolean,
    isGroup: Boolean,
    isPlayingVoice: Boolean,
    onTogglePlayVoice: () -> Unit,
    onOpenImage: (String) -> Unit,
    onLongPress: () -> Unit
) {
    val strings = LocalMamunStrings.current
    val bubbleColor = if (isMine) MamunBluePrimary else MaterialTheme.colorScheme.surfaceVariant
    val textColor = if (isMine) Color.White else MaterialTheme.colorScheme.onSurface

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        if (isGroup && !isMine) {
            Text(
                text = message.senderName,
                style = MaterialTheme.typography.labelSmall,
                color = MamunBluePrimary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 8.dp, bottom = 2.dp)
            )
        }

        if (!message.deleted && message.parsedType() == MessageType.STICKER) {
            Box(
                modifier = Modifier.combinedClickable(
                    onClick = {},
                    onLongClick = onLongPress
                )
            ) {
                MamunStickerView(stickerId = message.stickerId)
            }
        } else {
            Surface(
                color = bubbleColor,
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = if (isMine) 18.dp else 4.dp,
                    bottomEnd = if (isMine) 4.dp else 18.dp
                ),
                modifier = Modifier
                    .widthIn(max = 290.dp)
                    .combinedClickable(onClick = {}, onLongClick = onLongPress)
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    if (message.deleted) {
                        Text(
                            text = strings.messageDeleted,
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic,
                            color = textColor.copy(alpha = 0.72f)
                        )
                    } else {
                        when (message.parsedType()) {
                            MessageType.IMAGE, MessageType.VIDEO -> {
                                val bmp = remember(message.mediaPayload) {
                                    if (message.mediaPayload.isNotBlank()) {
                                        try {
                                            val bytes = Base64.decode(message.mediaPayload, Base64.DEFAULT)
                                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                                        } catch (_: Exception) {
                                            null
                                        }
                                    } else null
                                }
                                if (bmp != null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(180.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                if (message.parsedType() == MessageType.IMAGE && message.mediaPayload.isNotBlank()) {
                                                    onOpenImage(message.mediaPayload)
                                                }
                                            }
                                    ) {
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = "Shared media",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (message.parsedType() == MessageType.VIDEO) {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = Color.Black.copy(alpha = 0.6f),
                                                modifier = Modifier.align(Alignment.Center)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(Icons.Default.PlayArrow, null, tint = Color.White)
                                                    Text(
                                                        text = formatDurationSeconds(message.mediaDurationMs / 1000L),
                                                        color = Color.White,
                                                        style = MaterialTheme.typography.labelMedium
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (message.text.isNotBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(message.text, color = textColor, style = MaterialTheme.typography.bodyLarge)
                                    }
                                } else {
                                    Text(
                                        text = if (message.parsedType() == MessageType.VIDEO) "🎥 ${strings.videoClip}" else "🖼️ ${strings.photo}",
                                        color = textColor,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }

                            MessageType.VOICE -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.clickable(onClick = onTogglePlayVoice)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (isMine) Color.White.copy(alpha = 0.22f) else MamunBluePrimary,
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (isPlayingVoice) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = strings.voiceMessage,
                                                tint = Color.White
                                            )
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = strings.voiceMessage,
                                            color = textColor,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                        Text(
                                            text = formatDurationSeconds((message.mediaDurationMs / 1000L).coerceAtLeast(1L)),
                                            color = textColor.copy(alpha = 0.78f),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }

                            else -> {
                                Text(
                                    text = message.text,
                                    color = textColor,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.align(Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = formatTimestampShort(message.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = textColor.copy(alpha = 0.72f)
                        )
                        if (isMine && !message.deleted) {
                            val st = message.parsedStatus()
                            Icon(
                                imageVector = if (st == MessageStatus.SENT) Icons.Default.Check else Icons.Default.DoneAll,
                                contentDescription = st.name,
                                tint = when (st) {
                                    MessageStatus.READ -> MamunCyanAccent
                                    else -> Color.White.copy(alpha = 0.75f)
                                },
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
