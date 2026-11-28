package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.call.CallForegroundService
import com.example.call.CallNotificationManager
import com.example.call.CallToneEngine
import com.example.call.WebRtcEngine
import com.example.data.firebase.unwrapFirestoreError
import com.example.data.model.CallDirection
import com.example.data.model.CallSession
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.NetworkQuality
import com.example.data.model.TurnServerConfig
import com.example.data.model.UserProfile
import com.example.data.repository.CallRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.PeerConnection
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import java.util.UUID
import kotlin.math.abs

data class ActiveCallUiState(
    val session: CallSession? = null,
    val status: CallStatus = CallStatus.CALL_ENDED,
    val isOutgoing: Boolean = false,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isVideoMuted: Boolean = false,
    val isFrontCamera: Boolean = true,
    val durationSeconds: Long = 0L,
    val networkQuality: NetworkQuality = NetworkQuality.GOOD,
    val hasRemoteVideo: Boolean = false,
    val statusMessage: String? = null
)

class CallViewModel(
    private val appContext: Context,
    private val callRepository: CallRepository,
    private val currentUserId: String
) : ViewModel(), WebRtcEngine.Listener {

    private val toneEngine = CallToneEngine(appContext)
    private val webRtc = WebRtcEngine(appContext, this)

    private val _callState = MutableStateFlow(ActiveCallUiState())
    val callState: StateFlow<ActiveCallUiState> = _callState.asStateFlow()

    private val _callError = MutableStateFlow<String?>(null)
    val callError: StateFlow<String?> = _callError.asStateFlow()

    private val candidateBufferLock = Any()
    private val pendingLocalCandidates = mutableListOf<IceCandidate>()
    private var callDocReady = false

    private var activeCallId: String? = null
    private var activeParticipantUids: List<String> = emptyList()
    private var appliedAnswerSdp: String? = null
    private var appliedOfferSdp: String? = null
    private var isFinishingCall = false
    private var isAcceptingCall = false
    private var iceRestartAttempted = false
    private var initialSnapshotProcessed = false
    private val staleInitialCallIds = mutableSetOf<String>()
    private val processedCandidateIds = mutableSetOf<String>()
    private val handledTerminalCallIds = mutableSetOf<String>()

    private var globalListenerJob: Job? = null
    private var activeCallWatcherJob: Job? = null
    private var iceWatcherJob: Job? = null
    private var timerJob: Job? = null
    private var callTimeoutJob: Job? = null
    private var statsJob: Job? = null
    private var cleanupJob: Job? = null

    private var blockedUidsProvider: () -> Set<String> = { emptySet() }
    private var turnConfigProvider: () -> TurnServerConfig = { TurnServerConfig() }
    private var vibrationEnabledProvider: () -> Boolean = { true }

    init {
        startGlobalIncomingCallObserver()
    }

    fun clearCallError() {
        _callError.value = null
    }

    fun configureProviders(
        blockedUids: () -> Set<String>,
        turnConfig: () -> TurnServerConfig,
        vibrationEnabled: () -> Boolean
    ) {
        blockedUidsProvider = blockedUids
        turnConfigProvider = turnConfig
        vibrationEnabledProvider = vibrationEnabled
    }

    fun getEglBaseContext(): EglBase.Context? = webRtc.getEglBaseContext()

    fun attachLocalRenderer(renderer: SurfaceViewRenderer) {
        webRtc.attachLocalRenderer(renderer)
    }

    fun detachLocalRenderer(renderer: SurfaceViewRenderer) {
        webRtc.detachLocalRenderer(renderer)
    }

    fun attachRemoteRenderer(renderer: SurfaceViewRenderer) {
        webRtc.attachRemoteRenderer(renderer)
    }

    fun detachRemoteRenderer(renderer: SurfaceViewRenderer) {
        webRtc.detachRemoteRenderer(renderer)
    }

    /**
     * Triggered on Activity ON_RESUME to ensure the incoming-call listener is active
     * and immediately catches any ringing invitation that arrived while backgrounded.
     */
    fun refreshIncomingCalls() {
        if (globalListenerJob?.isActive != true) {
            startGlobalIncomingCallObserver()
        }
        if (activeCallId != null) return
        viewModelScope.launch {
            val fetched = callRepository.fetchActiveIncomingCalls(currentUserId)
            val sessions = fetched.getOrNull() ?: return@launch
            processIncomingCandidates(sessions, isLiveUpdate = false)
        }
    }

    /**
     * Global resilient real-time listener dedicated strictly to incoming calls (calleeUid == currentUserId).
     * Live incoming calls arriving after initial load are NEVER dropped due to device clock drift.
     * ONLY writes RINGING when this device genuinely receives a CALLING document.
     */
    private fun startGlobalIncomingCallObserver() {
        globalListenerJob?.cancel()
        initialSnapshotProcessed = false
        globalListenerJob = viewModelScope.launch {
            callRepository.observeIncomingCalls(currentUserId)
                .retryWhen { cause, attempt ->
                    if (cause is CancellationException) {
                        false
                    } else {
                        val root = unwrapFirestoreError(cause)
                        Log.w(TAG, "Incoming call observer retry #${attempt + 1}", root)
                        delay((2000L * (attempt + 1).coerceAtMost(5)))
                        true
                    }
                }
                .catch { error ->
                    val root = unwrapFirestoreError(error)
                    Log.w(TAG, "Incoming call observer terminated", root)
                }
                .collect { sessions ->
                    val isLive = initialSnapshotProcessed
                    if (!initialSnapshotProcessed) {
                        initialSnapshotProcessed = true
                        sessions.forEach { s ->
                            val active = s.parsedStatus() in setOf(CallStatus.CALLING, CallStatus.RINGING)
                            if (!active || !isRecentOnInitialLoad(s)) {
                                staleInitialCallIds.add(s.id)
                            }
                        }
                    }
                    processIncomingCandidates(sessions, isLiveUpdate = isLive)
                }
        }
    }

    private suspend fun processIncomingCandidates(sessions: List<CallSession>, isLiveUpdate: Boolean) {
        val incoming = sessions.firstOrNull { s ->
            s.calleeUid == currentUserId &&
                s.id !in handledTerminalCallIds &&
                s.id !in staleInitialCallIds &&
                s.parsedStatus() in setOf(CallStatus.CALLING, CallStatus.RINGING) &&
                (isLiveUpdate || isRecentOnInitialLoad(s))
        } ?: return

        // Ignore blocked callers
        if (incoming.callerUid in blockedUidsProvider()) {
            handledTerminalCallIds.add(incoming.id)
            callRepository.terminateCall(incoming.id, CallStatus.BUSY)
            return
        }

        // Already in a different active call -> report BUSY
        if (activeCallId != null && activeCallId != incoming.id) {
            handledTerminalCallIds.add(incoming.id)
            callRepository.terminateCall(incoming.id, CallStatus.BUSY)
            return
        }

        if (activeCallId == null) {
            handleIncomingInvitation(incoming)
        }
    }

    private fun isRecentOnInitialLoad(session: CallSession): Boolean {
        val tsSec = (session.updatedAt ?: session.createdAt)?.seconds ?: return true
        val nowSec = System.currentTimeMillis() / 1000L
        // Generous 15-minute tolerance on initial load to avoid breaking phones with minor clock skew
        return abs(nowSec - tsSec) <= 900L
    }

    private suspend fun handleIncomingInvitation(session: CallSession) {
        Log.i(TAG, "Incoming call received: id=${session.id} from=${session.callerName} type=${session.callType}")
        cleanupJob?.cancel()
        isFinishingCall = false
        isAcceptingCall = false
        iceRestartAttempted = false
        activeCallId = session.id
        activeParticipantUids = session.participantUids
        processedCandidateIds.clear()
        appliedAnswerSdp = null
        appliedOfferSdp = null
        synchronized(candidateBufferLock) {
            pendingLocalCandidates.clear()
            callDocReady = true
        }

        _callState.value = ActiveCallUiState(
            session = session,
            status = CallStatus.RINGING,
            isOutgoing = false,
            isSpeakerOn = session.parsedType() == CallType.VIDEO
        )

        // Acknowledge receipt -> transitions caller's screen from CALLING to RINGING!
        if (session.parsedStatus() == CallStatus.CALLING) {
            callRepository.acknowledgeRinging(session.id)
        }

        toneEngine.play(CallToneEngine.ToneType.INCOMING_RINGTONE, vibrate = vibrationEnabledProvider())
        CallNotificationManager.showIncomingCallNotification(
            context = appContext,
            callId = session.id,
            callerName = session.callerName,
            callType = session.parsedType()
        )
        watchActiveCall(session.id)
    }

    /**
     * Instant-Ringing Two-Phase Outgoing Call:
     * 1. Immediately writes /calls/{callId} (status=CALLING) to Firestore so recipient device starts ringing right away.
     * 2. Initializes WebRTC, generates SDP Offer (with 8s timeout), attaches offerSdp via Action 0, and flushes local ICE candidates.
     */
    fun startOutgoingCall(
        myProfile: UserProfile?,
        calleeUid: String,
        calleeName: String,
        calleeHandle: String,
        callType: CallType
    ) {
        if (calleeUid.isBlank() || calleeUid == currentUserId) {
            _callError.value = "Cannot call your own account. Please select another contact."
            return
        }
        if (activeCallId != null && !isFinishingCall) return

        cleanupJob?.cancel()
        isFinishingCall = false
        isAcceptingCall = false
        iceRestartAttempted = false

        viewModelScope.launch {
            val callId = "call_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            activeCallId = callId
            activeParticipantUids = listOf(currentUserId, calleeUid)
            processedCandidateIds.clear()
            appliedAnswerSdp = null
            appliedOfferSdp = null
            synchronized(candidateBufferLock) {
                pendingLocalCandidates.clear()
                callDocReady = false
            }

            val callerName = myProfile?.displayName?.ifBlank { "Mamun Talk User" } ?: "Mamun Talk User"
            val callerHandle = myProfile?.userHandle.orEmpty()
            val callerAvatar = myProfile?.avatarData.orEmpty()

            val draftSession = CallSession(
                id = callId,
                callerUid = currentUserId,
                callerName = callerName,
                callerHandle = callerHandle,
                callerAvatar = callerAvatar,
                calleeUid = calleeUid,
                calleeName = calleeName,
                calleeHandle = calleeHandle,
                participantUids = activeParticipantUids,
                callType = callType.name,
                status = CallStatus.CALLING.name
            )

            _callState.value = ActiveCallUiState(
                session = draftSession,
                status = CallStatus.CALLING,
                isOutgoing = true,
                isSpeakerOn = callType == CallType.VIDEO
            )

            // Phase 1: Create /calls/{callId} IMMEDIATELY so recipient device receives and rings right away!
            val created = callRepository.createOutgoingCall(
                callId = callId,
                callerName = callerName,
                callerHandle = callerHandle,
                callerAvatar = callerAvatar,
                calleeUid = calleeUid,
                calleeName = calleeName,
                calleeHandle = calleeHandle,
                callType = callType,
                offerSdp = ""
            )

            if (created.isFailure) {
                val root = created.exceptionOrNull()?.let { unwrapFirestoreError(it) }
                val msg = root?.message ?: "Call setup failed — check internet connection"
                Log.e(TAG, "createOutgoingCall failed: $msg", root)
                finishCallLocally(CallStatus.CALL_FAILED, msg)
                return@launch
            }

            if (activeCallId != callId || isFinishingCall) return@launch

            synchronized(candidateBufferLock) {
                callDocReady = true
            }
            CallForegroundService.start(appContext, calleeName, "Calling…", callType == CallType.VIDEO)
            watchActiveCall(callId)
            watchIceCandidates(callId)
            startUnansweredTimeout(callId)

            // Phase 2: Initialize WebRTC media & attach SDP offer via Action 0 while recipient is already ringing!
            val started = withContext(Dispatchers.Default) {
                webRtc.startSession(isVideo = callType == CallType.VIDEO, turnConfig = turnConfigProvider())
            }
            if (activeCallId != callId || isFinishingCall) return@launch

            if (!started) {
                val reason = webRtc.lastErrorMessage?.let { "Audio/Video init failed: $it" }
                    ?: "Unable to initialize WebRTC audio/video engine"
                callRepository.terminateCall(callId, CallStatus.CALL_FAILED)
                finishCallLocally(CallStatus.CALL_FAILED, reason)
                return@launch
            }

            val offerSdp = webRtc.createOffer()
            if (activeCallId != callId || isFinishingCall) return@launch

            if (offerSdp.isNullOrBlank()) {
                val reason = webRtc.lastErrorMessage?.let { "Offer error: $it" }
                    ?: "Failed to generate WebRTC offer"
                callRepository.terminateCall(callId, CallStatus.CALL_FAILED)
                finishCallLocally(CallStatus.CALL_FAILED, reason)
                return@launch
            }

            val offerSaved = callRepository.updateCallOffer(callId, offerSdp)
            if (activeCallId != callId || isFinishingCall) return@launch

            if (offerSaved.isFailure) {
                val root = offerSaved.exceptionOrNull()?.let { unwrapFirestoreError(it) }
                val reason = root?.message ?: "Failed to deliver WebRTC offer"
                callRepository.terminateCall(callId, CallStatus.CALL_FAILED)
                finishCallLocally(CallStatus.CALL_FAILED, reason)
                return@launch
            }

            flushBufferedLocalCandidates(callId)
        }
    }

    /**
     * Callee accepts incoming call: initializes WebRTC, waits briefly if offerSdp is still in flight,
     * creates SDP Answer, and writes CONNECTED.
     */
    fun acceptIncomingCall() {
        val session = _callState.value.session ?: return
        val callId = activeCallId ?: return
        if (_callState.value.status == CallStatus.CONNECTED || isAcceptingCall) return
        isAcceptingCall = true

        viewModelScope.launch {
            try {
                toneEngine.stop()
                CallNotificationManager.cancelIncomingCallNotification(appContext)
                _callState.value = _callState.value.copy(statusMessage = "Connecting…")

                val isVideo = session.parsedType() == CallType.VIDEO
                val started = withContext(Dispatchers.Default) {
                    webRtc.startSession(isVideo = isVideo, turnConfig = turnConfigProvider())
                }
                if (activeCallId != callId || isFinishingCall) return@launch

                if (!started) {
                    val reason = webRtc.lastErrorMessage?.let { "Audio/Video init failed: $it" }
                        ?: "WebRTC initialization error"
                    callRepository.terminateCall(callId, CallStatus.CALL_FAILED)
                    finishCallLocally(CallStatus.CALL_FAILED, reason)
                    return@launch
                }

                // Wait up to 8s if caller's Action 0 offerSdp is still arriving
                val offerSdp = waitForOfferSdp(callId)
                if (activeCallId != callId || isFinishingCall) return@launch

                if (offerSdp.isNullOrBlank()) {
                    val reason = "Timed out waiting for caller audio/video offer"
                    callRepository.terminateCall(callId, CallStatus.CALL_FAILED)
                    finishCallLocally(CallStatus.CALL_FAILED, reason)
                    return@launch
                }

                appliedOfferSdp = offerSdp
                val answerSdp = webRtc.createAnswerFromOffer(offerSdp)
                if (activeCallId != callId || isFinishingCall) return@launch

                if (answerSdp.isNullOrBlank()) {
                    val reason = webRtc.lastErrorMessage?.let { "Answer error: $it" }
                        ?: "Failed to create WebRTC answer"
                    callRepository.terminateCall(callId, CallStatus.CALL_FAILED)
                    finishCallLocally(CallStatus.CALL_FAILED, reason)
                    return@launch
                }

                val accepted = callRepository.acceptCallWithAnswer(callId, answerSdp)
                if (activeCallId != callId || isFinishingCall) return@launch

                if (accepted.isFailure) {
                    val root = accepted.exceptionOrNull()?.let { unwrapFirestoreError(it) }
                    val reason = root?.message ?: "Unable to connect call"
                    finishCallLocally(CallStatus.CALL_FAILED, reason)
                    return@launch
                }

                flushBufferedLocalCandidates(callId)
                val latestSession = _callState.value.session ?: session
                CallForegroundService.start(appContext, latestSession.callerName, "Connected", isVideo)
                watchIceCandidates(callId)
                onCallConnected(latestSession)
            } finally {
                isAcceptingCall = false
            }
        }
    }

    private suspend fun waitForOfferSdp(callId: String): String? {
        val currentOffer = _callState.value.session?.offerSdp
        if (!currentOffer.isNullOrBlank()) return currentOffer
        return withTimeoutOrNull(8_000L) {
            _callState.firstOrNull { state ->
                state.session?.id == callId && !state.session.offerSdp.isBlank()
            }?.session?.offerSdp
        }
    }

    fun declineIncomingCall() {
        val callId = activeCallId ?: return
        handledTerminalCallIds.add(callId)
        viewModelScope.launch {
            toneEngine.stop()
            CallNotificationManager.cancelIncomingCallNotification(appContext)
            callRepository.terminateCall(callId, CallStatus.BUSY)
            finishCallLocally(CallStatus.BUSY)
        }
    }

    fun endActiveCall() {
        if (isFinishingCall) {
            dismissFinishedCallImmediately()
            return
        }
        val callId = activeCallId ?: run {
            dismissFinishedCallImmediately()
            return
        }
        handledTerminalCallIds.add(callId)
        viewModelScope.launch {
            callRepository.terminateCall(callId, CallStatus.CALL_ENDED)
            finishCallLocally(CallStatus.CALL_ENDED)
        }
    }

    private fun dismissFinishedCallImmediately() {
        cleanupJob?.cancel()
        cleanupJob = null
        toneEngine.stop()
        activeCallId = null
        activeParticipantUids = emptyList()
        appliedAnswerSdp = null
        appliedOfferSdp = null
        processedCandidateIds.clear()
        isFinishingCall = false
        isAcceptingCall = false
        iceRestartAttempted = false
        _callState.value = ActiveCallUiState()
    }

    fun toggleMute() {
        val next = !_callState.value.isMuted
        webRtc.setMicrophoneMuted(next)
        _callState.value = _callState.value.copy(isMuted = next)
    }

    fun toggleSpeaker() {
        val next = !_callState.value.isSpeakerOn
        webRtc.setSpeakerEnabled(next)
        _callState.value = _callState.value.copy(isSpeakerOn = next)
    }

    fun toggleVideoMute() {
        val next = !_callState.value.isVideoMuted
        webRtc.setVideoMuted(next)
        _callState.value = _callState.value.copy(isVideoMuted = next)
    }

    fun switchCamera() {
        webRtc.switchCamera { front ->
            _callState.value = _callState.value.copy(isFrontCamera = front)
        }
    }

    fun handleNotificationAction(callId: String, action: String) {
        if (activeCallId != callId) return
        when (action) {
            CallNotificationManager.ACTION_ACCEPT_CALL -> acceptIncomingCall()
            CallNotificationManager.ACTION_DECLINE_CALL -> declineIncomingCall()
        }
    }

    private fun watchActiveCall(callId: String) {
        activeCallWatcherJob?.cancel()
        activeCallWatcherJob = viewModelScope.launch {
            callRepository.observeCall(callId, currentUserId)
                .retryWhen { cause, attempt ->
                    if (cause is CancellationException) false
                    else {
                        delay(1500L)
                        attempt < 4
                    }
                }
                .catch { error ->
                    val root = unwrapFirestoreError(error)
                    Log.w(TAG, "Active call watch error", root)
                }
                .collect { session ->
                    if (session == null || activeCallId != callId) return@collect
                    val remoteStatus = session.parsedStatus()
                    val current = _callState.value

                    when (remoteStatus) {
                        CallStatus.RINGING -> {
                            if (current.isOutgoing && current.status == CallStatus.CALLING) {
                                _callState.value = current.copy(
                                    session = session,
                                    status = CallStatus.RINGING,
                                    statusMessage = null
                                )
                                // Play authentic ringback tone ONLY after recipient actually received invitation!
                                toneEngine.play(CallToneEngine.ToneType.OUTGOING_RINGBACK)
                            } else {
                                // Keep callee's session updated so newly-attached offerSdp arrives immediately!
                                _callState.value = current.copy(session = session)
                            }
                        }

                        CallStatus.CONNECTED -> {
                            callTimeoutJob?.cancel()
                            if (current.isOutgoing && session.answerSdp.isNotBlank() && appliedAnswerSdp != session.answerSdp) {
                                appliedAnswerSdp = session.answerSdp
                                val applied = webRtc.applyRemoteAnswer(session.answerSdp)
                                if (applied) {
                                    if (current.status != CallStatus.CONNECTED) {
                                        onCallConnected(session)
                                    } else {
                                        _callState.value = current.copy(
                                            session = session,
                                            status = CallStatus.CONNECTED,
                                            networkQuality = NetworkQuality.GOOD,
                                            statusMessage = null
                                        )
                                    }
                                } else {
                                    finishCallLocally(CallStatus.CALL_FAILED, "Failed to apply remote answer")
                                }
                            } else if (current.status == CallStatus.RECONNECTING) {
                                _callState.value = current.copy(
                                    session = session,
                                    status = CallStatus.CONNECTED,
                                    networkQuality = NetworkQuality.GOOD,
                                    statusMessage = null
                                )
                            } else {
                                _callState.value = current.copy(session = session)
                            }
                        }

                        CallStatus.RECONNECTING -> {
                            _callState.value = current.copy(
                                session = session,
                                status = CallStatus.RECONNECTING,
                                networkQuality = NetworkQuality.RECONNECTING
                            )
                            if (!current.isOutgoing && session.offerSdp.isNotBlank() && session.offerSdp != appliedOfferSdp) {
                                appliedOfferSdp = session.offerSdp
                                val newAnswer = webRtc.createAnswerFromOffer(session.offerSdp)
                                if (!newAnswer.isNullOrBlank()) {
                                    callRepository.updateReconnectingStatus(
                                        callId = callId,
                                        status = CallStatus.CONNECTED,
                                        answerSdp = newAnswer
                                    )
                                }
                            }
                        }

                        CallStatus.BUSY -> finishCallLocally(CallStatus.BUSY)
                        CallStatus.CALL_ENDED -> finishCallLocally(CallStatus.CALL_ENDED)
                        CallStatus.CALL_FAILED -> finishCallLocally(CallStatus.CALL_FAILED)
                        CallStatus.CALLING -> {
                            _callState.value = current.copy(session = session)
                        }
                    }
                }
        }
    }

    private fun watchIceCandidates(callId: String) {
        iceWatcherJob?.cancel()
        iceWatcherJob = viewModelScope.launch {
            callRepository.observeIceCandidates(callId, currentUserId)
                .retryWhen { cause, attempt ->
                    if (cause is CancellationException) false
                    else {
                        delay(1500L)
                        attempt < 4
                    }
                }
                .catch { error ->
                    val root = unwrapFirestoreError(error)
                    Log.w(TAG, "ICE candidate watch error", root)
                }
                .collect { candidates ->
                    for (cand in candidates) {
                        if (cand.senderUid != currentUserId && processedCandidateIds.add(cand.id)) {
                            webRtc.addRemoteIceCandidate(cand.sdpMid, cand.sdpMLineIndex, cand.sdp)
                        }
                    }
                }
        }
    }

    private fun onCallConnected(session: CallSession) {
        toneEngine.stop()
        toneEngine.play(CallToneEngine.ToneType.CALL_CONNECTED)
        _callState.value = _callState.value.copy(
            session = session,
            status = CallStatus.CONNECTED,
            networkQuality = NetworkQuality.GOOD,
            statusMessage = null
        )
        startDurationTimer()
        startNetworkStatsPolling()
    }

    private fun startDurationTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                _callState.value = _callState.value.copy(durationSeconds = _callState.value.durationSeconds + 1L)
            }
        }
    }

    private fun startNetworkStatsPolling() {
        statsJob?.cancel()
        statsJob = viewModelScope.launch {
            while (isActive) {
                delay(3000L)
                webRtc.pollNetworkStats()
            }
        }
    }

    private fun startUnansweredTimeout(callId: String) {
        callTimeoutJob?.cancel()
        callTimeoutJob = viewModelScope.launch {
            delay(45_000L)
            val st = _callState.value.status
            if (activeCallId == callId && st in setOf(CallStatus.CALLING, CallStatus.RINGING)) {
                callRepository.terminateCall(callId, CallStatus.CALL_FAILED)
                val reason = if (st == CallStatus.CALLING) {
                    "Recipient app is not open or offline"
                } else {
                    "No answer"
                }
                finishCallLocally(CallStatus.CALL_FAILED, reason)
            }
        }
    }

    private fun flushBufferedLocalCandidates(callId: String) {
        val toSend = synchronized(candidateBufferLock) {
            callDocReady = true
            val list = pendingLocalCandidates.toList()
            pendingLocalCandidates.clear()
            list
        }
        val participants = activeParticipantUids
        if (participants.size != 2) return
        for (candidate in toSend) {
            sendCandidateToFirestore(callId, participants, candidate)
        }
    }

    private fun sendCandidateToFirestore(
        callId: String,
        participants: List<String>,
        candidate: IceCandidate
    ) {
        if (candidate.sdp.isBlank()) return
        viewModelScope.launch {
            callRepository.addIceCandidate(
                callId = callId,
                participantUids = participants,
                sdpMid = candidate.sdpMid ?: "0",
                sdpMLineIndex = candidate.sdpMLineIndex,
                sdp = candidate.sdp
            )
        }
    }

    private fun finishCallLocally(terminalStatus: CallStatus, message: String? = null) {
        if (isFinishingCall) return
        isFinishingCall = true
        isAcceptingCall = false

        val finishedState = _callState.value
        val session = finishedState.session
        val callId = activeCallId ?: session?.id
        if (callId != null) {
            handledTerminalCallIds.add(callId)
        }

        synchronized(candidateBufferLock) {
            callDocReady = false
            pendingLocalCandidates.clear()
        }

        timerJob?.cancel()
        callTimeoutJob?.cancel()
        statsJob?.cancel()
        activeCallWatcherJob?.cancel()
        iceWatcherJob?.cancel()
        CallNotificationManager.cancelIncomingCallNotification(appContext)
        CallForegroundService.stop(appContext)
        webRtc.closePeerSession()

        when (terminalStatus) {
            CallStatus.BUSY -> toneEngine.play(CallToneEngine.ToneType.BUSY)
            CallStatus.CALL_FAILED -> {
                toneEngine.play(CallToneEngine.ToneType.CALL_FAILED)
                if (!message.isNullOrBlank()) {
                    _callError.value = message
                }
            }
            else -> toneEngine.play(CallToneEngine.ToneType.CALL_ENDED)
        }

        // Persist real call history record
        if (session != null && callId != null) {
            val isOutgoing = session.callerUid == currentUserId
            val direction = when {
                isOutgoing -> CallDirection.OUTGOING
                finishedState.durationSeconds > 0L -> CallDirection.INCOMING
                else -> CallDirection.MISSED
            }
            val peerUid = if (isOutgoing) session.calleeUid else session.callerUid
            val peerName = if (isOutgoing) session.calleeName else session.callerName
            val peerHandle = if (isOutgoing) session.calleeHandle else session.callerHandle
            val peerAvatar = if (isOutgoing) "" else session.callerAvatar

            viewModelScope.launch {
                callRepository.recordCallHistory(
                    callId = callId,
                    peerUid = peerUid,
                    peerName = peerName,
                    peerHandle = peerHandle,
                    peerAvatar = peerAvatar,
                    callType = session.parsedType(),
                    direction = direction,
                    status = terminalStatus,
                    durationSeconds = finishedState.durationSeconds
                )
            }
        }

        _callState.value = finishedState.copy(
            status = terminalStatus,
            statusMessage = message
        )

        val dismissDelay = if (terminalStatus == CallStatus.CALL_FAILED && !message.isNullOrBlank()) 4500L else 1800L
        cleanupJob?.cancel()
        cleanupJob = viewModelScope.launch {
            delay(dismissDelay)
            dismissFinishedCallImmediately()
        }
    }

    // --- WebRtcEngine.Listener callbacks (invoked on WebRTC signaling thread) ---

    override fun onLocalIceCandidate(candidate: IceCandidate) {
        val callId = activeCallId ?: return
        val participants = activeParticipantUids
        if (participants.size != 2 || candidate.sdp.isBlank()) return

        val ready = synchronized(candidateBufferLock) {
            if (!callDocReady) {
                pendingLocalCandidates.add(candidate)
                false
            } else {
                true
            }
        }
        if (ready) {
            sendCandidateToFirestore(callId, participants, candidate)
        }
    }

    override fun onIceConnectionStateChanged(state: PeerConnection.IceConnectionState) {
        val callId = activeCallId ?: return
        viewModelScope.launch {
            val current = _callState.value
            when (state) {
                PeerConnection.IceConnectionState.DISCONNECTED -> {
                    if (current.status == CallStatus.CONNECTED) {
                        _callState.value = current.copy(
                            status = CallStatus.RECONNECTING,
                            networkQuality = NetworkQuality.RECONNECTING
                        )
                        if (current.isOutgoing && !iceRestartAttempted) {
                            iceRestartAttempted = true
                            val restartOffer = webRtc.createOffer(iceRestart = true)
                            if (!restartOffer.isNullOrBlank()) {
                                callRepository.updateReconnectingStatus(
                                    callId = callId,
                                    status = CallStatus.RECONNECTING,
                                    offerSdp = restartOffer
                                )
                            }
                        }
                    }
                }

                PeerConnection.IceConnectionState.CONNECTED,
                PeerConnection.IceConnectionState.COMPLETED -> {
                    iceRestartAttempted = false
                    if (current.status == CallStatus.RECONNECTING) {
                        _callState.value = current.copy(
                            status = CallStatus.CONNECTED,
                            networkQuality = NetworkQuality.EXCELLENT
                        )
                    }
                }

                PeerConnection.IceConnectionState.FAILED -> {
                    if (current.status in setOf(CallStatus.CONNECTED, CallStatus.RECONNECTING)) {
                        if (current.isOutgoing && !iceRestartAttempted) {
                            iceRestartAttempted = true
                            _callState.value = current.copy(
                                status = CallStatus.RECONNECTING,
                                networkQuality = NetworkQuality.RECONNECTING
                            )
                            val restartOffer = webRtc.createOffer(iceRestart = true)
                            if (!restartOffer.isNullOrBlank()) {
                                callRepository.updateReconnectingStatus(
                                    callId = callId,
                                    status = CallStatus.RECONNECTING,
                                    offerSdp = restartOffer
                                )
                            }
                        } else {
                            callRepository.terminateCall(callId, CallStatus.CALL_FAILED)
                            finishCallLocally(
                                CallStatus.CALL_FAILED,
                                "P2P connection failed (network firewall/NAT). Try Wi-Fi or configure a TURN server in Settings."
                            )
                        }
                    }
                }

                else -> Unit
            }
        }
    }

    override fun onRemoteVideoTrackReceived(track: VideoTrack) {
        viewModelScope.launch {
            _callState.value = _callState.value.copy(hasRemoteVideo = true)
        }
    }

    override fun onNetworkQualityUpdated(quality: NetworkQuality) {
        viewModelScope.launch {
            _callState.value = _callState.value.copy(networkQuality = quality)
        }
    }

    override fun onCleared() {
        super.onCleared()
        globalListenerJob?.cancel()
        activeCallWatcherJob?.cancel()
        iceWatcherJob?.cancel()
        timerJob?.cancel()
        callTimeoutJob?.cancel()
        statsJob?.cancel()
        cleanupJob?.cancel()
        toneEngine.stop()
        CallNotificationManager.cancelIncomingCallNotification(appContext)
        CallForegroundService.stop(appContext)
        webRtc.release()
    }

    private companion object {
        const val TAG = "CallVM"
    }
}
