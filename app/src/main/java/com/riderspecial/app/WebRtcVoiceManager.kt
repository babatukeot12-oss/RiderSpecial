package com.riderspecial.app

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VoiceCallState {
    IDLE,
    CONNECTING,
    CONNECTED,
    OFFLINE_FALLBACK,
    ENDED,
    FAILED
}

data class VoiceSessionInfo(
    val state: VoiceCallState = VoiceCallState.IDLE,
    val peerName: String = "",
    val isAdminInitiated: Boolean = false,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val statusMessage: String = "Ready"
)

class WebRtcVoiceManager(private val context: Context) {

    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _sessionState = MutableStateFlow(VoiceSessionInfo())
    val sessionState: StateFlow<VoiceSessionInfo> = _sessionState.asStateFlow()

    fun startOnlineCall(peerName: String, isAdminInitiated: Boolean) {
        _sessionState.value = VoiceSessionInfo(
            state = VoiceCallState.CONNECTING,
            peerName = peerName,
            isAdminInitiated = isAdminInitiated,
            isMuted = false,
            isSpeakerOn = false,
            statusMessage = "Connecting live audio..."
        )

        val serviceIntent = Intent(context, CallForegroundService::class.java).apply {
            action = CallSessionBridge.ACTION_START_CALL
            putExtra(CallSessionBridge.EXTRA_PEER_LABEL, peerName)
            putExtra(CallSessionBridge.EXTRA_IS_ADMIN_CALL, isAdminInitiated)
            putExtra(CallSessionBridge.EXTRA_IS_OFFLINE_FALLBACK, false)
        }
        startForegroundCallService(serviceIntent)

        configureAudioFocus(active = true)
        _sessionState.value = _sessionState.value.copy(
            state = VoiceCallState.CONNECTED,
            statusMessage = "Connected with $peerName"
        )
    }

    fun startAdminOfflineFallbackCall(riderName: String, isAdmin: Boolean) {
        if (!isAdmin) {
            _sessionState.value = VoiceSessionInfo(
                state = VoiceCallState.FAILED,
                peerName = riderName,
                isAdminInitiated = false,
                statusMessage = "Riders can only place online calls."
            )
            return
        }

        val serviceIntent = Intent(context, CallForegroundService::class.java).apply {
            action = CallSessionBridge.ACTION_START_CALL
            putExtra(CallSessionBridge.EXTRA_PEER_LABEL, riderName)
            putExtra(CallSessionBridge.EXTRA_IS_ADMIN_CALL, true)
            putExtra(CallSessionBridge.EXTRA_IS_OFFLINE_FALLBACK, true)
        }
        startForegroundCallService(serviceIntent)

        _sessionState.value = VoiceSessionInfo(
            state = VoiceCallState.OFFLINE_FALLBACK,
            peerName = riderName,
            isAdminInitiated = true,
            statusMessage = "Admin offline call routed for $riderName"
        )
    }

    fun toggleMute(): Boolean {
        val nextMuted = !_sessionState.value.isMuted
        runCatching {
            audioManager?.isMicrophoneMute = nextMuted
        }
        _sessionState.value = _sessionState.value.copy(isMuted = nextMuted)
        return nextMuted
    }

    fun toggleSpeaker(): Boolean {
        val nextSpeaker = !_sessionState.value.isSpeakerOn
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager?.mode = if (nextSpeaker) AudioManager.MODE_IN_COMMUNICATION else AudioManager.MODE_NORMAL
            } else {
                @Suppress("DEPRECATION")
                audioManager?.isSpeakerphoneOn = nextSpeaker
            }
        }
        _sessionState.value = _sessionState.value.copy(isSpeakerOn = nextSpeaker)
        return nextSpeaker
    }

    fun endCall() {
        val stopIntent = Intent(context, CallForegroundService::class.java).apply {
            action = CallSessionBridge.ACTION_STOP_CALL
        }
        runCatching { context.startService(stopIntent) }

        configureAudioFocus(active = false)
        _sessionState.value = VoiceSessionInfo(
            state = VoiceCallState.ENDED,
            peerName = "",
            isAdminInitiated = false,
            isMuted = false,
            isSpeakerOn = false,
            statusMessage = "Call ended"
        )
    }

    private fun startForegroundCallService(intent: Intent) {
        runCatching {
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private fun configureAudioFocus(active: Boolean) {
        runCatching {
            audioManager?.mode = if (active) AudioManager.MODE_IN_COMMUNICATION else AudioManager.MODE_NORMAL
            if (!active) {
                audioManager?.isMicrophoneMute = false
            }
        }
    }
}
