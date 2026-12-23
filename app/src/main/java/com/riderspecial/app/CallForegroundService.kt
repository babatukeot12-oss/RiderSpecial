package com.riderspecial.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

class CallForegroundService : Service(), TextToSpeech.OnInitListener {

    companion object {
        const val PREFS_NAME = "captain_smart_prefs"
        const val KEY_ADMIN_ONLINE = "admin_online"
        const val KEY_APP_LANG = "app_language"
        const val KEY_ALERT_QUEUE_JSON = "admin_alert_queue_json"

        const val ACTION_START_FOREGROUND = "com.riderspecial.app.action.START_FOREGROUND"
        const val ACTION_INCOMING_CALL = "com.riderspecial.app.action.INCOMING_CALL"
        const val ACTION_ADMIN_ALERT = "com.riderspecial.app.action.ADMIN_ALERT"
        const val ACTION_DISMISS_ALERT = "com.riderspecial.app.action.DISMISS_ALERT"
        const val ACTION_SET_ADMIN_ONLINE = "com.riderspecial.app.action.SET_ADMIN_ONLINE"

        const val EXTRA_RIDER_ID = "extra_rider_id"
        const val EXTRA_RIDER_NAME = "extra_rider_name"
        const val EXTRA_MEDIA_TYPE = "extra_media_type" // text, photo, audio, video
        const val EXTRA_MESSAGE_PREVIEW = "extra_message_preview"
        const val EXTRA_ALERT_ID = "extra_alert_id"
        const val EXTRA_ADMIN_ONLINE = "extra_admin_online"

        private const val FG_CHANNEL_ID = "captain_fg_channel"
        private const val ALERT_CHANNEL_ID = "captain_admin_alert_channel"
        private const val FG_NOTIFICATION_ID = 1001
        private const val ACTIVE_ALERT_NOTIFICATION_ID = 1002
    }

    private data class AdminAlertItem(
        val id: String,
        val riderId: String,
        val riderName: String,
        val mediaType: String,
        val preview: String,
        val timestampMs: Long
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val alertQueue = ConcurrentLinkedQueue<AdminAlertItem>()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null
    private var currentActiveAlert: AdminAlertItem? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
        restoreQueueFromPrefs()
        initTts()
        startForeground(FG_NOTIFICATION_ID, buildForegroundNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) return START_STICKY

        when (intent.action) {
            ACTION_START_FOREGROUND -> {
                showNextAlertIfIdle()
            }

            ACTION_SET_ADMIN_ONLINE -> {
                val online = intent.getBooleanExtra(EXTRA_ADMIN_ONLINE, false)
                getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_ADMIN_ONLINE, online)
                    .apply()
                updateForegroundNotification(online)
            }

            ACTION_INCOMING_CALL -> {
                val riderName = intent.getStringExtra(EXTRA_RIDER_NAME).orEmpty().ifBlank { "Rider" }
                val riderId = intent.getStringExtra(EXTRA_RIDER_ID).orEmpty()
                handleIncomingCall(riderId, riderName)
            }

            ACTION_ADMIN_ALERT -> {
                val riderId = intent.getStringExtra(EXTRA_RIDER_ID).orEmpty()
                val riderName = intent.getStringExtra(EXTRA_RIDER_NAME).orEmpty().ifBlank { "Rider" }
                val mediaType = intent.getStringExtra(EXTRA_MEDIA_TYPE).orEmpty().ifBlank { "text" }
                val preview = intent.getStringExtra(EXTRA_MESSAGE_PREVIEW).orEmpty()
                val alertId = intent.getStringExtra(EXTRA_ALERT_ID)
                    ?.takeIf { it.isNotBlank() }
                    ?: "alert_${System.currentTimeMillis()}"

                enqueueAlert(
                    AdminAlertItem(
                        id = alertId,
                        riderId = riderId,
                        riderName = riderName,
                        mediaType = mediaType,
                        preview = preview,
                        timestampMs = System.currentTimeMillis()
                    )
                )
            }

            ACTION_DISMISS_ALERT -> {
                val alertId = intent.getStringExtra(EXTRA_ALERT_ID)
                dismissAlert(alertId)
            }
        }

        return START_STICKY
    }

    private fun handleIncomingCall(riderId: String, riderName: String) {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val adminOnline = prefs.getBoolean(KEY_ADMIN_ONLINE, false)

        if (!adminOnline) {
            // कॉल ब्लॉक/ऑटो-डिक्लाइन सिग्नल Broadcast करें ताकि WebRtcVoiceManager तुरंत कॉल बंद करे
            sendBroadcast(Intent("com.riderspecial.app.ACTION_FORCE_END_CALL").apply {
                setPackage(packageName)
                putExtra(EXTRA_RIDER_ID, riderId)
                putExtra("reason", "admin_offline")
            })

            speakMessage(getOfflineMessage())

            enqueueAlert(
                AdminAlertItem(
                    id = "call_${System.currentTimeMillis()}",
                    riderId = riderId,
                    riderName = riderName,
                    mediaType = "missed_call",
                    preview = "Admin offline था — कॉल ऑटो-डिक्लाइन हुई",
                    timestampMs = System.currentTimeMillis()
                )
            )
        }
    }

    private fun enqueueAlert(item: AdminAlertItem) {
        if (currentActiveAlert == null) {
            currentActiveAlert = item
            showAlertNotification(item)
        } else {
            alertQueue.offer(item)
        }
        persistQueueToPrefs()
    }

    private fun dismissAlert(alertId: String?) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (alertId == null || currentActiveAlert?.id == alertId) {
            nm.cancel(ACTIVE_ALERT_NOTIFICATION_ID)
            currentActiveAlert = alertQueue.poll()
            currentActiveAlert?.let { showAlertNotification(it) }
        } else {
            alertQueue.removeAll { it.id == alertId }
        }
        persistQueueToPrefs()
    }

    private fun showNextAlertIfIdle() {
        if (currentActiveAlert == null) {
            currentActiveAlert = alertQueue.poll()
        }
        currentActiveAlert?.let { showAlertNotification(it) }
    }

    private fun showAlertNotification(item: AdminAlertItem) {
        val openHomeIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_section", "admin_alerts")
            putExtra(EXTRA_ALERT_ID, item.id)
            putExtra(EXTRA_RIDER_ID, item.riderId)
        }
        val contentPending = PendingIntent.getActivity(
            this,
            item.id.hashCode(),
            openHomeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(this, CallForegroundService::class.java).apply {
            action = ACTION_DISMISS_ALERT
            putExtra(EXTRA_ALERT_ID, item.id)
        }
        val dismissPending = PendingIntent.getService(
            this,
            (item.id + "_dismiss").hashCode(),
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val typeLabel = when (item.mediaType) {
            "photo" -> "फ़ोटो"
            "audio" -> "रिकॉर्डिंग"
            "video" -> "वीडियो"
            "missed_call" -> "ऑफ़लाइन कॉल"
            else -> "मैसेज"
        }
        val remaining = alertQueue.size
        val suffix = if (remaining > 0) " (+$remaining बाकी)" else ""
        val body = if (item.preview.isNotBlank()) "$typeLabel: ${item.preview}$suffix" else "$typeLabel भेजा गया$suffix"

        val notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("${item.riderName} • $typeLabel")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(contentPending)
            .setDeleteIntent(dismissPending)
            .addAction(0, "हल हुआ / हटाएं", dismissPending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(false)
            .build()

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(ACTIVE_ALERT_NOTIFICATION_ID, notification)
    }

    private fun buildForegroundNotification(adminOnline: Boolean = false): Notification {
        val statusText = if (adminOnline) "Admin Online • सेवा चालू" else "Admin Offline • कॉल ऑटो-डिक्लाइन चालू"
        return NotificationCompat.Builder(this, FG_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("Captain Smart Pro")
            .setContentText(statusText)
            .setOngoing(true)
            .build()
    }

    private fun updateForegroundNotification(adminOnline: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(FG_NOTIFICATION_ID, buildForegroundNotification(adminOnline))
    }

    private fun getOfflineMessage(): String {
        val lang = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_APP_LANG, "hi")?.lowercase(Locale.ROOT) ?: "hi"
        return when {
            lang.startsWith("en") -> "Admin is offline, please try again after some time."
            lang.startsWith("bn") -> "অ্যাডমিন অফলাইন আছেন, কিছুক্ষণ পর চেষ্টা করুন।"
            lang.startsWith("as") -> "এডমিন অফলাইন আছে, অলপ পিছত চেষ্টা কৰক।"
            else -> "एडमिन ऑफलाइन हैं, थोड़ी देर बाद कोशिश कीजिए।"
        }
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(applicationContext, this)
        } catch (_: Exception) {
            ttsReady = false
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            pendingSpeech?.let {
                pendingSpeech = null
                speakMessage(it)
            }
        }
    }

    private fun speakMessage(text: String) {
        if (!ttsReady || tts == null) {
            pendingSpeech = text
            return
        }
        try {
            val lang = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_APP_LANG, "hi")?.lowercase(Locale.ROOT) ?: "hi"
            tts?.language = when {
                lang.startsWith("en") -> Locale.ENGLISH
                lang.startsWith("bn") -> Locale("bn", "IN")
                lang.startsWith("as") -> Locale("as", "IN")
                else -> Locale("hi", "IN")
            }
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "admin_offline_${System.currentTimeMillis()}")
        } catch (_: Exception) {
        }
    }

    private fun persistQueueToPrefs() {
        try {
            val arr = JSONArray()
            currentActiveAlert?.let { arr.put(it.toJson()) }
            for (item in alertQueue) {
                arr.put(item.toJson())
            }
            getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ALERT_QUEUE_JSON, arr.toString())
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun restoreQueueFromPrefs() {
        try {
            val raw = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_ALERT_QUEUE_JSON, "[]") ?: "[]"
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val item = AdminAlertItem(
                    id = obj.optString("id"),
                    riderId = obj.optString("riderId"),
                    riderName = obj.optString("riderName", "Rider"),
                    mediaType = obj.optString("mediaType", "text"),
                    preview = obj.optString("preview"),
                    timestampMs = obj.optLong("timestampMs", 0L)
                )
                if (currentActiveAlert == null) {
                    currentActiveAlert = item
                } else {
                    alertQueue.offer(item)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun AdminAlertItem.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("riderId", riderId)
        put("riderName", riderName)
        put("mediaType", mediaType)
        put("preview", preview)
        put("timestampMs", timestampMs)
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val fgChannel = NotificationChannel(
                FG_CHANNEL_ID,
                "Captain Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val alertChannel = NotificationChannel(
                ALERT_CHANNEL_ID,
                "Admin Rider Alerts",
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(fgChannel)
            nm.createNotificationChannel(alertChannel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
