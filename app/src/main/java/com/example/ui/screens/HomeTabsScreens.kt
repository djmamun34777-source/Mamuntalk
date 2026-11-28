package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.CallDirection
import com.example.data.model.CallHistoryEntry
import com.example.data.model.CallType
import com.example.data.model.ChatRoom
import com.example.data.model.SavedContact
import com.example.data.model.UiState
import com.example.localization.LocalMamunStrings
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatDateHeader
import com.example.ui.components.formatDurationSeconds
import com.example.ui.components.formatTimestampShort
import com.example.ui.theme.MamunBluePrimary
import com.example.ui.theme.MamunCrimson
import com.example.ui.theme.MamunCyanAccent
import com.example.ui.theme.MamunEmerald

@Composable
fun ChatsTabScreen(
    currentUserId: String,
    chatsState: UiState<List<ChatRoom>>,
    contacts: List<SavedContact>,
    blockedUids: Set<String>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onOpenChat: (ChatRoom) -> Unit,
    onCreateGroup: (groupName: String, members: List<SavedContact>) -> Unit,
    onGoToContacts: () -> Unit
) {
    val strings = LocalMamunStrings.current
    var showCreateGroupDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().testTag("chats_tab_screen")) {
        // Search + New Group Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text(strings.searchPlaceholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("chats_search_input")
            )
            Surface(
                shape = CircleShape,
                color = MamunBluePrimary,
                modifier = Modifier
                    .size(48.dp)
                    .clickable { showCreateGroupDialog = true }
                    .testTag("new_group_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.GroupAdd, contentDescription = strings.newGroup, tint = Color.White)
                }
            }
        }

        when (chatsState) {
            is UiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MamunBluePrimary)
                }
            }
            is UiState.Error -> {
                EmptyStateCard(
                    icon = Icons.AutoMirrored.Filled.Chat,
                    title = "Unable to load chats",
                    subtitle = chatsState.message
                )
            }
            is UiState.Success -> {
                val filtered = chatsState.data.filter { room ->
                    val peerUid = room.peerUidFor(currentUserId)
                    val notBlocked = peerUid == null || peerUid !in blockedUids
                    val matchesQuery = searchQuery.isBlank() ||
                        room.titleFor(currentUserId).contains(searchQuery, ignoreCase = true) ||
                        room.lastMessageText.contains(searchQuery, ignoreCase = true)
                    notBlocked && matchesQuery
                }

                if (filtered.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.AutoMirrored.Filled.Chat,
                        title = strings.noChatsYet,
                        subtitle = strings.noChatsSubtitle,
                        actionLabel = strings.tabContacts,
                        onAction = onGoToContacts
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 88.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }) { room ->
                            ChatRoomRow(
                                room = room,
                                currentUserId = currentUserId,
                                contacts = contacts,
                                onClick = { onOpenChat(room) }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 78.dp, end = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateGroupDialog) {
        CreateGroupDialog(
            contacts = contacts.filter { it.contactUid !in blockedUids },
            onDismiss = { showCreateGroupDialog = false },
            onCreate = { name, selected ->
                showCreateGroupDialog = false
                onCreateGroup(name, selected)
            }
        )
    }
}

@Composable
private fun ChatRoomRow(
    room: ChatRoom,
    currentUserId: String,
    contacts: List<SavedContact>,
    onClick: () -> Unit
) {
    val title = room.titleFor(currentUserId)
    val peerUid = room.peerUidFor(currentUserId)
    val matchedContact = remember(peerUid, contacts) { contacts.firstOrNull { it.contactUid == peerUid } }
    val isGroup = room.chatType == "group"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("chat_item_${room.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isGroup) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MamunBluePrimary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Group, contentDescription = title, tint = MamunBluePrimary, modifier = Modifier.size(28.dp))
            }
        } else {
            UserAvatar(
                name = title,
                avatarData = matchedContact?.avatarData.orEmpty(),
                size = 52.dp,
                showOnlineDot = true,
                online = matchedContact?.online ?: false
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatTimestampShort(room.lastMessageAt ?: room.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                when (room.lastMessageType) {
                    "IMAGE" -> Icon(Icons.Default.Photo, null, tint = MamunEmerald, modifier = Modifier.size(15.dp))
                    "VIDEO" -> Icon(Icons.Default.Videocam, null, tint = MamunBluePrimary, modifier = Modifier.size(15.dp))
                    "VOICE" -> Icon(Icons.Default.Mic, null, tint = MamunCyanAccent, modifier = Modifier.size(15.dp))
                }
                Text(
                    text = room.lastMessageText.ifBlank {
                        if (isGroup) "${room.memberUids.size} members" else "Tap to start chatting"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CreateGroupDialog(
    contacts: List<SavedContact>,
    onDismiss: () -> Unit,
    onCreate: (String, List<SavedContact>) -> Unit
) {
    val strings = LocalMamunStrings.current
    var groupName by remember { mutableStateOf("") }
    val selectedUids = remember { mutableStateListOf<String>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.createGroup, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it.take(80) },
                    label = { Text(strings.groupNameHint) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("group_name_input")
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(strings.selectMembers, style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                if (contacts.isEmpty()) {
                    Text(
                        text = strings.noContactsSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(modifier = Modifier.height(200.dp)) {
                        items(contacts, key = { it.contactUid }) { contact ->
                            val checked = contact.contactUid in selectedUids
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (checked) selectedUids.remove(contact.contactUid)
                                        else selectedUids.add(contact.contactUid)
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        if (it) selectedUids.add(contact.contactUid)
                                        else selectedUids.remove(contact.contactUid)
                                    }
                                )
                                UserAvatar(name = contact.displayName, avatarData = contact.avatarData, size = 34.dp)
                                Spacer(modifier = Modifier.width(10.dp))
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
                    val chosen = contacts.filter { it.contactUid in selectedUids }
                    onCreate(groupName.trim(), chosen)
                },
                enabled = groupName.trim().length >= 2 && selectedUids.isNotEmpty()
            ) {
                Text(strings.createGroup)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
fun CallsTabScreen(
    callHistoryState: UiState<List<CallHistoryEntry>>,
    contacts: List<SavedContact> = emptyList(),
    blockedUids: Set<String> = emptySet(),
    onRedial: (peerUid: String, peerName: String, peerHandle: String, callType: CallType) -> Unit,
    onDeleteEntry: (String) -> Unit,
    onGoToContacts: () -> Unit = {}
) {
    val strings = LocalMamunStrings.current
    var filterIndex by remember { mutableStateOf(0) } // 0 = All, 1 = Missed, 2 = Video
    var showNewCallDialog by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().testTag("calls_tab_screen")) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(strings.filterAll, strings.filterMissed, strings.filterVideo).forEachIndexed { idx, label ->
                    FilterChip(
                        selected = filterIndex == idx,
                        onClick = { filterIndex = idx },
                        label = { Text(label) },
                        modifier = Modifier.testTag("call_filter_$idx")
                    )
                }
            }

            when (callHistoryState) {
                is UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MamunBluePrimary)
                    }
                }
                is UiState.Error -> {
                    EmptyStateCard(Icons.Default.Call, "Unable to load call history", callHistoryState.message)
                }
                is UiState.Success -> {
                    val entries = callHistoryState.data.filter { entry ->
                        when (filterIndex) {
                            1 -> entry.parsedDirection() == CallDirection.MISSED
                            2 -> entry.parsedCallType() == CallType.VIDEO
                            else -> true
                        }
                    }
                    if (entries.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Default.Call,
                            title = strings.noCallsYet,
                            subtitle = strings.noCallsSubtitle,
                            actionLabel = strings.tabContacts,
                            onAction = onGoToContacts
                        )
                    } else {
                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 8.dp, horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(entries, key = { it.id }) { entry ->
                            val dir = entry.parsedDirection()
                            val (dirIcon, dirTint, dirLabel) = when (dir) {
                                CallDirection.INCOMING -> Triple(Icons.AutoMirrored.Filled.CallReceived, MamunEmerald, strings.incoming)
                                CallDirection.OUTGOING -> Triple(Icons.AutoMirrored.Filled.CallMade, MamunBluePrimary, strings.outgoing)
                                CallDirection.MISSED -> Triple(Icons.AutoMirrored.Filled.CallMissed, MamunCrimson, strings.missed)
                            }

                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    UserAvatar(name = entry.peerName, avatarData = entry.peerAvatar, size = 46.dp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.peerName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = if (dir == CallDirection.MISSED) MamunCrimson else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(dirIcon, contentDescription = dirLabel, tint = dirTint, modifier = Modifier.size(15.dp))
                                            Text(
                                                text = buildString {
                                                    append(dirLabel)
                                                    if (entry.durationSeconds > 0) {
                                                        append(" • ")
                                                        append(formatDurationSeconds(entry.durationSeconds))
                                                    }
                                                    append(" • ")
                                                    append(formatDateHeader(entry.createdAt))
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onRedial(entry.peerUid, entry.peerName, entry.peerHandle, CallType.AUDIO) },
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Icon(Icons.Default.Call, contentDescription = "Redial Audio", tint = MamunBluePrimary)
                                    }
                                    IconButton(
                                        onClick = { onRedial(entry.peerUid, entry.peerName, entry.peerHandle, CallType.VIDEO) },
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Icon(Icons.Default.Videocam, contentDescription = "Redial Video", tint = MamunEmerald)
                                    }
                                    IconButton(
                                        onClick = { onDeleteEntry(entry.id) },
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = strings.deleteCallLog, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        item { Spacer(modifier = Modifier.height(84.dp)) }
                    }
                }
            }
        }
        }

        FloatingActionButton(
            onClick = { showNewCallDialog = true },
            containerColor = MamunBluePrimary,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("new_call_fab")
        ) {
            Icon(Icons.Default.Call, contentDescription = strings.tabCalls)
        }
    }

    if (showNewCallDialog) {
        val callableContacts = remember(contacts, blockedUids) {
            contacts.filter { it.contactUid !in blockedUids }
        }
        AlertDialog(
            onDismissRequest = { showNewCallDialog = false },
            title = { Text(strings.tabCalls) },
            text = {
                if (callableContacts.isEmpty()) {
                    Text(
                        text = strings.noContactsSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(modifier = Modifier.height(260.dp)) {
                        items(callableContacts, key = { it.contactUid }) { contact ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UserAvatar(name = contact.displayName, avatarData = contact.avatarData, size = 38.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(contact.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (contact.userHandle.isNotBlank()) {
                                        Text(contact.userHandle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        showNewCallDialog = false
                                        onRedial(contact.contactUid, contact.displayName, contact.userHandle, CallType.AUDIO)
                                    }
                                ) {
                                    Icon(Icons.Default.Call, contentDescription = "Audio Call", tint = MamunBluePrimary)
                                }
                                IconButton(
                                    onClick = {
                                        showNewCallDialog = false
                                        onRedial(contact.contactUid, contact.displayName, contact.userHandle, CallType.VIDEO)
                                    }
                                ) {
                                    Icon(Icons.Default.Videocam, contentDescription = "Video Call", tint = MamunEmerald)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (callableContacts.isEmpty()) {
                    Button(onClick = {
                        showNewCallDialog = false
                        onGoToContacts()
                    }) { Text(strings.tabContacts) }
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewCallDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
fun ContactsTabScreen(
    contactsState: UiState<List<SavedContact>>,
    blockedUids: Set<String>,
    busy: Boolean,
    onSyncContacts: () -> Unit,
    onFindAndAddContact: (String) -> Unit,
    onStartChat: (SavedContact) -> Unit,
    onStartCall: (SavedContact, CallType) -> Unit
) {
    val strings = LocalMamunStrings.current
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onSyncContacts()
    }

    Column(modifier = Modifier.fillMaxSize().testTag("contacts_tab_screen")) {
        // Privacy-preserving sync banner
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(shape = CircleShape, color = MamunBluePrimary.copy(alpha = 0.14f), modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Shield, contentDescription = null, tint = MamunBluePrimary)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.syncContactsTitle, style = MaterialTheme.typography.titleSmall)
                    Text(
                        strings.syncContactsSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.READ_CONTACTS
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) onSyncContacts()
                        else contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MamunBluePrimary),
                    modifier = Modifier.testTag("sync_contacts_button")
                ) {
                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(strings.syncNow, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Search & Add Contact row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(strings.searchPlaceholder) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = CircleShape,
                color = MamunBluePrimary,
                modifier = Modifier
                    .size(48.dp)
                    .clickable { showAddDialog = true }
                    .testTag("add_contact_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PersonAdd, contentDescription = strings.addContact, tint = Color.White)
                }
            }
        }

        when (contactsState) {
            is UiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MamunBluePrimary)
                }
            }
            is UiState.Error -> {
                EmptyStateCard(Icons.Default.PersonAdd, "Unable to load contacts", contactsState.message)
            }
            is UiState.Success -> {
                val visible = contactsState.data.filter { contact ->
                    contact.contactUid !in blockedUids && (
                        searchQuery.isBlank() ||
                            contact.displayName.contains(searchQuery, ignoreCase = true) ||
                            contact.userHandle.contains(searchQuery, ignoreCase = true) ||
                            contact.phoneLabel.contains(searchQuery, ignoreCase = true)
                        )
                }

                if (visible.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Default.PersonAdd,
                        title = strings.noContactsYet,
                        subtitle = strings.noContactsSubtitle,
                        actionLabel = strings.addContact,
                        onAction = { showAddDialog = true }
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(visible, key = { it.contactUid }) { contact ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onStartChat(contact) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UserAvatar(
                                    name = contact.displayName,
                                    avatarData = contact.avatarData,
                                    size = 50.dp,
                                    showOnlineDot = true,
                                    online = contact.online
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = contact.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append(if (contact.online) strings.online else strings.offline)
                                            if (contact.userHandle.isNotBlank()) append(" • ${contact.userHandle}")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (contact.online) MamunEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onStartChat(contact) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Chat", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(
                                    onClick = { onStartCall(contact, CallType.AUDIO) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Call, contentDescription = "Audio Call", tint = MamunBluePrimary)
                                }
                                IconButton(
                                    onClick = { onStartCall(contact, CallType.VIDEO) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Videocam, contentDescription = "Video Call", tint = MamunEmerald)
                                }
                            }
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 78.dp, end = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var input by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(strings.addContact) },
            text = {
                Column {
                    Text(
                        text = strings.addContactHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.take(32) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        placeholder = { Text("+8801712345678 / MT-123456") },
                        modifier = Modifier.fillMaxWidth().testTag("add_contact_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAddDialog = false
                        onFindAndAddContact(input.trim())
                    },
                    enabled = input.trim().length >= 4
                ) {
                    Text(strings.findUser)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
fun EmptyStateCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                shape = CircleShape,
                color = MamunBluePrimary.copy(alpha = 0.12f),
                modifier = Modifier.size(72.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MamunBluePrimary, modifier = Modifier.size(34.dp))
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(18.dp))
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MamunBluePrimary)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}
