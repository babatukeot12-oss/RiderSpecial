package com.riderspecial.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

class WebRtcVoiceManager(private val context: Context) {

    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var audioFocusRequest: AudioFocusRequest? = null
    private var isSpeakerOn = true
    private var isMuted = false
    private var sessionActive = false

    fun startVoiceSession(speakerEnabled: Boolean = true) {
        sessionActive = true
        isSpeakerOn = speakerEnabled
        isMuted = false

        runCatching {
            val am = audioManager ?: return
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            requestAudioFocus(am)
            applySpeakerRouting(am, speakerEnabled)
            am.isMicrophoneMute = false
        }
    }

    fun setSpeakerEnabled(enabled: Boolean) {
        isSpeakerOn = enabled
        runCatching {
            val am = audioManager ?: return
            if (!sessionActive) {
                startVoiceSession(enabled)
                return
            }
            if (am.mode != AudioManager.MODE_IN_COMMUNICATION) {
                am.mode = AudioManager.MODE_IN_COMMUNICATION
            }
            applySpeakerRouting(am, enabled)
        }
    }

    fun setMicMuted(muted: Boolean) {
        isMuted = muted
        runCatching {
            val am = audioManager ?: return
            if (!sessionActive) {
                startVoiceSession(isSpeakerOn)
            }
            am.isMicrophoneMute = muted
        }
    }

    fun isSpeakerEnabled(): Boolean = isSpeakerOn

    fun isMicMuted(): Boolean = isMuted

    fun release() {
        sessionActive = false
        isMuted = false
        runCatching {
            val am = audioManager ?: return
            am.isMicrophoneMute = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            }
            abandonAudioFocus(am)
            am.mode = AudioManager.MODE_NORMAL
        }
    }

    private fun applySpeakerRouting(am: AudioManager, enabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (enabled) {
                val speaker = am.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                }
                if (speaker != null) {
                    am.setCommunicationDevice(speaker)
                }
            } else {
                am.clearCommunicationDevice()
            }
        } else {
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = enabled
        }
    }

    private fun requestAudioFocus(am: AudioManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(true)
                .build()
            audioFocusRequest = req
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                null,
                AudioManager.STREAM_VOICE_CALL,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
            )
        }
    }

    private fun abandonAudioFocus(am: AudioManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(null)
        }
    }
}
