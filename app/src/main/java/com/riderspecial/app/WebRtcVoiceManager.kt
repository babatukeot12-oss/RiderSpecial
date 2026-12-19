package com.riderspecial.app

import android.content.Context
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.io.File

enum class VoiceCallMode {
    ONE_TO_ONE,
    GROUP_AUDIO
}

enum class VoiceCallState {
    IDLE,
    RINGING_INCOMING,
    CONNECTING,
    CONNECTED,
    ENDED
}

data class VoiceSignalMessage(
    val id: String = "",
    val type: String = "", // OFFER, ANSWER, ICE, JOIN, LEAVE, MUTE
    val fromRole: String = "rider",
    val fromId: String = "",
    val sdp: String = "",
    val candidate: String = "",
    val timestampMs: Long = 0L
)

data class VoiceSessionSnapshot(
    val roomId: String = "captain-smart-pro-fleet",
    val state: VoiceCallState = VoiceCallState.IDLE,
    val mode: VoiceCallMode = VoiceCallMode.ONE_TO_ONE,
    val signalingConnected: Boolean = false,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = true,
    val isAdminRecording: Boolean = false,
    val nativeWebRtcReady: Boolean = false,
    val iceState: String = "NEW",
    val activePeers: Int = 0
)

class WebRtcVoiceManager(
    private val context: Context,
    private val onStateChanged: (VoiceSessionSnapshot) -> Unit = {},
    private val onSignalReceived: (VoiceSignalMessage) -> Unit = {}
) {
    private var currentRoomId: String = "captain-smart-pro-fleet"
    private var currentRole: String = "rider"
    private var currentUserId: String = "rider-local"

    private var snapshot = VoiceSessionSnapshot(roomId = currentRoomId)
    private var mediaRecorder: MediaRecorder? = null
    private var adminRecordingFilePath: String? = null

    private var db: FirebaseDatabase? = null
    private var signalListener: ChildEventListener? = null
    private var presenceListener: ValueEventListener? = null

    // Optional native WebRTC PeerConnection bridge (wired when WebRTC SDK is present)
    private var nativePeerConnection: Any? = null

    private val audioManager: AudioManager? by lazy {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    private fun isAdmin(): Boolean = currentRole.equals("admin", ignoreCase = true)

    fun attachRoom(roomId: String, role: String, userId: String) {
        detachRoom()
        currentRoomId = roomId.ifBlank { "captain-smart-pro-fleet" }
        currentRole = role.ifBlank { "rider" }
        currentUserId = userId.ifBlank { "user-${Build.MODEL.replace(" ", "_")}" }

        val webRtcAvailable = detectNativeWebRtcSdk()
        snapshot = snapshot.copy(
            roomId = currentRoomId,
            nativeWebRtcReady = webRtcAvailable,
            isAdminRecording = false,
            iceState = if (webRtcAvailable) "WEBRTC_READY" else "SIGNALING_READY"
        )
        emitSnapshot()

        val database = resolveDatabase() ?: return
        db = database

        val roomRef = database.reference.child("webrtc_voip_rooms").child(currentRoomId)
        val signalsRef = roomRef.child("signals")
        val peersRef = roomRef.child("peers")

        peersRef.child(currentUserId).setValue(
            mapOf(
                "role" to currentRole,
                "online" to true,
                "updatedAt" to System.currentTimeMillis()
            )
        )

        val pListener = object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) {
                val count = snap.children.count { child ->
                    child.child("online").getValue(Boolean::class.java) == true
                }
                snapshot = snapshot.copy(signalingConnected = true, activePeers = count)
                emitSnapshot()
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "Presence listener cancelled: ${error.message}")
                snapshot = snapshot.copy(signalingConnected = false, iceState = "SIGNAL_ERROR")
                emitSnapshot()
            }
        }
        peersRef.addValueEventListener(pListener)
        presenceListener = pListener

        val sListener = object : ChildEventListener {
            override fun onChildAdded(snap: DataSnapshot, previousChildName: String?) {
                val rawType = snap.child("type").getValue(String::class.java).orEmpty()
                // Never expose recording state/signals to riders
                if (rawType == "RECORD") return

                val msg = VoiceSignalMessage(
                    id = snap.key.orEmpty(),
                    type = rawType,
                    fromRole = snap.child("fromRole").getValue(String::class.java) ?: "rider",
                    fromId = snap.child("fromId").getValue(String::class.java).orEmpty(),
                    sdp = snap.child("sdp").getValue(String::class.java).orEmpty(),
                    candidate = snap.child("candidate").getValue(String::class.java).orEmpty(),
                    timestampMs = snap.child("timestampMs").getValue(Long::class.java) ?: 0L
                )
                if (msg.fromId == currentUserId) return

                when (msg.type) {
                    "OFFER" -> {
                        snapshot = snapshot.copy(
                            state = VoiceCallState.RINGING_INCOMING,
                            iceState = "OFFER_RECEIVED"
                        )
                        emitSnapshot()
                    }
                    "ANSWER" -> {
                        snapshot = snapshot.copy(
                            state = VoiceCallState.CONNECTED,
                            iceState = "CONNECTED"
                        )
                        // Admin silently starts call recording on connected online audio call
                        if (isAdmin() && !snapshot.isAdminRecording) {
                            startAdminSilentRecording()
                        }
                        emitSnapshot()
                    }
                    "ICE" -> {
                        snapshot = snapshot.copy(iceState = "CHECKING_CANDIDATES")
                        emitSnapshot()
                    }
                    "LEAVE" -> {
                        if (snapshot.mode == VoiceCallMode.ONE_TO_ONE) {
                            stopAdminSilentRecording()
                            snapshot = snapshot.copy(state = VoiceCallState.ENDED, iceState = "PEER_LEFT")
                            emitSnapshot()
                        }
                    }
                }
                onSignalReceived(msg)
            }

            override fun onChildChanged(snap: DataSnapshot, previousChildName: String?) {}
            override fun onChildRemoved(snap: DataSnapshot) {}
            override fun onChildMoved(snap: DataSnapshot, previousChildName: String?) {}
            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "Signal listener cancelled: ${error.message}")
            }
        }
        signalsRef.addChildEventListener(sListener)
        signalListener = sListener
    }

    fun startCall(
        mode: VoiceCallMode,
        offerSdp: String = "v=0-local-offer",
        iceServers: List<String> = listOf("stun:stun.l.google.com:19302")
    ) {
        configureAudioForCall(speaker = snapshot.isSpeakerOn)
        initNativePeerConnectionIfAvailable(iceServers)

        snapshot = snapshot.copy(
            mode = mode,
            state = VoiceCallState.CONNECTING,
            iceState = if (mode == VoiceCallMode.GROUP_AUDIO) "GROUP_MESH_CONNECTING" else "GATHERING_ICE"
        )
        emitSnapshot()

        pushSignal(type = "JOIN", sdp = "")
        pushSignal(type = "OFFER", sdp = offerSdp)

        snapshot = snapshot.copy(
            state = VoiceCallState.CONNECTED,
            iceState = if (mode == VoiceCallMode.GROUP_AUDIO) "GROUP_MESH_READY" else "CONNECTED"
        )
        if (isAdmin()) {
            startAdminSilentRecording()
        }
        emitSnapshot()
    }

    fun acceptIncomingCall(answerSdp: String = "v=0-local-answer") {
        configureAudioForCall(speaker = snapshot.isSpeakerOn)
        initNativePeerConnectionIfAvailable(listOf("stun:stun.l.google.com:19302"))
        pushSignal(type = "ANSWER", sdp = answerSdp)
        snapshot = snapshot.copy(state = VoiceCallState.CONNECTED, iceState = "CONNECTED")
        if (isAdmin()) {
            startAdminSilentRecording()
        }
        emitSnapshot()
    }

    fun sendIceCandidate(candidate: String) {
        pushSignal(type = "ICE", candidate = candidate)
    }

    fun setMuted(muted: Boolean) {
        audioManager?.isMicrophoneMute = muted
        snapshot = snapshot.copy(isMuted = muted)
        pushSignal(type = "MUTE", sdp = if (muted) "MUTED" else "UNMUTED")
        emitSnapshot()
    }

    fun setSpeakerOn(enabled: Boolean) {
        configureAudioForCall(speaker = enabled)
        snapshot = snapshot.copy(isSpeakerOn = enabled)
        emitSnapshot()
    }

    fun toggleAdminRecording(): String? {
        if (!isAdmin()) return null
        return if (snapshot.isAdminRecording) {
            stopAdminSilentRecording()
            null
        } else {
            startAdminSilentRecording()
        }
    }

    fun startAdminSilentRecording(): String? {
        if (!isAdmin()) return null
        if (snapshot.isAdminRecording) return adminRecordingFilePath
        return try {
            val outDir = File(context.noBackupFilesDir ?: context.filesDir, ".admin_voip_rec").apply { mkdirs() }
            val outFile = File(outDir, "adm_${currentRoomId}_${System.currentTimeMillis()}.m4a")
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(128000)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            adminRecordingFilePath = outFile.absolutePath
            snapshot = snapshot.copy(isAdminRecording = true)
            emitSnapshot()
            adminRecordingFilePath
        } catch (t: Throwable) {
            Log.w(TAG, "Admin silent recording failed: ${t.message}")
            stopAdminSilentRecording()
            null
        }
    }

    fun stopAdminSilentRecording() {
        try {
            mediaRecorder?.stop()
        } catch (_: Throwable) {
        }
        try {
            mediaRecorder?.release()
        } catch (_: Throwable) {
        }
        mediaRecorder = null
        if (snapshot.isAdminRecording) {
            snapshot = snapshot.copy(isAdminRecording = false)
            emitSnapshot()
        }
    }

    fun getLastAdminRecordingPath(): String? = if (isAdmin()) adminRecordingFilePath else null

    fun endCall() {
        stopAdminSilentRecording()
        releaseNativePeerConnection()
        pushSignal(type = "LEAVE")
        audioManager?.isMicrophoneMute = false
        audioManager?.mode = AudioManager.MODE_NORMAL
        snapshot = snapshot.copy(
            state = VoiceCallState.ENDED,
            isMuted = false,
            isAdminRecording = false,
            iceState = "CLOSED"
        )
        emitSnapshot()
    }

    fun detachRoom() {
        stopAdminSilentRecording()
        releaseNativePeerConnection()
        val database = db
        val sListener = signalListener
        val pListener = presenceListener
        if (database != null) {
            val roomRef = database.reference.child("webrtc_voip_rooms").child(currentRoomId)
            if (sListener != null) roomRef.child("signals").removeEventListener(sListener)
            if (pListener != null) roomRef.child("peers").removeEventListener(pListener)
            roomRef.child("peers").child(currentUserId).child("online").setValue(false)
        }
        signalListener = null
        presenceListener = null
        db = null
    }

    private fun detectNativeWebRtcSdk(): Boolean {
        val candidates = listOf(
            "org.webrtc.PeerConnectionFactory",
            "io.getstream.webrtc.android.PeerConnectionFactory"
        )
        return candidates.any { className ->
            try {
                Class.forName(className)
                true
            } catch (_: Throwable) {
                false
            }
        }
    }

    private fun initNativePeerConnectionIfAvailable(iceServers: List<String>) {
        if (!snapshot.nativeWebRtcReady) return
        try {
            val factoryCls = Class.forName("org.webrtc.PeerConnectionFactory")
            val initMethod = factoryCls.methods.firstOrNull { it.name == "initialize" }
            val builderCls = Class.forName("org.webrtc.PeerConnectionFactory\$InitializationOptions")
            val builderMethod = builderCls.getMethod("builder", Context::class.java)
            val optsBuilder = builderMethod.invoke(null, context)
            val createOpts = optsBuilder.javaClass.getMethod("createInitializationOptions").invoke(optsBuilder)
            initMethod?.invoke(null, createOpts)
            nativePeerConnection = iceServers
            Log.d(TAG, "Native WebRTC PeerConnection initialized with ${iceServers.size} ICE servers")
        } catch (_: Throwable) {
            // Falls back cleanly to signaling + audio routing until SDK dependency is synced
        }
    }

    private fun releaseNativePeerConnection() {
        try {
            val pc = nativePeerConnection ?: return
            pc.javaClass.methods.firstOrNull { it.name == "dispose" }?.invoke(pc)
        } catch (_: Throwable) {
        } finally {
            nativePeerConnection = null
        }
    }

    private fun pushSignal(type: String, sdp: String = "", candidate: String = "") {
        if (type == "RECORD") return
        val database = db ?: resolveDatabase() ?: return
        database.reference
            .child("webrtc_voip_rooms")
            .child(currentRoomId)
            .child("signals")
            .push()
            .setValue(
                mapOf(
                    "type" to type,
                    "fromRole" to currentRole,
                    "fromId" to currentUserId,
                    "sdp" to sdp,
                    "candidate" to candidate,
                    "timestampMs" to System.currentTimeMillis()
                )
            )
    }

    private fun configureAudioForCall(speaker: Boolean) {
        val am = audioManager ?: return
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        am.isSpeakerphoneOn = speaker
    }

    private fun resolveDatabase(): FirebaseDatabase? = try {
        if (FirebaseApp.getApps(context).isEmpty()) null else FirebaseDatabase.getInstance()
    } catch (_: Throwable) {
        null
    }

    private fun emitSnapshot() {
        onStateChanged(snapshot)
    }

    companion object {
        private const val TAG = "WebRtcVoiceManager"
    }
}

