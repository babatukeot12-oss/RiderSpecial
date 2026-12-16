package com.riderspecial.app

import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.TrafficStats
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputType
import android.text.TextUtils
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {

    private val PREFS_NAME = "captain_smart_pro_state"
    private val VALIDITY_2099_MS: Long = 4102444799000L
    private val RIDER_MSG_TTL_12H_MS: Long = TimeUnit.HOURS.toMillis(12)
    private val RIDE_HISTORY_TTL_4H_MS: Long = TimeUnit.HOURS.toMillis(4)

    private enum class VehicleCategory(val key: String, val label: String, val accentHex: String) {
        BIKE("bike", "Bike", "#EAB308"),
        AUTO("auto", "Auto", "#FACC15"),
        CAB("cab", "Cab", "#F59E0B"),
        E_RICKSHAW("e_rickshaw", "E-Rickshaw", "#FBBF24"),
        EV_SCOOTY("ev_scooty", "EV Scooty", "#FDE047"),
        SCOOTY("scooty", "Scooty", "#D97706"),
        GO_GO("go_go", "Go-Go", "#EAB308");

        companion object {
            fun fromKey(raw: String?): VehicleCategory? {
                val norm = raw?.trim()?.lowercase(Locale.US)?.replace("-", "_")?.replace(" ", "_") ?: return null
                return when (norm) {
                    "bike", "motorcycle", "splendor" -> BIKE
                    "auto", "autorickshaw", "auto_rickshaw", "three_wheeler", "3w" -> AUTO
                    "cab", "car", "taxi" -> CAB
                    "e_rickshaw", "erickshaw", "e_auto", "toto" -> E_RICKSHAW
                    "ev", "ev_scooty", "evscooty", "electric_scooty", "electric_scooter" -> EV_SCOOTY
                    "scooty", "scooter", "petrol_scooty" -> SCOOTY
                    "go_go", "gogo" -> GO_GO
                    else -> null
                }
            }

            fun safeLabel(raw: String?): String = fromKey(raw)?.label ?: "Bike"
        }
    }

    private enum class GlowingFeatureIcon(val accentHex: String, val glowHex: String) {
        AI_HELP("#FACC15", "#FEF08A"),
        OLA_RAPIDO("#EAB308", "#FDE047"),
        SOUND_TTS("#F59E0B", "#FCD34D")
    }

    private enum class SocialPlatformIcon(val accentHex: String, val glowHex: String) {
        FACEBOOK("#3B82F6", "#93C5FD"),
        WHATSAPP("#22C55E", "#86EFAC"),
        TELEGRAM("#38BDF8", "#BAE6FD"),
        YOUTUBE("#EF4444", "#FCA5A5")
    }

    private data class PendingPaymentAlert(
        val riderId: String,
        val riderName: String,
        val planLabel: String,
        val amountRs: Int,
        val timeMs: Long
    )

    private data class RiderInboxAlert(
        val keyId: String,
        val riderId: String,
        val sender: String,
        val message: String,
        val audioB64: String,
        val photoB64: String,
        val timeMs: Long
    )

    private data class RideHistoryCardItem(
        val expiresAtMs: Long,
        val timeText: String,
        val pickupKm: String,
        val pickupAddr: String,
        val dropKm: String,
        val dropAddr: String,
        val fareRs: Int
    )

    private val currentAppVersionCode = 2
    private var adminPassport = "dinakeot1990"
    private val wifeSecurityAnswerNormalized = "bobitagowalakeot"
    private var configurableTrialDays = 3L

    private var referEarnEnabled = true
    private var referrerBonusDays = 5L
    private var newRiderBonusDays = 5L

    private var plan1MonthPrice = 49
    private var plan2MonthPrice = 70
    private var plan3MonthPrice = 99
    private var discount1mPct = 35
    private var discount2mPct = 55
    private var discount3mPct = 75
    private val dailyTargetRs = 2000

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var selectedLang = "HI"
    private var onNextTtsDone: (() -> Unit)? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private var pendingAiVoiceStart: (() -> Unit)? = null

    private var fbUrl = ""
    private var waUrl = ""
    private var tgUrl = "https://t.me/captain_smart_pro"
    private var ytUrl = ""
    private var updateTelegramUrl = ""
    private var updateWhatsappGroupUrl = ""

    private var requiredMinVersionCode = 1
    private var updateDeadlineMillis = 0L

    private var broadcastMessage = ""
    private var customAboutText = ""
    private var customQrTitle = "UPI / Rider Payment QR"
    private var customQrBase64 = ""
    private var sbiUpiId = "9954681428@naviaxis"
    private var payeeName = "Dina Keot"

    private var adminOnlineState = true
    private var adminCallAvailableState = true

    private var updateEnabledFlag = false
    private var updateReleasedAtMillis = 0L
    private var updateDelayHours = 24L

    private var pendingPhotoCallback: ((String) -> Unit)? = null
    private var pendingAudioCallback: ((Uri) -> Unit)? = null
    private var pendingEngineActivateCallback: (() -> Unit)? = null
    private val reqPickImage = 4091
    private val reqEngineLocationPerm = 4092
    private val reqAudioPerm = 4093
    private val reqPickAudio = 4094
    private var lastNotifiedMsgKey = ""
    private var lastNotifiedPaymentKey = ""
    private var lowBatteryAlertSpoken = false

    private var latestLat: Double? = null
    private var latestLng: Double? = null
    private var lastLocationFixTime: Long = 0L
    private var lastMovementText: String = "Live"

    private var lastNetSpeedSampleMs = 0L
    private var lastNetRxBytes = -1L
    private var lastNetTxBytes = -1L

    private val locationHandler = Handler(Looper.getMainLooper())
    private var isLocationLoopRunning = false
    private var activeLocationRiderId: String? = null
    private var activeLocationRiderName: String = ""
    private var activeLocationVehicleKey: String? = null
    private var activeLocationPhotoB64: String = ""
    private var activeLocationHardwareId: String = ""

    private var onResumeRefreshCallback: (() -> Unit)? = null
    private var riderSubSyncRefPath: String? = null
    private var riderSubSyncListener: ValueEventListener? = null
    private var riderCallSyncRefPath: String? = null
    private var riderCallSyncListener: ValueEventListener? = null
    private var lastHandledCallKey: String = ""
    private var isRiderDashboardVisible = false

    private var activeMediaPlayer: MediaPlayer? = null
    private var activeRecorder: MediaRecorder? = null
    private var activeRecordFile: File? = null
    private val recordHandler = Handler(Looper.getMainLooper())
    private val callTimerHandler = Handler(Looper.getMainLooper())
    private val gpsUiHandler = Handler(Looper.getMainLooper())
    private var activeGpsUiRunnable: Runnable? = null

    private val gpsListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (isLocationMocked(location)) return
            if (location.latitude != 0.0 || location.longitude != 0.0) {
                val prevLat = latestLat
                val prevLng = latestLng
                latestLat = location.latitude
                latestLng = location.longitude
                lastLocationFixTime = System.currentTimeMillis()
                lastMovementText = if (prevLat != null && prevLng != null) {
                    val moved = FloatArray(1)
                    Location.distanceBetween(prevLat, prevLng, location.latitude, location.longitude, moved)
                    if (moved[0] > 8f) "Moving" else "Stopped"
                } else {
                    "Live"
                }
                val rId = activeLocationRiderId
                if (isLocationLoopRunning && !rId.isNullOrBlank() && hasRiderLocationPermission(this@MainActivity)) {
                    pushRiderLiveLocation(
                        ctx = this@MainActivity,
                        riderId = rId,
                        riderName = activeLocationRiderName,
                        vehicleKey = activeLocationVehicleKey,
                        photoB64 = activeLocationPhotoB64,
                        hardwareId = activeLocationHardwareId
                    )
                }
            }
        }

        @Deprecated("Deprecated in Android")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    private val locationRunnable = object : Runnable {
        override fun run() {
            if (!isLocationLoopRunning) return
            val rId = activeLocationRiderId
            if (!rId.isNullOrBlank() && hasRiderLocationPermission(this@MainActivity) && isDeviceLocationEnabled(this@MainActivity)) {
                pushRiderLiveLocation(
                    ctx = this@MainActivity,
                    riderId = rId,
                    riderName = activeLocationRiderName,
                    vehicleKey = activeLocationVehicleKey,
                    photoB64 = activeLocationPhotoB64,
                    hardwareId = activeLocationHardwareId
                )
            }
            locationHandler.postDelayed(this, 10_000L)
        }
    }

    private val bgDark = Color.parseColor("#070709")
    private val headerDark = Color.parseColor("#110E07")
    private val cardDark = Color.parseColor("#14110A")
    private val cardElevated = Color.parseColor("#1E180C")
    private val borderSlate = Color.parseColor("#8A6914")
    private val accentGreen = Color.parseColor("#16A34A")
    private val accentGreenBright = Color.parseColor("#FACC15")
    private val accentBlue = Color.parseColor("#3A2B07")
    private val accentPurple = Color.parseColor("#4A3506")
    private val accentRed = Color.parseColor("#991B1B")
    private val accentGold = Color.parseColor("#FACC15")
    private val accentTeal = Color.parseColor("#2B2107")
    private val textWhite = Color.parseColor("#FFFBEB")
    private val textMuted = Color.parseColor("#C7B47B")

    private fun readLiveNetworkSpeedLabel(): String {
        return try {
            val uid = Process.myUid()
            val rxNow = TrafficStats.getUidRxBytes(uid)
            val txNow = TrafficStats.getUidTxBytes(uid)
            val now = System.currentTimeMillis()
            if (rxNow < 0L && txNow < 0L) return "Net: Lite"
            if (lastNetSpeedSampleMs <= 0L || (lastNetRxBytes < 0L && lastNetTxBytes < 0L)) {
                lastNetSpeedSampleMs = now
                lastNetRxBytes = rxNow.coerceAtLeast(0L)
                lastNetTxBytes = txNow.coerceAtLeast(0L)
                return "Net: 0.0 KB/s"
            }
            val dtMs = (now - lastNetSpeedSampleMs).coerceAtLeast(250L)
            val rxDiff = (rxNow.coerceAtLeast(0L) - lastNetRxBytes).coerceAtLeast(0L)
            val txDiff = (txNow.coerceAtLeast(0L) - lastNetTxBytes).coerceAtLeast(0L)
            val bps = ((rxDiff + txDiff) * 1000.0) / dtMs.toDouble()
            lastNetSpeedSampleMs = now
            lastNetRxBytes = rxNow.coerceAtLeast(0L)
            lastNetTxBytes = txNow.coerceAtLeast(0L)
            if (bps >= 1024.0 * 1024.0) {
                String.format(Locale.US, "Net: %.2f MB/s", bps / (1024.0 * 1024.0))
            } else {
                String.format(Locale.US, "Net: %.1f KB/s", bps / 1024.0)
            }
        } catch (_: Exception) {
            "Net: Lite"
        }
    }

    private fun stopDashboardUiTicker() {
        activeGpsUiRunnable?.let { gpsUiHandler.removeCallbacks(it) }
        activeGpsUiRunnable = null
    }

    private fun normalizeSecurityAnswer(input: String): String {
        return input.trim()
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]"), "")
    }

    private fun cleanupExpiredTemporaryData(ctx: Context) {
        val now = System.currentTimeMillis()
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        pruneExpired4HourRideHistoryInPrefs(prefs, now)

        try {
            val chatsRef = FirebaseDatabase.getInstance().reference
                .child("captain_smart_pro")
                .child("chats")
            chatsRef.get().addOnSuccessListener { ridersSnap ->
                for (riderNode in ridersSnap.children) {
                    val rKey = riderNode.key ?: continue
                    for (msgNode in riderNode.children) {
                        val msgKey = msgNode.key ?: continue
                        val tMs = msgNode.child("time").getValue(Long::class.java) ?: 0L
                        val expMs = msgNode.child("expiresAt").getValue(Long::class.java) ?: 0L
                        val effectiveExp = if (expMs > 0L) expMs else (tMs + RIDER_MSG_TTL_12H_MS)
                        if (tMs <= 0L || now >= effectiveExp) {
                            chatsRef.child(rKey).child(msgKey).removeValue()
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        try {
            ctx.cacheDir.listFiles()?.forEach { f ->
                if (f.isFile && (now - f.lastModified()) >= RIDER_MSG_TTL_12H_MS) {
                    f.delete()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun pruneExpired4HourRideHistoryInPrefs(
        prefs: android.content.SharedPreferences,
        nowMs: Long = System.currentTimeMillis()
    ): List<RideHistoryCardItem> {
        val raw = prefs.getString("accepted_ride_history_4h", "") ?: ""
        if (raw.isBlank()) return emptyList()
        val items = mutableListOf<RideHistoryCardItem>()
        val keptLines = mutableListOf<String>()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isBlank()) return@forEach
            val parts = trimmed.split("||")
            val expMs = parts.getOrNull(0)?.toLongOrNull() ?: 0L
            if (expMs > nowMs) {
                keptLines.add(trimmed)
                items.add(
                    RideHistoryCardItem(
                        expiresAtMs = expMs,
                        timeText = parts.getOrNull(1).orEmpty().ifBlank { "--:--" },
                        pickupKm = parts.getOrNull(2).orEmpty().ifBlank { "N/A" },
                        pickupAddr = parts.getOrNull(3).orEmpty().ifBlank { "Pickup Location" },
                        dropKm = parts.getOrNull(4).orEmpty().ifBlank { "N/A" },
                        dropAddr = parts.getOrNull(5).orEmpty().ifBlank { "Drop Location" },
                        fareRs = parts.getOrNull(6)?.toIntOrNull() ?: 0
                    )
                )
            }
        }
        val joined = keptLines.joinToString("\n")
        if (joined != raw) {
            prefs.edit().putString("accepted_ride_history_4h", joined).apply()
        }
        return items
    }

    private fun openFourHourRideHistoryDialog(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val list = pruneExpired4HourRideHistoryInPrefs(prefs, now)

        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(bgDark)
            setPadding(16, 14, 16, 22)
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        col.addView(TextView(ctx).apply {
            text = "🕒 3D Ride History (Auto-Deletes After 4 Hours)"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            setPadding(0, 0, 0, 10)
        })

        if (list.isEmpty()) {
            val emptyCard = makeCard(ctx, cardDark, borderSlate)
            emptyCard.addView(TextView(ctx).apply {
                text = "पिछले 4 घंटों में कोई एक्सेप्टेड राइड हिस्ट्री मौजूद नहीं है (4 घंटे बाद हिस्ट्री अपने आप हट जाती है)।"
                textSize = 13f
                setTextColor(textMuted)
            })
            col.addView(emptyCard)
        } else {
            list.forEach { item ->
                val remMin = ((item.expiresAtMs - now) / TimeUnit.MINUTES.toMillis(1)).coerceAtLeast(1L)
                val h = remMin / 60L
                val m = remMin % 60L
                val itemCard = makeCard(ctx, cardElevated, accentGold)
                itemCard.addView(TextView(ctx).apply {
                    text = "💰 ₹${item.fareRs}  •  🕒 ${item.timeText}  •  ⏳ ${h}h ${m}m left"
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(accentGreenBright)
                })
                itemCard.addView(TextView(ctx).apply {
                    text = "📍 Pickup (${item.pickupKm}): ${item.pickupAddr}"
                    textSize = 12f
                    setTextColor(textWhite)
                    setPadding(0, 6, 0, 4)
                })
                itemCard.addView(TextView(ctx).apply {
                    text = "🏁 Drop (${item.dropKm}): ${item.dropAddr}"
                    textSize = 12f
                    setTextColor(accentGold)
                })
                col.addView(itemCard)
            }
        }

        scroll.addView(col)
        AlertDialog.Builder(ctx)
            .setView(scroll)
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun saveBitmapToGalleryFile(ctx: Context, bitmap: Bitmap, fileName: String): Boolean {
        return try {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/CaptainSmartPro")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }
            val resolver = ctx.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues) ?: return false
            resolver.openOutputStream(uri).use { stream ->
                if (stream == null) return false
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, stream)) return false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun saveAudioClipToGalleryOrDownloads(ctx: Context, audioBytes: ByteArray, fileName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/CaptainSmartPro")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val resolver = ctx.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
                resolver.openOutputStream(uri)?.use { it.write(audioBytes) } ?: return false
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "CaptainSmartPro")
                if (!dir.exists()) dir.mkdirs()
                val out = File(dir, fileName)
                FileOutputStream(out).use { it.write(audioBytes) }
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun playBase64AudioClip(ctx: Context, audioB64: String) {
        try {
            stopActiveMedia()
            val bytes = Base64.decode(audioB64, Base64.DEFAULT)
            val tempFile = File(ctx.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            tempFile.writeBytes(bytes)
            val mp = MediaPlayer().apply {
                @Suppress("DEPRECATION")
                setAudioStreamType(AudioManager.STREAM_MUSIC)
                setDataSource(tempFile.absolutePath)
                setOnCompletionListener {
                    stopActiveMedia()
                    tempFile.delete()
                }
                prepare()
                start()
            }
            activeMediaPlayer = mp
            Toast.makeText(ctx, "Playing audio (${readLiveNetworkSpeedLabel()})", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(ctx, "Unable to play audio right now", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopActiveMedia() {
        try {
            activeMediaPlayer?.stop()
            activeMediaPlayer?.release()
        } catch (_: Exception) {
        }
        activeMediaPlayer = null
    }

    private fun updateAdminPresenceAndCallState(ctx: Context, online: Boolean, callOn: Boolean) {
        adminOnlineState = online
        adminCallAvailableState = callOn
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("admin_online_state", online)
            .putBoolean("admin_call_on", callOn)
            .apply()
        try {
            FirebaseDatabase.getInstance().reference
                .child("captain_smart_pro")
                .child("config")
                .updateChildren(
                    mapOf(
                        "adminOnline" to online,
                        "adminCallOn" to callOn,
                        "adminStatusUpdatedAt" to System.currentTimeMillis()
                    )
                )
        } catch (_: Exception) {
        }
    }

    private fun activateCallAudioRoute(ctx: Context, enableVoiceMode: Boolean, speakerOn: Boolean = true) {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (enableVoiceMode) {
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                am.isSpeakerphoneOn = speakerOn
                am.setStreamVolume(
                    AudioManager.STREAM_VOICE_CALL,
                    am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL),
                    0
                )
                am.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    am.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                    0
                )
            } else {
                am.mode = AudioManager.MODE_NORMAL
                am.isSpeakerphoneOn = false
            }
        } catch (_: Exception) {
        }
    }

    private fun playRingAndWelcomeStory(ctx: Context, isAdminPanel: Boolean) {
        val welcomeLine = if (isAdminPanel) {
            "Captain Smart Pro आपका दिल से स्वागत करता है! एडमिन कॉल कनेक्ट हो रही है।"
        } else {
            "Captain Smart Pro आपका दिल से स्वागत करता है! एक मजेदार किस्सा: राइडर भाई बोले—इंजन चालू, रफ़्तार मक्खन, और किराया सीधा जेब में!"
        }
        speakText(ctx, true, welcomeLine)
    }

    private fun pickAudioFileFromDevice(ctx: Context, onUriReady: (Uri) -> Unit) {
        pendingAudioCallback = onUriReady
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "audio/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            startActivityForResult(Intent.createChooser(intent, "Select Audio File"), reqPickAudio)
        } catch (_: Exception) {
            Toast.makeText(ctx, "Audio picker not available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun detachRiderCallWatcher() {
        val prevPath = riderCallSyncRefPath
        val prevListener = riderCallSyncListener
        riderCallSyncRefPath = null
        riderCallSyncListener = null
        if (prevPath != null && prevListener != null) {
            try {
                FirebaseDatabase.getInstance().reference.child(prevPath).removeEventListener(prevListener)
            } catch (_: Exception) {
            }
        }
    }

    private fun attachRiderCallWatcher(ctx: Context, riderId: String) {
        val cleanId = cleanRiderId(riderId)
        if (cleanId.isBlank()) return
        val path = "captain_smart_pro/calls/rider_$cleanId"
        if (riderCallSyncRefPath == path && riderCallSyncListener != null) return
        detachRiderCallWatcher()

        val listener = object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) {
                val st = snap.child("status").getValue(String::class.java) ?: ""
                val tMs = snap.child("time").getValue(Long::class.java) ?: 0L
                val exp = snap.child("expiresAt").getValue(Long::class.java) ?: 0L
                val now = System.currentTimeMillis()
                val callEventId = "${st}_$tMs"
                if (st == "RINGING" && (exp <= 0L || now < exp) && callEventId != lastHandledCallKey) {
                    lastHandledCallKey = callEventId
                    showRiderMessageNotification(
                        ctx,
                        "Incoming Admin Call",
                        "Admin is calling you • Tap ACCEPT to talk"
                    )
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            open3dCallSessionDialog(
                                ctx = ctx,
                                titleText = "Incoming Admin Call",
                                subtitleText = "Ringing • Captain Smart Pro welcomes you",
                                showAcceptReject = true,
                                isAdminPanel = false,
                                callNodePath = path,
                                targetRiderId = cleanId
                            )
                        }
                    }
                }
            }

            override fun onCancelled(error: DatabaseError) {}
        }

        riderCallSyncRefPath = path
        riderCallSyncListener = listener
        try {
            FirebaseDatabase.getInstance().reference.child(path).addValueEventListener(listener)
        } catch (_: Exception) {
        }
    }

    private fun open3dCallSessionDialog(
        ctx: Context,
        titleText: String,
        subtitleText: String,
        showAcceptReject: Boolean,
        isAdminPanel: Boolean = false,
        callNodePath: String? = null,
        targetRiderId: String = ""
    ) {
        var speakerEnabled = true
        var mutedEnabled = false
        var callRecordingActive = false
        var callRecFile: File? = null
        var callSeconds = 0
        var callConnected = !showAcceptReject

        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(bgDark)
            setPadding(18, 16, 18, 22)
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val card3d = makeCard(ctx, accentBlue, accentGold).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }
        card3d.addView(TextView(ctx).apply {
            text = "📞 3D LIVE CALL • WebRTC"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            gravity = Gravity.CENTER
        })
        card3d.addView(TextView(ctx).apply {
            text = titleText
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
            setPadding(0, 6, 0, 4)
        })
        val statusTv = TextView(ctx).apply {
            text = "$subtitleText • ${readLiveNetworkSpeedLabel()}"
            textSize = 12f
            setTextColor(accentGreenBright)
            gravity = Gravity.CENTER
            setPadding(0, 2, 0, 6)
        }
        val timerTv = TextView(ctx).apply {
            text = "⏱️ 00:00"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            gravity = Gravity.CENTER
            setPadding(0, 2, 0, 10)
        }
        card3d.addView(statusTv)
        card3d.addView(timerTv)

        playRingAndWelcomeStory(ctx, isAdminPanel)

        val callTimerRunnable = object : Runnable {
            override fun run() {
                callSeconds++
                val mins = callSeconds / 60
                val secs = callSeconds % 60
                timerTv.text = String.format(Locale.US, "⏱️ %02d:%02d • %s", mins, secs, readLiveNetworkSpeedLabel())
                callTimerHandler.postDelayed(this, 1000L)
            }
        }

        if (callConnected) {
            activateCallAudioRoute(ctx, enableVoiceMode = true, speakerOn = speakerEnabled)
            callTimerHandler.removeCallbacks(callTimerRunnable)
            callTimerHandler.postDelayed(callTimerRunnable, 1000L)
        }

        val controlRow1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8 }
        }

        val speakerBtn = makeStyledButton(ctx, "🔊 Loudspeaker: ON", accentTeal).apply {
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (isAdminPanel) rightMargin = 6
            }
            setOnClickListener {
                speakerEnabled = !speakerEnabled
                activateCallAudioRoute(ctx, enableVoiceMode = true, speakerOn = speakerEnabled)
                text = if (speakerEnabled) "🔊 Loudspeaker: ON" else "🔈 Loudspeaker: OFF"
            }
        }
        controlRow1.addView(speakerBtn)

        val muteBtn = makeStyledButton(ctx, "🎙️ Mute: OFF", cardElevated).apply {
            textSize = 11f
            visibility = if (isAdminPanel) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 6
            }
            setOnClickListener {
                if (!isAdminPanel) return@setOnClickListener
                mutedEnabled = !mutedEnabled
                try {
                    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    am?.isMicrophoneMute = mutedEnabled
                } catch (_: Exception) {
                }
                text = if (mutedEnabled) "🔇 Muted" else "🎙️ Mute: OFF"
                background = make3dPill(if (mutedEnabled) accentRed else cardElevated, accentGold, 16f)
            }
        }
        if (isAdminPanel) controlRow1.addView(muteBtn)
        card3d.addView(controlRow1)

        val adminRecordBtn = makeStyledButton(ctx, "⏺️ Record Call (Admin)", accentPurple).apply {
            textSize = 11f
            visibility = if (isAdminPanel) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
            setOnClickListener {
                if (!isAdminPanel) return@setOnClickListener
                if (!callRecordingActive) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                        ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0
                    ) {
                        requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), reqAudioPerm)
                        return@setOnClickListener
                    }
                    try {
                        val f = File(ctx.cacheDir, "admin_call_rec_${System.currentTimeMillis()}.m4a")
                        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            MediaRecorder(ctx)
                        } else {
                            @Suppress("DEPRECATION")
                            MediaRecorder()
                        }.apply {
                            setAudioSource(MediaRecorder.AudioSource.MIC)
                            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                            setOutputFile(f.absolutePath)
                            prepare()
                            start()
                        }
                        activeRecorder = rec
                        callRecFile = f
                        callRecordingActive = true
                        text = "⏹️ Stop & Save Call Recording"
                        background = make3dPill(accentRed, accentGold, 16f)
                        Toast.makeText(ctx, "Call recording started", Toast.LENGTH_SHORT).show()
                    } catch (_: Exception) {
                        Toast.makeText(ctx, "Could not start call recording", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    callRecordingActive = false
                    try {
                        activeRecorder?.stop()
                        activeRecorder?.release()
                    } catch (_: Exception) {
                    }
                    activeRecorder = null
                    val savedFile = callRecFile
                    callRecFile = null
                    text = "⏺️ Record Call (Admin)"
                    background = make3dPill(accentPurple, accentGold, 16f)
                    if (savedFile != null && savedFile.exists() && savedFile.length() > 0L) {
                        val saved = saveAudioClipToGalleryOrDownloads(
                            ctx,
                            savedFile.readBytes(),
                            "CallRec_${System.currentTimeMillis()}.m4a"
                        )
                        savedFile.delete()
                        Toast.makeText(
                            ctx,
                            if (saved) "Call recording saved to gallery/downloads" else "Could not save recording",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
        if (isAdminPanel) card3d.addView(adminRecordBtn)

        val builder = AlertDialog.Builder(ctx)
            .setView(scroll)
            .setCancelable(!showAcceptReject)

        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val acceptBtn = makeStyledButton(ctx, "✅ ACCEPT", accentGreen).apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = 6
            }
        }
        val rejectBtn = makeStyledButton(ctx, "📵 DISCONNECT", accentRed).apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 6
            }
        }

        val dialog = builder.create()

        val cleanupCallSession: (String) -> Unit = { endStatus ->
            callTimerHandler.removeCallbacks(callTimerRunnable)
            if (callRecordingActive) {
                callRecordingActive = false
                try {
                    activeRecorder?.stop()
                    activeRecorder?.release()
                } catch (_: Exception) {
                }
                activeRecorder = null
                callRecFile?.delete()
                callRecFile = null
            }
            try {
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.isMicrophoneMute = false
            } catch (_: Exception) {
            }
            activateCallAudioRoute(ctx, enableVoiceMode = false, speakerOn = false)
            if (!callNodePath.isNullOrBlank()) {
                try {
                    FirebaseDatabase.getInstance().reference.child(callNodePath).updateChildren(
                        mapOf("status" to endStatus, "endedAt" to System.currentTimeMillis())
                    )
                } catch (_: Exception) {
                }
            }
            try {
                if (dialog.isShowing) dialog.dismiss()
            } catch (_: Exception) {
            }
        }

        acceptBtn.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0
            ) {
                requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), reqAudioPerm)
            }
            callConnected = true
            activateCallAudioRoute(ctx, enableVoiceMode = true, speakerOn = speakerEnabled)
            callTimerHandler.removeCallbacks(callTimerRunnable)
            callTimerHandler.postDelayed(callTimerRunnable, 1000L)
            if (!callNodePath.isNullOrBlank()) {
                try {
                    FirebaseDatabase.getInstance().reference.child(callNodePath).updateChildren(
                        mapOf("status" to "ACCEPTED", "answeredAt" to System.currentTimeMillis())
                    )
                } catch (_: Exception) {
                }
            }
            statusTv.text = "🔊 Connected • Live Voice Active • ${readLiveNetworkSpeedLabel()}"
            acceptBtn.visibility = View.GONE
            rejectBtn.text = "📵 DISCONNECT"
        }

        rejectBtn.setOnClickListener {
            cleanupCallSession(if (callConnected) "ENDED" else "REJECTED")
        }

        if (showAcceptReject) {
            btnRow.addView(acceptBtn)
            btnRow.addView(rejectBtn)
        } else {
            btnRow.addView(makeStyledButton(ctx, "📵 DISCONNECT", accentRed).apply {
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                setOnClickListener { cleanupCallSession("ENDED") }
            })
        }

        card3d.addView(btnRow)
        if (isAdminPanel && targetRiderId.isNotBlank()) {
            card3d.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 8) })
            card3d.addView(makeStyledButton(ctx, "📞 Offline Phone Call ($targetRiderId)", cardElevated).apply {
                textSize = 11f
                setOnClickListener {
                    try {
                        ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$targetRiderId")))
                    } catch (_: Exception) {
                    }
                }
            })
        }
        col.addView(card3d)
        scroll.addView(col)
        dialog.show()
    }

    private fun openRiderAdminCallDialog(ctx: Context, riderId: String, riderName: String) {
        val cleanId = cleanRiderId(riderId)
        val isAvailable = adminOnlineState && adminCallAvailableState

        if (!isAvailable) {
            var recordingSeconds = 0
            var isRecordingNow = false

            val scroll = ScrollView(ctx).apply {
                setBackgroundColor(bgDark)
                setPadding(18, 16, 18, 22)
            }
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val offlineCard = makeCard(ctx, cardDark, accentRed)
            offlineCard.addView(TextView(ctx).apply {
                text = "⚫ Admin Offline / Call OFF"
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#F87171"))
            })
            offlineCard.addView(TextView(ctx).apply {
                text = "एडमिन अभी ऑफ़लाइन हैं। नीचे 2 मिनट तक का ऑडियो रिकॉर्ड करें या फ़ोन/गैलरी से ऑडियो फ़ाइल भेजें।"
                textSize = 13f
                setTextColor(textWhite)
                setPadding(0, 6, 0, 12)
            })

            val recStatusTv = TextView(ctx).apply {
                text = "Tap 'Recording Audio' to start 2:00 timer • ${readLiveNetworkSpeedLabel()}"
                textSize = 12f
                setTextColor(accentGold)
                setPadding(0, 0, 0, 8)
            }

            val recBtn = makeStyledButton(ctx, "🎙️ Recording Audio", accentBlue).apply {
                textSize = 12f
            }
            val reviewActionsRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                visibility = View.GONE
                setPadding(0, 8, 0, 0)
            }
            val sendRecBtn = makeStyledButton(ctx, "📤 Send", accentGreen).apply {
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = 6
                }
            }
            val rejectRecBtn = makeStyledButton(ctx, "❌ Reject", accentRed).apply {
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    leftMargin = 6
                }
            }
            reviewActionsRow.addView(sendRecBtn)
            reviewActionsRow.addView(rejectRecBtn)

            lateinit var finishAndReview: () -> Unit

            val timerRunnable = object : Runnable {
                override fun run() {
                    if (!isRecordingNow) return
                    recordingSeconds++
                    recStatusTv.text = "Recording Timer: ${recordingSeconds}s / 120s"
                    if (recordingSeconds >= 120) {
                        finishAndReview()
                    } else {
                        recordHandler.postDelayed(this, 1000L)
                    }
                }
            }

            finishAndReview = {
                isRecordingNow = false
                recordHandler.removeCallbacks(timerRunnable)
                try {
                    activeRecorder?.stop()
                    activeRecorder?.release()
                } catch (_: Exception) {
                }
                activeRecorder = null
                recBtn.text = "🎙️ Recording Audio"
                if (activeRecordFile != null && activeRecordFile!!.exists() && activeRecordFile!!.length() > 0L) {
                    recStatusTv.text = "Recorded ${recordingSeconds.coerceAtLeast(1)}s • Send or Reject"
                    reviewActionsRow.visibility = View.VISIBLE
                } else {
                    recStatusTv.text = "Tap 'Recording Audio' to start 2:00 timer"
                }
            }

            recBtn.setOnClickListener {
                if (!isRecordingNow) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                        ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0
                    ) {
                        requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), reqAudioPerm)
                        return@setOnClickListener
                    }
                    try {
                        activeRecordFile?.delete()
                        val outFile = File(ctx.cacheDir, "rider_msg_${cleanId}_${System.currentTimeMillis()}.m4a")
                        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            MediaRecorder(ctx)
                        } else {
                            @Suppress("DEPRECATION")
                            MediaRecorder()
                        }.apply {
                            setAudioSource(MediaRecorder.AudioSource.MIC)
                            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                            setMaxDuration(120_000)
                            setOutputFile(outFile.absolutePath)
                            prepare()
                            start()
                        }
                        activeRecorder = recorder
                        activeRecordFile = outFile
                        recordingSeconds = 0
                        isRecordingNow = true
                        reviewActionsRow.visibility = View.GONE
                        recBtn.text = "⏹️ Stop Recording"
                        recStatusTv.text = "Recording Timer: 0s / 120s"
                        recordHandler.removeCallbacks(timerRunnable)
                        recordHandler.postDelayed(timerRunnable, 1000L)
                    } catch (_: Exception) {
                        Toast.makeText(ctx, "Unable to start recording", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    finishAndReview()
                }
            }

            sendRecBtn.setOnClickListener {
                val fileToSend = activeRecordFile
                activeRecordFile = null
                reviewActionsRow.visibility = View.GONE
                if (fileToSend != null && fileToSend.exists() && fileToSend.length() > 0L) {
                    val durSec = recordingSeconds.coerceAtLeast(1)
                    val now = System.currentTimeMillis()
                    val b64 = Base64.encodeToString(fileToSend.readBytes(), Base64.NO_WRAP)
                    fileToSend.delete()
                    try {
                        val chatRef = FirebaseDatabase.getInstance().reference
                            .child("captain_smart_pro")
                            .child("chats")
                            .child(cleanId)
                        val key = chatRef.push().key
                        if (key != null) {
                            chatRef.child(key).setValue(
                                mapOf(
                                    "sender" to "$riderName ($cleanId)",
                                    "riderId" to cleanId,
                                    "message" to "Recording Audio (${durSec}s)",
                                    "audioB64" to b64,
                                    "photoB64" to "",
                                    "time" to now,
                                    "expiresAt" to (now + RIDER_MSG_TTL_12H_MS)
                                )
                            )
                        }
                    } catch (_: Exception) {
                    }
                    recStatusTv.text = "Sent ${durSec}s audio to Admin."
                    Toast.makeText(ctx, "Audio sent to Admin", Toast.LENGTH_SHORT).show()
                }
            }

            rejectRecBtn.setOnClickListener {
                activeRecordFile?.delete()
                activeRecordFile = null
                recordingSeconds = 0
                reviewActionsRow.visibility = View.GONE
                recStatusTv.text = "Recording rejected. Tap 'Recording Audio' to try again."
            }

            offlineCard.addView(recStatusTv)
            offlineCard.addView(recBtn)
            offlineCard.addView(reviewActionsRow)
            col.addView(offlineCard)
            scroll.addView(col)
            AlertDialog.Builder(ctx)
                .setView(scroll)
                .setOnDismissListener {
                    isRecordingNow = false
                    recordHandler.removeCallbacks(timerRunnable)
                    try {
                        activeRecorder?.stop()
                        activeRecorder?.release()
                    } catch (_: Exception) {
                    }
                    activeRecorder = null
                }
                .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
                .show()
            return
        }

        val now = System.currentTimeMillis()
        val callPath = "captain_smart_pro/calls/admin_live"
        try {
            FirebaseDatabase.getInstance().reference.child(callPath).setValue(
                mapOf(
                    "callerRole" to "RIDER",
                    "riderId" to cleanId,
                    "riderName" to riderName,
                    "status" to "RINGING",
                    "time" to now,
                    "expiresAt" to (now + TimeUnit.HOURS.toMillis(3))
                )
            )
        } catch (_: Exception) {
        }

        open3dCallSessionDialog(
            ctx = ctx,
            titleText = "Admin Live Line",
            subtitleText = "Ringing • Captain Smart Pro welcomes you",
            showAcceptReject = true,
            isAdminPanel = false,
            callNodePath = callPath,
            targetRiderId = cleanId
        )
    }

    private fun openAdminPermanentBroadcastDialog(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 22, 28, 18)
        }
        box.addView(TextView(ctx).apply {
            text = "सभी राइडर्स को एक साथ मैसेज भेजें (जब तक आप न बदलें या हटाएँ, राइडर्स को दिखता रहेगा):"
            textSize = 12f
            setPadding(0, 0, 0, 8)
        })
        val msgEt = EditText(ctx).apply {
            setText(broadcastMessage)
            hint = "Write message for all riders..."
            minLines = 4
            gravity = Gravity.TOP or Gravity.START
        }
        box.addView(msgEt)

        AlertDialog.Builder(ctx)
            .setTitle("📢 All Riders Message")
            .setView(box)
            .setPositiveButton("Send / Update") { _, _ ->
                val textVal = msgEt.text.toString().trim()
                val now = System.currentTimeMillis()
                broadcastMessage = textVal
                prefs.edit()
                    .putString("broadcast_msg", textVal)
                    .putLong("broadcast_expires_at", VALIDITY_2099_MS)
                    .apply()
                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("config")
                        .updateChildren(
                            mapOf(
                                "broadcast" to textVal,
                                "broadcastExpiresAt" to VALIDITY_2099_MS,
                                "broadcastUpdatedAt" to now
                            )
                        )
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "Message active for all riders", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Remove Now") { _, _ ->
                broadcastMessage = ""
                prefs.edit()
                    .remove("broadcast_msg")
                    .remove("broadcast_expires_at")
                    .apply()
                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("config")
                        .updateChildren(
                            mapOf(
                                "broadcast" to "",
                                "broadcastExpiresAt" to 0L
                            )
                        )
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "Broadcast removed for all riders", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun todayKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    private fun syncTodayStatsInPrefs(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val curDay = todayKey()
        val savedDay = prefs.getString("stats_day_key", curDay) ?: curDay
        if (savedDay != curDay) {
            prefs.edit()
                .putString("stats_day_key", curDay)
                .putInt("today_rides", 0)
                .putInt("today_earnings", 0)
                .apply()
        }
    }

    private fun getEffectivePlanDeadlineMs(
        trialStart: Long,
        activeUntil: Long,
        customTrialDays: Long?
    ): Long {
        val effTrialDays = (customTrialDays ?: configurableTrialDays).coerceAtLeast(0L)
        val trialEnd = if (trialStart > 0L) trialStart + TimeUnit.DAYS.toMillis(effTrialDays) else 0L
        return maxOf(activeUntil, trialEnd, VALIDITY_2099_MS)
    }

    private fun formatRemainingValidityBadge(deadlineMs: Long, nowMillis: Long): String {
        if (deadlineMs <= nowMillis) return "2099 Valid"
        val remMs = deadlineMs - nowMillis
        val oneDayMs = TimeUnit.DAYS.toMillis(1)
        return if (remMs > oneDayMs) {
            val days = ((remMs + oneDayMs - 1L) / oneDayMs).coerceAtLeast(1L)
            "${days}d left"
        } else {
            "2099 Valid"
        }
    }

    private fun applyReferralBonusesOnSignup(
        ctx: Context,
        newRiderId: String,
        rawReferralCode: String
    ) {
        val refCode = cleanRiderId(rawReferralCode)
        if (!referEarnEnabled || refCode.length < 10 || refCode == newRiderId) return

        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val alreadyClaimedKey = "ref_claimed_$newRiderId"
        if (prefs.getBoolean(alreadyClaimedKey, false)) return

        val now = System.currentTimeMillis()
        val newBonusMs = TimeUnit.DAYS.toMillis(newRiderBonusDays.coerceAtLeast(0L))
        val refBonusMs = TimeUnit.DAYS.toMillis(referrerBonusDays.coerceAtLeast(0L))

        val curNewUntil = maxOf(prefs.getLong("active_until_$newRiderId", 0L), now)
        val updatedNewUntil = curNewUntil + newBonusMs
        prefs.edit()
            .putLong("active_until_$newRiderId", updatedNewUntil)
            .putBoolean("sub_approved_$newRiderId", true)
            .putBoolean(alreadyClaimedKey, true)
            .putString("referred_by_$newRiderId", refCode)
            .apply()

        val curRefLocalUntil = maxOf(prefs.getLong("active_until_$refCode", 0L), now)
        val updatedRefLocalUntil = curRefLocalUntil + refBonusMs
        prefs.edit()
            .putLong("active_until_$refCode", updatedRefLocalUntil)
            .putBoolean("sub_approved_$refCode", true)
            .apply()

        try {
            val root = FirebaseDatabase.getInstance().reference.child("captain_smart_pro")
            root.child("riders").child(newRiderId).updateChildren(
                mapOf(
                    "activeUntil" to updatedNewUntil,
                    "subscriptionApproved" to true,
                    "referredBy" to refCode,
                    "referralBonusApplied" to true,
                    "updatedAt" to now
                )
            )

            root.child("riders").child(refCode).get().addOnSuccessListener { refSnap ->
                val dbRefUntil = refSnap.child("activeUntil").getValue(Long::class.java) ?: 0L
                val baseRefUntil = maxOf(dbRefUntil, updatedRefLocalUntil, now)
                val finalRefUntil = baseRefUntil + if (dbRefUntil > updatedRefLocalUntil) refBonusMs else 0L
                val prevRefCount = refSnap.child("referralCount").getValue(Int::class.java) ?: 0
                prefs.edit()
                    .putLong("active_until_$refCode", finalRefUntil)
                    .putBoolean("sub_approved_$refCode", true)
                    .apply()
                root.child("riders").child(refCode).updateChildren(
                    mapOf(
                        "activeUntil" to finalRefUntil,
                        "subscriptionApproved" to true,
                        "referralCount" to (prevRefCount + 1),
                        "lastReferralAt" to now
                    )
                )
            }

            root.child("referrals").child(newRiderId).setValue(
                mapOf(
                    "newRiderId" to newRiderId,
                    "referrerCode" to refCode,
                    "newRiderBonusDays" to newRiderBonusDays,
                    "referrerBonusDays" to referrerBonusDays,
                    "time" to now
                )
            )
        } catch (_: Exception) {
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val ctx: Context = this
        syncTodayStatsInPrefs(ctx)
        cleanupExpiredTemporaryData(ctx)
        createChatNotificationChannel(ctx)
        startRiderMessageWatcher(ctx)
        startPaymentAlertWatcher(ctx)

        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains("repeat_tap_interval_ms")) {
            prefs.edit().putLong("repeat_tap_interval_ms", 180L).apply()
        }
        prefs.edit().putLong("validity_deadline_ms", VALIDITY_2099_MS).apply()
        selectedLang = prefs.getString("app_lang", "HI") ?: "HI"
        adminOnlineState = prefs.getBoolean("admin_online_state", true)
        adminCallAvailableState = prefs.getBoolean("admin_call_on", true)

        tts = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                applyTtsLanguageAndSoftVoice()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        val cb = onNextTtsDone
                        if (cb != null) {
                            onNextTtsDone = null
                            runOnUiThread { cb() }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        val cb = onNextTtsDone
                        if (cb != null) {
                            onNextTtsDone = null
                            runOnUiThread { cb() }
                        }
                    }
                })
                ttsReady = true
            }
        }

        val hardwareId = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID)
            ?: "unknown_device"

        loadAndStart(ctx, hardwareId)
    }

    override fun onResume() {
        super.onResume()
        syncTodayStatsInPrefs(this)
        cleanupExpiredTemporaryData(this)
        onResumeRefreshCallback?.invoke()
    }

    private fun canDrawOverlay(ctx: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(ctx)
        } else {
            true
        }
    }

    private fun openOverlayPermissionScreen(ctx: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${ctx.packageName}")
                )
                ctx.startActivity(intent)
                return
            }
        } catch (_: Exception) {
        }
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${ctx.packageName}")
            }
            ctx.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(ctx, "Enable Display over other apps for Captain Smart Pro", Toast.LENGTH_LONG).show()
        }
    }

    private fun getBatteryStatusInfo(ctx: Context): Pair<Int, Boolean> {
        return try {
            val intent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 100
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            Pair(pct.coerceIn(0, 100), isCharging)
        } catch (_: Exception) {
            Pair(100, false)
        }
    }

    private fun isIgnoringBatteryOptimizations(ctx: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
                pm.isIgnoringBatteryOptimizations(ctx.packageName)
            } catch (_: Exception) {
                false
            }
        } else {
            true
        }
    }

    private fun openBatterySettingsScreen(ctx: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !isIgnoringBatteryOptimizations(ctx)) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${ctx.packageName}")
                }
                ctx.startActivity(intent)
                return
            }
        } catch (_: Exception) {
        }
        try {
            val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${ctx.packageName}")
            }
            ctx.startActivity(appDetails)
        } catch (_: Exception) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(ctx, "Open Phone Settings > Battery > Captain Smart Pro > No restrictions", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun isAccessibilityEnabledForThisApp(ctx: Context): Boolean {
        return try {
            val expectedInner = "${ctx.packageName}/${ctx.packageName}.RideAutoAcceptService"
            val expectedShort = "${ctx.packageName}/.RideAutoAcceptService"
            val enabledServices = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val component = splitter.next()
                if (component.equals(expectedInner, ignoreCase = true) ||
                    component.equals(expectedShort, ignoreCase = true) ||
                    component.contains("RideAutoAcceptService", ignoreCase = true)
                ) {
                    return true
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun cleanRiderId(rawId: String): String {
        val digitsOnly = rawId.replace(Regex("[^0-9]"), "")
        return if (digitsOnly.length >= 10) digitsOnly.takeLast(10) else rawId.trim()
    }

    private fun createChatNotificationChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "csp_rider_chat",
                "Rider Chat, Audio & Payment Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when a rider sends a message, audio recording, payment, or call"
            }
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun showRiderMessageNotification(ctx: Context, title: String, bodyText: String) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                android.app.Notification.Builder(ctx, "csp_rider_chat")
            } else {
                @Suppress("DEPRECATION")
                android.app.Notification.Builder(ctx)
            }
            val notif = builder
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle(title)
                .setContentText(bodyText)
                .setAutoCancel(false)
                .setOngoing(false)
                .build()
            nm.notify((System.currentTimeMillis() % 100000).toInt(), notif)
        } catch (_: Exception) {
        }
    }

    private fun startPaymentAlertWatcher(ctx: Context) {
        val startTime = System.currentTimeMillis()
        try {
            FirebaseDatabase.getInstance().reference
                .child("captain_smart_pro")
                .child("payment_requests")
                .addChildEventListener(object : ChildEventListener {
                    override fun onChildAdded(reqSnap: DataSnapshot, previousChildName: String?) {
                        notifyPaymentIfPending(ctx, reqSnap, startTime)
                    }

                    override fun onChildChanged(reqSnap: DataSnapshot, previousChildName: String?) {
                        notifyPaymentIfPending(ctx, reqSnap, startTime)
                    }

                    override fun onChildRemoved(snapshot: DataSnapshot) {}
                    override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}
                    override fun onCancelled(error: DatabaseError) {}
                })
        } catch (_: Exception) {
        }
    }

    private fun notifyPaymentIfPending(ctx: Context, reqSnap: DataSnapshot, startTime: Long) {
        val status = reqSnap.child("status").getValue(String::class.java) ?: ""
        if (status != "PENDING_APPROVAL") return
        val tMs = reqSnap.child("time").getValue(Long::class.java) ?: 0L
        if (tMs < startTime - 3000L) return
        val rId = cleanRiderId(reqSnap.child("riderId").getValue(String::class.java) ?: (reqSnap.key ?: ""))
        val eventKey = "${rId}_$tMs"
        if (eventKey == lastNotifiedPaymentKey) return
        lastNotifiedPaymentKey = eventKey

        val rName = reqSnap.child("riderName").getValue(String::class.java) ?: "Rider"
        val planInfo = reqSnap.child("planLabel").getValue(String::class.java) ?: "Plan"
        val body = "Payment alert from $rName ($rId) • $planInfo"
        showRiderMessageNotification(ctx, "💳 Rider Payment Alert", body)
        Toast.makeText(ctx, body, Toast.LENGTH_LONG).show()
    }

    private fun startRiderMessageWatcher(ctx: Context) {
        val startTime = System.currentTimeMillis()
        try {
            FirebaseDatabase.getInstance().reference
                .child("captain_smart_pro")
                .child("chats")
                .addChildEventListener(object : ChildEventListener {
                    override fun onChildAdded(riderSnap: DataSnapshot, previousChildName: String?) {
                        attachSingleRiderChatListener(ctx, riderSnap.key ?: return, startTime)
                    }

                    override fun onChildChanged(riderSnap: DataSnapshot, previousChildName: String?) {
                        attachSingleRiderChatListener(ctx, riderSnap.key ?: return, startTime)
                    }

                    override fun onChildRemoved(snapshot: DataSnapshot) {}
                    override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}
                    override fun onCancelled(error: DatabaseError) {}
                })
        } catch (_: Exception) {
        }
    }

    private fun attachSingleRiderChatListener(ctx: Context, riderId: String, startTime: Long) {
        try {
            FirebaseDatabase.getInstance().reference
                .child("captain_smart_pro")
                .child("chats")
                .child(riderId)
                .addChildEventListener(object : ChildEventListener {
                    override fun onChildAdded(msgSnap: DataSnapshot, previousChildName: String?) {
                        val key = msgSnap.key ?: return
                        if (key == lastNotifiedMsgKey) return
                        val sender = msgSnap.child("sender").getValue(String::class.java) ?: "Rider"
                        if (sender.startsWith("Admin", ignoreCase = true)) return
                        val msgTime = msgSnap.child("time").getValue(Long::class.java) ?: 0L
                        if (msgTime < startTime - 3000L) return

                        lastNotifiedMsgKey = key
                        val message = msgSnap.child("message").getValue(String::class.java).orEmpty()
                        val hasPhoto = !(msgSnap.child("photoB64").getValue(String::class.java).isNullOrBlank())
                        val hasAudio = !(msgSnap.child("audioB64").getValue(String::class.java).isNullOrBlank())
                        val preview = when {
                            hasAudio -> message.ifBlank { "Recording Audio" }
                            message.isNotBlank() && hasPhoto -> "$message [Photo]"
                            hasPhoto -> "Photo bheja hai"
                            else -> message
                        }
                        showRiderMessageNotification(ctx, "Messenger: $sender ($riderId)", preview)
                        Toast.makeText(ctx, "$sender: $preview", Toast.LENGTH_LONG).show()
                    }

                    override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {}
                    override fun onChildRemoved(snapshot: DataSnapshot) {}
                    override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}
                    override fun onCancelled(error: DatabaseError) {}
                })
        } catch (_: Exception) {
        }
    }

    private fun launchUpiAppIntent(ctx: Context, amountRs: Int, planLabel: String, riderId: String) {
        val safeAmt = amountRs.coerceAtLeast(1)
        val uriStr = "upi://pay?pa=${Uri.encode(sbiUpiId)}&pn=${Uri.encode(payeeName)}&tn=${Uri.encode("CSP $planLabel $riderId")}&am=$safeAmt&cu=INR"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriStr))
        try {
            ctx.startActivity(Intent.createChooser(intent, "Pay ₹$safeAmt via UPI App (PhonePe / GPay / Navi / SuperMoney)"))
        } catch (_: Exception) {
            Toast.makeText(ctx, "No UPI app found. Pay ₹$safeAmt to $sbiUpiId or scan QR.", Toast.LENGTH_LONG).show()
        }
    }

    private fun tr(en: String, hi: String, asText: String): String {
        return when (selectedLang) {
            "HI" -> hi
            "AS" -> asText
            else -> en
        }
    }

    private fun shouldShowUpdateOptionToRider(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val alreadyUpdated = currentAppVersionCode >= requiredMinVersionCode && !updateEnabledFlag
        if (alreadyUpdated) return false
        return isNewUpdateReadyNow(nowMillis)
    }

    private fun isNewUpdateReadyNow(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!updateEnabledFlag) return false
        if (updateReleasedAtMillis <= 0L) return false
        val requiredWaitMs = TimeUnit.HOURS.toMillis(updateDelayHours.coerceAtLeast(0L))
        return (nowMillis - updateReleasedAtMillis) >= requiredWaitMs
    }

    private fun getUpdateRemainingHoursText(nowMillis: Long = System.currentTimeMillis()): String {
        if (!updateEnabledFlag || updateReleasedAtMillis <= 0L) {
            return "App Not Updated"
        }
        val requiredWaitMs = TimeUnit.HOURS.toMillis(updateDelayHours.coerceAtLeast(0L))
        val elapsed = (nowMillis - updateReleasedAtMillis).coerceAtLeast(0L)
        val remMs = (requiredWaitMs - elapsed).coerceAtLeast(0L)
        val remHours = (remMs + TimeUnit.HOURS.toMillis(1) - 1L) / TimeUnit.HOURS.toMillis(1)
        return "App Not Updated (${remHours}h remaining)"
    }

    private fun handleRiderAppNewUpdateClick(ctx: Context, soundEnabled: Boolean) {
        if (!shouldShowUpdateOptionToRider()) {
            val statusMsg = getUpdateRemainingHoursText()
            Toast.makeText(ctx, "$statusMsg • आपका ऐप अपडेटेड है या नया अपडेट उपलब्ध नहीं है।", Toast.LENGTH_LONG).show()
            speakText(ctx, soundEnabled, "आपका ऐप पहले से अपडेट है।")
            return
        }
        showUpdateDownloadLinksDialog(ctx)
    }

    private fun showUpdateDownloadLinksDialog(ctx: Context) {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 22, 28, 20)
        }
        box.addView(TextView(ctx).apply {
            text = tr(
                "Choose Telegram or WhatsApp Group to download the update:",
                "अपडेट डाउनलोड करने के लिए Telegram या WhatsApp Group चुनें:",
                "আপডেট ডাউনলোড কৰিবলৈ Telegram বা WhatsApp Group বাছনি কৰক:"
            )
            textSize = 13f
            setPadding(0, 0, 0, 12)
        })
        box.addView(Button(ctx).apply {
            text = "✈️ Download via Telegram"
            setOnClickListener {
                val link = updateTelegramUrl.ifBlank { tgUrl }
                if (link.isNotBlank()) {
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                    catch (_: Exception) { Toast.makeText(ctx, "Invalid Telegram link", Toast.LENGTH_SHORT).show() }
                } else {
                    Toast.makeText(ctx, "Telegram link not set", Toast.LENGTH_SHORT).show()
                }
            }
        })
        box.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 8) })
        box.addView(Button(ctx).apply {
            text = "💬 Join WhatsApp Group & Download"
            setOnClickListener {
                if (updateWhatsappGroupUrl.isNotBlank()) {
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(updateWhatsappGroupUrl))) }
                    catch (_: Exception) { Toast.makeText(ctx, "Invalid WhatsApp Group link", Toast.LENGTH_SHORT).show() }
                } else {
                    Toast.makeText(ctx, "WhatsApp Group link not set", Toast.LENGTH_SHORT).show()
                }
            }
        })
        AlertDialog.Builder(ctx)
            .setTitle("⬆️ App Update")
            .setView(box)
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun createSocialIconDrawable(platform: SocialPlatformIcon, sizePx: Int = 54): Drawable {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = sizePx.toFloat()
        val mainColor = Color.parseColor(platform.accentHex)
        val glowColor = Color.parseColor(platform.glowHex)

        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mainColor
            style = Paint.Style.FILL
        }
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = glowColor
            style = Paint.Style.STROKE
            strokeWidth = s * 0.04f
        }
        canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.44f, circlePaint)
        canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.44f, ringPaint)

        val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
            textSize = s * 0.50f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        when (platform) {
            SocialPlatformIcon.FACEBOOK -> canvas.drawText("f", s * 0.52f, s * 0.68f, whitePaint)
            SocialPlatformIcon.WHATSAPP -> {
                val bubbleStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.STROKE
                    strokeWidth = s * 0.065f
                }
                canvas.drawCircle(s * 0.50f, s * 0.50f, s * 0.24f, bubbleStroke)
                canvas.drawCircle(s * 0.50f, s * 0.50f, s * 0.08f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.FILL
                })
            }
            SocialPlatformIcon.TELEGRAM -> {
                val plane = Path().apply {
                    moveTo(s * 0.22f, s * 0.52f)
                    lineTo(s * 0.76f, s * 0.28f)
                    lineTo(s * 0.58f, s * 0.75f)
                    lineTo(s * 0.46f, s * 0.56f)
                    close()
                }
                canvas.drawPath(plane, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.FILL
                })
            }
            SocialPlatformIcon.YOUTUBE -> {
                val playTri = Path().apply {
                    moveTo(s * 0.38f, s * 0.30f)
                    lineTo(s * 0.70f, s * 0.50f)
                    lineTo(s * 0.38f, s * 0.70f)
                    close()
                }
                canvas.drawPath(playTri, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.FILL
                })
            }
        }
        return BitmapDrawable(resources, bmp)
    }

    private fun createGlowingFeatureDrawable(feature: GlowingFeatureIcon, sizePx: Int = 78): Drawable {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = sizePx.toFloat()
        val mainColor = Color.parseColor(feature.accentHex)
        val glowColor = Color.parseColor(feature.glowHex)

        val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = glowColor
            alpha = 80
        }
        canvas.drawRoundRect(RectF(2f, 2f, s - 2f, s - 2f), s * 0.28f, s * 0.28f, auraPaint)

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#181307") }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mainColor
            style = Paint.Style.STROKE
            strokeWidth = s * 0.05f
        }
        canvas.drawRoundRect(RectF(6f, 6f, s - 6f, s - 6f), s * 0.24f, s * 0.24f, bodyPaint)
        canvas.drawRoundRect(RectF(6f, 6f, s - 6f, s - 6f), s * 0.24f, s * 0.24f, borderPaint)

        val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mainColor
            style = Paint.Style.FILL
        }
        val brightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = glowColor
            style = Paint.Style.FILL
        }
        val darkFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#120E05")
            style = Paint.Style.FILL
        }
        val strokeFg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = glowColor
            style = Paint.Style.STROKE
            strokeWidth = s * 0.048f
            strokeCap = Paint.Cap.ROUND
        }

        when (feature) {
            GlowingFeatureIcon.AI_HELP -> {
                canvas.drawCircle(s * 0.50f, s * 0.44f, s * 0.17f, fgPaint)
                canvas.drawCircle(s * 0.44f, s * 0.42f, s * 0.035f, darkFill)
                canvas.drawCircle(s * 0.56f, s * 0.42f, s * 0.035f, darkFill)
                canvas.drawLine(s * 0.50f, s * 0.20f, s * 0.50f, s * 0.27f, strokeFg)
                canvas.drawCircle(s * 0.50f, s * 0.18f, s * 0.045f, brightPaint)
                canvas.drawRoundRect(RectF(s * 0.30f, s * 0.64f, s * 0.70f, s * 0.76f), 8f, 8f, fgPaint)
            }
            GlowingFeatureIcon.OLA_RAPIDO -> {
                val bolt = Path().apply {
                    moveTo(s * 0.56f, s * 0.18f)
                    lineTo(s * 0.30f, s * 0.54f)
                    lineTo(s * 0.48f, s * 0.54f)
                    lineTo(s * 0.42f, s * 0.82f)
                    lineTo(s * 0.70f, s * 0.46f)
                    lineTo(s * 0.52f, s * 0.46f)
                    close()
                }
                canvas.drawPath(bolt, fgPaint)
            }
            GlowingFeatureIcon.SOUND_TTS -> {
                val speaker = Path().apply {
                    moveTo(s * 0.24f, s * 0.40f)
                    lineTo(s * 0.38f, s * 0.40f)
                    lineTo(s * 0.54f, s * 0.25f)
                    lineTo(s * 0.54f, s * 0.75f)
                    lineTo(s * 0.38f, s * 0.60f)
                    lineTo(s * 0.24f, s * 0.60f)
                    close()
                }
                canvas.drawPath(speaker, fgPaint)
                canvas.drawArc(RectF(s * 0.52f, s * 0.34f, s * 0.72f, s * 0.66f), -55f, 110f, false, strokeFg)
                canvas.drawArc(RectF(s * 0.58f, s * 0.25f, s * 0.82f, s * 0.75f), -55f, 110f, false, strokeFg)
            }
        }
        return BitmapDrawable(resources, bmp)
    }

    private fun createVehicleIconDrawable(category: VehicleCategory, sizePx: Int = 180): Drawable {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val tint = Color.parseColor(category.accentHex)
        val s = sizePx.toFloat()

        val outerShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#000000")
            alpha = 180
        }
        canvas.drawRoundRect(RectF(7f, 10f, s - 3f, s - 2f), s * 0.26f, s * 0.26f, outerShadow)

        val auraGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint
            alpha = 70
        }
        canvas.drawRoundRect(RectF(2f, 2f, s - 4f, s - 4f), s * 0.26f, s * 0.26f, auraGlow)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, s,
                intArrayOf(
                    Color.parseColor("#332709"),
                    Color.parseColor("#181307"),
                    Color.parseColor("#090703")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(RectF(5f, 5f, s - 5f, s - 5f), s * 0.24f, s * 0.24f, bgPaint)

        val topGloss = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 6f, 0f, s * 0.45f,
                Color.argb(95, 255, 250, 210),
                Color.argb(0, 255, 250, 210),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(RectF(9f, 7f, s - 9f, s * 0.45f), s * 0.20f, s * 0.20f, topGloss)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, s, s,
                Color.parseColor("#FEF08A"),
                darkenColor(tint, 0.25f),
                Shader.TileMode.CLAMP
            )
            style = Paint.Style.STROKE
            strokeWidth = s * 0.055f
        }
        canvas.drawRoundRect(RectF(5f, 5f, s - 5f, s - 5f), s * 0.24f, s * 0.24f, ringPaint)

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, s * 0.20f, 0f, s * 0.80f,
                lightenColor(tint, 0.35f),
                darkenColor(tint, 0.20f),
                Shader.TileMode.CLAMP
            )
            style = Paint.Style.FILL
        }
        val whiteFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val darkFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#120E05")
            style = Paint.Style.FILL
        }
        val tireStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FEF08A")
            style = Paint.Style.STROKE
            strokeWidth = s * 0.058f
        }
        val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FACC15")
            style = Paint.Style.FILL
        }
        val redFuelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EF4444")
            style = Paint.Style.FILL
        }

        when (category) {
            VehicleCategory.BIKE -> {
                canvas.drawCircle(s * 0.25f, s * 0.69f, s * 0.14f, tireStroke)
                canvas.drawCircle(s * 0.75f, s * 0.69f, s * 0.14f, tireStroke)
                canvas.drawCircle(s * 0.25f, s * 0.69f, s * 0.04f, bodyPaint)
                canvas.drawCircle(s * 0.75f, s * 0.69f, s * 0.04f, bodyPaint)
                canvas.drawRoundRect(RectF(s * 0.34f, s * 0.56f, s * 0.62f, s * 0.67f), 6f, 6f, whiteFill)
                val tankSeat = Path().apply {
                    moveTo(s * 0.24f, s * 0.48f)
                    lineTo(s * 0.44f, s * 0.48f)
                    quadTo(s * 0.55f, s * 0.37f, s * 0.66f, s * 0.43f)
                    lineTo(s * 0.63f, s * 0.54f)
                    lineTo(s * 0.28f, s * 0.54f)
                    close()
                }
                canvas.drawPath(tankSeat, bodyPaint)
                val fork = Path().apply {
                    moveTo(s * 0.63f, s * 0.33f)
                    lineTo(s * 0.75f, s * 0.69f)
                    moveTo(s * 0.58f, s * 0.31f)
                    lineTo(s * 0.70f, s * 0.34f)
                }
                canvas.drawPath(fork, tireStroke)
                canvas.drawCircle(s * 0.73f, s * 0.41f, s * 0.045f, goldPaint)
            }
            VehicleCategory.AUTO -> {
                canvas.drawCircle(s * 0.27f, s * 0.72f, s * 0.11f, tireStroke)
                canvas.drawCircle(s * 0.73f, s * 0.72f, s * 0.11f, tireStroke)
                val canopy = Path().apply {
                    moveTo(s * 0.20f, s * 0.66f)
                    lineTo(s * 0.22f, s * 0.28f)
                    quadTo(s * 0.58f, s * 0.22f, s * 0.78f, s * 0.46f)
                    lineTo(s * 0.82f, s * 0.66f)
                    close()
                }
                canvas.drawPath(canopy, bodyPaint)
                canvas.drawRoundRect(RectF(s * 0.28f, s * 0.34f, s * 0.55f, s * 0.50f), 6f, 6f, darkFill)
                canvas.drawRoundRect(RectF(s * 0.59f, s * 0.36f, s * 0.72f, s * 0.50f), 6f, 6f, whiteFill)
                canvas.drawCircle(s * 0.81f, s * 0.55f, s * 0.04f, whiteFill)
            }
            VehicleCategory.CAB, VehicleCategory.GO_GO -> {
                canvas.drawRoundRect(RectF(s * 0.41f, s * 0.22f, s * 0.59f, s * 0.29f), 4f, 4f, goldPaint)
                val roof = Path().apply {
                    moveTo(s * 0.27f, s * 0.47f)
                    lineTo(s * 0.36f, s * 0.30f)
                    lineTo(s * 0.64f, s * 0.30f)
                    lineTo(s * 0.73f, s * 0.47f)
                    close()
                }
                canvas.drawPath(roof, bodyPaint)
                canvas.drawRoundRect(RectF(s * 0.37f, s * 0.34f, s * 0.63f, s * 0.45f), 4f, 4f, darkFill)
                canvas.drawRoundRect(RectF(s * 0.15f, s * 0.46f, s * 0.85f, s * 0.67f), 10f, 10f, bodyPaint)
                canvas.drawCircle(s * 0.28f, s * 0.70f, s * 0.11f, tireStroke)
                canvas.drawCircle(s * 0.72f, s * 0.70f, s * 0.11f, tireStroke)
                canvas.drawCircle(s * 0.80f, s * 0.54f, s * 0.035f, whiteFill)
            }
            VehicleCategory.E_RICKSHAW -> {
                canvas.drawRoundRect(RectF(s * 0.22f, s * 0.18f, s * 0.78f, s * 0.26f), 8f, 8f, bodyPaint)
                canvas.drawLine(s * 0.26f, s * 0.25f, s * 0.24f, s * 0.52f, tireStroke)
                canvas.drawLine(s * 0.74f, s * 0.25f, s * 0.76f, s * 0.52f, tireStroke)
                canvas.drawRoundRect(RectF(s * 0.31f, s * 0.28f, s * 0.69f, s * 0.43f), 6f, 6f, whiteFill)
                canvas.drawRoundRect(RectF(s * 0.34f, s * 0.30f, s * 0.66f, s * 0.41f), 4f, 4f, darkFill)
                canvas.drawRoundRect(RectF(s * 0.23f, s * 0.50f, s * 0.77f, s * 0.70f), 8f, 8f, bodyPaint)
                canvas.drawRoundRect(RectF(s * 0.21f, s * 0.66f, s * 0.29f, s * 0.81f), 4f, 4f, whiteFill)
                canvas.drawRoundRect(RectF(s * 0.71f, s * 0.66f, s * 0.79f, s * 0.81f), 4f, 4f, whiteFill)
                canvas.drawRoundRect(RectF(s * 0.45f, s * 0.63f, s * 0.55f, s * 0.84f), 5f, 5f, whiteFill)
                canvas.drawCircle(s * 0.50f, s * 0.52f, s * 0.055f, goldPaint)
            }
            VehicleCategory.EV_SCOOTY -> {
                canvas.drawLine(s * 0.34f, s * 0.29f, s * 0.27f, s * 0.21f, tireStroke)
                canvas.drawLine(s * 0.66f, s * 0.29f, s * 0.73f, s * 0.21f, tireStroke)
                canvas.drawOval(RectF(s * 0.21f, s * 0.17f, s * 0.32f, s * 0.24f), bodyPaint)
                canvas.drawOval(RectF(s * 0.68f, s * 0.17f, s * 0.79f, s * 0.24f), bodyPaint)
                canvas.drawRoundRect(RectF(s * 0.30f, s * 0.27f, s * 0.70f, s * 0.36f), 10f, 10f, bodyPaint)
                canvas.drawOval(RectF(s * 0.43f, s * 0.28f, s * 0.57f, s * 0.35f), whiteFill)
                val apron = Path().apply {
                    moveTo(s * 0.35f, s * 0.38f)
                    lineTo(s * 0.65f, s * 0.38f)
                    lineTo(s * 0.60f, s * 0.66f)
                    lineTo(s * 0.40f, s * 0.66f)
                    close()
                }
                canvas.drawPath(apron, bodyPaint)
                canvas.drawRoundRect(RectF(s * 0.45f, s * 0.63f, s * 0.55f, s * 0.84f), 6f, 6f, whiteFill)
            }
            VehicleCategory.SCOOTY -> {
                canvas.drawCircle(s * 0.26f, s * 0.71f, s * 0.12f, tireStroke)
                canvas.drawCircle(s * 0.74f, s * 0.71f, s * 0.12f, tireStroke)
                val rearBody = Path().apply {
                    moveTo(s * 0.18f, s * 0.54f)
                    quadTo(s * 0.32f, s * 0.43f, s * 0.48f, s * 0.48f)
                    lineTo(s * 0.48f, s * 0.64f)
                    lineTo(s * 0.22f, s * 0.64f)
                    close()
                }
                canvas.drawPath(rearBody, bodyPaint)
                canvas.drawRoundRect(RectF(s * 0.44f, s * 0.60f, s * 0.64f, s * 0.66f), 4f, 4f, whiteFill)
                val frontShield = Path().apply {
                    moveTo(s * 0.60f, s * 0.34f)
                    lineTo(s * 0.70f, s * 0.36f)
                    lineTo(s * 0.74f, s * 0.64f)
                    lineTo(s * 0.62f, s * 0.64f)
                    close()
                }
                canvas.drawPath(frontShield, bodyPaint)
                canvas.drawCircle(s * 0.69f, s * 0.34f, s * 0.045f, goldPaint)
                canvas.drawCircle(s * 0.33f, s * 0.55f, s * 0.045f, redFuelPaint)
            }
        }
        return BitmapDrawable(resources, bmp)
    }

    private fun speakSwitchState(ctx: Context, soundEnabled: Boolean, featureName: String, isOn: Boolean) {
        if (!soundEnabled) return
        val stateWord = if (isOn) {
            tr("is on", "चालू है", "চালু হৈছে")
        } else {
            tr("is off", "बंद है", "বন্ধ হৈছে")
        }
        speakText(ctx, true, "$featureName $stateWord")
    }

    private fun answerRiderHindiQuestion(spokenRaw: String): String {
        val q = spokenRaw.trim().lowercase(Locale("hi", "IN"))
        return when {
            q.contains("पिकअप") || q.contains("pickup") || q.contains("ड्रॉप") || q.contains("drop") ||
                q.contains("किराया") || q.contains("फेयर") || q.contains("fare") || q.contains("अमाउंट") || q.contains("ऑफ") ->
                "पिकअप, ड्रॉप और किराया ऑफ रहने और ऑटो एक्सेप्ट ऑन रहने पर दूरी या किराए की कोई रोक नहीं लगती, लेकिन एक्सेप्ट तभी होगा जब स्क्रीन पर एक्सेप्ट बटन आए। जब कोई नियम ऑन रहता है, तो उसी तय सीमा के अनुसार नियम काम करता है।"
            q.contains("इंजन") || q.contains("engine") || q.contains("लोकेशन") || q.contains("gps") || q.contains("location") ->
                "ऊपर दाएँ कोने के तीन डॉट मेनू से एक्टिवेट इंजन दबाएं, और फ़ोन में लोकेशन व जीपीएस चालू रखें। इससे आपकी लाइव लोकेशन अपडेट होती है।"
            q.contains("एक्सेसिबिलिटी") || q.contains("accessibility") ->
                "फ़ोन की एक्सेसिबिलिटी में Downloaded apps के अंदर Captain Smart Pro ऑन रखना ज़रूरी है ताकि ऑटो एक्सेप्ट काम कर सके।"
            q.contains("बैटरी") || q.contains("battery") ->
                "बैटरी सेटिंग्स में ऐप को No restrictions पर रखें और कम बैटरी होने पर समय पर चार्ज करें।"
            q.contains("पार्सल") || q.contains("parcel") ->
                "पार्सल बटन ऑन रखने पर केवल पार्सल मोड सक्रिय रहता है, और सामान्य काम के लिए आप इसे ऑफ रख सकते हैं।"
            else ->
                "आपका सवाल सुना गया। ऊपर तीन डॉट मेनू से इंजन एक्टिव करें, Downloaded apps में Accessibility ऑन रखें और बैटरी परमिशन दें।"
        }
    }

    private fun showMicPermissionOnDialog(ctx: Context, onRetry: () -> Unit) {
        AlertDialog.Builder(ctx)
            .setTitle(tr("🎙️ Turn ON Mic Permission", "🎙️ माइक (Mic) अनुमति चालू करें", "🎙️ মাইক (Mic) অনুমতি অন কৰক"))
            .setMessage(
                tr(
                    "To ask questions by voice, please turn ON Microphone permission.",
                    "आवाज़ से सवाल पूछने के लिए माइक (Microphone) की अनुमति चालू करें।",
                    "মাত দি প্ৰশ্ন সুধিবলৈ মাইক (Microphone) অনুমতি অন কৰক।"
                )
            )
            .setPositiveButton(tr("🎙️ Allow Mic Now", "🎙️ अभी माइक ऑन करें", "🎙️ এতিয়া মাইক অন কৰক")) { _, _ ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    pendingAiVoiceStart = onRetry
                    requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), reqAudioPerm)
                }
            }
            .setNeutralButton(tr("⚙️ Open App Settings", "⚙️ सेटिंग्स से ऑन करें", "⚙️ এপ ছেটিংছ খোলক")) { _, _ ->
                try {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${ctx.packageName}")
                    }
                    ctx.startActivity(intent)
                } catch (_: Exception) {
                }
            }
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun handleAiVoiceHelpClick(
        ctx: Context,
        soundEnabled: Boolean,
        onDone: () -> Unit
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0
        ) {
            pendingAiVoiceStart = { handleAiVoiceHelpClick(ctx, soundEnabled, onDone) }
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), reqAudioPerm)
            return
        }

        speakText(
            ctx,
            soundEnabled,
            "कैप्टन स्मार्ट प्रो में आपको मैं किस तरह से मदद कर सकता हूं?",
            onDone = { startSilentHindiVoiceListener(ctx, onDone) }
        )
    }

    private fun startSilentHindiVoiceListener(
        ctx: Context,
        onDone: () -> Unit
    ) {
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
                speakText(ctx, true, "आपके फ़ोन में वॉइस पहचान सेवा उपलब्ध नहीं है।")
                return
            }
            speechRecognizer?.destroy()
            val recognizer = SpeechRecognizer.createSpeechRecognizer(ctx)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        showMicPermissionOnDialog(ctx) {
                            handleAiVoiceHelpClick(ctx, true, onDone)
                        }
                    } else {
                        speakText(ctx, true, "आवाज़ साफ़ सुनाई नहीं दी, कृपया फिर से दबाकर बोलें।")
                    }
                }
                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val spoken = matches?.firstOrNull()?.trim().orEmpty()
                    if (spoken.isEmpty()) {
                        speakText(ctx, true, "कृपया अपना सवाल फिर से बोलें।")
                        return
                    }
                    onDone()
                    val reply = answerRiderHindiQuestion(spoken)
                    speakText(ctx, true, reply)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer.startListening(intent)
        } catch (_: Exception) {
            showMicPermissionOnDialog(ctx) {
                handleAiVoiceHelpClick(ctx, true, onDone)
            }
        }
    }

    private fun countWords(text: String): Int {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return 0
        return trimmed.split(Regex("\\s+")).size
    }

    private fun computeRemainingDays(
        trialStart: Long,
        activeUntil: Long,
        customTrialDays: Long?,
        nowMillis: Long
    ): Long {
        val validUntil = getEffectivePlanDeadlineMs(trialStart, activeUntil, customTrialDays)
        if (validUntil <= nowMillis) return 0L
        val diffMillis = validUntil - nowMillis
        val dayMs = TimeUnit.DAYS.toMillis(1)
        return (diffMillis + dayMs - 1L) / dayMs
    }

    private fun shouldAcceptOrderDirectly(pickupOn: Boolean, dropOn: Boolean, fareOn: Boolean): Boolean {
        return !pickupOn && !dropOn && !fareOn
    }

    @Suppress("DEPRECATION")
    private fun isLocationMocked(loc: Location): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                loc.isMock
            } else {
                loc.isFromMockProvider
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun hasRiderLocationPermission(ctx: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == 0 ||
                ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == 0
        } else {
            true
        }
    }

    private fun isDeviceLocationEnabled(ctx: Context): Boolean {
        return try {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                lm.isLocationEnabled
            } else {
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun requireLocationAndGpsForEngine(ctx: Context, onReady: () -> Unit) {
        if (!hasRiderLocationPermission(ctx)) {
            pendingEngineActivateCallback = onReady
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                requestPermissions(
                    arrayOf(
                        android.Manifest.permission.ACCESS_FINE_LOCATION,
                        android.Manifest.permission.ACCESS_COARSE_LOCATION
                    ),
                    reqEngineLocationPerm
                )
            } else {
                showPermissionRequiredGateDialog(ctx, onReady)
            }
            return
        }

        if (!isDeviceLocationEnabled(ctx)) {
            showDeviceGpsSettingsDialog(ctx)
            return
        }

        registerLocationUpdates(ctx)
        onReady()
    }

    private fun showDeviceGpsSettingsDialog(ctx: Context) {
        AlertDialog.Builder(ctx)
            .setTitle(tr("📡 Phone GPS / Location is OFF", "📡 फ़ोन का GPS / Location बंद है", "📡 ফোনৰ GPS / Location বন্ধ আছে"))
            .setMessage(
                tr(
                    "Phone Location (GPS) must be turned ON to activate the engine.",
                    "इंजन चालू करने के लिए फ़ोन की Location (GPS) चालू करना अनिवार्य है।",
                    "ইঞ্জিন চালু কৰিবলৈ ফোনৰ Location (GPS) অন কৰাটো বাধ্যতামূলক।"
                )
            )
            .setCancelable(false)
            .setPositiveButton(tr("Open Location Settings", "Location सेटिंग खोलें", "Location ছেটিং খোলক")) { _, _ ->
                try {
                    ctx.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                } catch (_: Exception) {
                }
            }
            .setNegativeButton(tr("Cancel", "बंद रखें", "বন্ধ ৰাখক"), null)
            .show()
    }

    private fun showPermissionRequiredGateDialog(ctx: Context, onRetryGranted: () -> Unit) {
        AlertDialog.Builder(ctx)
            .setTitle(tr("📍 Location Permission Required", "📍 लोकेशन परमिशन ज़रूरी है", "📍 লোকেচন অনুমতি প্ৰয়োজন"))
            .setMessage(
                tr(
                    "Engine cannot start without Location permission. Please allow Location permission.",
                    "लोकेशन परमिशन दिए बिना इंजन चालू नहीं होगा। कृपया परमिशन दें।",
                    "লোকেচন অনুমতি নিদিয়াকৈ ইঞ্জিন চালু নহয়। অনুগ্ৰহ কৰি অনুমতি দিয়ক।"
                )
            )
            .setCancelable(false)
            .setPositiveButton(tr("Allow Permission", "परमिशन दें", "অনুমতি দিয়ক")) { _, _ ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    pendingEngineActivateCallback = onRetryGranted
                    requestPermissions(
                        arrayOf(
                            android.Manifest.permission.ACCESS_FINE_LOCATION,
                            android.Manifest.permission.ACCESS_COARSE_LOCATION
                        ),
                        reqEngineLocationPerm
                    )
                }
            }
            .setNeutralButton(tr("App Settings", "सेटिंग्स खोलें", "এপ ছেটিংছ")) { _, _ ->
                try {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${ctx.packageName}")
                    }
                    ctx.startActivity(intent)
                } catch (_: Exception) {
                }
            }
            .setNegativeButton(tr("Keep Off", "बंद रखें", "বন্ধ ৰাখক")) { _, _ ->
                pendingEngineActivateCallback = null
            }
            .show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == reqEngineLocationPerm) {
            val callback = pendingEngineActivateCallback
            pendingEngineActivateCallback = null
            if (hasRiderLocationPermission(this)) {
                if (!isDeviceLocationEnabled(this)) {
                    showDeviceGpsSettingsDialog(this)
                } else {
                    registerLocationUpdates(this)
                    callback?.invoke()
                }
            } else {
                showPermissionRequiredGateDialog(this) {
                    callback?.invoke()
                }
            }
        } else if (requestCode == reqAudioPerm) {
            val aiCb = pendingAiVoiceStart
            pendingAiVoiceStart = null
            if (grantResults.isNotEmpty() && grantResults[0] == 0) {
                aiCb?.invoke()
            } else {
                showMicPermissionOnDialog(this) {
                    aiCb?.invoke()
                }
            }
        }
    }

    private fun startLocationLoop(
        riderId: String,
        riderName: String,
        vehicleKey: String?,
        photoB64: String,
        hardwareId: String
    ) {
        activeLocationRiderId = riderId
        activeLocationRiderName = riderName
        activeLocationVehicleKey = vehicleKey
        activeLocationPhotoB64 = photoB64
        activeLocationHardwareId = hardwareId
        if (hasRiderLocationPermission(this) && isDeviceLocationEnabled(this)) {
            isLocationLoopRunning = true
            registerLocationUpdates(this)
            locationHandler.removeCallbacks(locationRunnable)
            locationHandler.post(locationRunnable)
        }
    }

    private fun stopLocationLoop() {
        isLocationLoopRunning = false
        locationHandler.removeCallbacks(locationRunnable)
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.removeUpdates(gpsListener)
        } catch (_: Exception) {
        }
    }

    private fun registerLocationUpdates(ctx: Context) {
        try {
            if (!hasRiderLocationPermission(ctx) || !isDeviceLocationEnabled(ctx)) return
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                try {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5_000L, 2f, gpsListener, Looper.getMainLooper())
                    val gpsLoc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    if (gpsLoc != null && !isLocationMocked(gpsLoc) && (gpsLoc.latitude != 0.0 || gpsLoc.longitude != 0.0)) {
                        latestLat = gpsLoc.latitude
                        latestLng = gpsLoc.longitude
                        lastLocationFixTime = System.currentTimeMillis()
                    }
                } catch (_: Exception) {
                }
            } else if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                try {
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 7_000L, 5f, gpsListener, Looper.getMainLooper())
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun pushRiderLiveLocation(
        ctx: Context,
        riderId: String,
        riderName: String,
        vehicleKey: String?,
        photoB64: String,
        hardwareId: String
    ) {
        if (!hasRiderLocationPermission(ctx) || !isDeviceLocationEnabled(ctx)) return
        syncTodayStatsInPrefs(ctx)
        val nowMillis = System.currentTimeMillis()
        val coords = readCurrentLocation(ctx)
        val cleanVehicle = VehicleCategory.fromKey(vehicleKey)?.key ?: "bike"
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val riderRides = maxOf(prefs.getInt("total_rides", 0), prefs.getInt("auto_accepted_count", 0))
        val riderEarnings = prefs.getInt("total_earnings", 0)
        try {
            val rootRef = FirebaseDatabase.getInstance().reference.child("captain_smart_pro")
            val riderMap = mutableMapOf<String, Any>(
                "riderId" to riderId,
                "fullName" to riderName,
                "mobile" to riderId,
                "vehicleType" to cleanVehicle,
                "hardwareId" to hardwareId,
                "photoB64" to photoB64,
                "online" to true,
                "liveLocationOn" to true,
                "movementStatus" to lastMovementText,
                "isSharingLocation" to (coords != null),
                "totalRides" to riderRides,
                "acceptedRides" to riderRides,
                "totalEarnings" to riderEarnings,
                "lastSeen" to nowMillis
            )
            if (coords != null) {
                riderMap["lat"] = coords.first
                riderMap["lng"] = coords.second
                riderMap["lastLat"] = coords.first
                riderMap["lastLng"] = coords.second
                riderMap["locationUpdatedAt"] = nowMillis
            }
            rootRef.child("riders").child(riderId).updateChildren(riderMap)
        } catch (_: Exception) {
        }
    }

    private fun readCurrentLocation(ctx: Context): Pair<Double, Double>? {
        if (!hasRiderLocationPermission(ctx) || !isDeviceLocationEnabled(ctx)) return null
        return try {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val now = System.currentTimeMillis()
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                try {
                    val gpsLoc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    val isFreshGps = gpsLoc != null && (now - gpsLoc.time) <= TimeUnit.MINUTES.toMillis(5)
                    if (gpsLoc != null && isFreshGps && !isLocationMocked(gpsLoc) && (gpsLoc.latitude != 0.0 || gpsLoc.longitude != 0.0)) {
                        latestLat = gpsLoc.latitude
                        latestLng = gpsLoc.longitude
                        lastLocationFixTime = now
                        return Pair(gpsLoc.latitude, gpsLoc.longitude)
                    }
                } catch (_: Exception) {
                }
            }
            val cachedLat = latestLat
            val cachedLng = latestLng
            if (cachedLat != null && cachedLng != null && (cachedLat != 0.0 || cachedLng != 0.0)) {
                Pair(cachedLat, cachedLng)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun formatLastSyncAge(nowMillis: Long): String {
        if (lastLocationFixTime <= 0L) {
            return tr("GPS: Waiting", "GPS: प्रतीक्षा में", "GPS: অপেক্ষাৰত")
        }
        val sec = ((nowMillis - lastLocationFixTime) / 1000L).coerceAtLeast(0L)
        return when {
            sec < 60L -> tr("GPS: ${sec}s ago", "GPS: ${sec} सेकंड पहले", "GPS: ${sec} ছেকেণ্ড পূৰ্বে")
            else -> tr("GPS: ${sec / 60L}m ago", "GPS: ${sec / 60L} मिनट पहले", "GPS: ${sec / 60L} মিনিট পূৰ্বে")
        }
    }

    private fun shareRiderLiveLocationWithFamily(ctx: Context, riderName: String, riderId: String) {
        if (!hasRiderLocationPermission(ctx)) {
            Toast.makeText(
                ctx,
                tr("Please allow Location permission first", "कृपया पहले लोकेशन परमिशन दें", "অনুগ্ৰহ কৰি প্ৰথমে লোকেচন অনুমতি দিয়ক"),
                Toast.LENGTH_LONG
            ).show()
            return
        }
        if (!isDeviceLocationEnabled(ctx)) {
            showDeviceGpsSettingsDialog(ctx)
            return
        }
        registerLocationUpdates(ctx)
        val coords = readCurrentLocation(ctx)
        if (coords == null) {
            Toast.makeText(
                ctx,
                tr(
                    "Waiting for GPS signal... Keep GPS ON and try again in a few seconds.",
                    "GPS सिग्नल मिल रहा है... GPS चालू रखें और कुछ सेकंड में फिर दबाएं।",
                    "GPS সংকেত পোৱা হৈছে... GPS অন ৰাখক আৰু কেইছেকেণ্ডমান পাছত পুনৰ টিপক।"
                ),
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val mapsLink = "https://maps.google.com/?q=${coords.first},${coords.second}"
        val shareBody = tr(
            "📍 Live Location of $riderName ($riderId)\nStatus: $lastMovementText\nMap: $mapsLink",
            "📍 $riderName ($riderId) की लाइव लोकेशन\nस्थिति: $lastMovementText\nमैप लिंक: $mapsLink",
            "📍 $riderName ($riderId) ৰ লাইভ লোকেচন\nঅৱস্থা: $lastMovementText\nমেপ লিংক: $mapsLink"
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Live Location - $riderName")
            putExtra(Intent.EXTRA_TEXT, shareBody)
        }
        try {
            ctx.startActivity(
                Intent.createChooser(
                    shareIntent,
                    tr("Share Live Location via", "लाइव लोकेशन शेयर करें", "লাইভ লোকেচন শ্বেয়াৰ কৰক")
                )
            )
        } catch (_: Exception) {
            Toast.makeText(ctx, mapsLink, Toast.LENGTH_LONG).show()
        }
    }

    private fun shareReferralOnWhatsApp(ctx: Context, riderName: String, referralCode: String) {
        val shareText = """
🏍️ *Captain Smart Pro* में जुड़ें और बोनस दिन पाएं!
🎁 New Account बनाते समय मेरा Referral Code डालें: *$referralCode*
✅ कोड डालते ही आपको और मुझे दोनों को बोनस वैलिडिटी मिलेगी!
📲 App: Captain Smart Pro
        """.trimIndent()

        val waIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
            setPackage("com.whatsapp")
        }
        try {
            ctx.startActivity(waIntent)
        } catch (_: Exception) {
            try {
                val fallback = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, shareText)
                }
                ctx.startActivity(Intent.createChooser(fallback, "Share Referral Code ($referralCode)"))
            } catch (_: Exception) {
                Toast.makeText(ctx, "Referral Code: $referralCode", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun open3dReferAndEarnDialog(ctx: Context, riderId: String, riderName: String) {
        val refCode = cleanRiderId(riderId)
        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(bgDark)
            setPadding(16, 14, 16, 22)
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val heroCard = makeCard(ctx, cardElevated, accentGold).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }
        heroCard.addView(TextView(ctx).apply {
            text = "🎁 REFER & EARN PROGRAM"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            gravity = Gravity.CENTER
        })
        heroCard.addView(TextView(ctx).apply {
            text = "3 Easy Steps • Share Code & Get Bonus Days"
            textSize = 12f
            setTextColor(textWhite)
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 10)
        })

        val stepsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        fun makeStepBox(stepNo: String, title: String, desc: String): LinearLayout {
            return LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = make3dPill(cardDark, borderSlate, 12f)
                setPadding(8, 10, 8, 10)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = if (stepNo != "3") 6 else 0
                }
                addView(TextView(ctx).apply {
                    text = "STEP $stepNo"
                    textSize = 10f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(accentGold)
                    gravity = Gravity.CENTER
                })
                addView(TextView(ctx).apply {
                    text = title
                    textSize = 11f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(textWhite)
                    gravity = Gravity.CENTER
                    setPadding(0, 2, 0, 2)
                })
                addView(TextView(ctx).apply {
                    text = desc
                    textSize = 10f
                    setTextColor(textMuted)
                    gravity = Gravity.CENTER
                })
            }
        }
        stepsRow.addView(makeStepBox("1", "📱 Share Code", "Apna Mobile Number bhejo"))
        stepsRow.addView(makeStepBox("2", "🆕 New Join", "New rider code daale"))
        stepsRow.addView(makeStepBox("3", "🎉 Bonus", "Dono ko extra din"))
        heroCard.addView(stepsRow)
        col.addView(heroCard)

        val bonusRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }
        val youBonusCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = make3dPill(accentBlue, accentGold, 14f)
            setPadding(10, 12, 10, 12)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = 6
            }
            addView(TextView(ctx).apply {
                text = "🎁 Aapko Milega"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(textWhite)
                gravity = Gravity.CENTER
            })
            addView(TextView(ctx).apply {
                text = "+${referrerBonusDays} Days Bonus"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(accentGreenBright)
                gravity = Gravity.CENTER
                setPadding(0, 4, 0, 0)
            })
        }
        val friendBonusCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = make3dPill(accentTeal, accentGold, 14f)
            setPadding(10, 12, 10, 12)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 6
            }
            addView(TextView(ctx).apply {
                text = "🆕 New Rider Ko"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(textWhite)
                gravity = Gravity.CENTER
            })
            addView(TextView(ctx).apply {
                text = "+${newRiderBonusDays} Days Bonus"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(accentGold)
                gravity = Gravity.CENTER
                setPadding(0, 4, 0, 0)
            })
        }
        bonusRow.addView(youBonusCard)
        bonusRow.addView(friendBonusCard)
        col.addView(bonusRow)

        val codeCard = makeCard(ctx, cardDark, accentGold).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }
        codeCard.addView(TextView(ctx).apply {
            text = "🔑 Aapka Referral Code (Mobile Number)"
            textSize = 12f
            setTextColor(textMuted)
            gravity = Gravity.CENTER
        })
        codeCard.addView(TextView(ctx).apply {
            text = refCode
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGreenBright)
            gravity = Gravity.CENTER
            setPadding(0, 6, 0, 10)
        })

        val actionBtns = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        actionBtns.addView(makeStyledButton(ctx, "📋 COPY CODE", cardElevated).apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = 6
            }
            setOnClickListener {
                try {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Referral Code", refCode))
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "Copied Referral Code: $refCode", Toast.LENGTH_SHORT).show()
            }
        })
        actionBtns.addView(makeStyledButton(ctx, "💬 WHATSAPP SHARE", accentGreen).apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 6
            }
            setOnClickListener { shareReferralOnWhatsApp(ctx, riderName, refCode) }
        })
        codeCard.addView(actionBtns)
        col.addView(codeCard)

        scroll.addView(col)
        AlertDialog.Builder(ctx)
            .setView(scroll)
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun openAdminReferEarnDialog(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val enableSw = Switch(ctx).apply {
            text = "Enable Refer & Earn Program"
            isChecked = referEarnEnabled
        }
        val refDaysEt = EditText(ctx).apply {
            hint = "Referrer Bonus Days (e.g. 5)"
            setText(referrerBonusDays.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val newDaysEt = EditText(ctx).apply {
            hint = "New Rider Bonus Days (e.g. 5)"
            setText(newRiderBonusDays.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }

        box.addView(enableSw)
        box.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 10) })
        box.addView(TextView(ctx).apply { text = "Referrer Rider Bonus Days:" })
        box.addView(refDaysEt)
        box.addView(TextView(ctx).apply { text = "New Joining Rider Bonus Days:" })
        box.addView(newDaysEt)

        AlertDialog.Builder(ctx)
            .setTitle("🎁 Refer & Earn Settings")
            .setView(box)
            .setPositiveButton("Save Refer Settings") { _, _ ->
                referEarnEnabled = enableSw.isChecked
                referrerBonusDays = (refDaysEt.text.toString().trim().toLongOrNull() ?: 5L).coerceAtLeast(0L)
                newRiderBonusDays = (newDaysEt.text.toString().trim().toLongOrNull() ?: 5L).coerceAtLeast(0L)

                prefs.edit()
                    .putBoolean("ref_earn_enabled", referEarnEnabled)
                    .putLong("ref_referrer_days", referrerBonusDays)
                    .putLong("ref_new_rider_days", newRiderBonusDays)
                    .apply()

                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("config")
                        .updateChildren(
                            mapOf(
                                "referEarnEnabled" to referEarnEnabled,
                                "referrerBonusDays" to referrerBonusDays,
                                "newRiderBonusDays" to newRiderBonusDays
                            )
                        )
                } catch (_: Exception) {
                }
                Toast.makeText(
                    ctx,
                    "Refer & Earn Saved: Referrer +${referrerBonusDays}d, New Rider +${newRiderBonusDays}d",
                    Toast.LENGTH_LONG
                ).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun deleteRiderFromAdmin(ctx: Context, targetRiderId: String, onDone: () -> Unit) {
        val cleanId = cleanRiderId(targetRiderId)
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove("trial_start_$cleanId")
            .remove("active_until_$cleanId")
            .remove("blocked_$cleanId")
            .remove("local_chat_$cleanId")
            .apply()
        if (cleanRiderId(prefs.getString("rider_mobile_id", "") ?: "") == cleanId) {
            prefs.edit()
                .remove("rider_full_name")
                .remove("rider_mobile_id")
                .remove("rider_vehicle_type")
                .remove("rider_photo_b64")
                .apply()
        }
        try {
            val root = FirebaseDatabase.getInstance().reference.child("captain_smart_pro")
            root.child("riders").child(cleanId).removeValue()
            root.child("payment_requests").child(cleanId).removeValue()
            FirebaseDatabase.getInstance().reference.child("riders").child(cleanId).removeValue()
        } catch (_: Exception) {
        }
        Toast.makeText(
            ctx,
            "Rider $cleanId deleted. Can create fresh account with same number.",
            Toast.LENGTH_LONG
        ).show()
        onDone()
    }

    private fun resetLocalLoginForFreshAccount(ctx: Context, hardwareId: String) {
        stopDashboardUiTicker()
        stopLocationLoop()
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prevRiderId = cleanRiderId(prefs.getString("rider_mobile_id", "") ?: "")
        prefs.edit()
            .remove("rider_full_name")
            .remove("rider_mobile_id")
            .remove("rider_vehicle_type")
            .remove("rider_photo_b64")
            .remove("total_rides")
            .remove("total_earnings")
            .remove("today_rides")
            .remove("today_earnings")
            .apply()
        if (prevRiderId.isNotEmpty()) {
            prefs.edit()
                .remove("trial_start_$prevRiderId")
                .remove("active_until_$prevRiderId")
                .remove("blocked_$prevRiderId")
                .remove("local_chat_$prevRiderId")
                .apply()
        }
        Toast.makeText(
            ctx,
            tr("Previous login cleared for fresh account", "पुराना लॉगिन हटाया गया, नया अकाउंट बनाएं", "পুৰণি লগইন আঁতৰোৱা হ'ল, নতুন একাউণ্ট বনাওক"),
            Toast.LENGTH_LONG
        ).show()
        showRiderRegistrationScreen(ctx, hardwareId, "", "", "", "")
    }

    private fun openAccessibilityScreen(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(ctx, "Open Phone Settings > Accessibility > Downloaded apps", Toast.LENGTH_LONG).show()
        }
    }

    private fun applyTtsLanguageAndSoftVoice() {
        val engine = tts ?: return
        val targetLocale = when (selectedLang) {
            "HI" -> Locale("hi", "IN")
            "AS" -> Locale("as", "IN")
            else -> Locale.US
        }
        val res = engine.setLanguage(targetLocale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.language = if (selectedLang == "AS") Locale("hi", "IN") else Locale.US
        }
        engine.setPitch(1.06f)
        engine.setSpeechRate(0.85f)
    }

    private fun openLanguageSelectionDialog(ctx: Context, onSelected: () -> Unit) {
        val options = arrayOf(
            "English",
            "हिन्दी (Hindi)",
            "অসমীয়া (Assamese)"
        )
        val codes = arrayOf("EN", "HI", "AS")
        val currentIdx = codes.indexOf(selectedLang).coerceAtLeast(0)

        AlertDialog.Builder(ctx)
            .setTitle(tr("🌐 Select Language", "🌐 भाषा चुनें", "🌐 ভাষা বাছনি কৰক"))
            .setSingleChoiceItems(options, currentIdx) { dialog, which ->
                val chosen = codes.getOrElse(which) { "HI" }
                selectedLang = chosen
                applyTtsLanguageAndSoftVoice()
                ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString("app_lang", selectedLang)
                    .apply()
                val msg = when (selectedLang) {
                    "HI" -> "हिन्दी भाषा चुनी गई है"
                    "AS" -> "অসমীয়া ভাষা বাছনি কৰা হৈছে"
                    else -> "English language selected"
                }
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                speakText(ctx, true, msg)
                dialog.dismiss()
                onSelected()
            }
            .setNegativeButton(tr("Cancel", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun buildAboutBodyText(): String {
        if (customAboutText.isNotBlank()) return customAboutText
        return tr(
            en = """
Captain Smart Pro — Companion for Every Rider

1. Rules & Auto Accept
• Open Settings > Accessibility > Downloaded apps > Captain Smart Pro and turn it ON.
• Set Pickup (Km), Drop (Km), Min Fare (₹), and Parcel mode cleanly while display is ON.

2. History & Messenger
• Ride history stays for 4 hours and auto-deletes after 4 hours.
• Rider messages stay for 12 hours and auto-delete after 12 hours.
            """.trimIndent(),
            hi = """
Captain Smart Pro — राइडर भाइयों का अपना साथी

1. नियम और Auto Accept
• फ़ोन की Settings > Accessibility > Downloaded apps > Captain Smart Pro को ON करें।
• Pickup (Km), Drop (Km), Min Fare (₹) और Parcel मोड साफ़ रखें।

2. हिस्ट्री और Messenger
• एक्सेप्ट हुई राइड की हिस्ट्री 4 घंटे तक रहती है और 4 घंटे बाद अपने आप हट जाती है।
• राइडर मैसेज 12 घंटे तक रहते हैं और 12 घंटे बाद अपने आप हट जाते हैं।
            """.trimIndent(),
            asText = """
Captain Smart Pro — ৰাইডাৰ ভাইসকলৰ আপোন সংগী

১. নিয়ম আৰু Auto Accept
• ফোনৰ Settings > Accessibility > Downloaded apps > Captain Smart Pro অন কৰক।
• Pickup, Drop, Min Fare আৰু Parcel মোড ব্যৱহাৰ কৰক।
            """.trimIndent()
        )
    }

    private fun openAdminAboutEditorDialog(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 20, 28, 16)
        }
        box.addView(TextView(ctx).apply {
            text = "जो भी यहाँ लिखकर सेव करेंगे, राइडर्स को About सेक्शन में वही दिखेगा:"
            textSize = 12f
            setPadding(0, 0, 0, 8)
        })
        val aboutEt = EditText(ctx).apply {
            setText(buildAboutBodyText())
            minLines = 6
            gravity = Gravity.TOP or Gravity.START
        }
        box.addView(aboutEt)

        AlertDialog.Builder(ctx)
            .setTitle("✏️ Edit About Section (For Riders)")
            .setView(box)
            .setPositiveButton("Save About") { _, _ ->
                val newAbout = aboutEt.text.toString().trim()
                customAboutText = newAbout
                prefs.edit().putString("custom_about_text", newAbout).apply()
                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("config")
                        .child("aboutText")
                        .setValue(newAbout)
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "About text updated for riders", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openAboutSectionDialog(ctx: Context) {
        val aboutText = buildAboutBodyText()
        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(bgDark)
            setPadding(20, 14, 20, 24)
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val topHeader = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 12)
        }
        val titleTv = TextView(ctx).apply {
            text = tr("ℹ️ About Captain Smart Pro", "ℹ️ Captain Smart Pro के बारे में", "ℹ️ Captain Smart Pro ৰ বিষয়ে")
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGreenBright)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val topRightPlayBtn = Button(ctx).apply {
            text = tr("▶ Play", "▶ सुनें", "▶ শুনক")
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.BLACK)
            background = make3dPill(accentGold, Color.parseColor("#FEF08A"), 12f)
            setPadding(16, 8, 16, 8)
            setOnClickListener {
                applyTtsLanguageAndSoftVoice()
                speakText(ctx, true, aboutText)
            }
        }
        topHeader.addView(titleTv)
        topHeader.addView(topRightPlayBtn)
        col.addView(topHeader)

        val bodyCard = makeCard(ctx, cardDark, borderSlate)
        bodyCard.addView(TextView(ctx).apply {
            text = aboutText
            textSize = 13f
            setTextColor(textWhite)
            setLineSpacing(6f, 1.15f)
        })
        col.addView(bodyCard)
        scroll.addView(col)

        AlertDialog.Builder(ctx)
            .setView(scroll)
            .setOnDismissListener {
                try { tts?.stop() } catch (_: Exception) {}
            }
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun pickPhotoFromGallery(ctx: Context, onBase64Ready: (String) -> Unit) {
        pendingPhotoCallback = onBase64Ready
        val intent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        try {
            startActivityForResult(intent, reqPickImage)
        } catch (_: Exception) {
            Toast.makeText(ctx, "Gallery not available", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == reqPickImage) {
            val callback = pendingPhotoCallback
            pendingPhotoCallback = null
            if (resultCode == RESULT_OK && data?.data != null && callback != null) {
                try {
                    val inputStream = contentResolver.openInputStream(data.data!!)
                    val original = BitmapFactory.decodeStream(inputStream)
                    inputStream?.close()
                    if (original != null) {
                        val maxDim = 1280
                        val ratio = minOf(
                            maxDim.toFloat() / original.width.coerceAtLeast(1),
                            maxDim.toFloat() / original.height.coerceAtLeast(1),
                            1f
                        )
                        val w = (original.width * ratio).toInt().coerceAtLeast(1)
                        val h = (original.height * ratio).toInt().coerceAtLeast(1)
                        val scaled = Bitmap.createScaledBitmap(original, w, h, true)
                        val baos = ByteArrayOutputStream()
                        scaled.compress(Bitmap.CompressFormat.JPEG, 92, baos)
                        val encoded = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                        callback(encoded)
                    }
                } catch (_: Exception) {
                    Toast.makeText(this, "Could not read photo", Toast.LENGTH_SHORT).show()
                }
            }
        } else if (requestCode == reqPickAudio) {
            val audioCb = pendingAudioCallback
            pendingAudioCallback = null
            if (resultCode == RESULT_OK && data?.data != null && audioCb != null) {
                audioCb(data.data!!)
            }
        }
    }

    private fun decodeBase64Bitmap(base64Str: String): Bitmap? {
        if (base64Str.isBlank()) return null
        return try {
            val bytes = Base64.decode(base64Str, Base64.DEFAULT)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (maxSide / sample > 1280) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun openLargePhotoDialog(ctx: Context, bmp: Bitmap, title: String) {
        try {
            val screenW = ctx.resources.displayMetrics.widthPixels
            val baseW = (screenW * 0.85f).toInt().coerceAtLeast(360)
            val aspect = if (bmp.width > 0) bmp.height.toFloat() / bmp.width.toFloat() else 1.3f
            val baseH = (baseW * aspect).toInt().coerceIn(300, 1100)

            val scroll = ScrollView(ctx)
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(20, 16, 20, 20)
                gravity = Gravity.CENTER_HORIZONTAL
            }

            val bigView = ImageView(ctx).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                layoutParams = LinearLayout.LayoutParams(baseW, baseH).apply {
                    bottomMargin = 14
                }
            }

            val downloadBtn = makeStyledButton(ctx, "⬇️ Download HD Photo", accentGreen).apply {
                textSize = 12f
                setOnClickListener {
                    val saved = saveBitmapToGalleryFile(ctx, bmp, "CaptainSmartPro_${System.currentTimeMillis()}.jpg")
                    Toast.makeText(
                        ctx,
                        if (saved) "HD Photo saved to Gallery (${readLiveNetworkSpeedLabel()})" else "Could not save photo",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            box.addView(bigView)
            box.addView(downloadBtn)
            scroll.addView(box)

            AlertDialog.Builder(ctx)
                .setTitle(title)
                .setView(scroll)
                .setNegativeButton("Close", null)
                .show()
        } catch (_: Exception) {
            Toast.makeText(ctx, "Unable to open photo", Toast.LENGTH_SHORT).show()
        }
    }

    private fun parseAmountFromPlanLabel(planLabel: String): Int {
        val match = Regex("₹\\s*(\\d+)").find(planLabel)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    private fun detachRiderSubscriptionWatcher() {
        val prevPath = riderSubSyncRefPath
        val prevListener = riderSubSyncListener
        riderSubSyncRefPath = null
        riderSubSyncListener = null
        if (prevPath != null && prevListener != null) {
            try {
                FirebaseDatabase.getInstance().reference.child(prevPath).removeEventListener(prevListener)
            } catch (_: Exception) {
            }
        }
    }

    private fun attachRiderSubscriptionWatcher(ctx: Context, riderId: String, riderName: String) {
        val cleanId = cleanRiderId(riderId)
        if (cleanId.isBlank()) return
        val path = "captain_smart_pro/riders/$cleanId"
        if (riderSubSyncRefPath == path && riderSubSyncListener != null) return
        detachRiderSubscriptionWatcher()

        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val listener = object : ValueEventListener {
            override fun onDataChange(snap: DataSnapshot) {
                val dbBlocked = snap.child("blocked").getValue(Boolean::class.java) ?: false
                prefs.edit().putBoolean("blocked_$cleanId", dbBlocked).apply()
                val now = System.currentTimeMillis()
                val activeNow = now <= VALIDITY_2099_MS

                if (activeNow && !dbBlocked && !isRiderDashboardVisible) {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed && !isRiderDashboardVisible) {
                            showRiderDashboard(ctx, cleanId, riderName)
                        }
                    }
                }
            }

            override fun onCancelled(error: DatabaseError) {}
        }

        riderSubSyncRefPath = path
        riderSubSyncListener = listener
        try {
            FirebaseDatabase.getInstance().reference.child(path).addValueEventListener(listener)
        } catch (_: Exception) {
        }
    }

    private fun approveRiderSubscriptionAndRecordEarning(
        ctx: Context,
        targetRiderId: String,
        days: Long,
        amountRs: Int,
        planLabel: String,
        onCompleted: (() -> Unit)? = null
    ) {
        val cleanId = cleanRiderId(targetRiderId)
        if (cleanId.isBlank()) return
        syncTodayStatsInPrefs(ctx)
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lockedUntil = maxOf(VALIDITY_2099_MS, now + TimeUnit.DAYS.toMillis(days.coerceAtLeast(30L)))

        prefs.edit()
            .putLong("active_until_$cleanId", lockedUntil)
            .putBoolean("sub_approved_$cleanId", true)
            .remove("blocked_$cleanId")
            .apply()

        val safeEarned = amountRs.coerceAtLeast(0)
        if (safeEarned > 0 && days >= 0L) {
            val prevAdminEarn = prefs.getInt("admin_total_earnings", 0)
            val prevAdminSubCount = prefs.getInt("admin_paid_count", 0)
            val prevTodayEarn = prefs.getInt("today_earnings", 0)
            prefs.edit()
                .putInt("admin_total_earnings", prevAdminEarn + safeEarned)
                .putInt("admin_paid_count", prevAdminSubCount + 1)
                .putInt("today_earnings", prevTodayEarn + safeEarned)
                .apply()
        }

        try {
            val root = FirebaseDatabase.getInstance().reference.child("captain_smart_pro")
            root.child("riders").child(cleanId).updateChildren(
                mapOf(
                    "activeUntil" to lockedUntil,
                    "subscriptionApproved" to true,
                    "approvedPlan" to planLabel,
                    "blocked" to false,
                    "updatedAt" to now
                )
            )
            if (safeEarned > 0 && days >= 0L) {
                root.child("config").child("adminTotalEarnings").get().addOnSuccessListener { snap ->
                    val cur = snap.getValue(Int::class.java) ?: 0
                    root.child("config").child("adminTotalEarnings").setValue(cur + safeEarned)
                }
            }
            root.child("payment_requests").child(cleanId).updateChildren(
                mapOf(
                    "status" to "APPROVED",
                    "approvedAt" to now,
                    "approvedDays" to days,
                    "amountRs" to safeEarned
                )
            )
        } catch (_: Exception) {
        }

        Toast.makeText(
            ctx,
            "Plan saved & locked until 2099 for $cleanId",
            Toast.LENGTH_LONG
        ).show()
        onCompleted?.invoke()
    }

    private fun removePaymentRequestAlert(ctx: Context, targetRiderId: String, onCompleted: (() -> Unit)? = null) {
        val cleanId = cleanRiderId(targetRiderId)
        if (cleanId.isBlank()) return
        try {
            FirebaseDatabase.getInstance().reference
                .child("captain_smart_pro")
                .child("payment_requests")
                .child(cleanId)
                .child("status")
                .setValue("REMOVED")
        } catch (_: Exception) {
        }
        Toast.makeText(ctx, "Removed payment alert for $cleanId", Toast.LENGTH_SHORT).show()
        onCompleted?.invoke()
    }

    private fun openPaymentAlertActionDialog(ctx: Context, alert: PendingPaymentAlert, onDone: () -> Unit) {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 22, 28, 20)
        }
        box.addView(TextView(ctx).apply {
            text = "Rider: ${alert.riderName} (${alert.riderId})\nPlan: ${alert.planLabel}\nCheck chat/screenshot & bank payment first."
            textSize = 13f
            setPadding(0, 0, 0, 12)
        })

        val daysInput = EditText(ctx).apply {
            hint = "Days (e.g. 30, 60, 90)"
            setText(
                when {
                    alert.planLabel.contains("3", ignoreCase = true) -> "90"
                    alert.planLabel.contains("2", ignoreCase = true) -> "60"
                    else -> "30"
                }
            )
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val amtInput = EditText(ctx).apply {
            hint = "Amount Received (₹)"
            setText(if (alert.amountRs > 0) alert.amountRs.toString() else plan1MonthPrice.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }

        box.addView(TextView(ctx).apply { text = "Validity Days:" })
        box.addView(daysInput)
        box.addView(TextView(ctx).apply { text = "Confirmed Amount (₹):" })
        box.addView(amtInput)

        box.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 10) })
        box.addView(Button(ctx).apply {
            text = "💬 Open Messenger & Screenshot"
            setOnClickListener { openAdminRiderChatDialog(ctx, alert.riderId) }
        })
        box.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 6) })
        box.addView(Button(ctx).apply {
            text = "🗑️ Remove Fake / Unpaid Alert"
            setOnClickListener {
                removePaymentRequestAlert(ctx, alert.riderId, onDone)
            }
        })

        AlertDialog.Builder(ctx)
            .setTitle("🔔 ${alert.riderName} (${alert.riderId})")
            .setView(box)
            .setPositiveButton("✅ Approve & Activate") { _, _ ->
                val d = daysInput.text.toString().trim().toLongOrNull() ?: 30L
                val a = amtInput.text.toString().trim().toIntOrNull() ?: alert.amountRs
                approveRiderSubscriptionAndRecordEarning(ctx, alert.riderId, d, a, alert.planLabel, onDone)
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun loadAndStart(ctx: Context, hardwareId: String) {
        stopDashboardUiTicker()
        isRiderDashboardVisible = false
        syncTodayStatsInPrefs(ctx)
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val nowMillis = System.currentTimeMillis()

        configurableTrialDays = prefs.getLong("trial_days_global", 3L).coerceAtLeast(0L)
        referEarnEnabled = prefs.getBoolean("ref_earn_enabled", true)
        referrerBonusDays = prefs.getLong("ref_referrer_days", 5L).coerceAtLeast(0L)
        newRiderBonusDays = prefs.getLong("ref_new_rider_days", 5L).coerceAtLeast(0L)

        plan1MonthPrice = prefs.getInt("plan_1m_price", 49)
        plan2MonthPrice = prefs.getInt("plan_2m_price", 70)
        plan3MonthPrice = prefs.getInt("plan3m_price", 99)
        discount1mPct = prefs.getInt("disc_1m_pct", 35).coerceIn(0, 95)
        discount2mPct = prefs.getInt("disc_2m_pct", 55).coerceIn(0, 95)
        discount3mPct = prefs.getInt("disc_3m_pct", 75).coerceIn(0, 95)

        fbUrl = prefs.getString("social_fb", "") ?: ""
        waUrl = prefs.getString("social_wa", "") ?: ""
        tgUrl = prefs.getString("social_tg", "https://t.me/captain_smart_pro") ?: "https://t.me/captain_smart_pro"
        ytUrl = prefs.getString("social_yt", "") ?: ""
        updateTelegramUrl = prefs.getString("upd_tg_url", "") ?: ""
        updateWhatsappGroupUrl = prefs.getString("upd_wa_group_url", "") ?: ""
        requiredMinVersionCode = prefs.getInt("req_min_ver", 1)
        updateDeadlineMillis = prefs.getLong("upd_deadline", 0L)

        broadcastMessage = prefs.getString("broadcast_msg", "") ?: ""
        customAboutText = prefs.getString("custom_about_text", "") ?: ""
        customQrTitle = prefs.getString("custom_qr_title", "UPI / Rider Payment QR") ?: "UPI / Rider Payment QR"
        customQrBase64 = prefs.getString("custom_qr_b64", "") ?: ""
        sbiUpiId = prefs.getString("sbi_upi_id", "9954681428@naviaxis") ?: "9954681428@naviaxis"

        updateEnabledFlag = prefs.getBoolean("app_update_enabled", false)
        updateReleasedAtMillis = prefs.getLong("app_update_released_at", 0L)
        updateDelayHours = prefs.getLong("app_update_delay_hours", 24L).coerceAtLeast(0L)

        prefs.edit().putInt("last_installed_ver", currentAppVersionCode).apply()

        val riderName = prefs.getString("rider_full_name", "") ?: ""
        val riderMobile = cleanRiderId(prefs.getString("rider_mobile_id", "") ?: "")
        val riderVehicleKey = prefs.getString("rider_vehicle_type", "") ?: ""
        val riderPhotoB64 = prefs.getString("rider_photo_b64", "") ?: ""

        if (riderName.isBlank() || riderMobile.isBlank()) {
            showRiderRegistrationScreen(ctx, hardwareId, riderName, riderMobile, riderVehicleKey, riderPhotoB64)
            return
        }

        val riderId = riderMobile
        attachRiderCallWatcher(ctx, riderId)
        val isBlocked = prefs.getBoolean("blocked_$riderId", false)
        if (isBlocked) {
            showBlockedScreen(ctx, riderId, riderName)
            return
        }

        val activeUntil = maxOf(prefs.getLong("active_until_$riderId", 0L), VALIDITY_2099_MS)
        prefs.edit().putLong("active_until_$riderId", activeUntil).apply()
        val hasValidAccess = nowMillis <= VALIDITY_2099_MS

        activeLocationRiderId = riderId
        activeLocationRiderName = riderName
        activeLocationVehicleKey = riderVehicleKey
        activeLocationPhotoB64 = riderPhotoB64
        activeLocationHardwareId = hardwareId

        attachRiderSubscriptionWatcher(ctx, riderId, riderName)

        try {
            val rootRef = FirebaseDatabase.getInstance().reference.child("captain_smart_pro")
            val localRides = maxOf(prefs.getInt("total_rides", 0), prefs.getInt("auto_accepted_count", 0))
            val localEarnings = prefs.getInt("total_earnings", 0)
            rootRef.child("riders").child(riderId).updateChildren(
                mapOf(
                    "riderId" to riderId,
                    "fullName" to riderName,
                    "mobile" to riderMobile,
                    "vehicleType" to (VehicleCategory.fromKey(riderVehicleKey)?.key ?: "bike"),
                    "hardwareId" to hardwareId,
                    "photoB64" to riderPhotoB64,
                    "activeUntil" to activeUntil,
                    "subscriptionApproved" to true,
                    "totalRides" to localRides,
                    "acceptedRides" to localRides,
                    "totalEarnings" to localEarnings,
                    "online" to true,
                    "lastSeen" to nowMillis
                )
            )

            rootRef.child("config").get().addOnSuccessListener { snap ->
                val dbPass = snap.child("adminPassport").getValue(String::class.java)
                if (!dbPass.isNullOrBlank()) adminPassport = dbPass

                val dbAdmOnline = snap.child("adminOnline").getValue(Boolean::class.java)
                if (dbAdmOnline != null) adminOnlineState = dbAdmOnline
                val dbAdmCall = snap.child("adminCallOn").getValue(Boolean::class.java)
                if (dbAdmCall != null) adminCallAvailableState = dbAdmCall

                plan1MonthPrice = snap.child("plan1m").getValue(Int::class.java) ?: plan1MonthPrice
                plan2MonthPrice = snap.child("plan2m").getValue(Int::class.java) ?: plan2MonthPrice
                plan3MonthPrice = snap.child("plan3m").getValue(Int::class.java) ?: plan3MonthPrice
                discount1mPct = (snap.child("disc1m").getValue(Int::class.java) ?: discount1mPct).coerceIn(0, 95)
                discount2mPct = (snap.child("disc2m").getValue(Int::class.java) ?: discount2mPct).coerceIn(0, 95)
                discount3mPct = (snap.child("disc3m").getValue(Int::class.java) ?: discount3mPct).coerceIn(0, 95)

                fbUrl = snap.child("facebook").getValue(String::class.java) ?: fbUrl
                waUrl = snap.child("whatsapp").getValue(String::class.java) ?: waUrl
                val dbTg = snap.child("telegram").getValue(String::class.java)
                if (!dbTg.isNullOrBlank()) tgUrl = dbTg
                ytUrl = snap.child("youtube").getValue(String::class.java) ?: ytUrl
                updateTelegramUrl = snap.child("updTgUrl").getValue(String::class.java) ?: updateTelegramUrl
                updateWhatsappGroupUrl = snap.child("updWaGroupUrl").getValue(String::class.java) ?: updateWhatsappGroupUrl

                val dbBroadcast = snap.child("broadcast").getValue(String::class.java)
                if (dbBroadcast != null) {
                    broadcastMessage = dbBroadcast
                }
                val dbAbout = snap.child("aboutText").getValue(String::class.java)
                if (!dbAbout.isNullOrBlank()) customAboutText = dbAbout
                customQrTitle = snap.child("qrTitle").getValue(String::class.java) ?: customQrTitle
                customQrBase64 = snap.child("qrBase64").getValue(String::class.java) ?: customQrBase64
                sbiUpiId = snap.child("sbiUpiId").getValue(String::class.java) ?: sbiUpiId

                prefs.edit()
                    .putBoolean("admin_online_state", adminOnlineState)
                    .putBoolean("admin_call_on", adminCallAvailableState)
                    .putInt("plan_1m_price", plan1MonthPrice)
                    .putInt("plan_2m_price", plan2MonthPrice)
                    .putInt("plan_3m_price", plan3MonthPrice)
                    .putInt("disc_1m_pct", discount1mPct)
                    .putInt("disc_2m_pct", discount2mPct)
                    .putInt("disc_3m_pct", discount3mPct)
                    .putString("broadcast_msg", broadcastMessage)
                    .putString("custom_about_text", customAboutText)
                    .putString("custom_qr_title", customQrTitle)
                    .putString("custom_qr_b64", customQrBase64)
                    .putString("sbi_upi_id", sbiUpiId)
                    .apply()
            }
        } catch (_: Exception) {
        }

        if (!hasValidAccess) {
            showPaymentLockScreen(ctx, riderId, riderName)
        } else {
            showRiderDashboard(ctx, riderId, riderName)
        }
    }

    private fun showBlockedScreen(ctx: Context, riderId: String, riderName: String) {
        isRiderDashboardVisible = false
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(bgDark)
            setPadding(22, 72, 22, 116)
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(makeStyledButton(ctx, "🛡️ ADMIN", accentBlue).apply {
            textSize = 9f
            setPadding(10, 6, 10, 6)
            setOnClickListener { promptAdminPassport(ctx, riderId) }
        })
        col.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 14) })

        val card = makeCard(ctx, cardDark, accentRed)
        card.addView(TextView(ctx).apply {
            text = tr("🚫 Account Paused by Admin", "🚫 आपकी आईडी ब्लॉक है", "🚫 আপোনাৰ আইডি ব্লক হৈছে")
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F87171"))
        })
        card.addView(TextView(ctx).apply {
            text = tr(
                "\n$riderName ($riderId)\nWrite your issue (up to 200 words) below to send an unblock request to Admin.",
                "\n$riderName ($riderId)\nआईडी खुलवाने के लिए नीचे 200 शब्दों में अपनी समस्या लिखकर एडमिन को रिक्वेस्ट भेजें।",
                "\n$riderName ($riderId)\nআইডি খুলিবলৈ তলত ২০০ শব্দৰ ভিতৰত আপোনাৰ সমস্যা লিখি এডমিনলৈ অনুৰোধ পঠিয়াওক।"
            )
            textSize = 13f
            setTextColor(textWhite)
        })

        val wordCountTv = TextView(ctx).apply {
            text = tr("Words: 0 / 200", "शब्द: 0 / 200", "শব্দ: 0 / 200")
            textSize = 12f
            setTextColor(accentGold)
            setPadding(0, 12, 0, 6)
        }

        val reqEt = EditText(ctx).apply {
            hint = tr(
                "Write your problem here (max 200 words)...",
                "यहाँ अपनी समस्या लिखें (अधिकतम 200 शब्द)...",
                "ইয়াত আপোনাৰ সমস্যা লিখক (সৰ্বাধিক ২০০ শব্দ)..."
            )
            setTextColor(textWhite)
            setHintTextColor(textMuted)
            textSize = 13f
            minLines = 4
            gravity = Gravity.TOP or Gravity.START
            background = make3dPill(cardElevated, borderSlate, 14f)
            setPadding(14, 12, 14, 12)
        }

        val sentHistoryTv = TextView(ctx).apply {
            text = prefs.getString("unblock_req_$riderId", "") ?: ""
            textSize = 12f
            setTextColor(accentGreenBright)
            setPadding(0, 10, 0, 6)
        }

        reqEt.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val words = countWords(s?.toString() ?: "")
                wordCountTv.text = tr("Words: $words / 200", "शब्द: $words / 200", "শব্দ: $words / 200")
                wordCountTv.setTextColor(if (words > 200) Color.parseColor("#F87171") else accentGold)
            }

            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        val sendReqBtn = makeStyledButton(
            ctx,
            tr("📩 Send Unblock Request", "📩 आईडी खोलने की रिक्वेस्ट भेजें", "📩 আইডি খোলাৰ অনুৰোধ পঠিয়াওক"),
            accentGreen
        ).apply {
            setOnClickListener {
                val msg = reqEt.text.toString().trim()
                if (msg.isEmpty()) {
                    Toast.makeText(ctx, tr("Please write your message first", "कृपया पहले अपनी समस्या लिखें", "অনুগ্ৰহ কৰি প্ৰথমে আপোনাৰ সমস্যা লিখক"), Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val words = countWords(msg)
                if (words > 200) {
                    Toast.makeText(ctx, tr("Please keep within 200 words ($words words)", "कृपया 200 शब्दों के अंदर लिखें ($words शब्द)", "অনুগ্ৰহ কৰি ২০০ শব্দৰ ভিতৰত লিখক ($words শব্দ)"), Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }

                val formattedReq = "[Unblock Request - $words words]: $msg"
                val prevHist = prefs.getString("unblock_req_$riderId", "") ?: ""
                val updatedHist = (prevHist + "\n• $formattedReq").trim()
                prefs.edit().putString("unblock_req_$riderId", updatedHist).apply()
                sentHistoryTv.text = updatedHist

                try {
                    val chatRef = FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("chats")
                        .child(riderId)
                    val key = chatRef.push().key
                    if (key != null) {
                        val now = System.currentTimeMillis()
                        chatRef.child(key).setValue(
                            mapOf(
                                "sender" to "$riderName ($riderId) [BLOCKED]",
                                "message" to formattedReq,
                                "photoB64" to "",
                                "time" to now,
                                "expiresAt" to (now + RIDER_MSG_TTL_12H_MS)
                            )
                        )
                    }
                } catch (_: Exception) {
                }

                reqEt.setText("")
                Toast.makeText(ctx, tr("Request sent to Admin", "आपकी रिक्वेस्ट एडमिन को भेज दी गई है", "আপোনাৰ অনুৰোধ এডমিনলৈ পঠিওৱা হৈছে"), Toast.LENGTH_LONG).show()
            }
        }

        card.addView(wordCountTv)
        card.addView(reqEt)
        card.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 10) })
        card.addView(sendReqBtn)
        card.addView(sentHistoryTv)
        col.addView(card)
        scroll.addView(col)
        setContentView(scroll)
    }

    private fun showRiderRegistrationScreen(
        ctx: Context,
        hardwareId: String,
        existingName: String,
        existingMobile: String,
        existingVehicleKey: String,
        existingPhotoB64: String
    ) {
        isRiderDashboardVisible = false
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var photoB64 = existingPhotoB64
        var selectedVehicle: VehicleCategory? = VehicleCategory.fromKey(existingVehicleKey)

        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(bgDark)
            setPadding(22, 72, 22, 116)
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 14)
        }
        topRow.addView(makeStyledButton(ctx, "🛡️ ADMIN", accentBlue).apply {
            textSize = 9f
            setPadding(10, 6, 10, 6)
            setOnClickListener { promptAdminPassport(ctx, existingMobile.ifBlank { hardwareId }) }
        })
        topRow.addView(TextView(ctx).apply {
            text = "  Captain Smart Pro"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGreenBright)
        })
        col.addView(topRow)

        val card = makeCard(ctx, cardDark, borderSlate)
        card.addView(TextView(ctx).apply {
            text = tr(
                "🪪 Fresh Rider Account (Name, Mobile & Vehicle)",
                "🪪 नया राइडर अकाउंट (नाम, मोबाइल व वाहन)",
                "🪪 নতুন ৰাইডাৰ একাউণ্ট (নাম, মোবাইল আৰু বাহন)"
            )
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            setPadding(0, 0, 0, 10)
        })

        val nameEt = makeStyledInput(ctx, existingName, tr("Full Name", "पूरा नाम", "সম্পূৰ্ণ নাম"))
        val mobileEt = makeStyledInput(ctx, existingMobile, tr("Mobile Number (Rider ID)", "मोबाइल नंबर (Rider ID)", "মোবাইল নম্বৰ (Rider ID)"))
        mobileEt.inputType = InputType.TYPE_CLASS_PHONE

        card.addView(nameEt)
        card.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 10) })
        card.addView(mobileEt)

        card.addView(TextView(ctx).apply {
            text = tr("\n🚗 Tap Your Vehicle Icon:", "\n🚗 अपना वाहन आइकन चुनें:", "\n🚗 আপোনাৰ বাহনৰ আইকন বাছনি কৰক:")
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            setPadding(0, 4, 0, 8)
        })

        val vehicleStatusTv = TextView(ctx).apply {
            text = "Selected Vehicle: ${selectedVehicle?.label ?: "None (Tap an icon below)"}"
            textSize = 12f
            setTextColor(accentGreenBright)
            setPadding(0, 0, 0, 8)
        }

        val vehicleViews = mutableMapOf<VehicleCategory, LinearLayout>()

        fun refreshVehicleHighlight() {
            vehicleViews.forEach { (vType, box) ->
                val isChosen = vType == selectedVehicle
                box.background = make3dPill(
                    if (isChosen) accentBlue else cardElevated,
                    if (isChosen) accentGreenBright else borderSlate,
                    12f
                )
                box.alpha = if (isChosen) 1.0f else 0.78f
            }
            vehicleStatusTv.text = "Selected Vehicle: ${selectedVehicle?.label ?: "None"}"
        }

        val allVehicles = VehicleCategory.entries
        val rows = listOf(
            allVehicles.take(4),
            allVehicles.drop(4)
        )

        rows.forEach { rowItems ->
            val rowLayout = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 8 }
            }
            rowItems.forEachIndexed { idx, vType ->
                val tile = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(4, 10, 4, 10)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx > 0) leftMargin = 6
                    }
                    addView(ImageView(ctx).apply {
                        setImageDrawable(createVehicleIconDrawable(vType))
                        layoutParams = LinearLayout.LayoutParams(64, 64)
                    })
                    addView(TextView(ctx).apply {
                        text = vType.label
                        textSize = 10f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(textWhite)
                        gravity = Gravity.CENTER
                        setPadding(0, 4, 0, 0)
                    })
                    setOnClickListener {
                        selectedVehicle = vType
                        refreshVehicleHighlight()
                    }
                }
                vehicleViews[vType] = tile
                rowLayout.addView(tile)
            }
            card.addView(rowLayout)
        }

        refreshVehicleHighlight()
        card.addView(vehicleStatusTv)

        val photoPreview = ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(180, 180).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = 8
                bottomMargin = 10
            }
            val bmp = decodeBase64Bitmap(photoB64)
            if (bmp != null) setImageBitmap(bmp)
        }

        val pickPhotoBtn = makeStyledButton(
            ctx,
            tr("📷 Choose Profile Photo", "📷 प्रोफ़ाइल फ़ोटो चुनें", "📷 প্ৰফাইল ফটো বাছনি কৰক"),
            cardElevated
        ).apply {
            textSize = 12f
            setOnClickListener {
                pickPhotoFromGallery(ctx) { b64 ->
                    photoB64 = b64
                    decodeBase64Bitmap(b64)?.let { photoPreview.setImageBitmap(it) }
                    Toast.makeText(ctx, "Profile photo uploaded", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val referralHeaderTv = TextView(ctx).apply {
            text = tr(
                "🎁 Referral Code (Optional)",
                "🎁 रेफरल कोड (वैकल्पिक)",
                "🎁 ৰেফাৰেল কোড (ঐচ্ছিক)"
            )
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            setPadding(0, 2, 0, 6)
        }

        val referralEt = makeStyledInput(
            ctx,
            "",
            tr("Enter Referral Code (Referrer Mobile)", "रेफरल कोड डालें (रेफर करने वाले का मोबाइल)", "ৰেফাৰেল কোড দিয়ক (ৰেফাৰ কৰোঁতাৰ নম্বৰ)")
        ).apply {
            inputType = InputType.TYPE_CLASS_PHONE
        }

        val saveBtn = makeStyledButton(
            ctx,
            tr("▶️ START", "▶️ स्टार्ट करें", "▶️ আৰম্ভ কৰক"),
            accentGreen
        ).apply {
            setOnClickListener {
                val fullName = nameEt.text.toString().trim()
                val mobileId = cleanRiderId(mobileEt.text.toString().trim())
                val chosenVehicle = selectedVehicle
                val enteredRefCode = referralEt.text.toString().trim()
                if (fullName.isEmpty() || mobileId.length < 10) {
                    Toast.makeText(ctx, "Enter Full Name and valid Mobile Number", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                if (chosenVehicle == null) {
                    Toast.makeText(ctx, "Please tap a vehicle icon first", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val startTs = System.currentTimeMillis()
                prefs.edit()
                    .putString("rider_full_name", fullName)
                    .putString("rider_mobile_id", mobileId)
                    .putString("rider_vehicle_type", chosenVehicle.key)
                    .putString("rider_photo_b64", photoB64)
                    .putLong("trial_start_$mobileId", startTs)
                    .putLong("active_until_$mobileId", VALIDITY_2099_MS)
                    .remove("blocked_$mobileId")
                    .apply()

                if (enteredRefCode.isNotEmpty()) {
                    applyReferralBonusesOnSignup(ctx, mobileId, enteredRefCode)
                }
                loadAndStart(ctx, hardwareId)
            }
        }

        card.addView(photoPreview)
        card.addView(pickPhotoBtn)
        card.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 10) })
        card.addView(referralHeaderTv)
        card.addView(referralEt)
        card.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 12) })
        card.addView(saveBtn)
        col.addView(card)

        scroll.addView(col)
        setContentView(scroll)
    }

    private fun promptWifeSecurityQuestion(ctx: Context, targetRiderId: String, currentHwId: String) {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 22, 28, 18)
        }
        box.addView(TextView(ctx).apply {
            text = "What is your wife name?"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, 8)
        })
        val ansEt = EditText(ctx).apply {
            hint = "Enter answer..."
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        box.addView(ansEt)

        AlertDialog.Builder(ctx)
            .setTitle("🔐 New Device Security Check")
            .setView(box)
            .setPositiveButton("Verify") { _, _ ->
                val enteredNorm = normalizeSecurityAnswer(ansEt.text.toString())
                if (enteredNorm == wifeSecurityAnswerNormalized) {
                    prefs.edit().putString("verified_admin_hw_id", currentHwId).apply()
                    showAdminDashboardScreen(ctx, cleanRiderId(targetRiderId))
                } else {
                    Toast.makeText(ctx, tr("Invalid Answer", "गलत उत्तर", "ভুল উত্তৰ"), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun promptAdminPassport(ctx: Context, targetRiderId: String) {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentHwId = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown_device"
        val verifiedHwId = prefs.getString("verified_admin_hw_id", "") ?: ""

        val passEt = EditText(ctx).apply {
            hint = "Enter Admin Passport"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setPadding(28, 20, 28, 20)
        }
        AlertDialog.Builder(ctx)
            .setTitle("🛡️ Admin Login")
            .setView(passEt)
            .setPositiveButton("Unlock") { _, _ ->
                if (passEt.text.toString() == adminPassport) {
                    if (verifiedHwId.isBlank() || verifiedHwId != currentHwId) {
                        promptWifeSecurityQuestion(ctx, targetRiderId, currentHwId)
                    } else {
                        showAdminDashboardScreen(ctx, cleanRiderId(targetRiderId))
                    }
                } else {
                    Toast.makeText(ctx, tr("Invalid Passport", "गलत पासवर्ड", "ভুল পাছৱৰ্ড"), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun extractRiderNameFromSnap(child: DataSnapshot, fallbackId: String): String {
        val candidates = listOf(
            child.child("fullName").getValue(String::class.java),
            child.child("name").getValue(String::class.java),
            child.child("riderName").getValue(String::class.java)
        )
        return candidates.firstOrNull { !it.isNullOrBlank() }?.trim() ?: fallbackId.ifBlank { "Rider" }
    }

    private fun extractRiderMobileFromSnap(child: DataSnapshot, fallbackKey: String): String {
        val candidates = listOf(
            child.child("mobile").getValue(String::class.java),
            child.child("phone").getValue(String::class.java),
            child.child("riderId").getValue(String::class.java),
            fallbackKey
        )
        val raw = candidates.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
        return cleanRiderId(raw)
    }

    private fun extractIntFromSnap(child: DataSnapshot, vararg keys: String): Int {
        for (k in keys) {
            val n = child.child(k).getValue(Int::class.java)
            if (n != null && n > 0) return n
            val l = child.child(k).getValue(Long::class.java)
            if (l != null && l > 0L) return l.toInt()
        }
        return 0
    }

    private fun showAdminDashboardScreen(ctx: Context, defaultRiderId: String) {
        stopDashboardUiTicker()
        isRiderDashboardVisible = false
        syncTodayStatsInPrefs(ctx)
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val localAllTimeRides = maxOf(prefs.getInt("total_rides", 0), prefs.getInt("auto_accepted_count", 0))
        val localTodayRides = maxOf(prefs.getInt("today_rides", 0), prefs.getInt("auto_accepted_count", 0))
        val localEarned = prefs.getInt("admin_total_earnings", prefs.getInt("total_earnings", 0))
        val localTodayEarn = prefs.getInt("today_earnings", localEarned)
        val hwId = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgDark)
        }

        val topBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(headerDark)
            setPadding(18, 72, 18, 16)
            gravity = Gravity.CENTER_VERTICAL
        }

        val adminLeftBtn = Button(ctx).apply {
            text = "🛡️ ADMIN"
            textSize = 9f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = make3dPill(accentBlue, accentGold, 10f)
            setPadding(10, 5, 10, 5)
            setOnClickListener {
                Toast.makeText(ctx, "Admin Active • ${readLiveNetworkSpeedLabel()}", Toast.LENGTH_SHORT).show()
            }
        }

        val brandCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 10
            }
        }
        brandCol.addView(TextView(ctx).apply {
            text = "Captain Smart Pro"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGreenBright)
        })
        brandCol.addView(TextView(ctx).apply {
            text = "Admin Panel • Dibrugarh Fleet"
            textSize = 11f
            setTextColor(textMuted)
        })

        val callSwitchBtn = Button(ctx).apply {
            text = if (adminCallAvailableState) "📞 CALL ON" else "📵 CALL OFF"
            textSize = 10f
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (adminCallAvailableState) Color.BLACK else textWhite)
            background = make3dPill(if (adminCallAvailableState) accentGold else accentRed, accentGold, 10f)
            setPadding(10, 6, 10, 6)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = 8 }
            setOnClickListener {
                val nextCall = !adminCallAvailableState
                updateAdminPresenceAndCallState(ctx, online = true, callOn = nextCall)
                text = if (nextCall) "📞 CALL ON" else "📵 CALL OFF"
                setTextColor(if (nextCall) Color.BLACK else textWhite)
                background = make3dPill(if (nextCall) accentGold else accentRed, accentGold, 10f)
                Toast.makeText(
                    ctx,
                    if (nextCall) "Admin Call ON" else "Admin Call OFF",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        val adminDotsBtn = Button(ctx).apply {
            text = "⋮"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            background = make3dPill(cardElevated, accentGold, 12f)
            setPadding(14, 6, 14, 6)
        }

        topBar.addView(adminLeftBtn)
        topBar.addView(brandCol)
        topBar.addView(callSwitchBtn)
        topBar.addView(adminDotsBtn)
        root.addView(topBar)

        val scroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            setPadding(16, 14, 16, 116)
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val totalRidersTv = TextView(ctx).apply {
            text = "0"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
        }
        val onlineRidersTv = TextView(ctx).apply {
            text = "0"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
        }
        val offlineRidersTv = TextView(ctx).apply {
            text = "0"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
        }
        val totalEarningTv = TextView(ctx).apply {
            text = "₹$localEarned"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 2)
        }
        val totalRidesTv = TextView(ctx).apply {
            text = localAllTimeRides.toString()
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 2)
        }
        val summaryLineTv = TextView(ctx).apply {
            text = "Today Rides: $localTodayRides   |   Earnings: ₹$localTodayEarn"
            textSize = 13f
            setTextColor(accentGreenBright)
        }
        val allTimeLineTv = TextView(ctx).apply {
            text = "All-Time Accepted Rides: $localAllTimeRides   |   Total Earning: ₹$localEarned"
            textSize = 12f
            setTextColor(accentGold)
            setPadding(0, 6, 0, 0)
        }

        var currentAllTimeRides = localAllTimeRides
        var currentTodayRides = localTodayRides
        var currentTotalEarnings = localEarned
        var currentTodayEarnings = localTodayEarn

        val refreshAdminSummaryText: () -> Unit = {
            totalRidesTv.text = currentAllTimeRides.toString()
            totalEarningTv.text = "₹$currentTotalEarnings"
            summaryLineTv.text = "Today Rides: $currentTodayRides   |   Earnings: ₹$currentTodayEarnings"
            allTimeLineTv.text = "All-Time Accepted Rides: $currentAllTimeRides   |   Total Earning: ₹$currentTotalEarnings"
        }

        val inboxAlertCard = makeCard(ctx, Color.parseColor("#1D1807"), accentGold)
        val inboxAlertTitleTv = TextView(ctx).apply {
            text = "📩 Rider Audio & Message Alerts (12h Auto-Delete)"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            setPadding(0, 0, 0, 6)
        }
        val inboxAlertListBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        inboxAlertCard.addView(inboxAlertTitleTv)
        inboxAlertCard.addView(inboxAlertListBox)
        col.addView(inboxAlertCard)

        val paymentAlertCard = makeCard(ctx, Color.parseColor("#1D1807"), accentGold)
        val paymentAlertTitleTv = TextView(ctx).apply {
            text = "🔔 Payment Alerts: Checking..."
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            setPadding(0, 0, 0, 6)
        }
        val paymentAlertChipsBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        paymentAlertCard.addView(paymentAlertTitleTv)
        paymentAlertCard.addView(paymentAlertChipsBox)
        col.addView(paymentAlertCard)

        val top3Row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }

        top3Row.addView(makeClickableMetricBox(ctx, "👥 Total Riders", totalRidersTv, "Tap List", cardElevated, accentGold, 6) {
            openRidersListDialog(ctx, onlyOnline = false)
        })
        top3Row.addView(makeClickableMetricBox(ctx, "🟢 Online Riders", onlineRidersTv, "Tap Online", cardElevated, accentGold, 6) {
            openRidersListDialog(ctx, onlyOnline = true)
        })
        top3Row.addView(makeClickableMetricBox(ctx, "⚫ Offline Riders", offlineRidersTv, "Tap All", cardElevated, accentGold, 0) {
            openRidersListDialog(ctx, onlyOnline = false)
        })
        col.addView(top3Row)

        val mid2Row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
        mid2Row.addView(makeMetricCardWithTv(ctx, "💰 Total Earning", totalEarningTv, "All-Time", cardElevated, accentGold, 6))
        mid2Row.addView(makeMetricCardWithTv(ctx, "🏍️ Total Rides", totalRidesTv, "All-Time Accepted", cardElevated, accentGold, 0))
        col.addView(mid2Row)

        val summaryCard = makeCard(ctx, cardDark, borderSlate)
        summaryCard.addView(TextView(ctx).apply {
            text = "📊 Today's Summary"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            setPadding(0, 0, 0, 8)
        })
        summaryCard.addView(summaryLineTv)
        summaryCard.addView(allTimeLineTv)
        col.addView(summaryCard)

        val msgCard = makeCard(ctx, cardDark, borderSlate)
        msgCard.addView(TextView(ctx).apply {
            text = "📢 Send Message to All Riders"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
        })
        val broadcastInputEt = makeStyledInput(
            ctx,
            broadcastMessage,
            "Type your message here..."
        )
        msgCard.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 8) })
        msgCard.addView(broadcastInputEt)
        msgCard.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 10) })

        val msgBtnRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        msgBtnRow.addView(makeStyledButton(ctx, "📨 Send Message", accentBlue).apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = 6
            }
            setOnClickListener {
                val msg = broadcastInputEt.text.toString().trim()
                val now = System.currentTimeMillis()
                broadcastMessage = msg
                prefs.edit()
                    .putString("broadcast_msg", msg)
                    .putLong("broadcast_expires_at", VALIDITY_2099_MS)
                    .apply()
                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("config")
                        .updateChildren(
                            mapOf(
                                "broadcast" to msg,
                                "broadcastExpiresAt" to VALIDITY_2099_MS,
                                "broadcastUpdatedAt" to now
                            )
                        )
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "Message sent to all riders", Toast.LENGTH_SHORT).show()
            }
        })
        msgBtnRow.addView(makeStyledButton(ctx, "👥 All Riders", accentPurple).apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 6
            }
            setOnClickListener { openRidersListDialog(ctx, onlyOnline = false) }
        })
        msgCard.addView(msgBtnRow)
        col.addView(msgCard)

        col.addView(buildCompactSocialLinksCard(ctx))

        fun refreshPendingPaymentAlertsUi(pendingList: List<PendingPaymentAlert>) {
            paymentAlertChipsBox.removeAllViews()
            if (pendingList.isEmpty()) {
                paymentAlertTitleTv.text = "🔔 Payment Alerts: No pending payment requests"
                return
            }
            paymentAlertTitleTv.text = "🔔 Payment Alert (${pendingList.size}) — Tap rider to check/approve/remove:"
            pendingList.forEach { item ->
                val chipBtn = Button(ctx).apply {
                    text = "👤 ${item.riderName} (${item.riderId}) • ${item.planLabel}"
                    textSize = 11f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(textWhite)
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    background = make3dPill(cardElevated, accentGold, 10f)
                    setPadding(12, 8, 12, 8)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 6 }
                    setOnClickListener {
                        openPaymentAlertActionDialog(ctx, item) {}
                    }
                }
                paymentAlertChipsBox.addView(chipBtn)
            }
        }

        fun refreshRiderInboxAlertsUi(alerts: List<RiderInboxAlert>) {
            inboxAlertListBox.removeAllViews()
            if (alerts.isEmpty()) {
                inboxAlertTitleTv.text = "📩 Rider Audio & Message Alerts: None"
                return
            }
            inboxAlertTitleTv.text = "📩 Rider Audio & Message Alerts (${alerts.size}):"
            alerts.takeLast(12).reversed().forEach { item ->
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = make3dPill(cardDark, borderSlate, 10f)
                    setPadding(10, 8, 10, 8)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 6 }
                }
                val labelTv = TextView(ctx).apply {
                    text = "${item.sender}: ${item.message.ifBlank { "Audio / Message" }}"
                    textSize = 11f
                    setTextColor(textWhite)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        rightMargin = 6
                    }
                    setOnClickListener { openAdminRiderChatDialog(ctx, item.riderId) }
                }
                row.addView(labelTv)

                if (item.audioB64.isNotBlank()) {
                    val playBtn = Button(ctx).apply {
                        text = "▶ Audio"
                        textSize = 10f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.BLACK)
                        background = make3dPill(accentGold, Color.parseColor("#FEF08A"), 8f)
                        setPadding(10, 4, 10, 4)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { rightMargin = 4 }
                        setOnClickListener { playBase64AudioClip(ctx, item.audioB64) }
                    }
                    row.addView(playBtn)
                }

                val clearBtn = Button(ctx).apply {
                    text = "❌"
                    textSize = 10f
                    setTextColor(textWhite)
                    background = make3dPill(accentRed, borderSlate, 8f)
                    setPadding(8, 4, 8, 4)
                    setOnClickListener {
                        try {
                            FirebaseDatabase.getInstance().reference
                                .child("captain_smart_pro")
                                .child("chats")
                                .child(item.riderId)
                                .child(item.keyId)
                                .removeValue()
                        } catch (_: Exception) {
                        }
                    }
                }
                row.addView(clearBtn)
                inboxAlertListBox.addView(row)
            }
        }

        try {
            val now = System.currentTimeMillis()
            var dbConfigRides = 0
            var dbConfigTodayRides = 0
            var dbRidersAcceptedSum = 0
            var dbRidersTodaySum = 0
            var dbRidersEarningsSum = 0
            val seenRiderIdsForCounts = mutableSetOf<String>()

            val recomputeAdminMetrics: () -> Unit = {
                currentAllTimeRides = maxOf(localAllTimeRides, dbConfigRides, dbRidersAcceptedSum)
                currentTodayRides = maxOf(localTodayRides, dbConfigTodayRides, dbRidersTodaySum)
                currentTotalEarnings = maxOf(localEarned, dbRidersEarningsSum)
                currentTodayEarnings = maxOf(localTodayEarn, prefs.getInt("today_earnings", 0))
                prefs.edit()
                    .putInt("total_rides", currentAllTimeRides)
                    .putInt("today_rides", currentTodayRides)
                    .apply()
                refreshAdminSummaryText()
            }

            FirebaseDatabase.getInstance().reference.child("captain_smart_pro").child("chats")
                .addValueEventListener(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        val collected = mutableListOf<RiderInboxAlert>()
                        val curNow = System.currentTimeMillis()
                        for (riderSnap in snapshot.children) {
                            val rId = cleanRiderId(riderSnap.key ?: "")
                            for (msgSnap in riderSnap.children) {
                                val msgKey = msgSnap.key ?: continue
                                val tMs = msgSnap.child("time").getValue(Long::class.java) ?: 0L
                                val expMs = msgSnap.child("expiresAt").getValue(Long::class.java) ?: 0L
                                val effectiveExp = if (expMs > 0L) expMs else (tMs + RIDER_MSG_TTL_12H_MS)
                                if (tMs > 0L && curNow >= effectiveExp) {
                                    snapshot.ref.child(rId).child(msgKey).removeValue()
                                    continue
                                }
                                val sender = msgSnap.child("sender").getValue(String::class.java) ?: "Rider"
                                if (sender.startsWith("Admin", ignoreCase = true)) continue
                                val msgText = msgSnap.child("message").getValue(String::class.java).orEmpty()
                                val audioB64 = msgSnap.child("audioB64").getValue(String::class.java).orEmpty()
                                val photoB64 = msgSnap.child("photoB64").getValue(String::class.java).orEmpty()
                                if (msgText.isNotBlank() || audioB64.isNotBlank() || photoB64.isNotBlank()) {
                                    collected.add(
                                        RiderInboxAlert(
                                            keyId = msgKey,
                                            riderId = rId,
                                            sender = sender,
                                            message = if (audioB64.isNotBlank() && msgText.isBlank()) "Recording Audio" else msgText,
                                            audioB64 = audioB64,
                                            photoB64 = photoB64,
                                            timeMs = tMs
                                        )
                                    )
                                }
                            }
                        }
                        collected.sortBy { it.timeMs }
                        refreshRiderInboxAlertsUi(collected)
                    }

                    override fun onCancelled(error: DatabaseError) {}
                })

            FirebaseDatabase.getInstance().reference.child("captain_smart_pro").child("config").child("adminTotalEarnings")
                .addValueEventListener(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        val dbEarn = snapshot.getValue(Int::class.java)
                        if (dbEarn != null) {
                            currentTotalEarnings = maxOf(dbEarn, dbRidersEarningsSum, prefs.getInt("admin_total_earnings", 0))
                            currentTodayEarnings = maxOf(currentTodayEarnings, prefs.getInt("today_earnings", currentTotalEarnings))
                            prefs.edit().putInt("admin_total_earnings", currentTotalEarnings).apply()
                            refreshAdminSummaryText()
                        }
                    }

                    override fun onCancelled(error: DatabaseError) {}
                })

            FirebaseDatabase.getInstance().reference.child("captain_smart_pro").child("config").child("adminTotalRides")
                .addValueEventListener(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        dbConfigRides = snapshot.getValue(Int::class.java) ?: 0
                        recomputeAdminMetrics()
                    }

                    override fun onCancelled(error: DatabaseError) {}
                })

            FirebaseDatabase.getInstance().reference.child("captain_smart_pro").child("config").child("adminTodayRides")
                .addValueEventListener(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        dbConfigTodayRides = snapshot.getValue(Int::class.java) ?: 0
                        recomputeAdminMetrics()
                    }

                    override fun onCancelled(error: DatabaseError) {}
                })

            val processRidersSnapshot: (DataSnapshot) -> Unit = { snapshot ->
                var totalCount = 0
                var onlineCount = 0
                var ridesSum = 0
                var todaySum = 0
                var earnSum = 0
                seenRiderIdsForCounts.clear()
                for (child in snapshot.children) {
                    val rKey = child.key.orEmpty()
                    val rId = extractRiderMobileFromSnap(child, rKey).ifBlank { rKey }
                    val rName = extractRiderNameFromSnap(child, rId)
                    if (rId.isBlank() && rName == "Rider") continue
                    if (!seenRiderIdsForCounts.add(rId)) continue
                    totalCount++
                    val lastSeen = maxOf(
                        child.child("lastSeen").getValue(Long::class.java) ?: 0L,
                        child.child("locationUpdatedAt").getValue(Long::class.java) ?: 0L,
                        child.child("updatedAt").getValue(Long::class.java) ?: 0L
                    )
                    val isOnlineFlag = (child.child("online").getValue(Boolean::class.java) ?: false) ||
                        (child.child("isOnline").getValue(Boolean::class.java) ?: false) ||
                        (child.child("liveLocationOn").getValue(Boolean::class.java) ?: false)
                    if (isOnlineFlag && (lastSeen <= 0L || (now - lastSeen) < TimeUnit.MINUTES.toMillis(60))) {
                        onlineCount++
                    }
                    val rTotal = extractIntFromSnap(child, "totalRides", "acceptedRides", "ridesCount")
                    val rToday = extractIntFromSnap(child, "todayRides", "acceptedRides")
                    val rEarn = extractIntFromSnap(child, "totalEarnings", "earnings", "walletBalance")
                    ridesSum += rTotal
                    todaySum += rToday
                    earnSum += rEarn
                }
                val offlineCount = (totalCount - onlineCount).coerceAtLeast(0)
                totalRidersTv.text = totalCount.toString()
                onlineRidersTv.text = onlineCount.toString()
                offlineRidersTv.text = offlineCount.toString()
                dbRidersAcceptedSum = ridesSum
                dbRidersTodaySum = todaySum
                dbRidersEarningsSum = earnSum
                recomputeAdminMetrics()
            }

            FirebaseDatabase.getInstance().reference.child("captain_smart_pro").child("riders")
                .addValueEventListener(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        if (snapshot.exists() && snapshot.hasChildren()) {
                            processRidersSnapshot(snapshot)
                        } else {
                            FirebaseDatabase.getInstance().reference.child("riders").get()
                                .addOnSuccessListener { altSnap ->
                                    processRidersSnapshot(altSnap)
                                }
                        }
                    }

                    override fun onCancelled(error: DatabaseError) {}
                })

            FirebaseDatabase.getInstance().reference.child("captain_smart_pro").child("payment_requests")
                .addValueEventListener(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        val pendingList = mutableListOf<PendingPaymentAlert>()
                        for (req in snapshot.children) {
                            val status = req.child("status").getValue(String::class.java) ?: ""
                            if (status == "PENDING_APPROVAL") {
                                val rName = req.child("riderName").getValue(String::class.java) ?: "Rider"
                                val rId = cleanRiderId(req.child("riderId").getValue(String::class.java) ?: (req.key ?: ""))
                                val planInfo = req.child("planLabel").getValue(String::class.java) ?: "Plan"
                                val amt = req.child("amountRs").getValue(Int::class.java) ?: parseAmountFromPlanLabel(planInfo)
                                val tMs = req.child("time").getValue(Long::class.java) ?: 0L
                                if (rId.isNotBlank()) {
                                    pendingList.add(PendingPaymentAlert(rId, rName, planInfo, amt, tMs))
                                }
                            }
                        }
                        refreshPendingPaymentAlertsUi(pendingList)
                    }

                    override fun onCancelled(error: DatabaseError) {}
                })
        } catch (_: Exception) {
            paymentAlertTitleTv.text = "🔔 Payment Alerts: Local mode active"
        }

        val mSub = "💳 Subscription (Days +/-)"
        val mRefer = "🎁 Refer & Earn Settings"
        val mPlans = "🏷️ Plan Prices, Discounts & UPI"
        val mTrial = "⏳ Free Trial Days"
        val mAboutEdit = "✏️ Edit About Text"
        val mChat = "💬 Messenger & Voice Listen"
        val mAllMsg = "📢 All Riders Message"
        val mBlock = "🛡️ Block / Unblock Rider"
        val mQrLinks = "📱 QR Code & Social Links"
        val mFresh = "🔄 Reset Login (Fresh Account)"
        val mLang = "🌐 Language"
        val mBack = "🏍️ Rider Panel"

        adminDotsBtn.setOnClickListener {
            val popup = PopupMenu(ctx, adminDotsBtn)
            popup.menu.add(mSub)
            popup.menu.add(mRefer)
            popup.menu.add(mPlans)
            popup.menu.add(mTrial)
            popup.menu.add(mAboutEdit)
            popup.menu.add(mChat)
            popup.menu.add(mAllMsg)
            popup.menu.add(mBlock)
            popup.menu.add(mQrLinks)
            popup.menu.add(mFresh)
            popup.menu.add(mLang)
            popup.menu.add(mBack)
            popup.setOnMenuItemClickListener { item ->
                when (item.title.toString()) {
                    mSub -> openSubscriptionManagerDialog(ctx, defaultRiderId)
                    mRefer -> openAdminReferEarnDialog(ctx)
                    mPlans -> openPlanPricesDialog(ctx)
                    mTrial -> openTrialManagerDialog(ctx, defaultRiderId)
                    mAboutEdit -> openAdminAboutEditorDialog(ctx)
                    mChat -> openAdminRiderChatDialog(ctx, defaultRiderId)
                    mAllMsg -> openAdminPermanentBroadcastDialog(ctx)
                    mBlock -> openBlockRiderDialog(ctx, defaultRiderId)
                    mQrLinks -> openAdminQrAndLinksDialog(ctx)
                    mFresh -> confirmFreshAccountReset(ctx, hwId)
                    mLang -> openLanguageSelectionDialog(ctx) {
                        showAdminDashboardScreen(ctx, defaultRiderId)
                    }
                    mBack -> loadAndStart(ctx, hwId)
                }
                true
            }
            popup.show()
        }

        scroll.addView(col)
        root.addView(scroll)
        setContentView(root)
    }

    private data class RiderEntry(
        val rId: String,
        val name: String,
        val mobile: String,
        val vehicleTypeKey: String?,
        val photoB64: String,
        val isOnline: Boolean,
        val lat: Double?,
        val lng: Double?,
        val locTime: Long,
        val movementStatus: String = "Live",
        val remainingDays: Long = 0L
    )

    private fun openSingleRiderActionsDialog(ctx: Context, entry: RiderEntry, refreshList: () -> Unit) {
        val vLabel = VehicleCategory.safeLabel(entry.vehicleTypeKey)
        val hasCoords = entry.lat != null && entry.lng != null && (entry.lat != 0.0 || entry.lng != 0.0)
        val locText = if (entry.isOnline) {
            if (hasCoords) {
                "ONLINE • $vLabel • ${entry.movementStatus}: ${String.format(Locale.US, "%.5f", entry.lat)}, ${String.format(Locale.US, "%.5f", entry.lng)}"
            } else {
                "ONLINE • $vLabel • ${entry.movementStatus} (Waiting GPS)"
            }
        } else {
            if (hasCoords) {
                "OFFLINE • $vLabel • Last Location: ${String.format(Locale.US, "%.5f", entry.lat)}, ${String.format(Locale.US, "%.5f", entry.lng)}"
            } else {
                "OFFLINE • $vLabel • Last Location: N/A"
            }
        }

        val options = arrayOf(
            "🎙️ Online Call Rider (${entry.mobile})",
            "📞 Phone Dial (${entry.mobile})",
            "💬 Messenger & Voice Listen",
            "📍 Open Live Location on Map",
            "💳 Subscription Days (+/-)",
            "🛡️ Block / Unblock Rider",
            "🗑️ Delete Rider (Allow Fresh Account)"
        )

        AlertDialog.Builder(ctx)
            .setTitle("${entry.name} (${entry.mobile})\nVehicle: $vLabel • Valid till 2099\n$locText")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        val now = System.currentTimeMillis()
                        val path = "captain_smart_pro/calls/rider_${entry.rId}"
                        try {
                            FirebaseDatabase.getInstance().reference.child(path).setValue(
                                mapOf(
                                    "callerRole" to "ADMIN",
                                    "riderId" to entry.rId,
                                    "riderName" to entry.name,
                                    "status" to "RINGING",
                                    "time" to now,
                                    "expiresAt" to (now + TimeUnit.HOURS.toMillis(3))
                                )
                            )
                        } catch (_: Exception) {
                        }
                        open3dCallSessionDialog(
                            ctx = ctx,
                            titleText = "${entry.name} (${entry.mobile})",
                            subtitleText = "Ringing • Captain Smart Pro welcomes you",
                            showAcceptReject = true,
                            isAdminPanel = true,
                            callNodePath = path,
                            targetRiderId = entry.mobile
                        )
                    }
                    1 -> {
                        if (entry.mobile.isNotBlank()) {
                            ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${entry.mobile}")))
                        }
                    }
                    2 -> openAdminRiderChatDialog(ctx, entry.rId)
                    3 -> {
                        if (hasCoords) {
                            val label = Uri.encode("${entry.name} ($vLabel)")
                            val geoUri = Uri.parse("geo:${entry.lat},${entry.lng}?q=${entry.lat},${entry.lng}($label)")
                            try {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, geoUri))
                            } catch (_: Exception) {
                                Toast.makeText(ctx, locText, Toast.LENGTH_LONG).show()
                            }
                        } else {
                            Toast.makeText(ctx, "Rider location not available right now", Toast.LENGTH_SHORT).show()
                        }
                    }
                    4 -> openSubscriptionManagerDialog(ctx, entry.rId)
                    5 -> openBlockRiderDialog(ctx, entry.rId)
                    6 -> {
                        AlertDialog.Builder(ctx)
                            .setTitle("🗑️ Delete Rider")
                            .setMessage("Delete ${entry.name} (${entry.mobile})? They can create a fresh account with the same number.")
                            .setPositiveButton("Delete") { _, _ ->
                                deleteRiderFromAdmin(ctx, entry.rId, refreshList)
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun confirmFreshAccountReset(ctx: Context, hardwareId: String) {
        AlertDialog.Builder(ctx)
            .setTitle("🔄 Fresh Account Reset")
            .setMessage("Clear local rider login, stats, and trial cache so you can start a fresh account?")
            .setPositiveButton("Clear & Reset") { _, _ ->
                resetLocalLoginForFreshAccount(ctx, hardwareId)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openBlockRiderDialog(ctx: Context, defaultRiderId: String) {
        val cleanId = cleanRiderId(defaultRiderId)
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val riderIdEt = EditText(ctx).apply {
            hint = "Rider Mobile Number (ID)"
            setText(cleanId)
        }
        val blockSw = Switch(ctx).apply {
            text = "Block Rider Access"
            isChecked = prefs.getBoolean("blocked_$cleanId", false)
        }
        box.addView(TextView(ctx).apply { text = "Rider ID (Mobile Number):" })
        box.addView(riderIdEt)
        box.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 10) })
        box.addView(blockSw)

        AlertDialog.Builder(ctx)
            .setTitle("🛡️ Block / Unblock Rider")
            .setView(box)
            .setPositiveButton("Apply") { _, _ ->
                val targetId = cleanRiderId(riderIdEt.text.toString().trim())
                if (targetId.isEmpty()) return@setPositiveButton
                val blocked = blockSw.isChecked
                prefs.edit().putBoolean("blocked_$targetId", blocked).apply()
                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("riders")
                        .child(targetId)
                        .child("blocked")
                        .setValue(blocked)
                } catch (_: Exception) {
                }
                Toast.makeText(
                    ctx,
                    if (blocked) "Rider $targetId blocked" else "Rider $targetId unblocked",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openPlanPricesDialog(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val p1Et = EditText(ctx).apply {
            hint = "1 Month Price (₹)"
            setText(plan1MonthPrice.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val d1Et = EditText(ctx).apply {
            hint = "1 Month Save % (e.g. 35)"
            setText(discount1mPct.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val p2Et = EditText(ctx).apply {
            hint = "2 Months Price (₹)"
            setText(plan2MonthPrice.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val d2Et = EditText(ctx).apply {
            hint = "2 Months Save % (e.g. 55)"
            setText(discount2mPct.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val p3Et = EditText(ctx).apply {
            hint = "3 Months Price (₹)"
            setText(plan3MonthPrice.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val d3Et = EditText(ctx).apply {
            hint = "3 Months Save % (e.g. 75)"
            setText(discount3mPct.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val sbiEt = EditText(ctx).apply {
            hint = "UPI ID (e.g. 9954681428@naviaxis)"
            setText(sbiUpiId)
        }

        box.addView(TextView(ctx).apply { text = "1 Month Plan Price (₹) & Save %:" })
        box.addView(p1Et)
        box.addView(d1Et)
        box.addView(TextView(ctx).apply { text = "2 Months Plan Price (₹) & Save %:" })
        box.addView(p2Et)
        box.addView(d2Et)
        box.addView(TextView(ctx).apply { text = "3 Months Plan Price (₹) & Save %:" })
        box.addView(p3Et)
        box.addView(d3Et)
        box.addView(TextView(ctx).apply { text = "UPI ID:" })
        box.addView(sbiEt)
        scroll.addView(box)

        AlertDialog.Builder(ctx)
            .setTitle("🏷️ Plan Prices, Discounts & UPI")
            .setView(scroll)
            .setPositiveButton("Save Prices") { _, _ ->
                plan1MonthPrice = p1Et.text.toString().trim().toIntOrNull() ?: 49
                plan2MonthPrice = p2Et.text.toString().trim().toIntOrNull() ?: 70
                plan3MonthPrice = p3Et.text.toString().trim().toIntOrNull() ?: 99
                discount1mPct = (d1Et.text.toString().trim().toIntOrNull() ?: 35).coerceIn(0, 95)
                discount2mPct = (d2Et.text.toString().trim().toIntOrNull() ?: 55).coerceIn(0, 95)
                discount3mPct = (d3Et.text.toString().trim().toIntOrNull() ?: 75).coerceIn(0, 95)
                sbiUpiId = sbiEt.text.toString().trim().ifEmpty { "9954681428@naviaxis" }

                prefs.edit()
                    .putInt("plan_1m_price", plan1MonthPrice)
                    .putInt("plan_2m_price", plan2MonthPrice)
                    .putInt("plan_3m_price", plan3MonthPrice)
                    .putInt("disc_1m_pct", discount1mPct)
                    .putInt("disc_2m_pct", discount2mPct)
                    .putInt("disc_3m_pct", discount3mPct)
                    .putString("sbi_upi_id", sbiUpiId)
                    .apply()

                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("config")
                        .updateChildren(
                            mapOf(
                                "plan1m" to plan1MonthPrice,
                                "plan2m" to plan2MonthPrice,
                                "plan3m" to plan3MonthPrice,
                                "disc1m" to discount1mPct,
                                "disc2m" to discount2mPct,
                                "disc3m" to discount3mPct,
                                "sbiUpiId" to sbiUpiId
                            )
                        )
                } catch (_: Exception) {
                }
                Toast.makeText(
                    ctx,
                    "Saved: 1M ₹$plan1MonthPrice (-$discount1mPct%) | 2M ₹$plan2MonthPrice (-$discount2mPct%) | 3M ₹$plan3MonthPrice (-$discount3mPct%)",
                    Toast.LENGTH_LONG
                ).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openRidersListDialog(ctx: Context, onlyOnline: Boolean) {
        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 20, 24, 20)
        }
        val searchEt = EditText(ctx).apply {
            hint = "🔍 Search by name, mobile or vehicle..."
            setPadding(16, 12, 16, 12)
        }
        val listContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 10, 0, 0)
        }
        listContainer.addView(TextView(ctx).apply {
            text = "Loading riders..."
            textSize = 13f
        })
        box.addView(searchEt)
        box.addView(listContainer)
        scroll.addView(box)

        AlertDialog.Builder(ctx)
            .setTitle(if (onlyOnline) "🟢 Online Riders (Tap for Actions)" else "👥 Total Riders (Tap for Actions)")
            .setView(scroll)
            .setNegativeButton("Close", null)
            .show()

        val allEntries = mutableListOf<RiderEntry>()

        fun parseSnapIntoEntries(snap: DataSnapshot, now: Long) {
            for (child in snap.children) {
                val rKey = child.key.orEmpty()
                val rId = extractRiderMobileFromSnap(child, rKey).ifBlank { rKey }
                val name = extractRiderNameFromSnap(child, rId)
                val mobile = rId
                if (allEntries.any { it.rId == rId }) continue
                val vehicleTypeKey = child.child("vehicleType").getValue(String::class.java)
                    ?: child.child("vehicle").getValue(String::class.java)
                val photoB64 = child.child("photoB64").getValue(String::class.java) ?: ""
                val lastSeen = maxOf(
                    child.child("lastSeen").getValue(Long::class.java) ?: 0L,
                    child.child("locationUpdatedAt").getValue(Long::class.java) ?: 0L,
                    child.child("updatedAt").getValue(Long::class.java) ?: 0L
                )
                val isOnlineFlag = (child.child("online").getValue(Boolean::class.java) ?: false) ||
                    (child.child("isOnline").getValue(Boolean::class.java) ?: false) ||
                    (child.child("liveLocationOn").getValue(Boolean::class.java) ?: false)
                val isOnline = isOnlineFlag && (lastSeen <= 0L || (now - lastSeen) < TimeUnit.MINUTES.toMillis(60))
                val lat = if (isOnline) {
                    child.child("lat").getValue(Double::class.java) ?: child.child("latitude").getValue(Double::class.java)
                } else {
                    child.child("lastLat").getValue(Double::class.java) ?: child.child("lat").getValue(Double::class.java)
                }
                val lng = if (isOnline) {
                    child.child("lng").getValue(Double::class.java) ?: child.child("longitude").getValue(Double::class.java)
                } else {
                    child.child("lastLng").getValue(Double::class.java) ?: child.child("lng").getValue(Double::class.java)
                }
                val moveStatus = child.child("movementStatus").getValue(String::class.java) ?: "Live"
                val trialStart = child.child("trialStart").getValue(Long::class.java) ?: 0L
                val activeUntil = maxOf(child.child("activeUntil").getValue(Long::class.java) ?: 0L, VALIDITY_2099_MS)
                val customTrial = child.child("customTrialDays").getValue(Long::class.java)
                val remDays = computeRemainingDays(trialStart, activeUntil, customTrial, now)
                if (onlyOnline && !isOnline) continue
                allEntries.add(
                    RiderEntry(
                        rId, name, mobile, vehicleTypeKey, photoB64,
                        isOnline, lat, lng, lastSeen, moveStatus, remDays
                    )
                )
            }
        }

        fun loadEntriesFromDb() {
            try {
                val now = System.currentTimeMillis()
                allEntries.clear()
                FirebaseDatabase.getInstance().reference.child("captain_smart_pro").child("riders")
                    .get()
                    .addOnSuccessListener { snap ->
                        parseSnapIntoEntries(snap, now)
                        FirebaseDatabase.getInstance().reference.child("riders").get()
                            .addOnSuccessListener { altSnap ->
                                parseSnapIntoEntries(altSnap, now)
                                renderEntries(searchEt.text.toString())
                            }
                            .addOnFailureListener {
                                renderEntries(searchEt.text.toString())
                            }
                    }
            } catch (_: Exception) {
                listContainer.removeAllViews()
                listContainer.addView(TextView(ctx).apply { text = "Unable to load riders list." })
            }
        }

        renderEntries = label@{ filterQuery: String ->
            listContainer.removeAllViews()
            val q = filterQuery.trim().lowercase(Locale.US)
            var count = 0
            for (entry in allEntries) {
                val vCat = VehicleCategory.fromKey(entry.vehicleTypeKey) ?: VehicleCategory.BIKE
                val vLabel = vCat.label
                if (q.isNotEmpty() &&
                    !entry.name.lowercase(Locale.US).contains(q) &&
                    !entry.mobile.lowercase(Locale.US).contains(q) &&
                    !vLabel.lowercase(Locale.US).contains(q)
                ) {
                    continue
                }
                count++
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, 10, 0, 10)
                    setOnClickListener {
                        openSingleRiderActionsDialog(ctx, entry) { loadEntriesFromDb() }
                    }
                }
                val bmp = decodeBase64Bitmap(entry.photoB64)
                val photoView = ImageView(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(90, 90).apply { rightMargin = 8 }
                    if (bmp != null) setImageBitmap(bmp)
                }
                val vehicleIconView = ImageView(ctx).apply {
                    setImageDrawable(createVehicleIconDrawable(vCat))
                    layoutParams = LinearLayout.LayoutParams(68, 68).apply { rightMargin = 10 }
                }
                val hasCoords = entry.lat != null && entry.lng != null && (entry.lat != 0.0 || entry.lng != 0.0)
                val locInfo = if (entry.isOnline) {
                    if (hasCoords) {
                        "\nLive (${entry.movementStatus}): ${String.format(Locale.US, "%.4f", entry.lat)}, ${String.format(Locale.US, "%.4f", entry.lng)}"
                    } else {
                        "\nLive (${entry.movementStatus}): Waiting for GPS"
                    }
                } else {
                    if (hasCoords) {
                        "\nLast Location: ${String.format(Locale.US, "%.4f", entry.lat)}, ${String.format(Locale.US, "%.4f", entry.lng)}"
                    } else {
                        "\nLast Location: N/A"
                    }
                }
                val detailsTv = TextView(ctx).apply {
                    text = "${entry.name} (${entry.mobile})\nVehicle: $vLabel • ${if (entry.isOnline) "ONLINE" else "OFFLINE"}$locInfo"
                    textSize = 12f
                }
                row.addView(photoView)
                row.addView(vehicleIconView)
                row.addView(detailsTv)
                listContainer.addView(row)
            }
            if (count == 0) {
                listContainer.addView(TextView(ctx).apply {
                    text = if (onlyOnline) "No riders online right now." else "No matching riders found."
                })
            }
        }

        searchEt.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderEntries(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        loadEntriesFromDb()
    }

    private var renderEntries: (String) -> Unit = {}

    private fun openSubscriptionManagerDialog(ctx: Context, defaultRiderId: String) {
        val cleanId = cleanRiderId(defaultRiderId)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val riderIdEt = EditText(ctx).apply {
            hint = "Rider Mobile Number (ID)"
            setText(cleanId)
        }
        val daysEt = EditText(ctx).apply {
            hint = "Days (e.g. 30, 90)"
            setText("30")
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val amtEt = EditText(ctx).apply {
            hint = "Amount Received (₹)"
            setText(plan1MonthPrice.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }

        box.addView(TextView(ctx).apply { text = "Rider ID (Mobile Number):" })
        box.addView(riderIdEt)
        box.addView(TextView(ctx).apply { text = "Plan Days:" })
        box.addView(daysEt)
        box.addView(TextView(ctx).apply { text = "Amount Received (₹):" })
        box.addView(amtEt)

        AlertDialog.Builder(ctx)
            .setTitle("💳 Subscription Manager")
            .setView(box)
            .setPositiveButton("Approve & Apply") { _, _ ->
                val targetId = cleanRiderId(riderIdEt.text.toString().trim())
                val days = daysEt.text.toString().trim().toLongOrNull() ?: 30L
                val amt = amtEt.text.toString().trim().toIntOrNull() ?: 0
                approveRiderSubscriptionAndRecordEarning(ctx, targetId, days, amt, "Admin Approved")
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openTrialManagerDialog(ctx: Context, defaultRiderId: String) {
        val cleanId = cleanRiderId(defaultRiderId)
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val riderIdEt = EditText(ctx).apply {
            hint = "Rider ID (Mobile Number)"
            setText(cleanId)
        }
        val trialEt = EditText(ctx).apply {
            hint = "Free Trial Days (e.g. 1, 5, 30)"
            setText(configurableTrialDays.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        box.addView(TextView(ctx).apply { text = "Rider ID:" })
        box.addView(riderIdEt)
        box.addView(TextView(ctx).apply { text = "Free Trial Days:" })
        box.addView(trialEt)

        AlertDialog.Builder(ctx)
            .setTitle("⏳ Free Trial Manager")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val tDays = trialEt.text.toString().trim().toLongOrNull() ?: 3L
                val targetId = cleanRiderId(riderIdEt.text.toString().trim())
                configurableTrialDays = tDays.coerceAtLeast(0L)
                prefs.edit().putLong("trial_days_global", configurableTrialDays).apply()
                try {
                    val root = FirebaseDatabase.getInstance().reference.child("captain_smart_pro")
                    root.child("config").child("trialDays").setValue(configurableTrialDays)
                    if (targetId.isNotEmpty()) {
                        root.child("riders").child(targetId).child("customTrialDays").setValue(configurableTrialDays)
                    }
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "Trial set to $configurableTrialDays days", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openAdminRiderChatDialog(ctx: Context, defaultRiderId: String) {
        val cleanDefaultId = cleanRiderId(defaultRiderId)
        var attachPhotoB64 = ""
        var attachAudioB64 = ""

        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val riderIdEt = EditText(ctx).apply {
            hint = "Rider Mobile Number (ID)"
            setText(cleanDefaultId)
        }
        val messagesBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 8, 0, 12)
        }
        val msgEt = EditText(ctx).apply { hint = "Reply to rider..." }
        val attachStatusTv = TextView(ctx).apply {
            text = readLiveNetworkSpeedLabel()
            textSize = 11f
            setTextColor(accentGold)
            setPadding(0, 6, 0, 6)
        }

        val mediaBtnsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8 }
        }
        val pickPhotoBtn = Button(ctx).apply {
            text = "📷 Photo"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = 6
            }
            setOnClickListener {
                pickPhotoFromGallery(ctx) { b64 ->
                    attachPhotoB64 = b64
                    attachStatusTv.text = "Photo ready • ${readLiveNetworkSpeedLabel()}"
                }
            }
        }
        val pickAudioBtn = Button(ctx).apply {
            text = "🎵 Audio File"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 6
            }
            setOnClickListener {
                pickAudioFileFromDevice(ctx) { uri ->
                    try {
                        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        if (bytes != null && bytes.isNotEmpty()) {
                            attachAudioB64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                            attachStatusTv.text = "Audio file ready • ${readLiveNetworkSpeedLabel()}"
                        }
                    } catch (_: Exception) {
                        Toast.makeText(ctx, "Could not read audio file", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        mediaBtnsRow.addView(pickPhotoBtn)
        mediaBtnsRow.addView(pickAudioBtn)

        val sendBtn = Button(ctx).apply { text = "Send Reply" }
        val callBtn = Button(ctx).apply { text = "📞 Phone Call" }
        val onlineCallBtn = Button(ctx).apply { text = "🎙️ Online Call Rider" }

        val callActionsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8 }
        }
        callBtn.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            rightMargin = 6
        }
        onlineCallBtn.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = 6
        }
        callActionsRow.addView(callBtn)
        callActionsRow.addView(onlineCallBtn)

        var activeListener: ValueEventListener? = null
        var activeRefPath: String? = null

        fun attachLiveChatListener(rawId: String) {
            val targetId = cleanRiderId(rawId)
            if (targetId.isBlank()) return
            try {
                val dbRef = FirebaseDatabase.getInstance().reference
                    .child("captain_smart_pro")
                    .child("chats")
                    .child(targetId)
                if (activeListener != null && activeRefPath != null) {
                    FirebaseDatabase.getInstance().reference.child(activeRefPath!!).removeEventListener(activeListener!!)
                }
                activeRefPath = "captain_smart_pro/chats/$targetId"
                val listener = object : ValueEventListener {
                    override fun onDataChange(snap: DataSnapshot) {
                        messagesBox.removeAllViews()
                        val now = System.currentTimeMillis()
                        for (item in snap.children) {
                            val msgKey = item.key ?: continue
                            val tMs = item.child("time").getValue(Long::class.java) ?: 0L
                            val expMs = item.child("expiresAt").getValue(Long::class.java) ?: 0L
                            val effectiveExp = if (expMs > 0L) expMs else (tMs + RIDER_MSG_TTL_12H_MS)
                            if (tMs > 0L && now >= effectiveExp) {
                                dbRef.child(msgKey).removeValue()
                                continue
                            }
                            val sender = item.child("sender").getValue(String::class.java) ?: "User"
                            val text = item.child("message").getValue(String::class.java) ?: ""
                            val photoB64 = item.child("photoB64").getValue(String::class.java) ?: ""
                            val audioB64 = item.child("audioB64").getValue(String::class.java) ?: ""
                            if (text.isNotBlank() || audioB64.isNotBlank()) {
                                val msgRow = LinearLayout(ctx).apply {
                                    orientation = LinearLayout.HORIZONTAL
                                    gravity = Gravity.CENTER_VERTICAL
                                    setPadding(0, 4, 0, 4)
                                }
                                val msgTv = TextView(ctx).apply {
                                    this.text = "$sender: ${text.ifBlank { "Audio Message" }}"
                                    textSize = 13f
                                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                                }
                                msgRow.addView(msgTv)
                                if (audioB64.isNotBlank()) {
                                    val playAudioBtn = Button(ctx).apply {
                                        this.text = "▶ Audio"
                                        textSize = 11f
                                        setPadding(10, 4, 10, 4)
                                        setOnClickListener { playBase64AudioClip(ctx, audioB64) }
                                    }
                                    msgRow.addView(playAudioBtn)
                                } else if (!sender.startsWith("Admin") && text.isNotBlank()) {
                                    val speakMsgBtn = Button(ctx).apply {
                                        this.text = "🔊 Listen"
                                        textSize = 11f
                                        setPadding(12, 4, 12, 4)
                                        setOnClickListener {
                                            applyTtsLanguageAndSoftVoice()
                                            speakText(ctx, true, text)
                                        }
                                    }
                                    msgRow.addView(speakMsgBtn)
                                }
                                val delMsgBtn = Button(ctx).apply {
                                    this.text = "❌"
                                    textSize = 10f
                                    setPadding(8, 4, 8, 4)
                                    setOnClickListener { dbRef.child(msgKey).removeValue() }
                                }
                                msgRow.addView(delMsgBtn)
                                messagesBox.addView(msgRow)
                            }
                            val bmp = decodeBase64Bitmap(photoB64)
                            if (bmp != null) {
                                val thumbView = ImageView(ctx).apply {
                                    setImageBitmap(bmp)
                                    scaleType = ImageView.ScaleType.FIT_CENTER
                                    adjustViewBounds = true
                                    layoutParams = LinearLayout.LayoutParams(440, 440).apply {
                                        topMargin = 6
                                        bottomMargin = 10
                                    }
                                    setOnClickListener { openLargePhotoDialog(ctx, bmp, "Photo from $sender") }
                                }
                                messagesBox.addView(thumbView)
                            }
                        }
                    }

                    override fun onCancelled(error: DatabaseError) {}
                }
                activeListener = listener
                dbRef.addValueEventListener(listener)
            } catch (_: Exception) {
            }
        }

        attachLiveChatListener(cleanDefaultId)

        callBtn.setOnClickListener {
            val num = cleanRiderId(riderIdEt.text.toString().trim())
            if (num.isEmpty()) Toast.makeText(ctx, "Enter Rider Mobile ID", Toast.LENGTH_SHORT).show()
            else ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$num")))
        }

        onlineCallBtn.setOnClickListener {
            val num = cleanRiderId(riderIdEt.text.toString().trim())
            if (num.isEmpty()) {
                Toast.makeText(ctx, "Enter Rider Mobile ID", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val now = System.currentTimeMillis()
            val path = "captain_smart_pro/calls/rider_$num"
            try {
                FirebaseDatabase.getInstance().reference.child(path).setValue(
                    mapOf(
                        "callerRole" to "ADMIN",
                        "riderId" to num,
                        "status" to "RINGING",
                        "time" to now,
                        "expiresAt" to (now + TimeUnit.HOURS.toMillis(3))
                    )
                )
            } catch (_: Exception) {
            }
            open3dCallSessionDialog(
                ctx = ctx,
                titleText = "Online Call • $num",
                subtitleText = "Ringing • Captain Smart Pro welcomes you",
                showAcceptReject = true,
                isAdminPanel = true,
                callNodePath = path,
                targetRiderId = num
            )
        }

        sendBtn.setOnClickListener {
            val targetId = cleanRiderId(riderIdEt.text.toString().trim())
            val txt = msgEt.text.toString().trim()
            if (targetId.isEmpty() || (txt.isEmpty() && attachPhotoB64.isBlank() && attachAudioB64.isBlank())) return@setOnClickListener
            attachLiveChatListener(targetId)
            val now = System.currentTimeMillis()
            try {
                val chatRef = FirebaseDatabase.getInstance().reference
                    .child("captain_smart_pro")
                    .child("chats")
                    .child(targetId)
                val key = chatRef.push().key
                if (key != null) {
                    chatRef.child(key).setValue(
                        mapOf(
                            "sender" to "Admin",
                            "message" to if (txt.isBlank() && attachAudioB64.isNotBlank()) "Audio File" else txt,
                            "audioB64" to attachAudioB64,
                            "photoB64" to attachPhotoB64,
                            "time" to now,
                            "expiresAt" to (now + RIDER_MSG_TTL_12H_MS)
                        )
                    )
                }
                msgEt.setText("")
                attachPhotoB64 = ""
                attachAudioB64 = ""
                attachStatusTv.text = "Sent • ${readLiveNetworkSpeedLabel()}"
                Toast.makeText(ctx, "Sent", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(ctx, "Send failed", Toast.LENGTH_SHORT).show()
            }
        }

        box.addView(riderIdEt)
        box.addView(callActionsRow)
        box.addView(messagesBox)
        box.addView(msgEt)
        box.addView(attachStatusTv)
        box.addView(mediaBtnsRow)
        box.addView(sendBtn)
        scroll.addView(box)

        AlertDialog.Builder(ctx)
            .setTitle("💬 Messenger & Voice Listen")
            .setView(scroll)
            .setOnDismissListener {
                stopActiveMedia()
                if (activeListener != null && activeRefPath != null) {
                    try { FirebaseDatabase.getInstance().reference.child(activeRefPath!!).removeEventListener(activeListener!!) }
                    catch (_: Exception) {}
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openAdminQrAndLinksDialog(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val qrTitleEt = EditText(ctx).apply {
            hint = "QR Code Title"
            setText(customQrTitle)
        }
        var tempQrB64 = customQrBase64
        val qrPreview = ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(240, 240).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = 8
                bottomMargin = 8
            }
            val bmp = decodeBase64Bitmap(tempQrB64)
            if (bmp != null) setImageBitmap(bmp)
        }
        val pickQrBtn = Button(ctx).apply {
            text = "📱 Select My QR Code Image"
            setOnClickListener {
                pickPhotoFromGallery(ctx) { b64 ->
                    tempQrB64 = b64
                    decodeBase64Bitmap(b64)?.let { qrPreview.setImageBitmap(it) }
                    Toast.makeText(ctx, "QR image selected", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val fbEt = EditText(ctx).apply { hint = "Facebook Link"; setText(fbUrl) }
        val waEt = EditText(ctx).apply { hint = "WhatsApp Link"; setText(waUrl) }
        val tgEt = EditText(ctx).apply {
            hint = "Telegram Channel Link"
            setText(tgUrl.ifBlank { "https://t.me/captain_smart_pro" })
        }
        val ytEt = EditText(ctx).apply { hint = "YouTube Link"; setText(ytUrl) }

        box.addView(qrTitleEt)
        box.addView(qrPreview)
        box.addView(pickQrBtn)
        box.addView(fbEt)
        box.addView(waEt)
        box.addView(tgEt)
        box.addView(ytEt)
        box.addView(Button(ctx).apply {
            text = "💾 Save QR & Social Links"
            setOnClickListener {
                customQrTitle = qrTitleEt.text.toString().trim().ifEmpty { "UPI / Rider Payment QR" }
                customQrBase64 = tempQrB64
                fbUrl = fbEt.text.toString().trim()
                waUrl = waEt.text.toString().trim()
                tgUrl = tgEt.text.toString().trim().ifEmpty { "https://t.me/captain_smart_pro" }
                ytUrl = ytEt.text.toString().trim()

                prefs.edit()
                    .putString("custom_qr_title", customQrTitle)
                    .putString("custom_qr_b64", customQrBase64)
                    .putString("social_fb", fbUrl)
                    .putString("social_wa", waUrl)
                    .putString("social_tg", tgUrl)
                    .putString("social_yt", ytUrl)
                    .apply()

                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("config")
                        .updateChildren(
                            mapOf(
                                "qrTitle" to customQrTitle,
                                "qrBase64" to customQrBase64,
                                "facebook" to fbUrl,
                                "whatsapp" to waUrl,
                                "telegram" to tgUrl,
                                "youtube" to ytUrl
                            )
                        )
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "QR & Social Links Saved", Toast.LENGTH_SHORT).show()
            }
        })
        scroll.addView(box)

        AlertDialog.Builder(ctx)
            .setTitle("📱 QR Code & Social Links")
            .setView(scroll)
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openRiderMessengerDialog(ctx: Context, rawRiderId: String, riderName: String) {
        val riderId = cleanRiderId(rawRiderId)
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var attachPhotoB64 = ""
        var attachAudioFileB64 = ""
        var recordingSeconds = 0
        var isRecordingChatAudio = false

        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val chatTv = TextView(ctx).apply {
            text = prefs.getString("local_chat_$riderId", "No messages yet (12h auto-delete).") ?: "No messages yet."
            textSize = 13f
            setPadding(0, 0, 0, 10)
        }
        val msgEt = EditText(ctx).apply {
            hint = tr("Type message...", "संदेश लिखें...", "বাৰ্তা লিখক...")
        }
        val audioRecStatusTv = TextView(ctx).apply {
            text = "2:00 Audio Recorder • ${readLiveNetworkSpeedLabel()}"
            textSize = 11f
            setTextColor(accentGold)
            setPadding(0, 8, 0, 4)
        }
        val recBtn = makeStyledButton(
            ctx,
            "🎙️ Recording Audio",
            accentBlue
        ).apply {
            textSize = 12f
        }
        val pickAudioFileBtn = makeStyledButton(
            ctx,
            "🎵 Gallery / Phone Audio File",
            cardElevated
        ).apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 6 }
            setOnClickListener {
                pickAudioFileFromDevice(ctx) { uri ->
                    try {
                        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        if (bytes != null && bytes.isNotEmpty()) {
                            attachAudioFileB64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                            audioRecStatusTv.text = "Audio file selected • ${readLiveNetworkSpeedLabel()}"
                            Toast.makeText(ctx, "Audio file attached", Toast.LENGTH_SHORT).show()
                        }
                    } catch (_: Exception) {
                        Toast.makeText(ctx, "Could not read audio file", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        val reviewActionsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            setPadding(0, 8, 0, 0)
        }
        val sendRecBtn = makeStyledButton(ctx, "📤 Send", accentGreen).apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = 6
            }
        }
        val rejectRecBtn = makeStyledButton(ctx, "❌ Reject", accentRed).apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 6
            }
        }
        reviewActionsRow.addView(sendRecBtn)
        reviewActionsRow.addView(rejectRecBtn)

        lateinit var finishAndReview: () -> Unit

        val chatAudioTimerRunnable = object : Runnable {
            override fun run() {
                if (!isRecordingChatAudio) return
                recordingSeconds++
                audioRecStatusTv.text = "Recording Timer: ${recordingSeconds}s / 120s"
                if (recordingSeconds >= 120) {
                    finishAndReview()
                } else {
                    recordHandler.postDelayed(this, 1000L)
                }
            }
        }

        finishAndReview = {
            isRecordingChatAudio = false
            recordHandler.removeCallbacks(chatAudioTimerRunnable)
            try {
                activeRecorder?.stop()
                activeRecorder?.release()
            } catch (_: Exception) {
            }
            activeRecorder = null
            recBtn.text = "🎙️ Recording Audio"
            if (activeRecordFile != null && activeRecordFile!!.exists() && activeRecordFile!!.length() > 0L) {
                audioRecStatusTv.text = "Recorded ${recordingSeconds.coerceAtLeast(1)}s • Send or Reject"
                reviewActionsRow.visibility = View.VISIBLE
            } else {
                audioRecStatusTv.text = "Tap 'Recording Audio' to start 2:00 timer"
            }
        }

        recBtn.setOnClickListener {
            if (!isRecordingChatAudio) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                    ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0
                ) {
                    requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), reqAudioPerm)
                    return@setOnClickListener
                }
                try {
                    activeRecordFile?.delete()
                    val outFile = File(ctx.cacheDir, "chat_voice_${riderId}_${System.currentTimeMillis()}.m4a")
                    val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        MediaRecorder(ctx)
                    } else {
                        @Suppress("DEPRECATION")
                        MediaRecorder()
                    }.apply {
                        setAudioSource(MediaRecorder.AudioSource.MIC)
                        setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                        setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                        setMaxDuration(120_000)
                        setOutputFile(outFile.absolutePath)
                        prepare()
                        start()
                    }
                    activeRecorder = recorder
                    activeRecordFile = outFile
                    recordingSeconds = 0
                    isRecordingChatAudio = true
                    reviewActionsRow.visibility = View.GONE
                    recBtn.text = "⏹️ Stop Recording"
                    audioRecStatusTv.text = "Recording Timer: 0s / 120s"
                    recordHandler.removeCallbacks(chatAudioTimerRunnable)
                    recordHandler.postDelayed(chatAudioTimerRunnable, 1000L)
                } catch (_: Exception) {
                    Toast.makeText(ctx, "Unable to start audio recording", Toast.LENGTH_SHORT).show()
                }
            } else {
                finishAndReview()
            }
        }

        sendRecBtn.setOnClickListener {
            val fileToSend = activeRecordFile
            activeRecordFile = null
            reviewActionsRow.visibility = View.GONE
            if (fileToSend != null && fileToSend.exists() && fileToSend.length() > 0L) {
                val durSec = recordingSeconds.coerceAtLeast(1)
                val now = System.currentTimeMillis()
                val b64 = Base64.encodeToString(fileToSend.readBytes(), Base64.NO_WRAP)
                fileToSend.delete()

                val line = "Recording Audio (${durSec}s)"
                val updated = (chatTv.text.toString() + "\n$riderName ($riderId): $line").trim()
                chatTv.text = updated
                prefs.edit().putString("local_chat_$riderId", updated).apply()

                try {
                    val chatRef = FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("chats")
                        .child(riderId)
                    val key = chatRef.push().key
                    if (key != null) {
                        chatRef.child(key).setValue(
                            mapOf(
                                "sender" to "$riderName ($riderId)",
                                "riderId" to riderId,
                                "message" to line,
                                "audioB64" to b64,
                                "photoB64" to "",
                                "time" to now,
                                "expiresAt" to (now + RIDER_MSG_TTL_12H_MS)
                            )
                        )
                    }
                } catch (_: Exception) {
                }
                audioRecStatusTv.text = "Sent ${durSec}s audio • ${readLiveNetworkSpeedLabel()}"
                Toast.makeText(ctx, "Audio recording sent to Admin", Toast.LENGTH_SHORT).show()
            }
        }

        rejectRecBtn.setOnClickListener {
            activeRecordFile?.delete()
            activeRecordFile = null
            recordingSeconds = 0
            reviewActionsRow.visibility = View.GONE
            audioRecStatusTv.text = "Recording rejected. Tap 'Recording Audio' to record again."
        }

        val photoPreview = ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(180, 180).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = 6
                bottomMargin = 6
            }
        }
        val pickPhotoBtn = Button(ctx).apply {
            text = tr("📷 Attach HD Photo", "📷 HD फ़ोटो लगाएं", "📷 HD ফটো সংলগ্ন কৰক")
            setOnClickListener {
                pickPhotoFromGallery(ctx) { b64 ->
                    attachPhotoB64 = b64
                    decodeBase64Bitmap(b64)?.let { photoPreview.setImageBitmap(it) }
                    audioRecStatusTv.text = "HD Photo attached • ${readLiveNetworkSpeedLabel()}"
                }
            }
        }
        val sendBtn = Button(ctx).apply {
            text = tr("📤 Send", "📤 भेजें", "📤 পঠিয়াওক")
            setOnClickListener {
                val txt = msgEt.text.toString().trim()
                if (txt.isEmpty() && attachPhotoB64.isBlank() && attachAudioFileB64.isBlank()) return@setOnClickListener
                val summary = when {
                    attachPhotoB64.isNotBlank() -> "$txt [HD Photo]".trim()
                    attachAudioFileB64.isNotBlank() -> "$txt [Audio File]".trim()
                    else -> txt
                }
                val updated = (chatTv.text.toString() + "\n$riderName ($riderId): $summary").trim()
                chatTv.text = updated
                prefs.edit().putString("local_chat_$riderId", updated).apply()

                val now = System.currentTimeMillis()
                try {
                    val chatRef = FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("chats")
                        .child(riderId)
                    val key = chatRef.push().key
                    if (key != null) {
                        chatRef.child(key).setValue(
                            mapOf(
                                "sender" to "$riderName ($riderId)",
                                "riderId" to riderId,
                                "message" to summary,
                                "audioB64" to attachAudioFileB64,
                                "photoB64" to attachPhotoB64,
                                "time" to now,
                                "expiresAt" to (now + RIDER_MSG_TTL_12H_MS)
                            )
                        )
                    }
                } catch (_: Exception) {
                }
                msgEt.setText("")
                attachPhotoB64 = ""
                attachAudioFileB64 = ""
                photoPreview.setImageDrawable(null)
                audioRecStatusTv.text = "Sent • ${readLiveNetworkSpeedLabel()}"
            }
        }

        box.addView(chatTv)
        box.addView(msgEt)
        box.addView(audioRecStatusTv)
        box.addView(recBtn)
        box.addView(pickAudioFileBtn)
        box.addView(reviewActionsRow)
        box.addView(photoPreview)
        box.addView(pickPhotoBtn)
        box.addView(sendBtn)
        scroll.addView(box)

        AlertDialog.Builder(ctx)
            .setTitle("💬 Messenger")
            .setView(scroll)
            .setOnDismissListener {
                isRecordingChatAudio = false
                recordHandler.removeCallbacks(chatAudioTimerRunnable)
                try {
                    activeRecorder?.stop()
                    activeRecorder?.release()
                } catch (_: Exception) {
                }
                activeRecorder = null
            }
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun openRiderSettingsDialog(
        ctx: Context,
        riderId: String,
        pickupEt: EditText,
        swPickupLimit: Switch,
        dropEt: EditText,
        swDropLimit: Switch,
        amountEt: EditText,
        swFareLimit: Switch,
        swOnlyRapido: Switch,
        swSoundTts: Switch,
        onSaved: () -> Unit
    ) {
        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val pEt = EditText(ctx).apply {
            hint = tr("Pickup Distance (Km)", "पिकअप दूरी (किमी)", "পিকআপ দূৰত্ব (কিঃমিঃ)")
            setText(pickupEt.text.toString())
        }
        val pSw = Switch(ctx).apply {
            text = tr("Pickup Limit (On/Off)", "पिकअप सीमा (On/Off)", "পিকআপ সীমা (On/Off)")
            isChecked = swPickupLimit.isChecked
        }
        val dEt = EditText(ctx).apply {
            hint = tr("Drop / Trip Distance (Km)", "ड्रॉप / ट्रिप दूरी (किमी)", "ড্ৰপ দূৰত্ব (কিঃমিঃ)")
            setText(dropEt.text.toString())
        }
        val dSw = Switch(ctx).apply {
            text = tr("Drop Limit (On/Off)", "ड्रॉप सीमा (On/Off)", "ড্ৰপ সীমা (On/Off)")
            isChecked = swDropLimit.isChecked
        }
        val aEt = EditText(ctx).apply {
            hint = tr("Min Ride Amount / Fare (₹)", "न्यूनतम राइड अमाउंट / किराया (₹)", "সৰ্বনিম্ন ৰাইড ভাড়া / অমাউণ্ট (₹)")
            setText(amountEt.text.toString())
        }
        val fSw = Switch(ctx).apply {
            text = tr("Min Fare Limit (On/Off)", "न्यूनतम किराया सीमा (On/Off)", "সৰ্বনিম্ন ভাড়া সীমা (On/Off)")
            isChecked = swFareLimit.isChecked
        }
        val s1 = Switch(ctx).apply {
            text = tr("Only Rapido", "केवल Rapido", "কেৱল Rapido")
            isChecked = swOnlyRapido.isChecked
        }
        val s2 = Switch(ctx).apply {
            text = tr("Play Sound / TTS", "आवाज़ / TTS चलाएं", "আৱাজ / TTS চলাওক")
            isChecked = swSoundTts.isChecked
        }

        box.addView(TextView(ctx).apply { text = tr("Pickup Distance (Km):", "पिकअप दूरी (किमी):", "পিকআপ (কিঃমিঃ):") })
        box.addView(pEt)
        box.addView(pSw)
        box.addView(TextView(ctx).apply { text = tr("Drop / Trip Distance (Km):", "ड्रॉप / ट्रिप दूरी (किमी):", "ড্ৰপ (কিঃমিঃ):") })
        box.addView(dEt)
        box.addView(dSw)
        box.addView(TextView(ctx).apply { text = tr("Min Fare / Amount (₹):", "न्यूनतम किराया / अमाउंट (₹):", "সৰ্বনিম্ন ভাড়া / অমাউণ্ট (₹):") })
        box.addView(aEt)
        box.addView(fSw)
        box.addView(s1)
        box.addView(s2)
        box.addView(TextView(ctx).apply {
            text = "\nRider ID: $riderId"
            textSize = 12f
        })
        scroll.addView(box)

        AlertDialog.Builder(ctx)
            .setTitle(tr("⚙️ Settings", "⚙️ सेटिंग्स", "⚙️ ছেটিংছ"))
            .setView(scroll)
            .setPositiveButton(tr("Save", "सेव करें", "ছেভ কৰক")) { _, _ ->
                pickupEt.setText(pEt.text.toString().trim())
                swPickupLimit.isChecked = pSw.isChecked
                dropEt.setText(dEt.text.toString().trim())
                swDropLimit.isChecked = dSw.isChecked
                amountEt.setText(aEt.text.toString().trim())
                swFareLimit.isChecked = fSw.isChecked
                swOnlyRapido.isChecked = s1.isChecked
                swSoundTts.isChecked = s2.isChecked
                onSaved()
            }
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun openRiderLinksDialog(ctx: Context) {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 20, 24, 20)
        }
        box.addView(buildCompactSocialLinksCard(ctx))
        AlertDialog.Builder(ctx)
            .setTitle(tr("📱 Social Links", "📱 सोशल लिंक्स", "📱 ছ'চিয়েল লিংকসমূহ"))
            .setView(box)
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun openRiderSubscriptionPlanDialog(ctx: Context, riderId: String, riderName: String) {
        var selectedPlanLabel = "1 Month"
        var selectedPlanAmount = plan1MonthPrice

        val scroll = ScrollView(ctx)
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 18, 24, 20)
        }

        val selectedPlanTv = TextView(ctx).apply {
            text = "Selected: $selectedPlanLabel (₹$selectedPlanAmount) • UPI: $sbiUpiId"
            textSize = 12f
            setTextColor(accentGreenBright)
            setPadding(0, 0, 0, 10)
        }
        col.addView(selectedPlanTv)

        val planTilesContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val p1PerDay = "₹${String.format(Locale.US, "%.2f", plan1MonthPrice / 30f)}/day"
        val p2PerDay = "₹${String.format(Locale.US, "%.2f", plan2MonthPrice / 60f)}/day"
        val p3PerDay = "₹${String.format(Locale.US, "%.2f", plan3MonthPrice / 90f)}/day"

        fun rebuildPlanTiles() {
            planTilesContainer.removeAllViews()
            planTilesContainer.addView(
                buildSubscriptionPlanTile(
                    ctx = ctx,
                    title = "1 Month Plan",
                    priceRs = plan1MonthPrice,
                    savePct = discount1mPct,
                    badgeText = "POPULAR",
                    perDayText = p1PerDay,
                    bgColor = cardElevated,
                    borderColor = borderSlate,
                    isSelected = selectedPlanLabel == "1 Month"
                ) {
                    selectedPlanLabel = "1 Month"
                    selectedPlanAmount = plan1MonthPrice
                    selectedPlanTv.text = "Selected: $selectedPlanLabel (₹$selectedPlanAmount) • UPI: $sbiUpiId"
                    rebuildPlanTiles()
                    launchUpiAppIntent(ctx, selectedPlanAmount, selectedPlanLabel, riderId)
                }
            )
            planTilesContainer.addView(
                buildSubscriptionPlanTile(
                    ctx = ctx,
                    title = "2 Months Plan",
                    priceRs = plan2MonthPrice,
                    savePct = discount2mPct,
                    badgeText = "MOST POPULAR",
                    perDayText = p2PerDay,
                    bgColor = accentPurple,
                    borderColor = accentGold,
                    isSelected = selectedPlanLabel == "2 Months"
                ) {
                    selectedPlanLabel = "2 Months"
                    selectedPlanAmount = plan2MonthPrice
                    selectedPlanTv.text = "Selected: $selectedPlanLabel (₹$selectedPlanAmount) • UPI: $sbiUpiId"
                    rebuildPlanTiles()
                    launchUpiAppIntent(ctx, selectedPlanAmount, selectedPlanLabel, riderId)
                }
            )
            planTilesContainer.addView(
                buildSubscriptionPlanTile(
                    ctx = ctx,
                    title = "3 Months Plan",
                    priceRs = plan3MonthPrice,
                    savePct = discount3mPct,
                    badgeText = "👑 PRO DEVICE FREE",
                    perDayText = p3PerDay,
                    bgColor = accentTeal,
                    borderColor = accentGold,
                    isSelected = selectedPlanLabel == "3 Months"
                ) {
                    selectedPlanLabel = "3 Months"
                    selectedPlanAmount = plan3MonthPrice
                    selectedPlanTv.text = "Selected: $selectedPlanLabel (₹$selectedPlanAmount) • UPI: $sbiUpiId"
                    rebuildPlanTiles()
                    launchUpiAppIntent(ctx, selectedPlanAmount, selectedPlanLabel, riderId)
                }
            )
        }
        rebuildPlanTiles()
        col.addView(planTilesContainer)

        val payCard = makeCard(ctx, cardDark, accentGold).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }
        payCard.addView(TextView(ctx).apply {
            text = "$riderName ($riderId)\nUPI ID: $sbiUpiId"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
        })
        payCard.addView(ImageView(ctx).apply {
            val uploadedQr = decodeBase64Bitmap(customQrBase64)
            setImageBitmap(uploadedQr ?: generateQrMatrix("$sbiUpiId|$customQrTitle"))
            layoutParams = LinearLayout.LayoutParams(260, 260).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = 8
            }
        })
        col.addView(payCard)

        col.addView(makeStyledButton(
            ctx,
            tr("✅ Notify Admin for Recharge", "✅ रिचार्ज के लिए एडमिन को बताएं", "✅ ৰিচাৰ্জৰ বাবে এডমিনক জনাওক"),
            accentGreen
        ).apply {
            setOnClickListener {
                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("payment_requests")
                        .child(riderId)
                        .setValue(
                            mapOf(
                                "riderId" to riderId,
                                "riderName" to riderName,
                                "planLabel" to "$selectedPlanLabel (₹$selectedPlanAmount)",
                                "amountRs" to selectedPlanAmount,
                                "sbiUpiId" to sbiUpiId,
                                "status" to "PENDING_APPROVAL",
                                "time" to System.currentTimeMillis()
                            )
                        )
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "Recharge request sent ($selectedPlanLabel)", Toast.LENGTH_LONG).show()
            }
        })

        scroll.addView(col)
        AlertDialog.Builder(ctx)
            .setTitle(tr("🏷️ Subscription Plan (Advance Recharge)", "🏷️ सब्सक्रिप्शन प्लान (एडवांस रिचार्ज)", "🏷️ ছাবস্ক্ৰিপচন প্লেন"))
            .setView(scroll)
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun buildSubscriptionPlanTile(
        ctx: Context,
        title: String,
        priceRs: Int,
        savePct: Int,
        badgeText: String,
        perDayText: String,
        bgColor: Int,
        borderColor: Int,
        isSelected: Boolean,
        onSelect: () -> Unit
    ): LinearLayout {
        val activeBorder = if (isSelected) accentGreenBright else borderColor
        val activeBg = if (isSelected) lightenColor(bgColor, 0.10f) else bgColor
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = make3dPill(activeBg, activeBorder, 16f)
            setPadding(14, 12, 14, 12)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }

            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            topRow.addView(TextView(ctx).apply {
                text = title
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(textWhite)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            topRow.addView(TextView(ctx).apply {
                text = badgeText
                textSize = 10f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.BLACK)
                background = make3dPill(accentGold, Color.parseColor("#FEF08A"), 10f)
                setPadding(10, 4, 10, 4)
            })

            val midRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 6, 0, 2)
            }
            midRow.addView(TextView(ctx).apply {
                text = "🔥 SAVE $savePct% • $perDayText"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(accentGreenBright)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            midRow.addView(TextView(ctx).apply {
                text = "₹$priceRs >"
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(textWhite)
            })

            addView(topRow)
            addView(midRow)
            setOnClickListener { onSelect() }
        }
    }

    private fun showPaymentLockScreen(ctx: Context, riderId: String, riderName: String) {
        stopDashboardUiTicker()
        isRiderDashboardVisible = false
        showRiderDashboard(ctx, riderId, riderName)
    }

    private fun makeStatusPillBadge(ctx: Context, isOn: Boolean): TextView {
        return TextView(ctx).apply {
            text = if (isOn) "ON" else "OFF"
            textSize = 10f
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (isOn) Color.BLACK else textMuted)
            background = make3dPill(
                if (isOn) accentGold else Color.parseColor("#241D0B"),
                if (isOn) Color.parseColor("#FEF08A") else borderSlate,
                10f
            )
            setPadding(10, 4, 10, 4)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = 6 }
        }
    }

    private fun updateStatusPillBadge(badge: TextView, isOn: Boolean) {
        badge.text = if (isOn) "ON" else "OFF"
        badge.setTextColor(if (isOn) Color.BLACK else textMuted)
        badge.background = make3dPill(
            if (isOn) accentGold else Color.parseColor("#241D0B"),
            if (isOn) Color.parseColor("#FEF08A") else borderSlate,
            10f
        )
    }

    private fun showRiderDashboard(ctx: Context, rawRiderId: String, riderName: String) {
        stopDashboardUiTicker()
        isRiderDashboardVisible = true
        syncTodayStatsInPrefs(ctx)
        val riderId = cleanRiderId(rawRiderId)
        attachRiderSubscriptionWatcher(ctx, riderId, riderName)
        attachRiderCallWatcher(ctx, riderId)

        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val pickupDef = prefs.getString("pickup_km", "1.0") ?: "1.0"
        val pickupLimitDef = prefs.getBoolean("pickup_limit_on", false)
        val dropDef = prefs.getString("drop_km", "4.0") ?: "4.0"
        val dropLimitDef = prefs.getBoolean("drop_limit_on", false)
        val fareDef = prefs.getString("fare_rs", "100") ?: "100"
        val fareLimitDef = prefs.getBoolean("fare_limit_on", true)
        val vehicleCat = VehicleCategory.fromKey(prefs.getString("rider_vehicle_type", "bike")) ?: VehicleCategory.BIKE

        val totalRides = maxOf(prefs.getInt("total_rides", 0), prefs.getInt("auto_accepted_count", 0))
        val totalEarnings = prefs.getInt("total_earnings", 0)
        val todayRides = maxOf(prefs.getInt("today_rides", 0), prefs.getInt("auto_accepted_count", 0))
        val todayEarnings = prefs.getInt("today_earnings", totalEarnings)
        val targetAmt = dailyTargetRs

        var isEngineActivated = prefs.getBoolean("engine_activated_live", false)
        var isAutoAcceptEnabled = prefs.getBoolean("auto_accept_live", false)
        var isParcelModeOn = prefs.getBoolean("parcel_mode_on", false)

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgDark)
        }

        val topBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(headerDark)
            setPadding(14, 72, 14, 16)
            gravity = Gravity.CENTER_VERTICAL
        }

        val leftAdminBtn = Button(ctx).apply {
            text = "🛡️ ADMIN"
            textSize = 9f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            background = make3dPill(cardElevated, accentGold, 10f)
            setPadding(10, 5, 10, 5)
            minWidth = 0
            minHeight = 0
            setOnClickListener { promptAdminPassport(ctx, riderId) }
        }

        val riderVehicleBadge = ImageView(ctx).apply {
            setImageDrawable(createVehicleIconDrawable(vehicleCat, 180))
            layoutParams = LinearLayout.LayoutParams(74, 74).apply { leftMargin = 8 }
        }

        val adminPresenceTv = TextView(ctx).apply {
            text = if (adminOnlineState) "✅ Admin Online" else "⚫ Admin Offline"
            textSize = 10f
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (adminOnlineState) Color.parseColor("#4ADE80") else textMuted)
            setPadding(0, 2, 0, 0)
        }

        val brandCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 10
            }
        }
        brandCol.addView(TextView(ctx).apply {
            text = "Captain Smart Pro"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGreenBright)
        })
        brandCol.addView(TextView(ctx).apply {
            text = "$riderName • $riderId • ${vehicleCat.label}"
            textSize = 11f
            setTextColor(textMuted)
        })
        brandCol.addView(adminPresenceTv)

        val rightMenuColumn = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = 6 }
        }

        val riderDotsBtn = Button(ctx).apply {
            text = "⋮"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            background = make3dPill(cardElevated, accentGold, 12f)
            setPadding(14, 6, 14, 6)
        }

        val validity3dBadge = TextView(ctx).apply {
            text = "⏳ 2099 Valid"
            textSize = 10f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.BLACK)
            background = make3dPill(accentGold, Color.parseColor("#FEF08A"), 10f)
            setPadding(10, 4, 10, 4)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 4 }
        }

        rightMenuColumn.addView(riderDotsBtn)
        rightMenuColumn.addView(validity3dBadge)

        topBar.addView(leftAdminBtn)
        topBar.addView(riderVehicleBadge)
        topBar.addView(brandCol)
        topBar.addView(rightMenuColumn)
        root.addView(topBar)

        val frame = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val homeScroll = ScrollView(ctx).apply { setPadding(18, 14, 18, 116) }
        val homeLayout = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val statsStrip = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = make3dPill(cardElevated, accentGold, 14f)
            setPadding(10, 10, 10, 10)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8 }
        }
        val riderRidesTv = TextView(ctx).apply {
            text = "Rides Accepted: $totalRides"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val riderEarningTv = TextView(ctx).apply {
            text = "| Total Earning: ₹$totalEarnings |"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f)
        }
        statsStrip.addView(riderRidesTv)
        statsStrip.addView(riderEarningTv)
        statsStrip.addView(TextView(ctx).apply {
            text = if (totalEarnings >= targetAmt) "Target: ₹$targetAmt 🎉" else "Target: ₹$targetAmt"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        homeLayout.addView(statsStrip)

        val riderSummaryRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
        }
        val riderTotalRidesCardTv = TextView(ctx).apply {
            text = totalRides.toString()
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGreenBright)
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 2)
        }
        val riderTotalEarnCardTv = TextView(ctx).apply {
            text = "₹$totalEarnings"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 2)
        }
        riderSummaryRow.addView(makeMetricCardWithTv(ctx, "🏍️ Total Rides Accepted", riderTotalRidesCardTv, "Your Rides", cardDark, borderSlate, 6))
        riderSummaryRow.addView(makeMetricCardWithTv(ctx, "💰 Total Earning", riderTotalEarnCardTv, "Your Income", cardDark, borderSlate, 0))
        homeLayout.addView(riderSummaryRow)

        val healthCard = makeCard(ctx, cardElevated, borderSlate)
        val healthStatusTv = TextView(ctx).apply {
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
        }
        val healthActionRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 8, 0, 0)
        }
        val btnAccShortcut = makeStyledButton(ctx, "♿ DOWNLOADED APPS", accentBlue).apply {
            textSize = 10f
            setPadding(10, 8, 10, 8)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 4 }
            setOnClickListener { openAccessibilityScreen(ctx) }
        }
        val btnHistoryShortcut = makeStyledButton(ctx, "🕒 4H HISTORY", accentPurple).apply {
            textSize = 10f
            setPadding(10, 8, 10, 8)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 4
                rightMargin = 4
            }
            setOnClickListener { openFourHourRideHistoryDialog(ctx) }
        }
        val btnOverlayShortcut = makeStyledButton(ctx, "🫧 DISPLAY OVER APPS", accentTeal).apply {
            textSize = 10f
            setPadding(10, 8, 10, 8)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 4 }
            setOnClickListener { openOverlayPermissionScreen(ctx) }
        }
        healthActionRow.addView(btnAccShortcut)
        healthActionRow.addView(btnHistoryShortcut)
        healthActionRow.addView(btnOverlayShortcut)
        healthCard.addView(healthStatusTv)
        healthCard.addView(healthActionRow)
        homeLayout.addView(healthCard)

        val broadcastCard = makeCard(ctx, cardElevated, accentGold)
        val broadcastTv = TextView(ctx).apply {
            textSize = 12f
            setTextColor(accentGold)
        }
        val dismissBroadcastRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        dismissBroadcastRow.addView(broadcastTv.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val redCrossBtn = TextView(ctx).apply {
            text = "❌"
            textSize = 16f
            setPadding(10, 2, 4, 2)
            setOnClickListener {
                broadcastCard.visibility = View.GONE
            }
        }
        dismissBroadcastRow.addView(redCrossBtn)
        broadcastCard.addView(dismissBroadcastRow)

        val refreshBroadcastBanner: () -> Unit = {
            if (broadcastMessage.isNotBlank()) {
                broadcastCard.visibility = View.VISIBLE
                broadcastTv.text = tr("📢 Notice: ", "📢 सूचना: ", "📢 জাননী: ") + broadcastMessage
            } else {
                broadcastCard.visibility = View.GONE
            }
        }
        refreshBroadcastBanner()
        homeLayout.addView(broadcastCard)

        val fleetCard = makeCard(ctx, cardDark, accentGold)
        val fleetRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val fleetLeft = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        fleetLeft.addView(TextView(ctx).apply {
            text = "⚡ Rapido"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
        })
        fleetLeft.addView(TextView(ctx).apply {
            text = "Dibrugarh Fleet Dispatcher (${vehicleCat.label})"
            textSize = 12f
            setTextColor(accentGold)
            setPadding(0, 4, 0, 4)
        })
        val fleetStateTv = TextView(ctx).apply {
            text = if (isEngineActivated && isAutoAcceptEnabled) {
                tr("✅ Active • Auto Accept ON", "✅ सक्रिय • ऑटो एक्सेप्ट चालू", "✅ সক্ৰিয় • অটো একচেপ্ট চালু")
            } else if (isEngineActivated) {
                tr("✅ Engine Activated • Location Live", "✅ इंजन एक्टिव • लोकेशन लाइव", "✅ ইঞ্জিন এক্টিভ • লোকেচন লাইভ")
            } else {
                tr("⏸️ Standby (Open ⋮ to Activate Engine)", "⏸️ स्टैंडबाय (⋮ से इंजन एक्टिव करें)", "⏸️ ষ্টেণ্ডবাই (⋮ ৰ পৰা ইঞ্জিন এক্টিভ কৰক)")
            }
            textSize = 12f
            setTextColor(if (isEngineActivated) accentGreenBright else Color.parseColor("#F87171"))
        }
        val gpsSyncTv = TextView(ctx).apply {
            text = "${formatLastSyncAge(System.currentTimeMillis())} • ${readLiveNetworkSpeedLabel()}"
            textSize = 11f
            setTextColor(accentGreenBright)
            setPadding(0, 4, 0, 0)
        }
        fleetLeft.addView(fleetStateTv)
        fleetLeft.addView(gpsSyncTv)

        val todayEarningBoxTv = TextView(ctx).apply {
            text = "💰 Today Earning: ₹$todayEarnings ($todayRides Rides)"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 6
            }
        }

        val syncDashboardFromPrefs: () -> Unit = {
            isEngineActivated = prefs.getBoolean("engine_activated_live", isEngineActivated)
            isAutoAcceptEnabled = prefs.getBoolean("auto_accept_live", isAutoAcceptEnabled)
            val updatedRides = maxOf(prefs.getInt("total_rides", 0), prefs.getInt("auto_accepted_count", 0))
            val updatedEarn = prefs.getInt("total_earnings", 0)
            val updatedTodayRides = maxOf(prefs.getInt("today_rides", 0), prefs.getInt("auto_accepted_count", 0))
            val updatedTodayEarn = prefs.getInt("today_earnings", updatedEarn)

            riderRidesTv.text = "Rides Accepted: $updatedRides"
            riderEarningTv.text = "| Total Earning: ₹$updatedEarn |"
            riderTotalRidesCardTv.text = updatedRides.toString()
            riderTotalEarnCardTv.text = "₹$updatedEarn"
            todayEarningBoxTv.text = "💰 Today Earning: ₹$updatedTodayEarn ($updatedTodayRides Rides)"
            adminPresenceTv.text = if (adminOnlineState) "✅ Admin Online" else "⚫ Admin Offline"
            adminPresenceTv.setTextColor(if (adminOnlineState) Color.parseColor("#4ADE80") else textMuted)
            refreshBroadcastBanner()
        }

        fun updateHealthBanner() {
            val accOk = isAccessibilityEnabledForThisApp(ctx)
            val ovOk = canDrawOverlay(ctx)
            val (batPct, charging) = getBatteryStatusInfo(ctx)
            val caughtCount = prefs.getInt("auto_accepted_count", 0)
            val accLabel = if (accOk) "♿ Acc: ON" else "♿ Acc: OFF"
            val ovLabel = if (ovOk) "🫧 Ov: ON" else "🫧 Ov: OFF"
            val batLabel = "🔋 $batPct%${if (charging) " ⚡" else ""}"
            healthStatusTv.text = "$accLabel  |  $ovLabel  |  $batLabel  |  ⚡ $caughtCount"
            healthStatusTv.setTextColor(if (accOk && batPct > 15) accentGreenBright else Color.parseColor("#F87171"))

            if (!charging && batPct <= 15 && !lowBatteryAlertSpoken) {
                lowBatteryAlertSpoken = true
                speakText(ctx, true, "चेतावनी: फ़ोन की बैटरी $batPct प्रतिशत बची है, कृपया चार्ज पर लगाएं।")
            } else if (batPct > 20 || charging) {
                lowBatteryAlertSpoken = false
            }
        }
        updateHealthBanner()
        onResumeRefreshCallback = {
            gpsSyncTv.text = "${formatLastSyncAge(System.currentTimeMillis())} • ${readLiveNetworkSpeedLabel()}"
            updateHealthBanner()
            syncDashboardFromPrefs()
        }

        val gpsUiRunnable = object : Runnable {
            override fun run() {
                if (!isRiderDashboardVisible || isFinishing || isDestroyed) return
                gpsSyncTv.text = "${formatLastSyncAge(System.currentTimeMillis())} • ${readLiveNetworkSpeedLabel()}"
                updateHealthBanner()
                syncDashboardFromPrefs()
                gpsUiHandler.postDelayed(this, 10_000L)
            }
        }
        activeGpsUiRunnable = gpsUiRunnable
        gpsUiHandler.postDelayed(gpsUiRunnable, 10_000L)

        fun makeInlineValueBox(defVal: String, hintVal: String, isDecimal: Boolean): EditText {
            return EditText(ctx).apply {
                setText(defVal)
                hint = hintVal
                setTextColor(textWhite)
                setHintTextColor(textMuted)
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                inputType = if (isDecimal) {
                    InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                } else {
                    InputType.TYPE_CLASS_NUMBER
                }
                background = make3dPill(cardDark, accentGold, 10f)
                setPadding(10, 6, 10, 6)
                layoutParams = LinearLayout.LayoutParams(126, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    rightMargin = 6
                }
            }
        }

        val pickupEt = makeInlineValueBox(pickupDef, "Km", true)
        val dropEt = makeInlineValueBox(dropDef, "Km", true)
        val amountEt = makeInlineValueBox(fareDef, "₹", false)

        val rulesSummaryTv = TextView(ctx).apply {
            textSize = 12f
            setTextColor(accentGold)
            setPadding(0, 0, 0, 10)
        }

        val swPickupLimit = Switch(ctx).apply { isChecked = pickupLimitDef }
        val swDropLimit = Switch(ctx).apply { isChecked = dropLimitDef }
        val swFareLimit = Switch(ctx).apply { isChecked = fareLimitDef }
        val swOnlyOlaRapido = Switch(ctx).apply { isChecked = prefs.getBoolean("only_ola_rapido_on", true) }
        val swSoundTts = Switch(ctx).apply { isChecked = prefs.getBoolean("sound_tts_on", true) }

        val badgePickup = makeStatusPillBadge(ctx, swPickupLimit.isChecked)
        val badgeDrop = makeStatusPillBadge(ctx, swDropLimit.isChecked)
        val badgeFare = makeStatusPillBadge(ctx, swFareLimit.isChecked)
        val badgeOlaRapido = makeStatusPillBadge(ctx, swOnlyOlaRapido.isChecked)
        val badgeSoundTts = makeStatusPillBadge(ctx, swSoundTts.isChecked)

        val refreshRulesSummary: () -> Unit = {
            val pKm = pickupEt.text.toString().trim().ifEmpty { "1.0" }
            val dKm = dropEt.text.toString().trim().ifEmpty { "4.0" }
            val fRs = amountEt.text.toString().trim().ifEmpty { "100" }
            val pOn = swPickupLimit.isChecked
            val dOn = swDropLimit.isChecked
            val fOn = swFareLimit.isChecked
            rulesSummaryTv.text = if (shouldAcceptOrderDirectly(pOn, dOn, fOn)) {
                "Open Ride Mode • Accept बटन दिखने पर एक्सेप्ट (Pickup/Drop/Fare OFF)"
            } else {
                val pPart = if (pOn) "Pickup <= ${pKm}Km (ON)" else "Pickup $pKm (OFF)"
                val dPart = if (dOn) "Drop <= ${dKm}Km (ON)" else "Drop $dKm (OFF)"
                val fPart = if (fOn) "Min Fare >= ₹$fRs (ON)" else "Fare ₹$fRs (OFF)"
                "$pPart • $dPart • $fPart"
            }
        }
        refreshRulesSummary()

        lateinit var autoAcceptBtn: Button

        fun setAutoAcceptState(newState: Boolean, announce: Boolean) {
            isAutoAcceptEnabled = newState
            prefs.edit()
                .putBoolean("auto_accept_live", newState)
                .putBoolean("floating_overlay_active", false)
                .apply()
            if (newState) {
                autoAcceptBtn.text = tr("⚡ AUTO ACCEPT\nON", "⚡ ऑटो एक्सेप्ट\nचालू", "⚡ অটো একচেপ্ট\nচালু")
                autoAcceptBtn.background = make3dPill(accentGreen, accentGold, 14f)
                fleetStateTv.text = tr("✅ Active • Auto Accept ON", "✅ सक्रिय • ऑटो एक्सेप्ट चालू", "✅ সক্ৰিয় • অটো একচেপ্ট চালু")
                fleetStateTv.setTextColor(accentGreenBright)
                if (announce) {
                    speakSwitchState(ctx, swSoundTts.isChecked, tr("Auto accept", "ऑटो एक्सेप्ट", "অটো একচেপ্ট"), true)
                }
            } else {
                autoAcceptBtn.text = tr("⚡ AUTO ACCEPT\nOFF", "⚡ ऑटो एक्सेप्ट\nबंद", "⚡ অটো একচেপ্ট\nবন্ধ")
                autoAcceptBtn.background = make3dPill(cardElevated, accentGold, 14f)
                fleetStateTv.text = if (isEngineActivated) {
                    tr("⏸️ Activated • Auto Accept OFF", "⏸️ एक्टिव • ऑटो एक्सेप्ट बंद", "⏸️ এক্টিভ • অটো একচেপ্ট বন্ধ")
                } else {
                    tr("⏸️ Standby (Open ⋮ to Activate Engine)", "⏸️ स्टैंडबाय (⋮ से इंजन एक्टिव करें)", "⏸️ ষ্টেণ্ডবাই (⋮ ৰ পৰা ইঞ্জিন এক্টিভ কৰক)")
                }
                fleetStateTv.setTextColor(if (isEngineActivated) accentGold else Color.parseColor("#F87171"))
                if (announce) {
                    speakSwitchState(ctx, swSoundTts.isChecked, tr("Auto accept", "ऑटो एक्सेप्ट", "অটো একচেপ্ট"), false)
                }
            }
            syncDashboardFromPrefs()
        }

        swPickupLimit.setOnCheckedChangeListener { _, isChecked ->
            updateStatusPillBadge(badgePickup, isChecked)
            prefs.edit()
                .putString("pickup_km", pickupEt.text.toString().trim())
                .putBoolean("pickup_limit_on", isChecked)
                .apply()
            refreshRulesSummary()
            speakText(ctx, swSoundTts.isChecked, if (isChecked) "दूरी/किराया सीमा पिकअप ON" else "दूरी/किराया सीमा पिकअप OFF")
        }
        swDropLimit.setOnCheckedChangeListener { _, isChecked ->
            updateStatusPillBadge(badgeDrop, isChecked)
            prefs.edit()
                .putString("drop_km", dropEt.text.toString().trim())
                .putBoolean("drop_limit_on", isChecked)
                .apply()
            refreshRulesSummary()
            speakText(ctx, swSoundTts.isChecked, if (isChecked) "दूरी/किराया सीमा ड्रॉप ON" else "दूरी/किराया सीमा ड्रॉप OFF")
        }
        swFareLimit.setOnCheckedChangeListener { _, isChecked ->
            updateStatusPillBadge(badgeFare, isChecked)
            prefs.edit()
                .putString("fare_rs", amountEt.text.toString().trim())
                .putBoolean("fare_limit_on", isChecked)
                .apply()
            refreshRulesSummary()
            speakText(ctx, swSoundTts.isChecked, if (isChecked) "दूरी/किराया सीमा किराया ON" else "दूरी/किराया सीमा किराया OFF")
        }
        swOnlyOlaRapido.setOnCheckedChangeListener { _, isChecked ->
            updateStatusPillBadge(badgeOlaRapido, isChecked)
            prefs.edit().putBoolean("only_ola_rapido_on", isChecked).apply()
            speakSwitchState(ctx, swSoundTts.isChecked, tr("Only Rapido", "केवल Rapido", "কেৱল Rapido"), isChecked)
        }
        swSoundTts.setOnCheckedChangeListener { _, isChecked ->
            updateStatusPillBadge(badgeSoundTts, isChecked)
            prefs.edit().putBoolean("sound_tts_on", isChecked).apply()
            speakText(
                ctx,
                true,
                if (isChecked) tr("Voice alert is on", "आवाज़ सूचना चालू है", "আৱাজ সতৰ্কবাণী চালু হৈছে")
                else tr("Voice alert is off", "आवाज़ सूचना बंद है", "আৱাজ সতৰ্কবাণী বন্ধ কৰা হৈছে")
            )
        }

        val savePrefsAction: () -> Unit = {
            refreshRulesSummary()
            prefs.edit()
                .putString("pickup_km", pickupEt.text.toString().trim())
                .putBoolean("pickup_limit_on", swPickupLimit.isChecked)
                .putString("drop_km", dropEt.text.toString().trim())
                .putBoolean("drop_limit_on", swDropLimit.isChecked)
                .putString("fare_rs", amountEt.text.toString().trim())
                .putBoolean("fare_limit_on", swFareLimit.isChecked)
                .putBoolean("only_ola_rapido_on", swOnlyOlaRapido.isChecked)
                .putBoolean("sound_tts_on", swSoundTts.isChecked)
                .putBoolean("parcel_mode_on", isParcelModeOn)
                .putLong("repeat_tap_interval_ms", 180L)
                .apply()
            speakText(ctx, swSoundTts.isChecked, tr("Rider preferences saved", "सेटिंग्स सेव हो गई हैं", "ৰাইডাৰ ছেটিংছ ছেভ কৰা হৈছে"))
            Toast.makeText(ctx, tr("Preferences Saved", "सेटिंग्स सेव हुईं", "ছেটিংছ ছেভ হ'ল"), Toast.LENGTH_SHORT).show()
        }

        val activateEngineNow: () -> Unit = {
            isEngineActivated = true
            prefs.edit().putBoolean("engine_activated_live", true).apply()
            val vKey = prefs.getString("rider_vehicle_type", "bike")
            val pB64 = prefs.getString("rider_photo_b64", "") ?: ""
            val hw = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
            startLocationLoop(riderId, riderName, vKey, pB64, hw)
            pushRiderLiveLocation(ctx, riderId, riderName, vKey, pB64, hw)
            gpsSyncTv.text = "${formatLastSyncAge(System.currentTimeMillis())} • ${readLiveNetworkSpeedLabel()}"
            fleetStateTv.text = tr("✅ Engine Activated • Location Live", "✅ इंजन एक्टिव • लोकेशन लाइव", "✅ ইঞ্জিন এক্টিভ • লোকেচন লাইভ")
            fleetStateTv.setTextColor(accentGold)
            speakText(ctx, swSoundTts.isChecked, tr("Engine activated, live location is on", "इंजन चालू हो गया है, लाइव लोकेशन ऑन है", "ইঞ্জিন চালু হৈছে, লাইভ লোকেচন অন আছে"))
            Toast.makeText(ctx, tr("Engine Activated", "इंजन चालू", "ইঞ্জিন চালু হ'ল"), Toast.LENGTH_SHORT).show()
        }

        autoAcceptBtn = makeStyledButton(
            ctx,
            if (isAutoAcceptEnabled) tr("⚡ AUTO ACCEPT\nON", "⚡ ऑटो एक्सेप्ट\nचालू", "⚡ অটো একচেপ্ট\nচালু")
            else tr("⚡ AUTO ACCEPT\nOFF", "⚡ ऑटो एक्सेप्ट\nबंद", "⚡ অটো একচেপ্ট\nবন্ধ"),
            if (isAutoAcceptEnabled) accentGreen else cardElevated
        ).apply {
            setOnClickListener {
                if (!isEngineActivated) {
                    Toast.makeText(
                        ctx,
                        tr("Open ⋮ on top to Activate Engine first", "पहले ऊपर ⋮ से इंजन एक्टिव करें", "প্ৰথমে ওপৰৰ ⋮ ৰ পৰা ইঞ্জিন এক্টিভ কৰক"),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }
                if (!isAccessibilityEnabledForThisApp(ctx)) {
                    setAutoAcceptState(false, announce = false)
                    openAccessibilityScreen(ctx)
                    return@setOnClickListener
                }
                setAutoAcceptState(!isAutoAcceptEnabled, announce = true)
            }
        }

        riderDotsBtn.setOnClickListener {
            val popup = PopupMenu(ctx, riderDotsBtn)
            val statusHeaderLabel = if (adminOnlineState) "✅ Status: Admin Online" else "⚫ Status: Admin Offline"
            val adminCallLabel = "📞 Admin Call"
            val actLabel = if (isEngineActivated) {
                tr("⏹️ Deactivate Engine", "⏹️ इंजन बंद करें", "⏹️ ইঞ্জিন বন্ধ কৰক")
            } else {
                tr("▶️ Activate Engine", "▶️ इंजन चालू करें", "▶️ ইঞ্জিন চালু কৰক")
            }
            val referLabel = tr("🎁 Refer & Earn", "🎁 रेफर एंड अर्न", "🎁 ৰেফাৰ এণ্ড আৰ্ন")
            val subPlanLabel = tr("🏷️ Subscription Plan", "🏷️ सब्सक्रिप्शन प्लान", "🏷️ ছাবস্ক্ৰিপচন প্লেন")
            val accLabel = tr("♿ Downloaded Apps Accessibility", "♿ डाउनलोड ऐप एक्सेसिबिलिटी", "♿ ডাউনলোড এপ এক্সেচিবিলিটি")
            val historyLabel = tr("🕒 History (4h Auto-Delete)", "🕒 हिस्ट्री (4 घंटे)", "🕒 হিষ্ট্ৰী (৪ ঘণ্টা)")
            val setLabel = tr("⚙️ Settings", "⚙️ सेटिंग्स", "⚙️ ছেটিংছ")
            val langLabel = tr("🌐 Language", "🌐 भाषा", "🌐 ভাষা")
            val messengerLabel = "💬 Messenger"
            val linksLabel = tr("📱 Social Links", "📱 सोशल लिंक्स", "📱 ছ'চিয়েল লিংকসমূহ")
            val aboutLabel = "ℹ️ About"
            val newUpdateLabel = "🔄 App New Update"

            popup.menu.add(statusHeaderLabel).isEnabled = false
            popup.menu.add(adminCallLabel)
            popup.menu.add(actLabel)
            popup.menu.add(referLabel)
            popup.menu.add(subPlanLabel)
            popup.menu.add(accLabel)
            popup.menu.add(historyLabel)
            popup.menu.add(setLabel)
            popup.menu.add(langLabel)
            popup.menu.add(messengerLabel)
            popup.menu.add(linksLabel)
            popup.menu.add(aboutLabel)
            if (shouldShowUpdateOptionToRider()) {
                popup.menu.add(newUpdateLabel)
            }

            popup.setOnMenuItemClickListener { item ->
                when (item.title.toString()) {
                    adminCallLabel -> openRiderAdminCallDialog(ctx, riderId, riderName)
                    actLabel -> {
                        if (!isEngineActivated) {
                            requireLocationAndGpsForEngine(ctx) { activateEngineNow() }
                        } else {
                            isEngineActivated = false
                            prefs.edit().putBoolean("engine_activated_live", false).apply()
                            setAutoAcceptState(false, announce = false)
                            stopLocationLoop()
                            fleetStateTv.text = tr("⏸️ Standby (Deactivated)", "⏸️ स्टैंडबाय", "⏸️ ষ্টেণ্ডবাই")
                            fleetStateTv.setTextColor(Color.parseColor("#F87171"))
                            speakText(ctx, swSoundTts.isChecked, tr("Engine deactivated", "इंजन बंद हो गया है", "ইঞ্জিন বন্ধ হৈছে"))
                        }
                    }
                    referLabel -> open3dReferAndEarnDialog(ctx, riderId, riderName)
                    subPlanLabel -> openRiderSubscriptionPlanDialog(ctx, riderId, riderName)
                    accLabel -> openAccessibilityScreen(ctx)
                    historyLabel -> openFourHourRideHistoryDialog(ctx)
                    setLabel -> openRiderSettingsDialog(
                        ctx, riderId, pickupEt, swPickupLimit, dropEt, swDropLimit,
                        amountEt, swFareLimit, swOnlyOlaRapido, swSoundTts, savePrefsAction
                    )
                    langLabel -> openLanguageSelectionDialog(ctx) {
                        stopDashboardUiTicker()
                        showRiderDashboard(ctx, riderId, riderName)
                    }
                    messengerLabel -> openRiderMessengerDialog(ctx, riderId, riderName)
                    linksLabel -> openRiderLinksDialog(ctx)
                    aboutLabel -> openAboutSectionDialog(ctx)
                    newUpdateLabel -> handleRiderAppNewUpdateClick(ctx, swSoundTts.isChecked)
                }
                true
            }
            popup.show()
        }

        fleetRow.addView(fleetLeft)
        fleetRow.addView(autoAcceptBtn)
        fleetCard.addView(fleetRow)
        homeLayout.addView(fleetCard)

        val shareLocationBtn = makeStyledButton(
            ctx,
            tr("📍 SHARE LIVE LOCATION", "📍 लाइव लोकेशन शेयर करें", "📍 লাইভ লোকেচন শ্বেয়াৰ কৰক"),
            accentTeal
        ).apply {
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = 6
            }
            setOnClickListener { shareRiderLiveLocationWithFamily(ctx, riderName, riderId) }
        }

        val parcelToggleBtn = makeStyledButton(
            ctx,
            if (isParcelModeOn) {
                tr("📦 PARCEL: ON (Parcel Only)", "📦 पार्सल: ON (केवल पार्सल)", "📦 পাৰ্চেল: ON (কেৱল পাৰ্চেল)")
            } else {
                tr("📦 PARCEL: OFF", "📦 पार्सल: OFF", "📦 পাৰ্চেল: OFF")
            },
            if (isParcelModeOn) accentGreen else accentPurple
        ).apply {
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 6
            }
            setOnClickListener {
                isParcelModeOn = !isParcelModeOn
                prefs.edit().putBoolean("parcel_mode_on", isParcelModeOn).apply()
                if (isParcelModeOn) {
                    text = tr("📦 PARCEL: ON (Parcel Only)", "📦 पार्सल: ON (केवल पार्सल)", "📦 পাৰ্চেল: ON (কেৱল পাৰ্চেল)")
                    background = make3dPill(accentGreen, accentGold, 16f)
                    speakSwitchState(ctx, swSoundTts.isChecked, tr("Parcel mode", "पार्सल मोड", "পাৰ্চেল মোড"), true)
                } else {
                    text = tr("📦 PARCEL: OFF", "📦 पार्सल: OFF", "📦 পাৰ্চেল: OFF")
                    background = make3dPill(accentPurple, accentGold, 16f)
                    speakSwitchState(ctx, swSoundTts.isChecked, tr("Parcel mode", "पार्सल मोड", "পাৰ্চেল মোড"), false)
                }
            }
        }

        val row1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }
        row1.addView(shareLocationBtn)
        row1.addView(parcelToggleBtn)
        homeLayout.addView(row1)

        val rulesCard = makeCard(ctx, cardDark, borderSlate)
        rulesCard.addView(TextView(ctx).apply {
            text = tr("🎯 Rider Ride Rules (On/Off Per Filter)", "🎯 राइडर नियम (हर फ़िल्टर On/Off)", "🎯 ৰাইডাৰ নিয়ম (প্ৰতিটো ফিল্টাৰ On/Off)")
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            setPadding(0, 0, 0, 6)
        })
        rulesCard.addView(rulesSummaryTv)

        val quickRuleRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }

        val openRideModeBtn = makeStyledButton(ctx, "⚡ Open Ride Mode", cardElevated).apply {
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = 6
            }
            setOnClickListener {
                swPickupLimit.isChecked = false
                swDropLimit.isChecked = false
                swFareLimit.isChecked = false
                refreshRulesSummary()
                prefs.edit()
                    .putBoolean("pickup_limit_on", false)
                    .putBoolean("drop_limit_on", false)
                    .putBoolean("fare_limit_on", false)
                    .apply()
                Toast.makeText(ctx, "Pickup, Drop और Fare OFF — Accept बटन दिखने पर ही एक्सेप्ट होगा", Toast.LENGTH_LONG).show()
                speakText(ctx, swSoundTts.isChecked, "पिकअप, ड्रॉप और किराया सीमा ऑफ है, एक्सेप्ट बटन आने पर ही एक्सेप्ट होगा")
            }
        }
        quickRuleRow.addView(openRideModeBtn)

        val todayEarningBtnContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = make3dPill(accentBlue, accentGold, 16f)
            setPadding(10, 10, 10, 10)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 6
            }
            addView(todayEarningBoxTv.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            })
            setOnClickListener {
                handleAiVoiceHelpClick(ctx, swSoundTts.isChecked) {
                    syncDashboardFromPrefs()
                }
            }
        }
        quickRuleRow.addView(todayEarningBtnContainer)
        rulesCard.addView(quickRuleRow)

        fun buildInlineEditableRuleRow(
            iconAndTitle: String,
            valueInput: EditText,
            statusBadge: TextView,
            toggleSwitch: Switch
        ): LinearLayout {
            return LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = make3dPill(cardElevated, borderSlate, 12f)
                setPadding(12, 8, 10, 8)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 8 }
                addView(TextView(ctx).apply {
                    text = iconAndTitle
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(textWhite)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        rightMargin = 6
                    }
                })
                addView(valueInput)
                addView(statusBadge)
                addView(toggleSwitch)
            }
        }

        fun buildGlowingFeatureRow(
            iconAndTitle: String,
            glowIcon: GlowingFeatureIcon,
            statusBadge: TextView,
            toggleSwitch: Switch
        ): LinearLayout {
            return LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = make3dPill(cardElevated, Color.parseColor(glowIcon.accentHex), 12f)
                setPadding(12, 8, 10, 8)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 8 }
                addView(TextView(ctx).apply {
                    text = iconAndTitle
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(textWhite)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        rightMargin = 6
                    }
                })
                addView(ImageView(ctx).apply {
                    setImageDrawable(createGlowingFeatureDrawable(glowIcon))
                    layoutParams = LinearLayout.LayoutParams(54, 54).apply { rightMargin = 8 }
                })
                addView(statusBadge)
                addView(toggleSwitch)
            }
        }

        rulesCard.addView(buildInlineEditableRuleRow(tr("📍 Pickup (Km)", "📍 पिकअप (किमी)", "📍 পিকআপ (কিঃমিঃ)"), pickupEt, badgePickup, swPickupLimit))
        rulesCard.addView(buildInlineEditableRuleRow(tr("🏁 Drop / Trip (Km)", "🏁 ड्रॉप / ट्रिप (किमी)", "🏁 ড্ৰপ (কিঃমিঃ)"), dropEt, badgeDrop, swDropLimit))
        rulesCard.addView(buildInlineEditableRuleRow(tr("💰 Min Fare (₹)", "💰 न्यूनतम किराया (₹)", "💰 সৰ্বনিম্ন ভাড়া (₹)"), amountEt, badgeFare, swFareLimit))

        rulesCard.addView(buildGlowingFeatureRow(tr("⚡ Only Rapido", "⚡ केवल Rapido", "⚡ কেৱল Rapido"), GlowingFeatureIcon.OLA_RAPIDO, badgeOlaRapido, swOnlyOlaRapido))
        rulesCard.addView(buildGlowingFeatureRow(tr("🔊 Play Sound / TTS", "🔊 आवाज़ / TTS चलाएं", "🔊 আৱাজ / TTS চলাওক"), GlowingFeatureIcon.SOUND_TTS, badgeSoundTts, swSoundTts))

        rulesCard.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 4) })
        rulesCard.addView(makeStyledButton(
            ctx,
            tr("💾 SAVE RIDER PREFERENCES", "💾 राइडर सेटिंग्स सेव करें", "💾 ৰাইডাৰ ছেটিংছ ছেভ কৰক"),
            accentGreen
        ).apply { setOnClickListener { savePrefsAction() } })
        homeLayout.addView(rulesCard)

        homeLayout.addView(buildCompactSocialLinksCard(ctx))

        homeScroll.addView(homeLayout)
        frame.addView(homeScroll)
        root.addView(frame)

        setContentView(root)
    }

    private fun buildCompactSocialLinksCard(ctx: Context): LinearLayout {
        val linksCard = makeCard(ctx, cardDark, borderSlate)
        linksCard.addView(TextView(ctx).apply {
            text = tr("📱 Social Links", "📱 सोशल लिंक्स", "📱 ছ'চিয়েল লিংকসমূহ")
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            setPadding(0, 0, 0, 8)
        })

        val rowA = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8 }
        }
        rowA.addView(makeSmallSocialBtn(ctx, "facebook", fbUrl, SocialPlatformIcon.FACEBOOK, 6))
        rowA.addView(makeSmallSocialBtn(ctx, "whatsapp", waUrl, SocialPlatformIcon.WHATSAPP, 0))
        linksCard.addView(rowA)

        val rowB = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        rowB.addView(makeSmallSocialBtn(ctx, "telegram", tgUrl.ifBlank { "https://t.me/captain_smart_pro" }, SocialPlatformIcon.TELEGRAM, 6))
        rowB.addView(makeSmallSocialBtn(ctx, "youtube", ytUrl, SocialPlatformIcon.YOUTUBE, 0))
        linksCard.addView(rowB)

        return linksCard
    }

    private fun makeSmallSocialBtn(
        ctx: Context,
        name: String,
        url: String,
        iconType: SocialPlatformIcon,
        rightMarginPx: Int
    ): LinearLayout {
        val hasLink = url.isNotBlank()
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = make3dPill(cardElevated, borderSlate, 10f)
            setPadding(10, 8, 10, 8)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = rightMarginPx
            }
            addView(ImageView(ctx).apply {
                setImageDrawable(createSocialIconDrawable(iconType))
                layoutParams = LinearLayout.LayoutParams(36, 36).apply { rightMargin = 8 }
            })
            addView(TextView(ctx).apply {
                text = if (hasLink) "$name • link" else "$name • not set"
                textSize = 10f
                setTypeface(null, Typeface.BOLD)
                setTextColor(if (hasLink) textWhite else textMuted)
            })
            setOnClickListener {
                if (hasLink) {
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    catch (_: Exception) { Toast.makeText(ctx, "Invalid $name link", Toast.LENGTH_SHORT).show() }
                } else {
                    Toast.makeText(ctx, "$name link not set", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun makeClickableMetricBox(
        ctx: Context,
        title: String,
        valueTv: TextView,
        subLabel: String,
        bgColor: Int,
        strokeColor: Int,
        rightMarginPx: Int,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = make3dPill(bgColor, strokeColor, 16f)
            setPadding(8, 14, 8, 14)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = rightMarginPx
            }
            addView(TextView(ctx).apply {
                text = title
                textSize = 11f
                setTextColor(textWhite)
                gravity = Gravity.CENTER
            })
            addView(valueTv.apply { setPadding(0, 4, 0, 2) })
            addView(TextView(ctx).apply {
                text = subLabel
                textSize = 10f
                setTextColor(accentGold)
                gravity = Gravity.CENTER
            })
            setOnClickListener { onClick() }
        }
    }

    private fun makeMetricCardWithTv(
        ctx: Context,
        title: String,
        valueTv: TextView,
        delta: String,
        bgColor: Int,
        strokeColor: Int,
        rightMarginPx: Int
    ): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = make3dPill(bgColor, strokeColor, 16f)
            setPadding(10, 14, 10, 14)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = rightMarginPx
            }
            addView(TextView(ctx).apply {
                text = title
                textSize = 11f
                setTextColor(textWhite)
                gravity = Gravity.CENTER
            })
            addView(valueTv)
            addView(TextView(ctx).apply {
                text = delta
                textSize = 10f
                setTextColor(accentGold)
                gravity = Gravity.CENTER
            })
        }
    }

    private fun speakText(ctx: Context, enabled: Boolean, message: String, onDone: (() -> Unit)? = null) {
        if (!enabled) {
            onDone?.invoke()
            return
        }
        onNextTtsDone = onDone
        if (ttsReady && tts != null) {
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "csp_tts")
            }
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, params, "csp_tts")
        } else {
            Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
            val cb = onNextTtsDone
            onNextTtsDone = null
            cb?.invoke()
        }
    }

    override fun onDestroy() {
        stopDashboardUiTicker()
        isRiderDashboardVisible = false
        onResumeRefreshCallback = null
        detachRiderSubscriptionWatcher()
        detachRiderCallWatcher()
        stopLocationLoop()
        stopActiveMedia()
        recordHandler.removeCallbacksAndMessages(null)
        callTimerHandler.removeCallbacksAndMessages(null)
        try {
            activeRecorder?.stop()
            activeRecorder?.release()
        } catch (_: Exception) {
        }
        try { speechRecognizer?.destroy() } catch (_: Exception) {}
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    private fun makeStyledInput(ctx: Context, defVal: String, hintVal: String): EditText {
        return EditText(ctx).apply {
            setText(defVal)
            hint = hintVal
            setTextColor(textWhite)
            setHintTextColor(textMuted)
            textSize = 14f
            background = make3dPill(cardElevated, borderSlate, 14f)
            setPadding(16, 12, 16, 12)
        }
    }

    private fun makeStyledButton(ctx: Context, label: String, bgColor: Int): Button {
        return Button(ctx).apply {
            text = label
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = make3dPill(bgColor, accentGold, 16f)
            setPadding(16, 14, 16, 14)
        }
    }

    private fun makeCard(ctx: Context, fillColor: Int, strokeColor: Int): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = make3dPill(fillColor, strokeColor, 18f)
            setPadding(18, 18, 18, 18)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
    }

    private fun make3dPill(fillColor: Int, strokeColor: Int, radius: Float): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                lightenColor(fillColor, 0.14f),
                fillColor,
                darkenColor(fillColor, 0.18f)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setStroke(3, strokeColor)
        }
    }

    private fun lightenColor(color: Int, factor: Float): Int {
        val r = (Color.red(color) + (255 - Color.red(color)) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) + (255 - Color.green(color)) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) + (255 - Color.blue(color)) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun darkenColor(color: Int, factor: Float): Int {
        val r = (Color.red(color) * (1f - factor)).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * (1f - factor)).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * (1f - factor)).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun generateQrMatrix(seedText: String): Bitmap {
        val size = 21
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        val seed = seedText.hashCode()
        for (y in 0 until size) {
            for (x in 0 until size) {
                val isFinder = (x < 5 && y < 5) || (x >= size - 5 && y < 5) || (x < 5 && y >= size - 5)
                val isDark = if (isFinder) {
                    x == 0 || x == 4 || y == 0 || y == 4 || (x in 1..3 && y in 1..3)
                } else {
                    (((x * 31 + y * 17) xor seed) and 1) == 0
                }
                bmp.setPixel(x, y, if (isDark) Color.BLACK else Color.WHITE)
            }
        }
        return Bitmap.createScaledBitmap(bmp, 320, 320, false)
    }
}
