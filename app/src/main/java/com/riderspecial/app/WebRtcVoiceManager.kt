package com.riderspecial.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

/**
 * Signaling & audio-route manager for Rider <-> Admin and Group audio calls.
 * Keeps call room state synced in Firebase while wiring AudioManager speaker/mute
 * and phone-style ringtone alerts.
 */
class WebRtcVoiceManager(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val db = runCatching { FirebaseDatabase.getInstance().reference }.getOrNull()
    private var ringtone: Ringtone? = null
    private var callListener: ValueEventListener? = null

    fun startRinging() {
        stopRinging()
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(context, uri)?.apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                }
                play()
            }
        }
    }

    fun stopRinging() {
        runCatching {
            if (ringtone?.isPlaying == true) {
                ringtone?.stop()
            }
        }
        ringtone = null
    }

    fun setSpeakerEnabled(enabled: Boolean) {
        val am = audioManager ?: return
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val devices = am.availableCommunicationDevices
            val target = if (enabled) {
                devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            } else {
                devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
            }
            if (target != null) {
                am.setCommunicationDevice(target)
            }
        } else {
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = enabled
        }
    }

    fun setMicMuted(muted: Boolean) {
        audioManager?.isMicrophoneMute = muted
    }

    fun startCallSession(
        roomId: String,
        callerRole: String,
        targetId: String,
        isGroupCall: Boolean = false
    ) {
        val payload = mapOf(
            "roomId" to roomId,
            "callerRole" to callerRole,
            "targetId" to targetId,
            "isGroupCall" to isGroupCall,
            "state" to "RINGING",
            "updatedAt" to System.currentTimeMillis()
        )
        db?.child("captain_smart_pro/calls/$roomId")?.setValue(payload)
    }

    fun acceptCallSession(roomId: String) {
        stopRinging()
        db?.child("captain_smart_pro/calls/$roomId")?.updateChildren(
            mapOf(
                "state" to "CONNECTED",
                "connectedAt" to System.currentTimeMillis()
            )
        )
    }

    fun endCallSession(roomId: String) {
        stopRinging()
        audioManager?.mode = AudioManager.MODE_NORMAL
        audioManager?.isMicrophoneMute = false
        db?.child("captain_smart_pro/calls/$roomId")?.updateChildren(
            mapOf(
                "state" to "ENDED",
                "endedAt" to System.currentTimeMillis()
            )
        )
    }

    fun observeCallRoom(roomId: String, onStateChanged: (String) -> Unit) {
        val ref = db?.child("captain_smart_pro/calls/$roomId/state") ?: return
        callListener?.let { ref.removeEventListener(it) }
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val state = snapshot.getValue(String::class.java) ?: "IDLE"
                if (state == "RINGING") {
                    startRinging()
                } else {
                    stopRinging()
                }
                onStateChanged(state)
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        callListener = listener
        ref.addValueEventListener(listener)
    }

    fun release() {
        stopRinging()
        audioManager?.mode = AudioManager.MODE_NORMAL
        audioManager?.isMicrophoneMute = false
    }
}

