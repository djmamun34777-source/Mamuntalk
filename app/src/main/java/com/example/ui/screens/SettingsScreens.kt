package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.call.CallToneEngine
import com.example.data.model.BlockedUser
import com.example.data.model.TurnServerConfig
import com.example.data.model.UserProfile
import com.example.data.repository.AppPreferences
import com.example.localization.AppLanguage
import com.example.localization.LocalMamunStrings
import com.example.ui.components.MamunBrandWordmark
import com.example.ui.components.MamunLogoBadge
import com.example.ui.components.UserAvatar
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MamunAmber
import com.example.ui.theme.MamunBlueDeep
import com.example.ui.theme.MamunBlueMidnight
import com.example.ui.theme.MamunBluePrimary
import com.example.ui.theme.MamunCrimson
import com.example.ui.theme.MamunCyanAccent
import com.example.ui.theme.MamunEmerald

@Composable
fun SettingsTabScreen(
    profile: UserProfile?,
    preferences: AppPreferences,
    blockedCount: Int,
    onEditProfile: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAbout: () -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetThemeMode: (AppThemeMode) -> Unit,
    onSetNotifications: (Boolean) -> Unit,
    onSetCallVibration: (Boolean) -> Unit,
    onShowBanner: (String) -> Unit,
    onSaveTurnConfig: (TurnServerConfig) -> Unit,
    onSignOut: () -> Unit
) {
    val strings = LocalMamunStrings.current
    val context = LocalContext.current
    var showThemeDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showTurnDialog by remember { mutableStateOf(false) }
    var previewingTone by remember { mutableStateOf(false) }
    val tonePreviewEngine = remember(context) { CallToneEngine(context.applicationContext) }

    DisposableEffect(Unit) {
        onDispose { tonePreviewEngine.stop() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("settings_tab_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Profile Header Card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onEditProfile)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UserAvatar(
                        name = profile?.displayName?.ifBlank { "Mamun Talk User" } ?: "Mamun Talk User",
                        avatarData = profile?.avatarData.orEmpty(),
                        size = 64.dp,
                        showOnlineDot = true,
                        online = profile?.online ?: true
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile?.displayName?.ifBlank { "Set up profile" } ?: "Set up profile",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (!profile?.phoneNumber.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = profile.phoneNumber,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MamunAmber.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = strings.unverifiedBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MamunAmber,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        if (!profile?.userHandle.isNullOrBlank()) {
                            Text(
                                text = "ID: ${profile.userHandle}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MamunBluePrimary
                            )
                        }
                    }
                    IconButton(onClick = onEditProfile, modifier = Modifier.testTag("edit_profile_button")) {
                        Icon(Icons.Default.Edit, contentDescription = strings.editProfile, tint = MamunBluePrimary)
                    }
                }

                if (!profile?.userHandle.isNullOrBlank()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        TextButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Mamun Talk ID", profile.userHandle))
                                onShowBanner("${strings.idCopied}: ${profile.userHandle}")
                            },
                            modifier = Modifier.testTag("copy_user_id_button")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.copyId)
                        }
                        TextButton(
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Connect with me on MAMUN TALK! My User ID: ${profile.userHandle}"
                                    )
                                }
                                context.startActivity(Intent.createChooser(shareIntent, strings.shareInvite))
                            },
                            modifier = Modifier.testTag("share_invite_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.shareInvite)
                        }
                    }
                }
            }
        }

        // Settings Group Card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                SettingsRow(
                    icon = Icons.Default.Lock,
                    title = strings.privacySecurity,
                    trailingText = if (blockedCount > 0) "$blockedCount blocked" else null,
                    onClick = onOpenPrivacy,
                    tag = "privacy_settings_row"
                )
                HorizontalDivider(modifier = Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Notifications, null, tint = MamunBluePrimary)
                    Spacer(Modifier.width(16.dp))
                    Text(strings.notifications, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Switch(
                        checked = preferences.notificationsEnabled,
                        onCheckedChange = onSetNotifications
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Vibration, null, tint = MamunBluePrimary)
                    Spacer(Modifier.width(16.dp))
                    Text(strings.callVibration, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Switch(
                        checked = preferences.callVibrationEnabled,
                        onCheckedChange = onSetCallVibration
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant)

                SettingsRow(
                    icon = if (previewingTone) Icons.Default.Stop else Icons.Default.MusicNote,
                    title = strings.previewRingtone,
                    trailingText = if (previewingTone) strings.stopPreview else "MAMUN TALK",
                    onClick = {
                        if (previewingTone) {
                            tonePreviewEngine.stop()
                            previewingTone = false
                        } else {
                            tonePreviewEngine.play(
                                CallToneEngine.ToneType.INCOMING_RINGTONE,
                                vibrate = preferences.callVibrationEnabled
                            )
                            previewingTone = true
                        }
                    },
                    tag = "preview_ringtone_row"
                )
                HorizontalDivider(modifier = Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant)

                SettingsRow(
                    icon = Icons.Default.Brightness6,
                    title = strings.theme,
                    trailingText = when (preferences.themeMode) {
                        AppThemeMode.SYSTEM -> strings.themeSystem
                        AppThemeMode.LIGHT -> strings.themeLight
                        AppThemeMode.DARK -> strings.themeDark
                    },
                    onClick = { showThemeDialog = true },
                    tag = "theme_settings_row"
                )
                HorizontalDivider(modifier = Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant)

                SettingsRow(
                    icon = Icons.Default.Language,
                    title = strings.language,
                    trailingText = preferences.language.nativeName,
                    onClick = { showLanguageDialog = true },
                    tag = "language_settings_row"
                )
                HorizontalDivider(modifier = Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant)

                SettingsRow(
                    icon = Icons.Default.Router,
                    title = strings.networkTurnSettings,
                    trailingText = if (preferences.turnConfig.url.isNotBlank()) "Custom TURN" else "Auto STUN + TURN",
                    onClick = { showTurnDialog = true },
                    tag = "turn_settings_row"
                )
                HorizontalDivider(modifier = Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant)

                SettingsRow(
                    icon = Icons.Default.Info,
                    title = strings.aboutMamunTalk,
                    onClick = onOpenAbout,
                    tag = "about_settings_row"
                )
            }
        }

        // Sign Out Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MamunCrimson.copy(alpha = 0.08f)),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onSignOut)
                .testTag("logout_button")
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = strings.logOut, tint = MamunCrimson)
                Text(
                    text = strings.logOut,
                    style = MaterialTheme.typography.titleMedium,
                    color = MamunCrimson,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(Modifier.height(76.dp))
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text(strings.theme) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        AppThemeMode.SYSTEM to strings.themeSystem,
                        AppThemeMode.LIGHT to strings.themeLight,
                        AppThemeMode.DARK to strings.themeDark
                    ).forEach { (mode, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetThemeMode(mode)
                                    showThemeDialog = false
                                }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                            if (preferences.themeMode == mode) {
                                Text("✓", color = MamunBluePrimary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(strings.language) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetLanguage(lang)
                                    showLanguageDialog = false
                                }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(lang.nativeName, style = MaterialTheme.typography.bodyLarge)
                            if (preferences.language == lang) {
                                Text("✓", color = MamunBluePrimary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showTurnDialog) {
        var url by remember { mutableStateOf(preferences.turnConfig.url) }
        var user by remember { mutableStateOf(preferences.turnConfig.username) }
        var cred by remember { mutableStateOf(preferences.turnConfig.credential) }

        AlertDialog(
            onDismissRequest = { showTurnDialog = false },
            title = { Text(strings.networkTurnSettings) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Built-in STUN & TURN relays are pre-configured automatically for Wi-Fi and mobile data calls. Only fill this in if you want to use your own dedicated TURN server.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("TURN URL (e.g. turn:relay.example.com:3478)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = user,
                        onValueChange = { user = it },
                        label = { Text("TURN Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cred,
                        onValueChange = { cred = it },
                        label = { Text("TURN Credential") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveTurnConfig(TurnServerConfig(url, user, cred))
                    showTurnDialog = false
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showTurnDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    trailingText: String? = null,
    onClick: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MamunBluePrimary)
        Spacer(Modifier.width(16.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        if (trailingText != null) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(4.dp))
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacySettingsScreen(
    profile: UserProfile?,
    blockedUsers: List<BlockedUser>,
    onBack: () -> Unit,
    onUpdatePrivacy: (showOnline: Boolean, sendReadReceipts: Boolean, contactSync: Boolean) -> Unit,
    onUnblock: (String) -> Unit,
    onDeleteAccount: () -> Unit
) {
    BackHandler { onBack() }
    val strings = LocalMamunStrings.current

    var showOnline by remember(profile) { mutableStateOf(profile?.showOnlineStatus ?: true) }
    var readReceipts by remember(profile) { mutableStateOf(profile?.sendReadReceipts ?: true) }
    var contactSync by remember(profile) { mutableStateOf(profile?.contactSyncEnabled ?: true) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MamunBluePrimary,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text(strings.privacySecurity) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .testTag("privacy_settings_screen"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PrivacyToggleRow(strings.showOnlineStatus, showOnline) {
                        showOnline = it
                        onUpdatePrivacy(showOnline, readReceipts, contactSync)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PrivacyToggleRow(strings.readReceipts, readReceipts) {
                        readReceipts = it
                        onUpdatePrivacy(showOnline, readReceipts, contactSync)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PrivacyToggleRow(strings.contactSyncPrivacy, contactSync) {
                        contactSync = it
                        onUpdatePrivacy(showOnline, readReceipts, contactSync)
                    }
                }
            }

            // Blocked Users section
            Text(strings.blockedUsers, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (blockedUsers.isEmpty()) {
                Card(shape = RoundedCornerShape(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Block, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        Text("No blocked users", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                Card(shape = RoundedCornerShape(16.dp)) {
                    Column {
                        blockedUsers.forEachIndexed { idx, blocked ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(blocked.displayName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                TextButton(onClick = { onUnblock(blocked.blockedUid) }) {
                                    Text(strings.unblockUser, color = MamunBluePrimary)
                                }
                            }
                            if (idx < blockedUsers.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Account Deletion
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MamunCrimson.copy(alpha = 0.09f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.DeleteForever, null, tint = MamunCrimson)
                        Text(strings.deleteAccount, style = MaterialTheme.typography.titleMedium, color = MamunCrimson, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(strings.deleteAccountWarning, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { showDeleteConfirm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MamunCrimson),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("delete_account_button")
                    ) {
                        Text(strings.deleteAccount)
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(strings.deleteAccount) },
            text = { Text(strings.deleteAccountWarning) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MamunCrimson)
                ) { Text(strings.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun PrivacyToggleRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onToggle)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutMamunTalkScreen(onBack: () -> Unit) {
    BackHandler { onBack() }
    val strings = LocalMamunStrings.current

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MamunBluePrimary,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text(strings.aboutMamunTalk) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
                .testTag("about_screen"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(listOf(MamunBluePrimary, MamunBlueDeep, MamunBlueMidnight)),
                        shape = RoundedCornerShape(28.dp)
                    )
                    .padding(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    MamunLogoBadge(size = 96.dp)
                    Spacer(Modifier.height(16.dp))
                    MamunBrandWordmark(fontSize = 26, lightOnDark = true)
                    Spacer(Modifier.height(6.dp))
                    Text(strings.tagline, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(14.dp))
                    Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.16f)) {
                        Text(
                            text = "Brand Owner: ${strings.brandOwner}",
                            color = MamunCyanAccent,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Version 1.0.0", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
                }
            }

            Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("About", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(strings.aboutDescription, style = MaterialTheme.typography.bodyMedium)
                }
            }

            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MamunEmerald.copy(alpha = 0.1f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.VerifiedUser, null, tint = MamunEmerald)
                        Text(strings.securityNoteTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(strings.securityNoteBody, style = MaterialTheme.typography.bodySmall)
                }
            }

            Text(
                text = "© 2026 MAMUN TALK • Created & Owned by ${strings.brandOwner}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
