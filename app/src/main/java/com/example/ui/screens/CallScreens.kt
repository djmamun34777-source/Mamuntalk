package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.localization.LocalMamunStrings
import com.example.ui.components.AnimatedVoiceWaveform
import com.example.ui.components.NetworkQualityBadge
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatDurationSeconds
import com.example.ui.theme.MamunBlueDeep
import com.example.ui.theme.MamunBlueMidnight
import com.example.ui.theme.MamunBluePrimary
import com.example.ui.theme.MamunCrimson
import com.example.ui.theme.MamunCyanAccent
import com.example.ui.theme.MamunEmerald
import com.example.viewmodel.ActiveCallUiState
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer

@Composable
fun CallOverlayHost(
    callState: ActiveCallUiState,
    eglBaseContext: EglBase.Context?,
    onAttachLocalRenderer: (SurfaceViewRenderer) -> Unit,
    onDetachLocalRenderer: (SurfaceViewRenderer) -> Unit,
    onAttachRemoteRenderer: (SurfaceViewRenderer) -> Unit,
    onDetachRemoteRenderer: (SurfaceViewRenderer) -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onEndCall: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleVideoMute: () -> Unit,
    onSwitchCamera: () -> Unit
) {
    BackHandler(enabled = true) { /* Keep call screen active on accidental Back press */ }
    val session = callState.session ?: return
    val isVideo = session.parsedType() == CallType.VIDEO
    val isIncomingRinging = !callState.isOutgoing && callState.status in setOf(CallStatus.CALLING, CallStatus.RINGING)

    when {
        isIncomingRinging -> {
            IncomingCallScreen(
                callState = callState,
                onAccept = onAccept,
                onDecline = onDecline
            )
        }
        isVideo && callState.status in setOf(CallStatus.CONNECTED, CallStatus.RECONNECTING) -> {
            ActiveVideoCallScreen(
                callState = callState,
                eglBaseContext = eglBaseContext,
                onAttachLocalRenderer = onAttachLocalRenderer,
                onDetachLocalRenderer = onDetachLocalRenderer,
                onAttachRemoteRenderer = onAttachRemoteRenderer,
                onDetachRemoteRenderer = onDetachRemoteRenderer,
                onToggleMute = onToggleMute,
                onToggleSpeaker = onToggleSpeaker,
                onToggleVideoMute = onToggleVideoMute,
                onSwitchCamera = onSwitchCamera,
                onEndCall = onEndCall
            )
        }
        else -> {
            VoiceAndOutgoingCallScreen(
                callState = callState,
                onToggleMute = onToggleMute,
                onToggleSpeaker = onToggleSpeaker,
                onEndCall = onEndCall
            )
        }
    }
}

@Composable
private fun IncomingCallScreen(
    callState: ActiveCallUiState,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val strings = LocalMamunStrings.current
    val session = callState.session ?: return
    val isVideo = session.parsedType() == CallType.VIDEO

    val pulse = rememberInfiniteTransition(label = "incomingPulse")
    val ringScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse),
        label = "ringScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF1A37F5), Color(0xFF0A1452), MamunBlueMidnight),
                    radius = 1250f
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp)
            .testTag("incoming_call_screen")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(16.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isVideo) Icons.Default.Videocam else Icons.Default.Call,
                            contentDescription = null,
                            tint = MamunCyanAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isVideo) strings.incomingVideoCall else strings.incomingAudioCall,
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(184.dp)
                            .scale(ringScale)
                            .clip(CircleShape)
                            .background(MamunCyanAccent.copy(alpha = 0.22f))
                    )
                    Box(
                        modifier = Modifier
                            .size(152.dp)
                            .clip(CircleShape)
                            .border(3.dp, MamunCyanAccent, CircleShape)
                            .padding(5.dp)
                    ) {
                        UserAvatar(
                            name = session.callerName,
                            avatarData = session.callerAvatar,
                            size = 142.dp
                        )
                    }
                }
                Spacer(Modifier.height(26.dp))
                Text(
                    text = session.callerName,
                    color = Color.White,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = callState.statusMessage ?: session.callerHandle.ifBlank { "MAMUN TALK" },
                    color = if (callState.statusMessage != null) MamunCyanAccent else Color.White.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        shape = CircleShape,
                        color = MamunCrimson,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .size(72.dp)
                            .clickable(onClick = onDecline)
                            .testTag("decline_call_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.CallEnd, contentDescription = strings.decline, tint = Color.White, modifier = Modifier.size(34.dp))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(strings.decline, color = Color.White, style = MaterialTheme.typography.labelLarge)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        shape = CircleShape,
                        color = MamunEmerald,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .size(72.dp)
                            .clickable(onClick = onAccept)
                            .testTag("accept_call_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isVideo) Icons.Default.Videocam else Icons.Default.Call,
                                contentDescription = strings.accept,
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(strings.accept, color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun VoiceAndOutgoingCallScreen(
    callState: ActiveCallUiState,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onEndCall: () -> Unit
) {
    val strings = LocalMamunStrings.current
    val session = callState.session ?: return
    val peerName = if (callState.isOutgoing) session.calleeName else session.callerName
    val peerHandle = if (callState.isOutgoing) session.calleeHandle else session.callerHandle
    val peerAvatar = if (callState.isOutgoing) "" else session.callerAvatar

    val statusText = when (callState.status) {
        CallStatus.CALLING -> strings.calling
        CallStatus.RINGING -> strings.ringing
        CallStatus.CONNECTED -> formatDurationSeconds(callState.durationSeconds)
        CallStatus.RECONNECTING -> strings.reconnecting
        CallStatus.BUSY -> strings.busy
        CallStatus.CALL_ENDED -> strings.callEnded
        CallStatus.CALL_FAILED -> callState.statusMessage ?: strings.callFailed
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF153DF5), MamunBlueDeep, MamunBlueMidnight),
                    radius = 1300f
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
            .testTag("voice_call_screen")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top call status / timer pill + Network Quality
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (callState.status == CallStatus.CONNECTED) {
                        Surface(shape = CircleShape, color = MamunEmerald, modifier = Modifier.size(22.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.PhoneInTalk, null, tint = Color.White, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                    Text(
                        text = statusText,
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("call_status_label")
                    )
                }
                if (callState.status in setOf(CallStatus.CONNECTED, CallStatus.RECONNECTING)) {
                    Spacer(Modifier.height(10.dp))
                    NetworkQualityBadge(callState.networkQuality)
                } else if (callState.status == CallStatus.CALLING && !callState.statusMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = callState.statusMessage,
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Center glowing avatar + waveform
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(156.dp)
                        .clip(CircleShape)
                        .border(3.dp, Brush.linearGradient(listOf(MamunCyanAccent, MamunBluePrimary)), CircleShape)
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    UserAvatar(name = peerName, avatarData = peerAvatar, size = 144.dp)
                }
                Spacer(Modifier.height(22.dp))
                Text(
                    text = peerName,
                    color = Color.White,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = peerHandle.ifBlank { "MAMUN TALK" },
                    color = Color.White.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Hd, null, tint = MamunCyanAccent, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (session.parsedType() == CallType.VIDEO) strings.hdVideoCall else strings.hdVoiceCall,
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
                AnimatedVoiceWaveform(
                    active = callState.status in setOf(CallStatus.CALLING, CallStatus.RINGING, CallStatus.CONNECTED) && !callState.isMuted,
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(44.dp)
                )
            }

            // Bottom Controls
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(bottom = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    CallActionCircle(
                        icon = if (callState.isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                        label = if (callState.isMuted) strings.unmute else strings.mute,
                        active = callState.isMuted,
                        onClick = onToggleMute,
                        tag = "call_mute_button"
                    )
                    CallActionCircle(
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        label = if (callState.isSpeakerOn) strings.speaker else strings.earpiece,
                        active = callState.isSpeakerOn,
                        onClick = onToggleSpeaker,
                        tag = "call_speaker_button"
                    )
                }

                Spacer(Modifier.height(26.dp))

                Surface(
                    shape = CircleShape,
                    color = MamunCrimson,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .size(70.dp)
                        .clickable(onClick = onEndCall)
                        .testTag("end_call_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.CallEnd, contentDescription = strings.endCall, tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveVideoCallScreen(
    callState: ActiveCallUiState,
    eglBaseContext: EglBase.Context?,
    onAttachLocalRenderer: (SurfaceViewRenderer) -> Unit,
    onDetachLocalRenderer: (SurfaceViewRenderer) -> Unit,
    onAttachRemoteRenderer: (SurfaceViewRenderer) -> Unit,
    onDetachRemoteRenderer: (SurfaceViewRenderer) -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleVideoMute: () -> Unit,
    onSwitchCamera: () -> Unit,
    onEndCall: () -> Unit
) {
    val strings = LocalMamunStrings.current
    val session = callState.session ?: return
    val peerName = if (callState.isOutgoing) session.calleeName else session.callerName

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MamunBlueMidnight)
            .testTag("video_call_screen")
    ) {
        // Full-Screen Remote Video Renderer
        if (eglBaseContext != null) {
            WebRtcSurfaceView(
                eglBaseContext = eglBaseContext,
                mirror = false,
                isOverlay = false,
                onReady = onAttachRemoteRenderer,
                onRelease = onDetachRemoteRenderer,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (!callState.hasRemoteVideo) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                UserAvatar(name = peerName, size = 110.dp)
                Spacer(Modifier.height(14.dp))
                Text(peerName, color = Color.White, style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = if (callState.status == CallStatus.RECONNECTING) strings.reconnecting else strings.hdVideoCall,
                    color = Color.White.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // Top Overlay: Timer + Network Quality
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(16.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(MamunEmerald))
                    Text(
                        text = if (callState.status == CallStatus.RECONNECTING) strings.reconnecting
                        else formatDurationSeconds(callState.durationSeconds),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
            NetworkQualityBadge(callState.networkQuality)
        }

        // Picture-in-Picture Local Camera Preview (Top-Right)
        if (eglBaseContext != null && !callState.isVideoMuted) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 68.dp, end = 16.dp)
                    .size(width = 108.dp, height = 152.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(2.dp, MamunCyanAccent, RoundedCornerShape(18.dp))
            ) {
                WebRtcSurfaceView(
                    eglBaseContext = eglBaseContext,
                    mirror = callState.isFrontCamera,
                    isOverlay = true,
                    onReady = onAttachLocalRenderer,
                    onRelease = onDetachLocalRenderer,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Bottom Glass Control Bar
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Color.Black.copy(alpha = 0.56f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 22.dp)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(vertical = 14.dp, horizontal = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CallActionCircle(
                    icon = Icons.Default.Cameraswitch,
                    label = strings.switchCamera,
                    active = false,
                    onClick = onSwitchCamera,
                    tag = "switch_camera_button"
                )
                CallActionCircle(
                    icon = if (callState.isVideoMuted) Icons.Default.VideocamOff else Icons.Default.Videocam,
                    label = strings.video,
                    active = callState.isVideoMuted,
                    onClick = onToggleVideoMute,
                    tag = "toggle_video_button"
                )
                CallActionCircle(
                    icon = if (callState.isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                    label = strings.mute,
                    active = callState.isMuted,
                    onClick = onToggleMute,
                    tag = "video_mute_mic_button"
                )
                CallActionCircle(
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    label = strings.speaker,
                    active = callState.isSpeakerOn,
                    onClick = onToggleSpeaker,
                    tag = "video_speaker_button"
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        shape = CircleShape,
                        color = MamunCrimson,
                        modifier = Modifier
                            .size(54.dp)
                            .clickable(onClick = onEndCall)
                            .testTag("video_end_call_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.CallEnd, contentDescription = strings.endCall, tint = Color.White)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(strings.endCall, color = Color.White, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun CallActionCircle(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = CircleShape,
            color = if (active) Color.White else Color.White.copy(alpha = 0.18f),
            modifier = Modifier
                .size(54.dp)
                .clickable(onClick = onClick)
                .testTag(tag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) MamunBlueDeep else Color.White
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun WebRtcSurfaceView(
    eglBaseContext: EglBase.Context,
    mirror: Boolean,
    isOverlay: Boolean,
    onReady: (SurfaceViewRenderer) -> Unit,
    onRelease: (SurfaceViewRenderer) -> Unit,
    modifier: Modifier = Modifier
) {
    var rendererRef by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    AndroidView(
        factory = { ctx ->
            SurfaceViewRenderer(ctx).apply {
                init(eglBaseContext, null)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setEnableHardwareScaler(true)
                setMirror(mirror)
                setZOrderMediaOverlay(isOverlay)
                rendererRef = this
                onReady(this)
            }
        },
        update = { view ->
            view.setMirror(mirror)
        },
        modifier = modifier
    )
    DisposableEffect(Unit) {
        onDispose {
            rendererRef?.let { renderer ->
                try {
                    onRelease(renderer)
                } catch (_: Exception) {
                }
                try {
                    renderer.release()
                } catch (_: Exception) {
                }
            }
            rendererRef = null
        }
    }
}
