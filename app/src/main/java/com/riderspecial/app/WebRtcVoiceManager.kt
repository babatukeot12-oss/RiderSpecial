package com.riderspecial.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean

class WebRtcVoiceManager(private val context: Context) {

    companion object {
        const val ACTION_FORCE_END_CALL = "com.riderspecial.app.ACTION_FORCE_END_CALL"
        private const val PREFS_NAME = "captain_smart_prefs"
        private const val KEY_ADMIN_ONLINE = "admin_online"
    }

    interface CallListener {
        fun onCallStateChanged(isInCall: Boolean, reason: String? = null)
        fun onCallTimerTick(seconds: Long)
        fun onCallBlockedByAdminOffline()
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val isInCall = AtomicBoolean(false)
    private var isReceiverRegistered = false

    private var listener: CallListener? = null
    private var callStartElapsedMs: Long = 0L
    private var currentPeerId: String? = null
    private var isGroupCall: Boolean = false

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (!isInCall.get()) return
            val elapsedSec = ((System.currentTimeMillis() - callStartElapsedMs) / 1000L).coerceAtLeast(0L)
            listener?.onCallTimerTick(elapsedSec)
            mainHandler.postDelayed(this, 1000L)
        }
    }

    private val forceEndReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == ACTION_FORCE_END_CALL) {
                val reason = intent.getStringExtra("reason") ?: "admin_offline"
                endCall(reason)
                if (reason == "admin_offline") {
                    listener?.onCallBlockedByAdminOffline()
                }
            }
        }
    }

    fun setListener(callListener: CallListener?) {
        listener = callListener
    }

    fun registerReceiver() {
        if (isReceiverRegistered) return
        val filter = IntentFilter(ACTION_FORCE_END_CALL)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(forceEndReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                appContext.registerReceiver(forceEndReceiver, filter)
            }
            isReceiverRegistered = true
        } catch (_: Exception) {
            isReceiverRegistered = false
        }
    }

    fun unregisterReceiver() {
        if (!isReceiverRegistered) return
        try {
            appContext.unregisterReceiver(forceEndReceiver)
        } catch (_: Exception) {
        } finally {
            isReceiverRegistered = false
        }
    }

    fun isAdminOnline(): Boolean {
        return appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ADMIN_ONLINE, false)
    }

    fun startCall(peerId: String, groupCall: Boolean = false): Boolean {
        // Rider से Admin की तरफ कॉल जाने पर Admin offline है तो तुरंत ब्लॉक
        if (!groupCall && !isAdminOnline()) {
            notifyAdminOfflineAndEnd(peerId)
            return false
        }

        currentPeerId = peerId
        isGroupCall = groupCall
        callStartElapsedMs = System.currentTimeMillis()
        isInCall.set(true)

        configureAudioForCall(active = true)
        mainHandler.removeCallbacks(timerRunnable)
        mainHandler.post(timerRunnable)
        listener?.onCallStateChanged(true, "connected")
        return true
    }

    fun handleIncomingCall(peerId: String, groupCall: Boolean = false): Boolean {
        if (!groupCall && !isAdminOnline()) {
            notifyAdminOfflineAndEnd(peerId)
            return false
        }
        return startCall(peerId, groupCall)
    }

    fun endCall(reason: String = "ended") {
        val wasInCall = isInCall.getAndSet(false)
        mainHandler.removeCallbacks(timerRunnable)
        currentPeerId = null
        isGroupCall = false
        callStartElapsedMs = 0L

        configureAudioForCall(active = false)
        if (wasInCall) {
            listener?.onCallStateChanged(false, reason)
        }
    }

    fun release() {
        endCall("released")
        unregisterReceiver()
        listener = null
        mainHandler.removeCallbacksAndMessages(null)
    }

    private fun notifyAdminOfflineAndEnd(peerId: String) {
        endCall("admin_offline")
        listener?.onCallBlockedByAdminOffline()

        try {
            val serviceIntent = Intent(appContext, CallForegroundService::class.java).apply {
                action = CallForegroundService.ACTION_INCOMING_CALL
                putExtra(CallForegroundService.EXTRA_RIDER_ID, peerId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appContext.startForegroundService(serviceIntent)
            } else {
                appContext.startService(serviceIntent)
            }
        } catch (_: Exception) {
        }
    }

    private fun configureAudioForCall(active: Boolean) {
        try {
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (active) {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = isGroupCall
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
                audioManager.mode = AudioManager.MODE_NORMAL
            }
        } catch (_: Exception) {
        }
    }
}
