package com.example.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.util.Log
import com.example.data.model.NetworkQuality
import com.example.data.model.TurnServerConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraEnumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SoftwareVideoDecoderFactory
import org.webrtc.SoftwareVideoEncoderFactory
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoDecoderFactory
import org.webrtc.VideoEncoderFactory
import org.webrtc.VideoSink
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Production WebRTC media engine for MAMUN TALK:
 * - Process-safe single PeerConnectionFactory initialization
 * - Hardware-checked AEC, NS, AGC with safe software fallback
 * - Bounded 8s SDP operation timeouts so createOffer/createAnswer can never hang indefinitely
 * - Streamlined 5-server ICE list (Google STUN + Cloudflare STUN + OpenRelay TURN UDP/TCP) + custom TURN override
 * - Remote ICE candidate buffering until setRemoteDescription completes
 * - Proper native WebRTC disposal order (PeerConnection closed BEFORE tracks/sources)
 */
class WebRtcEngine(
    private val context: Context,
    private val listener: Listener
) {
    interface Listener {
        fun onLocalIceCandidate(candidate: IceCandidate)
        fun onIceConnectionStateChanged(state: PeerConnection.IceConnectionState)
        fun onRemoteVideoTrackReceived(track: VideoTrack)
        fun onNetworkQualityUpdated(quality: NetworkQuality)
    }

    private val tag = "MamunWebRtc"
    private val iceLock = Any()

    private var eglBase: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null

    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var remoteVideoTrack: VideoTrack? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null

    private var localSink: VideoSink? = null
    private var remoteSink: VideoSink? = null
    private var isFrontCamera = true
    private var initialized = false
    private var currentIsVideo = false

    private var isRemoteDescriptionSet = false
    private val pendingRemoteCandidates = mutableListOf<IceCandidate>()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null

    @Volatile
    var lastErrorMessage: String? = null
        private set

    fun getEglBaseContext(): EglBase.Context? {
        return eglBase?.eglBaseContext ?: run {
            ensureInitialized()
            eglBase?.eglBaseContext
        }
    }

    @Synchronized
    private fun ensureInitialized() {
        if (initialized && factory != null && eglBase != null) return
        lastErrorMessage = null
        try {
            if (webrtcGlobalsInitialized.compareAndSet(false, true)) {
                val initOptions = PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
                PeerConnectionFactory.initialize(initOptions)
            }

            val egl = eglBase ?: EglBase.create().also { eglBase = it }

            val hwAec = try {
                JavaAudioDeviceModule.isBuiltInAcousticEchoCancelerSupported()
            } catch (_: Throwable) {
                false
            }
            val hwNs = try {
                JavaAudioDeviceModule.isBuiltInNoiseSuppressorSupported()
            } catch (_: Throwable) {
                false
            }

            val audioDeviceModule = JavaAudioDeviceModule.builder(context.applicationContext)
                .setUseHardwareAcousticEchoCanceler(hwAec)
                .setUseHardwareNoiseSuppressor(hwNs)
                .createAudioDeviceModule()

            val encoderFactory: VideoEncoderFactory = try {
                DefaultVideoEncoderFactory(egl.eglBaseContext, true, true)
            } catch (t: Throwable) {
                Log.w(tag, "Falling back to SoftwareVideoEncoderFactory: ${t.message}")
                SoftwareVideoEncoderFactory()
            }
            val decoderFactory: VideoDecoderFactory = try {
                DefaultVideoDecoderFactory(egl.eglBaseContext)
            } catch (t: Throwable) {
                Log.w(tag, "Falling back to SoftwareVideoDecoderFactory: ${t.message}")
                SoftwareVideoDecoderFactory()
            }

            factory = PeerConnectionFactory.builder()
                .setAudioDeviceModule(audioDeviceModule)
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .createPeerConnectionFactory()

            audioDeviceModule.release()
            initialized = factory != null
            if (!initialized) {
                lastErrorMessage = "PeerConnectionFactory returned null"
            }
        } catch (t: Throwable) {
            lastErrorMessage = t.message ?: t.javaClass.simpleName
            Log.e(tag, "WebRTC initialization error", t)
        }
    }

    fun startSession(isVideo: Boolean, turnConfig: TurnServerConfig): Boolean {
        ensureInitialized()
        val pcf = factory ?: run {
            if (lastErrorMessage.isNullOrBlank()) {
                lastErrorMessage = "WebRTC engine failed to initialize"
            }
            return false
        }
        closePeerSession()
        currentIsVideo = isVideo
        lastErrorMessage = null

        configureAudioForCall(speakerOn = isVideo)

        val iceServers = buildList {
            // Optional user-defined dedicated TURN server takes top priority if configured
            if (turnConfig.url.isNotBlank()) {
                val builder = PeerConnection.IceServer.builder(turnConfig.url.trim())
                if (turnConfig.username.isNotBlank()) builder.setUsername(turnConfig.username.trim())
                if (turnConfig.credential.isNotBlank()) builder.setPassword(turnConfig.credential.trim())
                add(builder.createIceServer())
            }
            // Fast public STUN servers (keep total ICE list <= 5-6 for fast PeerConnection setup)
            add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
            add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer())
            add(PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer())

            // Built-in public OpenRelay TURN relays (UDP 80 + TCP 443) for 4G/5G CGNAT & firewalls
            add(
                PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
                    .setUsername("openrelayproject")
                    .setPassword("openrelayproject")
                    .createIceServer()
            )
            add(
                PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443?transport=tcp")
                    .setUsername("openrelayproject")
                    .setPassword("openrelayproject")
                    .createIceServer()
            )
        }

        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            iceTransportsType = PeerConnection.IceTransportsType.ALL
            tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.ENABLED
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            keyType = PeerConnection.KeyType.ECDSA
        }

        val pc = pcf.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) {}

            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                Log.i(tag, "ICE connection state: $state")
                state?.let { listener.onIceConnectionStateChanged(it) }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {}

            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate != null && candidate.sdp.isNotBlank()) {
                    listener.onLocalIceCandidate(candidate)
                }
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(dc: DataChannel?) {}
            override fun onRenegotiationNeeded() {}

            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val track = receiver?.track()
                if (track is VideoTrack) {
                    attachIncomingRemoteVideoTrack(track)
                }
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                if (track is VideoTrack) {
                    attachIncomingRemoteVideoTrack(track)
                }
            }
        }) ?: run {
            lastErrorMessage = "PeerConnection creation failed"
            return false
        }

        peerConnection = pc

        try {
            val audioConstraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
            }
            val aSource = pcf.createAudioSource(audioConstraints)
            audioSource = aSource
            val aTrack = pcf.createAudioTrack("mamun_audio_0", aSource)
            aTrack.setEnabled(true)
            localAudioTrack = aTrack
            pc.addTrack(aTrack, listOf("mamun_stream"))

            if (isVideo) {
                setupLocalVideo(pcf, pc)
            }
            return true
        } catch (t: Throwable) {
            lastErrorMessage = t.message ?: t.javaClass.simpleName
            Log.e(tag, "Failed setting up local media tracks", t)
            closePeerSession()
            return false
        }
    }

    private fun attachIncomingRemoteVideoTrack(track: VideoTrack) {
        remoteVideoTrack = track
        track.setEnabled(true)
        remoteSink?.let { sink ->
            try {
                track.addSink(sink)
            } catch (_: Exception) {
            }
        }
        listener.onRemoteVideoTrackReceived(track)
    }

    private fun setupLocalVideo(pcf: PeerConnectionFactory, pc: PeerConnection) {
        try {
            val enumerator: CameraEnumerator = if (Camera2Enumerator.isSupported(context)) {
                Camera2Enumerator(context)
            } else {
                Camera1Enumerator(false)
            }
            val deviceNames = enumerator.deviceNames
            val frontDevice = deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
            val fallbackDevice = deviceNames.firstOrNull()
            val selectedDevice = frontDevice ?: fallbackDevice ?: return
            isFrontCamera = enumerator.isFrontFacing(selectedDevice)

            val capturer = enumerator.createCapturer(selectedDevice, null) ?: return
            videoCapturer = capturer

            val eglCtx = eglBase?.eglBaseContext ?: return
            val helper = SurfaceTextureHelper.create("MamunCamThread", eglCtx)
            surfaceTextureHelper = helper

            val vSource = pcf.createVideoSource(capturer.isScreencast)
            videoSource = vSource
            capturer.initialize(helper, context.applicationContext, vSource.capturerObserver)
            try {
                capturer.startCapture(1280, 720, 30)
            } catch (_: Exception) {
                capturer.startCapture(640, 480, 24)
            }

            val vTrack = pcf.createVideoTrack("mamun_video_0", vSource)
            vTrack.setEnabled(true)
            localVideoTrack = vTrack
            localSink?.let { vTrack.addSink(it) }
            pc.addTrack(vTrack, listOf("mamun_stream"))
        } catch (t: Throwable) {
            Log.e(tag, "Local camera setup error", t)
        }
    }

    suspend fun createOffer(iceRestart: Boolean = false): String? {
        val pc = peerConnection ?: return null
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (currentIsVideo) "true" else "false"))
            if (iceRestart) {
                mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
            }
        }
        val deferred = CompletableDeferred<SessionDescription?>()
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                deferred.complete(desc)
            }
            override fun onCreateFailure(err: String?) {
                lastErrorMessage = err ?: "createOffer failed"
                Log.e(tag, "createOffer failed: $err")
                deferred.complete(null)
            }
        }, constraints)
        val offer = withTimeoutOrNull(SDP_TIMEOUT_MS) { deferred.await() } ?: run {
            if (lastErrorMessage.isNullOrBlank()) lastErrorMessage = "Timed out creating WebRTC offer"
            return null
        }
        return if (setLocalDescription(offer)) offer.description else null
    }

    suspend fun createAnswerFromOffer(remoteOfferSdp: String): String? {
        val pc = peerConnection ?: return null
        if (remoteOfferSdp.isBlank()) {
            lastErrorMessage = "Remote SDP offer is empty"
            return null
        }
        val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, remoteOfferSdp)
        if (!setRemoteDescription(remoteDesc)) return null

        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (currentIsVideo) "true" else "false"))
        }
        val deferred = CompletableDeferred<SessionDescription?>()
        pc.createAnswer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                deferred.complete(desc)
            }
            override fun onCreateFailure(err: String?) {
                lastErrorMessage = err ?: "createAnswer failed"
                Log.e(tag, "createAnswer failed: $err")
                deferred.complete(null)
            }
        }, constraints)
        val answer = withTimeoutOrNull(SDP_TIMEOUT_MS) { deferred.await() } ?: run {
            if (lastErrorMessage.isNullOrBlank()) lastErrorMessage = "Timed out creating WebRTC answer"
            return null
        }
        return if (setLocalDescription(answer)) answer.description else null
    }

    suspend fun applyRemoteAnswer(answerSdp: String): Boolean {
        if (answerSdp.isBlank()) return false
        val remoteDesc = SessionDescription(SessionDescription.Type.ANSWER, answerSdp)
        return setRemoteDescription(remoteDesc)
    }

    fun addRemoteIceCandidate(sdpMid: String, sdpMLineIndex: Int, sdp: String) {
        if (sdp.isBlank()) return
        val candidate = IceCandidate(sdpMid, sdpMLineIndex, sdp)
        synchronized(iceLock) {
            if (!isRemoteDescriptionSet) {
                pendingRemoteCandidates.add(candidate)
                return
            }
        }
        try {
            peerConnection?.addIceCandidate(candidate)
        } catch (e: Exception) {
            Log.w(tag, "Failed adding remote ICE candidate: ${e.message}")
        }
    }

    private fun flushPendingRemoteCandidates() {
        val queued = synchronized(iceLock) {
            isRemoteDescriptionSet = true
            val copy = pendingRemoteCandidates.toList()
            pendingRemoteCandidates.clear()
            copy
        }
        val pc = peerConnection ?: return
        for (cand in queued) {
            try {
                pc.addIceCandidate(cand)
            } catch (e: Exception) {
                Log.w(tag, "Failed flushing queued ICE candidate: ${e.message}")
            }
        }
    }

    fun attachLocalRenderer(renderer: SurfaceViewRenderer) {
        try {
            localSink?.let { localVideoTrack?.removeSink(it) }
            localSink = renderer
            localVideoTrack?.addSink(renderer)
        } catch (e: Exception) {
            Log.w(tag, "attachLocalRenderer warning: ${e.message}")
        }
    }

    fun detachLocalRenderer(renderer: SurfaceViewRenderer) {
        try {
            if (localSink == renderer) {
                localVideoTrack?.removeSink(renderer)
                localSink = null
            }
        } catch (_: Exception) {
        }
    }

    fun attachRemoteRenderer(renderer: SurfaceViewRenderer) {
        try {
            remoteSink?.let { remoteVideoTrack?.removeSink(it) }
            remoteSink = renderer
            remoteVideoTrack?.addSink(renderer)
        } catch (e: Exception) {
            Log.w(tag, "attachRemoteRenderer warning: ${e.message}")
        }
    }

    fun detachRemoteRenderer(renderer: SurfaceViewRenderer) {
        try {
            if (remoteSink == renderer) {
                remoteVideoTrack?.removeSink(renderer)
                remoteSink = null
            }
        } catch (_: Exception) {
        }
    }

    fun setMicrophoneMuted(muted: Boolean) {
        localAudioTrack?.setEnabled(!muted)
    }

    fun setVideoMuted(muted: Boolean) {
        localVideoTrack?.setEnabled(!muted)
    }

    fun switchCamera(onDone: (Boolean) -> Unit = {}) {
        videoCapturer?.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFront: Boolean) {
                isFrontCamera = isFront
                onDone(isFront)
            }
            override fun onCameraSwitchError(error: String?) {
                Log.w(tag, "Camera switch error: $error")
            }
        })
    }

    fun setSpeakerEnabled(enabled: Boolean) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = audioManager.availableCommunicationDevices
                val target = if (enabled) {
                    devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                } else {
                    devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                }
                if (target != null) {
                    audioManager.setCommunicationDevice(target)
                } else {
                    audioManager.clearCommunicationDevice()
                }
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = enabled
            }
        } catch (e: Exception) {
            Log.w(tag, "Audio route switch warning: ${e.message}")
        }
    }

    fun pollNetworkStats() {
        val pc = peerConnection ?: return
        try {
            pc.getStats { report ->
                var rttMs = -1.0
                for (stats in report.statsMap.values) {
                    if (stats.type == "candidate-pair" && stats.members["state"] == "succeeded") {
                        val rttSec = (stats.members["currentRoundTripTime"] as? Number)?.toDouble()
                        if (rttSec != null) {
                            rttMs = rttSec * 1000.0
                            break
                        }
                    }
                }
                val quality = when {
                    rttMs < 0 -> NetworkQuality.GOOD
                    rttMs <= 120.0 -> NetworkQuality.EXCELLENT
                    rttMs <= 300.0 -> NetworkQuality.GOOD
                    else -> NetworkQuality.POOR
                }
                listener.onNetworkQualityUpdated(quality)
            }
        } catch (_: Exception) {
        }
    }

    private fun configureAudioForCall(speakerOn: Boolean) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener {}
                    .build()
                audioFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(null, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            }
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager.isMicrophoneMute = false
            setSpeakerEnabled(speakerOn)
        } catch (_: Exception) {
        }
    }

    private fun restoreAudioMode() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
            }
            audioManager.mode = AudioManager.MODE_NORMAL
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun closePeerSession() {
        synchronized(iceLock) {
            isRemoteDescriptionSet = false
            pendingRemoteCandidates.clear()
        }
        try {
            localSink?.let {
                try { localVideoTrack?.removeSink(it) } catch (_: Exception) {}
            }
            remoteSink?.let {
                try { remoteVideoTrack?.removeSink(it) } catch (_: Exception) {}
            }
            localSink = null
            remoteSink = null

            try { videoCapturer?.stopCapture() } catch (_: Exception) {}
            try { videoCapturer?.dispose() } catch (_: Exception) {}
            videoCapturer = null

            // IMPORTANT: Close & dispose PeerConnection BEFORE disposing tracks/sources to avoid native crash!
            try { peerConnection?.close() } catch (_: Exception) {}
            try { peerConnection?.dispose() } catch (_: Exception) {}
            peerConnection = null

            try { localVideoTrack?.dispose() } catch (_: Exception) {}
            localVideoTrack = null
            remoteVideoTrack = null

            try { videoSource?.dispose() } catch (_: Exception) {}
            videoSource = null

            try { surfaceTextureHelper?.dispose() } catch (_: Exception) {}
            surfaceTextureHelper = null

            try { localAudioTrack?.dispose() } catch (_: Exception) {}
            localAudioTrack = null

            try { audioSource?.dispose() } catch (_: Exception) {}
            audioSource = null
        } catch (e: Exception) {
            Log.w(tag, "Error closing peer session: ${e.message}")
        } finally {
            restoreAudioMode()
        }
    }

    fun release() {
        closePeerSession()
        try {
            factory?.dispose()
            factory = null
            eglBase?.release()
            eglBase = null
            initialized = false
        } catch (_: Exception) {
        }
    }

    private suspend fun setLocalDescription(desc: SessionDescription): Boolean {
        val pc = peerConnection ?: return false
        val deferred = CompletableDeferred<Boolean>()
        pc.setLocalDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() { deferred.complete(true) }
            override fun onSetFailure(err: String?) {
                lastErrorMessage = err ?: "setLocalDescription failed"
                Log.e(tag, "setLocalDescription failed: $err")
                deferred.complete(false)
            }
        }, desc)
        return withTimeoutOrNull(SDP_TIMEOUT_MS) { deferred.await() } ?: run {
            if (lastErrorMessage.isNullOrBlank()) lastErrorMessage = "Timed out setting local description"
            false
        }
    }

    private suspend fun setRemoteDescription(desc: SessionDescription): Boolean {
        val pc = peerConnection ?: return false
        val deferred = CompletableDeferred<Boolean>()
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                flushPendingRemoteCandidates()
                deferred.complete(true)
            }
            override fun onSetFailure(err: String?) {
                lastErrorMessage = err ?: "setRemoteDescription failed"
                Log.e(tag, "setRemoteDescription failed: $err")
                deferred.complete(false)
            }
        }, desc)
        return withTimeoutOrNull(SDP_TIMEOUT_MS) { deferred.await() } ?: run {
            if (lastErrorMessage.isNullOrBlank()) lastErrorMessage = "Timed out setting remote description"
            false
        }
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(err: String?) {}
        override fun onSetFailure(err: String?) {}
    }

    private companion object {
        private const val SDP_TIMEOUT_MS = 8_000L
        private val webrtcGlobalsInitialized = AtomicBoolean(false)
    }
}
