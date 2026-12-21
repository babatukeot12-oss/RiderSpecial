package com.riderspecial.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BgDark = Color(0xFF0A0B0D)
private val CardDark = Color(0xFF14161A)
private val CardGoldTint = Color(0xFF1D180C)
private val GoldBright = Color(0xFFFFD54F)
private val GoldAccent = Color(0xFFD4AF37)
private val GoldBorder = Color(0xFFB38B2D)
private val TextWhite = Color(0xFFF5F6F8)
private val TextMuted = Color(0xFFA0A5AC)
private val GreenSave = Color(0xFF28A745)
private val RedAlert = Color(0xFFC62828)

data class RiderAccount(
    val id: String = "",
    val name: String = "Babatu Keot",
    val phone: String = "",
    val vehicle: String = "Bike",
    val photoUri: String = "",
    val referredBy: String = "",
    val planExpiresAt: Long = 0L,
    val paymentStatus: String = "ACTIVE",
    val blocked: Boolean = false,
    val referBonusDays: Int = 5,
    val online: Boolean = true,
    val lastLat: Double = 27.4728,
    val lastLng: Double = 94.9120,
    val todayRides: Int = 0,
    val todayEarnings: Int = 0,
    val totalAllTimeRides: Int = 0,
    val totalAllTimeEarnings: Int = 0
)

data class RideRecord(
    val id: String = "",
    val platform: String = "Rapido",
    val pickupPlace: String = "Dibrugarh Town",
    val dropPlace: String = "AMCH",
    val pickupKm: Double = 1.0,
    val dropKm: Double = 4.0,
    val fare: Int = 50,
    val parcelMode: Boolean = false,
    val retryAttempts: Int = 1,
    val timestamp: Long = System.currentTimeMillis()
)

data class ChatItem(
    val id: String = "",
    val channel: String = "GROUP", // GROUP (24h) or DIRECT (12h)
    val senderName: String = "Rider",
    val senderPhone: String = "",
    val text: String = "",
    val translatedText: String = "",
    val mediaType: String = "TEXT", // TEXT, PHOTO, VIDEO, AUDIO
    val mediaLabel: String = "",
    val fromAdmin: Boolean = false,
    val downloadable: Boolean = true,
    val timestamp: Long = System.currentTimeMillis(),
    val expiresAt: Long = System.currentTimeMillis() + 24L * 3600_000L
)

data class AppConfig(
    val upiId: String = "captain.smart@upi",
    val price1M: Int = 49,
    val discount1M: Int = 0,
    val price2M: Int = 89,
    val discount2M: Int = 10,
    val price3M: Int = 129,
    val discount3M: Int = 20,
    val trialDays: Int = 1,
    val referBonusDays: Int = 5,
    val aboutText: String = "Captain Smart Pro • Dibrugarh Fleet Dispatcher",
    val pinnedNotice: String = "",
    val language: String = "English",
    val targetEarning: Int = 2000,
    val autoAcceptEnabled: Boolean = true,
    val openRideMode: Boolean = false,
    val pickupFilterOn: Boolean = false,
    val pickupKm: Double = 100.0,
    val dropFilterOn: Boolean = false,
    val dropKm: Double = 100.0,
    val maxFareFilterOn: Boolean = false,
    val maxFare: Int = 5000,
    val onlyRapido: Boolean = true,
    val playSoundTts: Boolean = true,
    val parcelDefault: Boolean = false,
    val adminCallRecording: Boolean = true,
    val groupOnlyAdminCanSend: Boolean = false,
    val groupCallInviteActive: Boolean = false,
    val facebookUrl: String = "https://facebook.com",
    val whatsappUrl: String = "https://whatsapp.com",
    val telegramUrl: String = "https://t.me",
    val youtubeUrl: String = "https://youtube.com"
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CaptainSmartProApp()
        }
    }
}

private fun saveMediaToGallery(context: Context, tempFile: File, mime: String, prefix: String): Uri? {
    if (!tempFile.exists()) return null
    val ext = if (mime.startsWith("video")) "mp4" else "m4a"
    val name = "${prefix}_${System.currentTimeMillis()}.$ext"
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rel = if (mime.startsWith("video")) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$rel/CaptainSmartPro")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = if (mime.startsWith("video")) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }
            val uri = context.contentResolver.insert(collection, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    tempFile.inputStream().use { it.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            }
            uri
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "CaptainSmartPro")
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, name)
            tempFile.copyTo(outFile, overwrite = true)
            Uri.fromFile(outFile)
        }
    }.getOrNull()
}

private fun pushSystemNotification(context: Context, title: String, body: String, notifId: Int) {
    runCatching {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "csp_alerts_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    "Captain Smart Pro Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.sym_action_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify(notifId, n)
    }
}

private fun translateToTarget(raw: String, targetLang: String): String {
    if (raw.isBlank()) return ""
    return when {
        targetLang.equals("Hindi", true) -> "अनुवाद: $raw"
        targetLang.equals("Assamese", true) -> "অনুবাদ: $raw"
        else -> "Translated ($targetLang): $raw"
    }
}

private fun computeFinalPrice(base: Int, off: Int): Int {
    val safeOff = off.coerceIn(0, 90)
    return (base.coerceAtLeast(0) * (100 - safeOff)) / 100
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptainSmartProApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("csp_prefs", Context.MODE_PRIVATE) }
    val db = remember { runCatching { FirebaseDatabase.getInstance().reference }.getOrNull() }
    val voiceManager = remember { WebRtcVoiceManager(context) }

    val deviceId = remember {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "UNKNOWN_DEVICE"
    }
    val networkStatus = rememberNetworkStatus(context)

    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) {
        val engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("en", "IN")
            }
        }
        tts = engine
        onDispose {
            engine.stop()
            engine.shutdown()
            voiceManager.release()
        }
    }

    var config by remember { mutableStateOf(AppConfig()) }
    fun speak(msg: String) {
        if (config.playSoundTts) {
            tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "csp_tts")
        }
    }

    var roleMode by remember { mutableStateOf("RIDER") }
    val riderSetupDone = remember { prefs.getBoolean("rider_setup_done", false) }
    var activeScreen by remember { mutableStateOf(if (riderSetupDone) "HOME" else "ONBOARDING") }

    var riders by remember { mutableStateOf<List<RiderAccount>>(emptyList()) }
    var rides by remember { mutableStateOf<List<RideRecord>>(emptyList()) }
    var chats by remember { mutableStateOf<List<ChatItem>>(emptyList()) }

    val savedName = prefs.getString("rider_name", "")?.trim().orEmpty()
    val savedPhone = prefs.getString("rider_phone", "")?.trim().orEmpty()
    val savedVehicle = prefs.getString("rider_vehicle", "Bike")?.trim().orEmpty().ifBlank { "Bike" }
    val savedPhoto = prefs.getString("rider_photo_uri", "") ?: ""

    var currentRider by remember {
        mutableStateOf(
            RiderAccount(
                id = deviceId,
                name = savedName.ifBlank { "Babatu Keot" },
                phone = savedPhone,
                vehicle = savedVehicle,
                photoUri = savedPhoto,
                planExpiresAt = prefs.getLong("plan_expires_at", System.currentTimeMillis() + 22L * 24 * 3600_000L)
            )
        )
    }

    // Admin Security: 7 wrong attempts = 1 hour suspension
    var adminUnlocked by remember { mutableStateOf(false) }
    var adminPinInput by remember { mutableStateOf("") }
    var adminPasswordPassed by remember { mutableStateOf(false) }
    var adminWifeAnswer by remember { mutableStateOf("") }
    var failedAttempts by remember { mutableStateOf(prefs.getInt("failed_pin_count", 0)) }
    var suspendedUntil by remember { mutableStateOf(prefs.getLong("suspended_until", 0L)) }

    // Rider Rules
    var autoAcceptOn by remember { mutableStateOf(prefs.getBoolean("auto_accept_on", false)) }
    var parcelModeOn by remember { mutableStateOf(prefs.getBoolean("parcel_on", false)) }
    var openRideMode by remember { mutableStateOf(prefs.getBoolean("open_ride_mode", false)) }
    var onlyRapidoOn by remember { mutableStateOf(prefs.getBoolean("only_rapido", true)) }
    var pickupFilterOn by remember { mutableStateOf(prefs.getBoolean("pickup_filter_on", false)) }
    var pickupKmInput by remember { mutableStateOf(prefs.getString("pickup_km", "100.0") ?: "100.0") }
    var dropFilterOn by remember { mutableStateOf(prefs.getBoolean("drop_filter_on", false)) }
    var dropKmInput by remember { mutableStateOf(prefs.getString("drop_km", "100.0") ?: "100.0") }
    var fareFilterOn by remember { mutableStateOf(prefs.getBoolean("fare_filter_on", false)) }
    var minFareInput by remember { mutableStateOf(prefs.getString("min_fare", "5000") ?: "5000") }

    // Onboarding
    var nameInput by remember { mutableStateOf(currentRider.name) }
    var phoneInput by remember { mutableStateOf(currentRider.phone) }
    var vehicleInput by remember { mutableStateOf(currentRider.vehicle) }
    var referrerInput by remember { mutableStateOf("") }

    // Admin Controls
    var broadcastInput by remember { mutableStateOf("") }
    var plan1MInput by remember { mutableStateOf("49") }
    var discount1MInput by remember { mutableStateOf("0") }
    var plan2MInput by remember { mutableStateOf("89") }
    var discount2MInput by remember { mutableStateOf("10") }
    var plan3MInput by remember { mutableStateOf("129") }
    var discount3MInput by remember { mutableStateOf("20") }
    var referBonusInput by remember { mutableStateOf("5") }
    var validityDeltaInput by remember { mutableStateOf("30") }
    var upiInput by remember { mutableStateOf("captain.smart@upi") }

    // UI Dialogs & Navigation
    var selectedRiderForDialog by remember { mutableStateOf<RiderAccount?>(null) }
    var riderListFilter by remember { mutableStateOf("ALL") }
    var menuExpanded by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    // Chat Media
    var chatInput by remember { mutableStateOf("") }
    var pendingMediaType by remember { mutableStateOf("TEXT") }
    var pendingMediaLabel by remember { mutableStateOf("") }
    var isRecordingMedia by remember { mutableStateOf(false) }
    var mediaRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var tempMediaFile by remember { mutableStateOf<File?>(null) }

    // Call State: IDLE -> RINGING -> CONNECTED -> ENDED
    var callState by remember { mutableStateOf("IDLE") }
    var callCallerRole by remember { mutableStateOf("RIDER") }
    var callSeconds by remember { mutableStateOf(0) }
    var speakerOn by remember { mutableStateOf(true) }
    var callMuted by remember { mutableStateOf(false) }
    var callRecordingActive by remember { mutableStateOf(false) }
    var ringtone by remember { mutableStateOf<Ringtone?>(null) }
    var groupCallJoined by remember { mutableStateOf(false) }

    val hasActivePlan = currentRider.planExpiresAt > System.currentTimeMillis() && !currentRider.blocked
    val isSuspended1h = suspendedUntil > System.currentTimeMillis()

    fun startRingtone() {
        runCatching {
            if (ringtone?.isPlaying != true) {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ringtone = RingtoneManager.getRingtone(context, uri)?.also { it.play() }
            }
        }
    }

    fun stopRingtone() {
        runCatching { ringtone?.stop() }
        ringtone = null
    }

    val galleryProfileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            currentRider = currentRider.copy(photoUri = uri.toString())
            prefs.edit().putString("rider_photo_uri", uri.toString()).apply()
        }
    }

    val chatMediaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: ""
            pendingMediaType = if (mime.startsWith("video")) "VIDEO" else "PHOTO"
            pendingMediaLabel = uri.lastPathSegment ?: "media"
            Toast.makeText(context, "$pendingMediaType attached", Toast.LENGTH_SHORT).show()
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    fun cleanupExpiredRidesAndChatsOnly() {
        val now = System.currentTimeMillis()
        val cutoff12h = now - 12L * 3600_000L
        rides = rides.filter { it.timestamp >= cutoff12h }
        chats = chats.filter { it.expiresAt > now }

        db?.child("captain_smart_pro/rides_12h")?.limitToLast(250)?.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                snapshot.children.forEach { child ->
                    val ts = child.child("timestamp").getValue(Long::class.java) ?: 0L
                    if (ts in 1 until cutoff12h) child.ref.removeValue()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
        db?.child("captain_smart_pro/chats")?.limitToLast(300)?.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                snapshot.children.forEach { child ->
                    val exp = child.child("expiresAt").getValue(Long::class.java) ?: 0L
                    if (exp > 0L && now >= exp) child.ref.removeValue()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    fun startCallRecorder() {
        if (!config.adminCallRecording || callRecordingActive) return
        runCatching {
            val f = File(context.cacheDir, "call_${System.currentTimeMillis()}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setOutputFile(f.absolutePath)
            mr.prepare()
            mr.start()
            mediaRecorder = mr
            tempMediaFile = f
            callRecordingActive = true
        }
    }

    fun stopCallRecorderAndSave() {
        if (!callRecordingActive) return
        runCatching {
            mediaRecorder?.stop()
            mediaRecorder?.release()
        }
        mediaRecorder = null
        callRecordingActive = false
        tempMediaFile?.let {
            saveMediaToGallery(context, it, "audio/mp4", "CSP_CallRec")
            it.delete()
        }
        tempMediaFile = null
    }

    // Listen ONLY for original verified accepted rides from Accessibility Service
    val originalRideReceiver = remember {
        object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != "com.riderspecial.app.ACTION_RIDE_ACCEPTED") return
                if (!intent.getBooleanExtra("verified_original", false)) return

                val now = System.currentTimeMillis()
                val fare = intent.getIntExtra("fare", 0).coerceAtLeast(0)
                val rec = RideRecord(
                    id = intent.getStringExtra("ride_id") ?: "orig_$now",
                    platform = intent.getStringExtra("platform") ?: "Rapido",
                    pickupPlace = intent.getStringExtra("pickup_place") ?: "Dibrugarh Town",
                    dropPlace = intent.getStringExtra("drop_place") ?: "AMCH",
                    pickupKm = intent.getDoubleExtra("pickup_km", 0.0),
                    dropKm = intent.getDoubleExtra("drop_km", 0.0),
                    fare = fare,
                    parcelMode = intent.getBooleanExtra("parcel_mode", parcelModeOn),
                    retryAttempts = intent.getIntExtra("retry_attempts", 1),
                    timestamp = now
                )
                rides = (listOf(rec) + rides).filter { it.timestamp >= now - 12L * 3600_000L }
                currentRider = currentRider.copy(
                    todayRides = currentRider.todayRides + 1,
                    todayEarnings = currentRider.todayEarnings + fare,
                    totalAllTimeRides = currentRider.totalAllTimeRides + 1,
                    totalAllTimeEarnings = currentRider.totalAllTimeEarnings + fare
                )
                val riderKey = currentRider.phone.ifBlank { deviceId }
                db?.child("captain_smart_pro/rides_12h/${rec.id}")?.setValue(rec)
                db?.child("captain_smart_pro/riders/$riderKey")?.setValue(currentRider)
                speak("Ride accepted")
            }
        }
    }

    DisposableEffect(Unit) {
        val filter = IntentFilter("com.riderspecial.app.ACTION_RIDE_ACCEPTED")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(originalRideReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(originalRideReceiver, filter)
        }
        onDispose {
            runCatching { context.unregisterReceiver(originalRideReceiver) }
        }
    }

    LaunchedEffect(Unit) {
        val needed = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) permLauncher.launch(needed.toTypedArray())

        cleanupExpiredRidesAndChatsOnly()

        db?.child("captain_smart_pro/config")?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                snapshot.getValue(AppConfig::class.java)?.let {
                    config = it
                    plan1MInput = it.price1M.toString()
                    discount1MInput = it.discount1M.toString()
                    plan2MInput = it.price2M.toString()
                    discount2MInput = it.discount2M.toString()
                    plan3MInput = it.price3M.toString()
                    discount3MInput = it.discount3M.toString()
                    referBonusInput = it.referBonusDays.toString()
                    upiInput = it.upiId
                    autoAcceptOn = it.autoAcceptEnabled
                    openRideMode = it.openRideMode
                    pickupFilterOn = it.pickupFilterOn
                    dropFilterOn = it.dropFilterOn
                    fareFilterOn = it.maxFareFilterOn
                    onlyRapidoOn = it.onlyRapido
                    parcelModeOn = it.parcelDefault
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        db?.child("captain_smart_pro/riders")?.limitToLast(400)?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.mapNotNull { it.getValue(RiderAccount::class.java) }
                riders = list
                list.firstOrNull { it.phone == currentRider.phone && it.phone.isNotBlank() }?.let {
                    currentRider = it
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        db?.child("captain_smart_pro/rides_12h")?.limitToLast(250)?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val cutoff = System.currentTimeMillis() - 12L * 3600_000L
                rides = snapshot.children.mapNotNull { it.getValue(RideRecord::class.java) }
                    .filter { it.timestamp >= cutoff }
                    .sortedByDescending { it.timestamp }
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        db?.child("captain_smart_pro/chats")?.limitToLast(300)?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val now = System.currentTimeMillis()
                val fresh = snapshot.children.mapNotNull { it.getValue(ChatItem::class.java) }
                    .filter { it.expiresAt > now }
                fresh.lastOrNull()?.let { latest ->
                    if (latest.channel == "DIRECT" && !latest.fromAdmin && roleMode == "ADMIN") {
                        pushSystemNotification(context, "Live Chat • ${latest.senderName}", latest.text, 2001)
                    }
                }
                chats = fresh.sortedBy { it.timestamp }
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        val callRoomId = currentRider.phone.ifBlank { deviceId }
        db?.child("captain_smart_pro/calls/$callRoomId")?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val state = snapshot.child("state").getValue(String::class.java) ?: "IDLE"
                val caller = snapshot.child("callerRole").getValue(String::class.java) ?: "RIDER"
                callCallerRole = caller
                when (state) {
                    "RINGING" -> {
                        callState = "RINGING"
                        if (caller != roleMode) {
                            startRingtone()
                            pushSystemNotification(context, "Incoming Call", "$caller calling ${currentRider.name}", 3001)
                        }
                    }
                    "CONNECTED" -> {
                        stopRingtone()
                        callState = "CONNECTED"
                        CallForegroundService.start(context, "Captain Smart Pro Call", "Connected")
                        if (roleMode == "ADMIN") startCallRecorder()
                    }
                    "ENDED", "DECLINED", "IDLE" -> {
                        stopRingtone()
                        callState = "IDLE"
                        stopCallRecorderAndSave()
                        CallForegroundService.stop(context)
                    }
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    LaunchedEffect(callState) {
        callSeconds = 0
        while (callState == "CONNECTED") {
            kotlinx.coroutines.delay(1000L)
            callSeconds += 1
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopRingtone()
            voiceManager.release()
        }
    }

    val validityHours = ((currentRider.planExpiresAt - System.currentTimeMillis()) / 3600_000L).coerceAtLeast(0L)
    val validityText = "${validityHours / 24}d ${validityHours % 24}h"

    val darkGoldScheme = darkColorScheme(
        primary = GoldBright,
        onPrimary = Color.Black,
        secondary = GoldAccent,
        onSecondary = Color.Black,
        background = BgDark,
        onBackground = TextWhite,
        surface = CardDark,
        onSurface = TextWhite
    )

    MaterialTheme(colorScheme = darkGoldScheme) {
        if (showLanguageDialog) {
            val indianLangs = listOf(
                "English", "Hindi", "Assamese", "Bengali", "Marathi", "Tamil",
                "Telugu", "Kannada", "Malayalam", "Gujarati", "Punjabi", "Odia", "Urdu"
            )
            AlertDialog(
                onDismissRequest = { showLanguageDialog = false },
                containerColor = CardDark,
                title = { Text("Indian Languages", color = GoldBright, fontWeight = FontWeight.Bold) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        indianLangs.forEach { lang ->
                            TextButton(onClick = {
                                config = config.copy(language = lang)
                                db?.child("captain_smart_pro/config/language")?.setValue(lang)
                                showLanguageDialog = false
                                speak("Language $lang")
                            }) { Text(lang, color = TextWhite) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showLanguageDialog = false }) { Text("CLOSE", color = GoldBright) } }
            )
        }

        if (showAboutDialog) {
            AlertDialog(
                onDismissRequest = { showAboutDialog = false },
                containerColor = CardDark,
                title = { Text("About Captain Smart Pro", color = GoldBright, fontWeight = FontWeight.Bold) },
                text = { Text(config.aboutText, color = TextWhite, fontSize = 14.sp) },
                confirmButton = { TextButton(onClick = { showAboutDialog = false }) { Text("CLOSE", color = GoldBright) } }
            )
        }

        if (callState == "RINGING" && callCallerRole != roleMode) {
            AlertDialog(
                onDismissRequest = {},
                containerColor = CardGoldTint,
                title = { Text("Incoming Call from $callCallerRole", color = GoldBright, fontWeight = FontWeight.ExtraBold) },
                text = { Text("${currentRider.name} • ${currentRider.phone.ifBlank { "Rider" }}", color = TextWhite) },
                confirmButton = {
                    Button(
                        onClick = {
                            stopRingtone()
                            val roomId = currentRider.phone.ifBlank { deviceId }
                            db?.child("captain_smart_pro/calls/$roomId/state")?.setValue("CONNECTED")
                            callState = "CONNECTED"
                            CallForegroundService.start(context, "Captain Smart Pro Call", "Connected")
                            if (roleMode == "ADMIN") startCallRecorder()
                            activeScreen = "CALL"
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = GreenSave, contentColor = Color.White)
                    ) { Text("ACCEPT") }
                },
                dismissButton = {
                    Button(
                        onClick = {
                            stopRingtone()
                            val roomId = currentRider.phone.ifBlank { deviceId }
                            db?.child("captain_smart_pro/calls/$roomId/state")?.setValue("DECLINED")
                            callState = "IDLE"
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = RedAlert, contentColor = Color.White)
                    ) { Text("DECLINE") }
                }
            )
        }

        selectedRiderForDialog?.let { r ->
            val dLeft = ((r.planExpiresAt - System.currentTimeMillis()) / (24L * 3600_000L)).coerceAtLeast(0L)
            AlertDialog(
                onDismissRequest = { selectedRiderForDialog = null },
                containerColor = Color(0xFF25282E),
                title = { Text("${r.name} (${r.phone})", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Vehicle: ${r.vehicle} • ${if (r.online) "Online" else "Offline"} • Validity: ${dLeft}d", color = TextMuted, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val roomId = r.phone.ifBlank { r.id }
                                    callCallerRole = "ADMIN"
                                    callState = "RINGING"
                                    db?.child("captain_smart_pro/calls/$roomId")?.setValue(mapOf("state" to "RINGING", "callerRole" to "ADMIN"))
                                    pushSystemNotification(context, "Ringing Rider", "Calling ${r.name}", 3002)
                                    selectedRiderForDialog = null
                                    activeScreen = "CALL"
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black),
                                modifier = Modifier.weight(1f)
                            ) { Text("Ring Rider", fontSize = 11.sp) }
                            OutlinedButton(
                                onClick = {
                                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${r.phone}")))
                                    selectedRiderForDialog = null
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Offline Dial", color = TextWhite, fontSize = 11.sp) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val nextExp = r.planExpiresAt + 30L * 24 * 3600_000L
                                    db?.child("captain_smart_pro/riders/${r.phone}/planExpiresAt")?.setValue(nextExp)
                                    selectedRiderForDialog = null
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("+30 Days", color = GoldBright, fontSize = 11.sp) }
                            OutlinedButton(
                                onClick = {
                                    val nextExp = (r.planExpiresAt - 7L * 24 * 3600_000L).coerceAtLeast(System.currentTimeMillis())
                                    db?.child("captain_smart_pro/riders/${r.phone}/planExpiresAt")?.setValue(nextExp)
                                    selectedRiderForDialog = null
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("-7 Days", color = Color(0xFFFF5252), fontSize = 11.sp) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val next = !r.blocked
                                    db?.child("captain_smart_pro/riders/${r.phone}/blocked")?.setValue(next)
                                    selectedRiderForDialog = null
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text(if (r.blocked) "Unblock" else "Block", color = TextWhite, fontSize = 11.sp) }
                            OutlinedButton(
                                onClick = {
                                    db?.child("captain_smart_pro/riders/${r.phone}")?.removeValue()
                                    selectedRiderForDialog = null
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Delete Reset", color = Color(0xFFFF5252), fontSize = 11.sp) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { selectedRiderForDialog = null }) { Text("CLOSE", color = GoldBright) } }
            )
        }

        Scaffold(containerColor = BgDark) { pad ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        color = CardGoldTint,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.5.dp, GoldBorder),
                        modifier = Modifier.clickable {
                            roleMode = if (roleMode == "ADMIN") "RIDER" else "ADMIN"
                            activeScreen = "HOME"
                        }
                    ) {
                        Row(Modifier.padding(horizontal = 9.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Shield, null, tint = GoldBright, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("ADMIN", color = TextWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Brush.radialGradient(listOf(GoldBright, CardGoldTint)))
                                .border(1.dp, GoldBright, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.TwoWheeler, null, tint = Color.Black, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Captain Smart Pro", color = GoldBright, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1)
                            Text(
                                if (roleMode == "ADMIN") "Admin • Dibrugarh Fleet • $networkStatus"
                                else "${currentRider.name} • ${currentRider.vehicle} • $validityText",
                                color = TextMuted,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        color = CardGoldTint,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.5.dp, GoldBorder),
                        modifier = Modifier.padding(end = 6.dp).clickable {
                            if (roleMode == "ADMIN" && !adminUnlocked) {
                                Toast.makeText(context, "Unlock Admin first", Toast.LENGTH_SHORT).show()
                            } else {
                                activeScreen = "GROUP_24H"
                            }
                        }
                    ) {
                        Icon(Icons.Default.Groups, contentDescription = "Group", tint = GoldBright, modifier = Modifier.padding(8.dp))
                    }

                    Box {
                        Surface(
                            color = CardGoldTint,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.5.dp, GoldBorder),
                            modifier = Modifier.clickable { menuExpanded = true }
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = GoldBright, modifier = Modifier.padding(8.dp))
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            containerColor = Color(0xFF23262C)
                        ) {
                            if (roleMode == "RIDER") {
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.WorkspacePremium, null, tint = GoldBright) }, text = { Text("Subscription Plans ($validityText)", color = GoldBright) }, onClick = { menuExpanded = false; activeScreen = "PLANS" })
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.History, null, tint = GoldBright) }, text = { Text("12h History (${rides.size})", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "HISTORY" })
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Chat, null, tint = GoldBright) }, text = { Text("Live Chat Admin (12h)", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "DIRECT_CHAT" })
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Call, null, tint = GoldBright) }, text = { Text("Ring Admin", color = TextWhite) }, onClick = {
                                    menuExpanded = false
                                    val roomId = currentRider.phone.ifBlank { deviceId }
                                    callCallerRole = "RIDER"
                                    callState = "RINGING"
                                    db?.child("captain_smart_pro/calls/$roomId")?.setValue(mapOf("state" to "RINGING", "callerRole" to "RIDER"))
                                    activeScreen = "CALL"
                                })
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.CardGiftcard, null, tint = GoldBright) }, text = { Text("Refer & Earn (+${config.referBonusDays}d)", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "ONBOARDING" })
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Language, null, tint = GoldBright) }, text = { Text("Languages (${config.language})", color = TextWhite) }, onClick = { menuExpanded = false; showLanguageDialog = true })
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Info, null, tint = GoldBright) }, text = { Text("About", color = TextWhite) }, onClick = { menuExpanded = false; showAboutDialog = true })
                            } else {
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.People, null, tint = GoldBright) }, text = { Text("Online/Offline Riders", color = GoldBright) }, onClick = { menuExpanded = false; riderListFilter = "ALL"; activeScreen = "RIDER_LIST" })
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.History, null, tint = GoldBright) }, text = { Text("12h History (${rides.size})", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "HISTORY" })
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.WorkspacePremium, null, tint = GoldBright) }, text = { Text("Subscription & Discounts", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "PLANS" })
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Chat, null, tint = GoldBright) }, text = { Text("Live Chat & Translate (12h)", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "DIRECT_CHAT" })
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Groups, null, tint = GoldBright) }, text = { Text("Group (24h Auto-Clear)", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "GROUP_24H" })
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Language, null, tint = GoldBright) }, text = { Text("Languages (${config.language})", color = TextWhite) }, onClick = { menuExpanded = false; showLanguageDialog = true })
                                DropdownMenuItem(leadingIcon = { Icon(Icons.Default.TwoWheeler, null, tint = GoldBright) }, text = { Text("Rider Panel", color = GoldBright) }, onClick = { menuExpanded = false; roleMode = "RIDER"; activeScreen = "HOME" })
                            }
                        }
                    }
                }

                // Pinned Notice (never auto-deleted)
                if (config.pinnedNotice.isNotBlank()) {
                    Card(colors = CardDefaults.cardColors(containerColor = CardGoldTint), border = BorderStroke(1.dp, GoldBright)) {
                        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(config.pinnedNotice, color = GoldBright, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            if (roleMode == "ADMIN" && adminUnlocked) {
                                IconButton(onClick = {
                                    config = config.copy(pinnedNotice = "")
                                    db?.child("captain_smart_pro/config/pinnedNotice")?.setValue("")
                                }) { Icon(Icons.Default.Close, null, tint = GoldBright) }
                            }
                        }
                    }
                }

                if (activeScreen != "HOME") {
                    OutlinedButton(onClick = { activeScreen = "HOME" }, border = BorderStroke(1.dp, GoldBorder)) {
                        Icon(Icons.Default.ArrowBack, null, tint = GoldBright)
                        Spacer(Modifier.width(6.dp))
                        Text("Back", color = GoldBright)
                    }
                }

                when {
                    roleMode == "ADMIN" && !adminUnlocked -> {
                        if (isSuspended1h) {
                            val minsLeft = ((suspendedUntil - System.currentTimeMillis()) / 60_000L).coerceAtLeast(1L)
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF2A1215)), border = BorderStroke(1.dp, Color(0xFFFF5252))) {
                                Text("Account suspended for 1 hour ($minsLeft min left) due to 7 wrong password attempts.", color = Color(0xFFFF8A80), modifier = Modifier.padding(16.dp))
                            }
                        } else if (!adminPasswordPassed) {
                            Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldBorder)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Admin Login", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                    OutlinedTextField(
                                        value = adminPinInput,
                                        onValueChange = { adminPinInput = it },
                                        label = { Text("Password") },
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = {
                                            if (adminPinInput.trim() == "dinakeot1990") {
                                                failedAttempts = 0
                                                prefs.edit().putInt("failed_pin_count", 0).apply()
                                                adminPinInput = ""
                                                if (prefs.getBoolean("admin_dev_$deviceId", false)) {
                                                    adminUnlocked = true
                                                } else {
                                                    adminPasswordPassed = true
                                                }
                                            } else {
                                                failedAttempts += 1
                                                prefs.edit().putInt("failed_pin_count", failedAttempts).apply()
                                                if (failedAttempts >= 7) {
                                                    suspendedUntil = System.currentTimeMillis() + 3600_000L
                                                    prefs.edit().putLong("suspended_until", suspendedUntil).apply()
                                                }
                                                Toast.makeText(context, "Wrong password ($failedAttempts/7)", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black),
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("CONTINUE", fontWeight = FontWeight.Bold) }
                                }
                            }
                        } else {
                            Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldBorder)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("New Device Verification", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                    Text("What is your wife name?", color = TextWhite)
                                    OutlinedTextField(
                                        value = adminWifeAnswer,
                                        onValueChange = { adminWifeAnswer = it },
                                        label = { Text("Answer") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = {
                                            if (adminWifeAnswer.trim().equals("Bobita Gowala Keot", ignoreCase = true)) {
                                                prefs.edit().putBoolean("admin_dev_$deviceId", true).apply()
                                                adminWifeAnswer = ""
                                                adminPasswordPassed = false
                                                adminUnlocked = true
                                            } else {
                                                Toast.makeText(context, "Incorrect answer", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black),
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("VERIFY & OPEN ADMIN", fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                    }

                    activeScreen == "ONBOARDING" -> {
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldBorder)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Rider Setup • Refer Bonus: +${config.referBonusDays}d each", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .align(Alignment.CenterHorizontally)
                                        .clip(CircleShape)
                                        .background(CardGoldTint)
                                        .border(1.5.dp, GoldBright, CircleShape)
                                        .clickable { galleryProfileLauncher.launch("image/*") },
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Default.AddAPhoto, null, tint = GoldBright) }
                                OutlinedTextField(value = nameInput, onValueChange = { nameInput = it }, label = { Text("Full Name") }, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = phoneInput, onValueChange = { phoneInput = it }, label = { Text("Mobile Number") }, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = referrerInput, onValueChange = { referrerInput = it }, label = { Text("Referrer Mobile (Both get +${config.referBonusDays}d)") }, modifier = Modifier.fillMaxWidth())
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("Bike", "Scooty", "EV Scooty", "Auto", "E-Rickshaw", "Cab").forEach { v ->
                                        FilterChip(selected = vehicleInput == v, onClick = { vehicleInput = v }, label = { Text(v, maxLines = 1) })
                                    }
                                }
                                Button(
                                    onClick = {
                                        val refPhone = referrerInput.trim()
                                        val bonusMs = if (refPhone.isNotBlank()) config.referBonusDays * 24L * 3600_000L else 0L
                                        val updated = currentRider.copy(
                                            name = nameInput.trim().ifBlank { "Rider" },
                                            phone = phoneInput.trim(),
                                            vehicle = vehicleInput,
                                            referredBy = refPhone,
                                            planExpiresAt = currentRider.planExpiresAt + bonusMs
                                        )
                                        currentRider = updated
                                        prefs.edit()
                                            .putString("rider_name", updated.name)
                                            .putString("rider_phone", updated.phone)
                                            .putString("rider_vehicle", updated.vehicle)
                                            .putLong("plan_expires_at", updated.planExpiresAt)
                                            .putBoolean("rider_setup_done", true)
                                            .apply()
                                        val key = updated.phone.ifBlank { deviceId }
                                        db?.child("captain_smart_pro/riders/$key")?.setValue(updated)
                                        if (refPhone.isNotBlank()) {
                                            val referrer = riders.firstOrNull { it.phone == refPhone }
                                            if (referrer != null) {
                                                db?.child("captain_smart_pro/riders/$refPhone/planExpiresAt")?.setValue(referrer.planExpiresAt + bonusMs)
                                            }
                                        }
                                        activeScreen = "HOME"
                                        speak("Profile saved")
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("SAVE & OPEN APP", fontWeight = FontWeight.Bold) }
                            }
                        }
                    }

                    activeScreen == "PLANS" -> {
                        Text("Subscription Plans • Validity: $validityText", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        listOf(
                            Triple("1 Month Plan", config.price1M, config.discount1M),
                            Triple("2 Month Plan", config.price2M, config.discount2M),
                            Triple("3 Month Plan", config.price3M, config.discount3M)
                        ).forEach { (title, price, off) ->
                            val finalPrice = computeFinalPrice(price, off)
                            Card(colors = CardDefaults.cardColors(containerColor = CardGoldTint), border = BorderStroke(1.5.dp, GoldBright)) {
                                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text(title, color = GoldBright, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                        Text("$off% OFF • Final ₹$finalPrice • UPI: ${config.upiId}", color = TextWhite, fontSize = 12.sp)
                                    }
                                    Button(onClick = { activeScreen = "DIRECT_CHAT" }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)) { Text("Send Proof", fontSize = 11.sp) }
                                }
                            }
                        }
                    }

                    activeScreen == "GROUP_24H" -> {
                        val visibleRiders = if (roleMode == "ADMIN") riders else riders.filter { it.online }
                        Card(colors = CardDefaults.cardColors(containerColor = CardGoldTint), border = BorderStroke(1.dp, GoldBorder)) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    if (roleMode == "ADMIN") "Group Riders (Online + Offline: ${visibleRiders.size})"
                                    else "Group Riders (Online: ${visibleRiders.size})",
                                    color = GoldBright,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    visibleRiders.forEach { r ->
                                        Surface(color = CardDark, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, GoldBorder)) {
                                            Text("${r.name} (${if (r.online) "Online" else "Offline"})", color = TextWhite, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (roleMode == "ADMIN") {
                                        Button(
                                            onClick = {
                                                val next = !config.groupCallInviteActive
                                                config = config.copy(groupCallInviteActive = next)
                                                db?.child("captain_smart_pro/config/groupCallInviteActive")?.setValue(next)
                                                if (next) CallForegroundService.start(context, "Group Audio Call", "Admin invited riders")
                                                else CallForegroundService.stop(context)
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
                                        ) { Text(if (config.groupCallInviteActive) "End Group Call" else "Invite Group Call", fontSize = 11.sp) }
                                    } else if (config.groupCallInviteActive) {
                                        Button(
                                            onClick = {
                                                groupCallJoined = !groupCallJoined
                                                if (groupCallJoined) CallForegroundService.start(context, "Group Audio Call", "Joined group call")
                                                else CallForegroundService.stop(context)
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = GreenSave, contentColor = Color.White)
                                        ) { Text(if (groupCallJoined) "Leave Call" else "Join Group Call", fontSize = 11.sp) }
                                    }
                                    if (roleMode == "ADMIN") {
                                        OutlinedButton(onClick = {
                                            val next = !config.groupOnlyAdminCanSend
                                            config = config.copy(groupOnlyAdminCanSend = next)
                                            db?.child("captain_smart_pro/config/groupOnlyAdminCanSend")?.setValue(next)
                                        }) { Text(if (config.groupOnlyAdminCanSend) "Only Me: ON" else "Public Chat", color = GoldBright, fontSize = 11.sp) }
                                    }
                                }
                            }
                        }
                        val groupMsgs = chats.filter { it.channel == "GROUP" && it.expiresAt > System.currentTimeMillis() }
                        groupMsgs.forEach { m ->
                            Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldBorder)) {
                                Column(Modifier.padding(10.dp)) {
                                    Text("${m.senderName} • ${m.mediaType}", color = GoldBright, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    if (m.text.isNotBlank()) Text(m.text, color = TextWhite, fontSize = 13.sp)
                                    if (m.mediaLabel.isNotBlank()) Text("Downloadable: ${m.mediaLabel} (24h auto-delete)", color = Color(0xFF4ADE80), fontSize = 11.sp)
                                }
                            }
                        }
                        if (roleMode == "ADMIN" || !config.groupOnlyAdminCanSend) {
                            ChatComposer(
                                context = context,
                                channel = "GROUP",
                                ttlHours = 24,
                                senderName = if (roleMode == "ADMIN") "Admin" else currentRider.name,
                                senderPhone = currentRider.phone,
                                fromAdmin = roleMode == "ADMIN",
                                chatInput = chatInput,
                                onInput = { chatInput = it },
                                mediaType = pendingMediaType,
                                mediaLabel = pendingMediaLabel,
                                onPickMedia = { chatMediaLauncher.launch("*/*") },
                                isRecording = isRecordingMedia,
                                onToggleRecord = {
                                    if (!isRecordingMedia) {
                                        runCatching {
                                            val f = File(context.cacheDir, "grp_${System.currentTimeMillis()}.m4a")
                                            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
                                            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
                                            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                                            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                                            mr.setOutputFile(f.absolutePath)
                                            mr.prepare()
                                            mr.start()
                                            mediaRecorder = mr
                                            tempMediaFile = f
                                            isRecordingMedia = true
                                            pendingMediaType = "AUDIO"
                                            pendingMediaLabel = f.name
                                        }
                                    } else {
                                        runCatching { mediaRecorder?.stop(); mediaRecorder?.release() }
                                        mediaRecorder = null
                                        isRecordingMedia = false
                                        tempMediaFile?.let { saveMediaToGallery(context, it, "audio/mp4", "CSP_GroupAudio")?.let { u -> pendingMediaLabel = u.lastPathSegment ?: it.name } }
                                    }
                                },
                                onSend = { item ->
                                    chats = chats + item
                                    db?.child("captain_smart_pro/chats/${item.id}")?.setValue(item)
                                    chatInput = ""
                                    pendingMediaType = "TEXT"
                                    pendingMediaLabel = ""
                                }
                            )
                        } else {
                            Text("Group chat is locked to Admin (Only Me).", color = TextMuted, fontSize = 12.sp)
                        }
                    }

                    activeScreen == "DIRECT_CHAT" -> {
                        Text("Live Chat (12h Auto-Delete • Always Open)", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        val directMsgs = chats.filter { it.channel == "DIRECT" && it.expiresAt > System.currentTimeMillis() }
                        directMsgs.forEach { m ->
                            Card(colors = CardDefaults.cardColors(containerColor = if (m.fromAdmin) CardGoldTint else CardDark), border = BorderStroke(1.dp, GoldBorder)) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(if (m.fromAdmin) "Admin" else "${m.senderName} (${m.senderPhone})", color = GoldBright, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    if (m.text.isNotBlank()) Text(m.text, color = TextWhite, fontSize = 13.sp)
                                    if (m.translatedText.isNotBlank()) Text(m.translatedText, color = Color(0xFF4ADE80), fontSize = 12.sp)
                                    if (m.mediaLabel.isNotBlank()) Text("[${m.mediaType}] ${m.mediaLabel} • Download Ready", color = Color(0xFF4ADE80), fontSize = 11.sp)
                                    if (roleMode == "ADMIN" && m.text.isNotBlank()) {
                                        TextButton(onClick = {
                                            val tr = translateToTarget(m.text, config.language)
                                            chats = chats.map { if (it.id == m.id) it.copy(translatedText = tr) else it }
                                        }) { Text("Translate", color = GoldBright, fontSize = 11.sp) }
                                    }
                                }
                            }
                        }
                        ChatComposer(
                            context = context,
                            channel = "DIRECT",
                            ttlHours = 12,
                            senderName = if (roleMode == "ADMIN") "Admin" else currentRider.name,
                            senderPhone = currentRider.phone,
                            fromAdmin = roleMode == "ADMIN",
                            chatInput = chatInput,
                            onInput = { chatInput = it },
                            mediaType = pendingMediaType,
                            mediaLabel = pendingMediaLabel,
                            onPickMedia = { chatMediaLauncher.launch("*/*") },
                            isRecording = isRecordingMedia,
                            onToggleRecord = {
                                if (!isRecordingMedia) {
                                    runCatching {
                                        val f = File(context.cacheDir, "dir_${System.currentTimeMillis()}.m4a")
                                        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
                                        mr.setAudioSource(MediaRecorder.AudioSource.MIC)
                                        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                                        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                                        mr.setOutputFile(f.absolutePath)
                                        mr.prepare()
                                        mr.start()
                                        mediaRecorder = mr
                                        tempMediaFile = f
                                        isRecordingMedia = true
                                        pendingMediaType = "AUDIO"
                                        pendingMediaLabel = f.name
                                    }
                                } else {
                                    runCatching { mediaRecorder?.stop(); mediaRecorder?.release() }
                                    mediaRecorder = null
                                    isRecordingMedia = false
                                    tempMediaFile?.let { saveMediaToGallery(context, it, "audio/mp4", "CSP_ChatAudio")?.let { u -> pendingMediaLabel = u.lastPathSegment ?: it.name } }
                                }
                            },
                            onSend = { item ->
                                chats = chats + item
                                db?.child("captain_smart_pro/chats/${item.id}")?.setValue(item)
                                if (!item.fromAdmin) pushSystemNotification(context, "Live Chat • ${item.senderName}", item.text, 2002)
                                chatInput = ""
                                pendingMediaType = "TEXT"
                                pendingMediaLabel = ""
                            }
                        )
                    }

                    activeScreen == "HISTORY" -> {
                        val fmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
                        val cutoff = System.currentTimeMillis() - 12L * 3600_000L
                        val list = rides.filter { it.timestamp >= cutoff }
                        Text("12h Ride History (${list.size})", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        if (list.isEmpty()) {
                            Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldBorder)) {
                                Text("No original rides accepted in the last 12 hours.", color = TextMuted, modifier = Modifier.padding(16.dp))
                            }
                        } else {
                            list.forEach { r ->
                                Card(colors = CardDefaults.cardColors(containerColor = CardGoldTint), border = BorderStroke(1.5.dp, GoldBorder)) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("${r.platform} • ₹${r.fare} • ${fmt.format(Date(r.timestamp))}", color = GoldBright, fontWeight = FontWeight.Bold)
                                        Text("Pickup: ${r.pickupPlace} (${r.pickupKm} km) → Drop: ${r.dropPlace} (${r.dropKm} km)", color = TextWhite, fontSize = 12.sp)
                                        Text("Retries: ${r.retryAttempts} • ${if (r.parcelMode) "Parcel" else "Ride"}", color = Color(0xFF4ADE80), fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    activeScreen == "CALL" -> {
                        val roomId = currentRider.phone.ifBlank { deviceId }
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldBorder)) {
                            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(if (callState == "RINGING") "Ringing..." else "Live Audio Call", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Text(
                                    if (callState == "CONNECTED") String.format("%02d:%02d", callSeconds / 60, callSeconds % 60) else "Waiting for Accept",
                                    color = if (callState == "CONNECTED") Color(0xFF4ADE80) else GoldAccent,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (roleMode == "ADMIN" && callRecordingActive) {
                                    Text("Admin Recording ON", color = GoldBright, fontSize = 11.sp)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { speakerOn = !speakerOn; voiceManager.setSpeakerEnabled(speakerOn) }) {
                                        Text(if (speakerOn) "Speaker ON" else "Speaker OFF", color = TextWhite, fontSize = 11.sp)
                                    }
                                    if (roleMode == "ADMIN") {
                                        OutlinedButton(onClick = { callMuted = !callMuted; voiceManager.setMicMuted(callMuted) }) {
                                            Text(if (callMuted) "Unmute" else "Mute", color = TextWhite, fontSize = 11.sp)
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            stopRingtone()
                                            callState = "IDLE"
                                            db?.child("captain_smart_pro/calls/$roomId/state")?.setValue("ENDED")
                                            stopCallRecorderAndSave()
                                            CallForegroundService.stop(context)
                                            activeScreen = "HOME"
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = RedAlert, contentColor = Color.White)
                                    ) { Text("Disconnect", fontSize = 11.sp) }
                                }
                            }
                        }
                    }

                    activeScreen == "RIDER_LIST" -> {
                        val list = when (riderListFilter) {
                            "ONLINE" -> riders.filter { it.online }
                            "OFFLINE" -> riders.filter { !it.online }
                            else -> riders
                        }
                        Text("$riderListFilter Riders (${list.size})", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        list.forEach { r ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = CardDark),
                                border = BorderStroke(1.dp, GoldBorder),
                                modifier = Modifier.fillMaxWidth().clickable { selectedRiderForDialog = r }
                            ) {
                                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text("${r.name} • ${r.vehicle}", color = GoldBright, fontWeight = FontWeight.Bold)
                                        Text("${r.phone} • ${if (r.online) "Online" else "Offline"} • Today ₹${r.todayEarnings}", color = TextMuted, fontSize = 11.sp)
                                    }
                                    Icon(Icons.Default.MoreVert, null, tint = GoldBright)
                                }
                            }
                        }
                    }

                    roleMode == "RIDER" -> {
                        if (!hasActivePlan) {
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF2A1215)), border = BorderStroke(1.5.dp, Color(0xFFFF5252))) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Subscription Inactive — Auto-Accept Locked", color = Color(0xFFFF8A80), fontWeight = FontWeight.Bold)
                                    Button(onClick = { activeScreen = "DIRECT_CHAT" }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)) {
                                        Text("Message / Send Proof to Admin", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            StatBox("Today Rides", "${currentRider.todayRides}", "Accepted", Modifier.weight(1f)) { activeScreen = "HISTORY" }
                            StatBox("Today Earning", "₹${currentRider.todayEarnings}", "Today", Modifier.weight(1f)) { activeScreen = "HISTORY" }
                            StatBox("Total Earning", "₹${currentRider.totalAllTimeEarnings}", "${currentRider.totalAllTimeRides} Rides", Modifier.weight(1f)) { activeScreen = "HISTORY" }
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.5.dp, GoldBorder)) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text("⚡ Rapido", color = GoldBright, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                                    Text("Validity: $validityText • ${if (hasActivePlan) "Active" else "Expired"}", color = TextWhite, fontSize = 12.sp)
                                    Text(if (autoAcceptOn) "● 0.00ms Auto-Accept ON" else "❚❚ Standby", color = if (autoAcceptOn) Color(0xFF4ADE80) else GoldAccent, fontSize = 11.sp)
                                }
                                Button(
                                    onClick = {
                                        if (!hasActivePlan) {
                                            activeScreen = "DIRECT_CHAT"
                                        } else {
                                            autoAcceptOn = !autoAcceptOn
                                            prefs.edit().putBoolean("auto_accept_on", autoAcceptOn).apply()
                                            speak(if (autoAcceptOn) "Auto accept on" else "Auto accept off")
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black),
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text(if (autoAcceptOn) "⚡ AUTO\nON" else "⚡ AUTO\nOFF", fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) {
                                Text("Accessibility", color = TextWhite, fontSize = 11.sp)
                            }
                            OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) {
                                Text("Overlay", color = TextWhite, fontSize = 11.sp)
                            }
                            OutlinedButton(onClick = {
                                parcelModeOn = !parcelModeOn
                                prefs.edit().putBoolean("parcel_on", parcelModeOn).apply()
                                speak(if (parcelModeOn) "Parcel on" else "Parcel off")
                            }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) {
                                Text(if (parcelModeOn) "Parcel ON" else "Parcel OFF", color = GoldBright, fontSize = 11.sp)
                            }
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.5.dp, GoldBorder)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Ride Rules (Admin Synced)", color = GoldBright, fontWeight = FontWeight.Bold)
                                RuleRow("Pickup (Km)", pickupKmInput, { pickupKmInput = it }, pickupFilterOn) { pickupFilterOn = it }
                                RuleRow("Drop (Km)", dropKmInput, { dropKmInput = it }, dropFilterOn) { dropFilterOn = it }
                                RuleRow("Max Fare (₹)", minFareInput, { minFareInput = it }, fareFilterOn) { fareFilterOn = it }
                                ToggleRow("⚡ Only Rapido", onlyRapidoOn) { onlyRapidoOn = it }
                                ToggleRow("🔊 Play Sound / TTS", config.playSoundTts) { config = config.copy(playSoundTts = it) }
                                Button(
                                    onClick = {
                                        prefs.edit()
                                            .putBoolean("pickup_filter_on", pickupFilterOn)
                                            .putString("pickup_km", pickupKmInput)
                                            .putBoolean("drop_filter_on", dropFilterOn)
                                            .putString("drop_km", dropKmInput)
                                            .putBoolean("fare_filter_on", fareFilterOn)
                                            .putString("min_fare", minFareInput)
                                            .putBoolean("only_rapido", onlyRapidoOn)
                                            .apply()
                                        speak("Preferences saved")
                                        Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = GreenSave, contentColor = Color.White),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("SAVE RIDER PREFERENCES", fontWeight = FontWeight.Bold) }
                            }
                        }
                        SocialRow(config) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } }
                    }

                    else -> {
                        val onlineCount = riders.count { it.online }
                        val offlineCount = (riders.size - onlineCount).coerceAtLeast(0)
                        val totalEarning = riders.sumOf { it.totalAllTimeEarnings }
                        val totalRides = riders.sumOf { it.totalAllTimeRides }
                        val todayEarningSum = riders.sumOf { it.todayEarnings }
                        val todayRidesSum = riders.sumOf { it.todayRides }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            StatBox("Total", "${riders.size}", "Tap List", Modifier.weight(1f)) { riderListFilter = "ALL"; activeScreen = "RIDER_LIST" }
                            StatBox("Online", "$onlineCount", "Active", Modifier.weight(1f)) { riderListFilter = "ONLINE"; activeScreen = "RIDER_LIST" }
                            StatBox("Offline", "$offlineCount", "Away", Modifier.weight(1f)) { riderListFilter = "OFFLINE"; activeScreen = "RIDER_LIST" }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            StatBox("Today", "₹$todayEarningSum", "$todayRidesSum Rides", Modifier.weight(1f)) {}
                            StatBox("Total Earning", "₹$totalEarning", "$totalRides Rides", Modifier.weight(1f)) {}
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.5.dp, GoldBorder)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Admin Live Controls (Instant Sync)", color = GoldBright, fontWeight = FontWeight.Bold)
                                OutlinedTextField(value = broadcastInput, onValueChange = { broadcastInput = it }, placeholder = { Text("Notice to all riders...") }, modifier = Modifier.fillMaxWidth())
                                Button(
                                    onClick = {
                                        if (broadcastInput.isNotBlank()) {
                                            config = config.copy(pinnedNotice = broadcastInput.trim())
                                            db?.child("captain_smart_pro/config/pinnedNotice")?.setValue(broadcastInput.trim())
                                            broadcastInput = ""
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("PUBLISH NOTICE", fontWeight = FontWeight.Bold) }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(value = plan1MInput, onValueChange = { plan1MInput = it }, label = { Text("1M ₹") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = discount1MInput, onValueChange = { discount1MInput = it }, label = { Text("1M %") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = plan2MInput, onValueChange = { plan2MInput = it }, label = { Text("2M ₹") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(value = plan3MInput, onValueChange = { plan3MInput = it }, label = { Text("3M ₹") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = discount3MInput, onValueChange = { discount3MInput = it }, label = { Text("3M %") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = upiInput, onValueChange = { upiInput = it }, label = { Text("UPI") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(value = referBonusInput, onValueChange = { referBonusInput = it }, label = { Text("Refer Days") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = validityDeltaInput, onValueChange = { validityDeltaInput = it }, label = { Text("+/- Days") }, singleLine = true, modifier = Modifier.weight(1f))
                                    Button(
                                        onClick = {
                                            val updated = config.copy(
                                                upiId = upiInput.trim().ifBlank { config.upiId },
                                                price1M = plan1MInput.toIntOrNull() ?: config.price1M,
                                                discount1M = discount1MInput.toIntOrNull() ?: config.discount1M,
                                                price2M = plan2MInput.toIntOrNull() ?: config.price2M,
                                                discount2M = discount2MInput.toIntOrNull() ?: config.discount2M,
                                                price3M = plan3MInput.toIntOrNull() ?: config.price3M,
                                                discount3M = discount3MInput.toIntOrNull() ?: config.discount3M,
                                                referBonusDays = referBonusInput.toIntOrNull() ?: config.referBonusDays
                                            )
                                            config = updated
                                            db?.child("captain_smart_pro/config")?.setValue(updated)
                                            val deltaDays = validityDeltaInput.toIntOrNull() ?: 0
                                            val newExp = currentRider.planExpiresAt + deltaDays * 24L * 3600_000L
                                            currentRider = currentRider.copy(planExpiresAt = newExp)
                                            db?.child("captain_smart_pro/riders/${currentRider.phone.ifBlank { deviceId }}/planExpiresAt")?.setValue(newExp)
                                            Toast.makeText(context, "Admin rules applied", Toast.LENGTH_SHORT).show()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
                                    ) { Text("SAVE") }
                                }
                                OutlinedButton(
                                    onClick = {
                                        cleanupExpiredRidesAndChatsOnly()
                                        Toast.makeText(context, "Cleaned 12h rides & 12h/24h chats only", Toast.LENGTH_SHORT).show()
                                    },
                                    border = BorderStroke(1.dp, GoldBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Clean Expired Rides & Chats", color = GoldBright) }
                            }
                        }
                        SocialRow(config) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatComposer(
    context: Context,
    channel: String,
    ttlHours: Int,
    senderName: String,
    senderPhone: String,
    fromAdmin: Boolean,
    chatInput: String,
    onInput: (String) -> Unit,
    mediaType: String,
    mediaLabel: String,
    onPickMedia: () -> Unit,
    isRecording: Boolean,
    onToggleRecord: () -> Unit,
    onSend: (ChatItem) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onPickMedia, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) {
                Text("Photo / Video", color = GoldBright, fontSize = 11.sp)
            }
            OutlinedButton(onClick = onToggleRecord, border = BorderStroke(1.dp, if (isRecording) Color(0xFFFF5252) else GoldBorder), modifier = Modifier.weight(1f)) {
                Text(if (isRecording) "Stop Rec" else "Audio Rec", color = if (isRecording) Color(0xFFFF5252) else GoldBright, fontSize = 11.sp)
            }
        }
        if (mediaLabel.isNotBlank()) {
            Text("Ready ($mediaType): $mediaLabel", color = Color(0xFF4ADE80), fontSize = 11.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = chatInput, onValueChange = onInput, placeholder = { Text("Message...") }, modifier = Modifier.weight(1f))
            Button(
                onClick = {
                    if (chatInput.isNotBlank() || mediaLabel.isNotBlank()) {
                        val now = System.currentTimeMillis()
                        onSend(
                            ChatItem(
                                id = "c_$now",
                                channel = channel,
                                senderName = senderName,
                                senderPhone = senderPhone,
                                text = chatInput.trim(),
                                mediaType = if (mediaLabel.isNotBlank()) mediaType else "TEXT",
                                mediaLabel = mediaLabel,
                                fromAdmin = fromAdmin,
                                downloadable = true,
                                timestamp = now,
                                expiresAt = now + ttlHours * 3600_000L
                            )
                        )
                        Toast.makeText(context, "Sent (${ttlHours}h auto-delete)", Toast.LENGTH_SHORT).show()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
            ) { Text("Send", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun RuleRow(label: String, value: String, onValue: (String) -> Unit, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardGoldTint, RoundedCornerShape(10.dp))
            .border(1.dp, GoldBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextWhite, fontSize = 12.sp, modifier = Modifier.weight(1f))
        OutlinedTextField(value = value, onValueChange = onValue, singleLine = true, modifier = Modifier.width(78.dp).height(48.dp))
        Switch(checked = checked, onCheckedChange = onToggle, colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = GoldBright))
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardGoldTint, RoundedCornerShape(10.dp))
            .border(1.dp, GoldBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextWhite, fontSize = 12.sp)
        Switch(checked = checked, onCheckedChange = onToggle, colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = GoldBright))
    }
}

@Composable
private fun StatBox(title: String, value: String, sub: String, modifier: Modifier, onClick: () -> Unit = {}) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CardGoldTint),
        border = BorderStroke(1.dp, GoldBorder),
        modifier = modifier.clickable { onClick() }
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = TextWhite, fontSize = 10.sp)
            Text(value, color = GoldBright, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Text(sub, color = TextMuted, fontSize = 9.sp)
        }
    }
}

@Composable
private fun SocialRow(config: AppConfig, onOpen: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        listOf("FB" to config.facebookUrl, "WA" to config.whatsappUrl, "TG" to config.telegramUrl, "YT" to config.youtubeUrl).forEach { (k, u) ->
            OutlinedButton(onClick = { onOpen(u) }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) {
                Text(k, color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun rememberNetworkStatus(context: Context): String {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
    return when {
        caps == null -> "Offline"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
        else -> "Online"
    }
}
