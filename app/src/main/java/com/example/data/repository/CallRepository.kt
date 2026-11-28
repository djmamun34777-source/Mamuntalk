package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.firebase.unwrapFirestoreError
import com.example.data.model.CallDirection
import com.example.data.model.CallSession
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.IceCandidateDoc
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CallRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before placing calls.")

    /**
     * Dedicated real-time listener for incoming calls targeting this user (calleeUid == userId).
     * Requires zero composite indexes and delivers incoming invitations immediately.
     */
    fun observeIncomingCalls(userId: String): Flow<List<CallSession>> = flow {
        val path = "calls"
        emitAll(
            db.collection("calls")
                .whereEqualTo("calleeUid", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val root = unwrapFirestoreError(error)
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(root, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    /**
     * One-shot check for active incoming calls when the app resumes from background.
     */
    suspend fun fetchActiveIncomingCalls(userId: String): Result<List<CallSession>> {
        val path = "calls"
        return try {
            requireUserId()
            val snapshot = db.collection("calls")
                .whereEqualTo("calleeUid", userId)
                .get()
                .await()
            val sessions = snapshot.toObjects(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
            Result.success(sessions)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    fun observeCall(callId: String, userId: String): Flow<CallSession?> = flow {
        val path = "calls/$callId"
        emitAll(
            db.collection("calls").document(callId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val root = unwrapFirestoreError(error)
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(root, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeIceCandidates(callId: String, userId: String): Flow<List<IceCandidateDoc>> = flow {
        val path = "calls/$callId/candidates"
        emitAll(
            db.collection("calls").document(callId).collection("candidates")
                .whereArrayContains("participantUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(IceCandidateDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val root = unwrapFirestoreError(error)
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(root, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    /**
     * Creates a new outgoing call strictly in CALLING state.
     * RINGING is NEVER written by the caller — only the recipient device may write RINGING upon receipt.
     */
    suspend fun createOutgoingCall(
        callId: String,
        callerName: String,
        callerHandle: String,
        callerAvatar: String,
        calleeUid: String,
        calleeName: String,
        calleeHandle: String,
        callType: CallType,
        offerSdp: String = ""
    ): Result<CallSession> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "calls/$callId"
        return try {
            val payload = buildMap<String, Any> {
                put("callerUid", uid)
                put("callerName", callerName.trim().take(60).ifBlank { "Mamun Talk User" })
                put("callerHandle", callerHandle.trim().take(32))
                if (callerAvatar.isNotBlank()) {
                    put("callerAvatar", callerAvatar.take(250_000))
                }
                put("calleeUid", calleeUid)
                put("calleeName", calleeName.trim().take(60).ifBlank { "Contact" })
                put("calleeHandle", calleeHandle.trim().take(32))
                put("participantUids", listOf(uid, calleeUid))
                put("callType", callType.name)
                put("status", CallStatus.CALLING.name)
                put("offerSdp", offerSdp.take(65_536))
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.collection("calls").document(callId).set(payload).await()
            Result.success(
                CallSession(
                    id = callId,
                    callerUid = uid,
                    callerName = callerName,
                    callerHandle = callerHandle,
                    callerAvatar = callerAvatar,
                    calleeUid = calleeUid,
                    calleeName = calleeName,
                    calleeHandle = calleeHandle,
                    participantUids = listOf(uid, calleeUid),
                    callType = callType.name,
                    status = CallStatus.CALLING.name,
                    offerSdp = offerSdp
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Action 0: Caller attaches WebRTC SDP Offer immediately after /calls/{callId} is created
     * so the recipient device starts ringing without waiting on local hardware initialization.
     */
    suspend fun updateCallOffer(callId: String, offerSdp: String): Result<Unit> {
        val path = "calls/$callId"
        return try {
            requireUserId()
            db.collection("calls").document(callId).update(
                mapOf(
                    "offerSdp" to offerSdp.take(65_536),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Invoked ONLY by the recipient device after actually receiving the CALLING invitation.
     */
    suspend fun acknowledgeRinging(callId: String): Result<Unit> {
        val path = "calls/$callId"
        return try {
            requireUserId()
            db.collection("calls").document(callId).update(
                mapOf(
                    "status" to CallStatus.RINGING.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Invoked by callee upon accepting the call with real WebRTC SDP Answer.
     */
    suspend fun acceptCallWithAnswer(callId: String, answerSdp: String): Result<Unit> {
        val path = "calls/$callId"
        return try {
            requireUserId()
            db.collection("calls").document(callId).update(
                mapOf(
                    "status" to CallStatus.CONNECTED.name,
                    "answerSdp" to answerSdp.take(65_536),
                    "connectedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateReconnectingStatus(
        callId: String,
        status: CallStatus,
        offerSdp: String? = null,
        answerSdp: String? = null,
        callType: CallType? = null
    ): Result<Unit> {
        val path = "calls/$callId"
        return try {
            requireUserId()
            val map = buildMap<String, Any> {
                put("status", status.name)
                if (offerSdp != null) put("offerSdp", offerSdp.take(65_536))
                if (answerSdp != null) put("answerSdp", answerSdp.take(65_536))
                if (callType != null) put("callType", callType.name)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.collection("calls").document(callId).update(map).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun terminateCall(callId: String, terminalStatus: CallStatus): Result<Unit> {
        require(terminalStatus in setOf(CallStatus.BUSY, CallStatus.CALL_ENDED, CallStatus.CALL_FAILED))
        val path = "calls/$callId"
        return try {
            requireUserId()
            db.collection("calls").document(callId).update(
                mapOf(
                    "status" to terminalStatus.name,
                    "endedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addIceCandidate(
        callId: String,
        participantUids: List<String>,
        sdpMid: String,
        sdpMLineIndex: Int,
        sdp: String
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docRef = db.collection("calls").document(callId).collection("candidates").document()
        return try {
            docRef.set(
                mapOf(
                    "callId" to callId,
                    "senderUid" to uid,
                    "participantUids" to participantUids,
                    "sdpMid" to sdpMid.take(64),
                    "sdpMLineIndex" to sdpMLineIndex.coerceIn(0, 100),
                    "sdp" to sdp.take(2048),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun recordCallHistory(
        callId: String,
        peerUid: String,
        peerName: String,
        peerHandle: String,
        peerAvatar: String,
        callType: CallType,
        direction: CallDirection,
        status: CallStatus,
        durationSeconds: Long
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val entryRef = db.collection("users").document(uid).collection("call_history").document(callId)
        return try {
            if (entryRef.get().await().exists()) {
                return Result.success(Unit)
            }
            val safeStatus = when (status) {
                CallStatus.CONNECTED, CallStatus.BUSY, CallStatus.CALL_ENDED, CallStatus.CALL_FAILED -> status.name
                else -> if (direction == CallDirection.MISSED) "MISSED" else CallStatus.CALL_ENDED.name
            }
            val payload = buildMap<String, Any> {
                put("callId", callId.take(128))
                put("peerUid", peerUid.take(128))
                put("peerName", peerName.trim().take(60).ifBlank { "Contact" })
                put("peerHandle", peerHandle.trim().take(32))
                if (peerAvatar.isNotBlank()) put("peerAvatar", peerAvatar.take(250_000))
                put("callType", callType.name)
                put("direction", direction.name)
                put("status", safeStatus)
                put("durationSeconds", durationSeconds.coerceIn(0L, 86_400L))
                put("createdAt", FieldValue.serverTimestamp())
            }
            entryRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, entryRef.path)
            Result.failure(e)
        }
    }
}
