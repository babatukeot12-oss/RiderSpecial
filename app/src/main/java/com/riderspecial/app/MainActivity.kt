package com.riderspecial.app

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BgDark = Color(0xFF0B0C0E)
private val CardDark = Color(0xFF15181E)
private val GoldBright = Color(0xFFFFD54F)
private val GoldAccent = Color(0xFFE5B84B)
private val GoldBronze = Color(0xFF9C7A2C)
private val TextLight = Color(0xFFF4F5F7)
private val TextMuted = Color(0xFF9AA0A6)

data class RiderAccount(
    val id: String = "",
    val name: String = "Babatu Keot",
    val phone: String = "",
    val vehicle: String = "Bike",
    val planExpiresAt: Long = 0L,
    val paymentStatus: String = "DEMO_ACTIVE",
    val paymentAppealText: String = "",
    val blocked: Boolean = false,
    val blockReason: String = "",
    val referBonusDays: Int = 5,
    val online: Boolean = false,
    val lastLat: Double = 27.4728,
    val lastLng: Double = 94.9120,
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
    val status: String = "AUTO_ACCEPTED",
    val timestamp: Long = System.currentTimeMillis()
)

data class ChatMsg(
    val id: String = "",
    val senderAlias: String = "Rider",
    val text: String = "",
    val mediaType: String = "TEXT",
    val fromAdmin: Boolean = false,
    val downloadable: Boolean = true,
    val gallerySavedUri: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val expiresAt: Long = System.currentTimeMillis() + 24L * 3600_000L
)

data class AppConfig(
    val upiId: String = "captain.smart@upi",
    val qrNote: String = "Captain Smart Pro Subscription",
    val price1M: Int = 49,
    val price2M: Int = 89,
    val price3M: Int = 129,
    val trialDays: Int = 1,
    val referBonusDays: Int = 5,
    val aboutText: String = "Captain Smart Pro • Dibrugarh Fleet Dispatcher",
    val pinnedNotice: String = "",
    val autoAcceptEnabled: Boolean = true,
    val parcelModeDefault: Boolean = false,
    val openRideMode: Boolean = false,
    val aiHelpEnabled: Boolean = true,
    val pickupFilterEnabled: Boolean = false,
    val pickupKm: Double = 1.0,
    val dropFilterEnabled: Boolean = false,
    val dropKm: Double = 4.0,
    val maxFareFilterEnabled: Boolean = true,
    val maxFare: Int = 50,
    val onlyRapido: Boolean = true,
    val playSoundTts: Boolean = true,
    val saveScreenshotGallery: Boolean = true,
    val adBannerVisible: Boolean = true,
    val adminRecordingSilent: Boolean = true,
    val recordingTtlHours: Int = 12,
    val chatTtlHours: Int = 24,
    val groupOnlyAdminCanSend: Boolean = false,
    val language: String = "English",
    val facebookUrl: String = "https://facebook.com",
    val whatsappUrl: String = "https://whatsapp.com",
    val telegramUrl: String = "https://t.me",
    val youtubeUrl: String = "https://youtube.com",
    val updateUrl: String = "https://t.me/captain_smart_pro"
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CaptainSmartProApp()
        }
    }
}

private fun saveRecordingToDeviceGallery(context: Context, tempFile: File): Uri? {
    if (!tempFile.exists()) return null
    val displayName = "CSP_Call_${System.currentTimeMillis()}.m4a"
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/CaptainSmartPro")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    tempFile.inputStream().use { it.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            }
            uri
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "CaptainSmartPro")
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, displayName)
            tempFile.copyTo(outFile, overwrite = true)
            Uri.fromFile(outFile)
        }
    }.getOrNull()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptainSmartProApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("csp_prefs", Context.MODE_PRIVATE) }
    val db = remember { runCatching { FirebaseDatabase.getInstance().reference }.getOrNull() }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val voiceManager = remember { WebRtcVoiceManager(context) }

    val deviceId = remember {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "UNKNOWN_DEVICE"
    }

    var roleMode by remember { mutableStateOf("RIDER") }
    var activeScreen by remember { mutableStateOf("HOME") }

    var config by remember { mutableStateOf(AppConfig()) }
    var riders by remember { mutableStateOf<List<RiderAccount>>(emptyList()) }
    var rides by remember { mutableStateOf<List<RideRecord>>(emptyList()) }
    var chats by remember { mutableStateOf<List<ChatMsg>>(emptyList()) }

    var currentRider by remember {
        mutableStateOf(
            RiderAccount(
                id = deviceId,
                name = prefs.getString("rider_name", "Babatu Keot") ?: "Babatu Keot",
                phone = prefs.getString("rider_phone", "9954012345") ?: "9954012345",
                vehicle = prefs.getString("rider_vehicle", "Bike") ?: "Bike",
                planExpiresAt = prefs.getLong("plan_expires_at", System.currentTimeMillis() + 26L * 24 * 3600_000L),
                referBonusDays = 5
            )
        )
    }

    var newDeviceVerified by remember { mutableStateOf(prefs.getBoolean("device_verified", false)) }
    var wifeAnswerInput by remember { mutableStateOf("") }
    var adminUnlocked by remember { mutableStateOf(false) }
    var adminPinInput by remember { mutableStateOf("") }
    var failedAttempts by remember { mutableStateOf(prefs.getInt("failed_pin_count", 0)) }
    var lockoutUntil by remember { mutableStateOf(prefs.getLong("lockout_until", 0L)) }

    var engineActive by remember { mutableStateOf(false) }
    var parcelOn by remember { mutableStateOf(false) }
    var retryCount by remember { mutableStateOf(0) }
    var todayEarnings by remember { mutableStateOf(0) }
    var pickupKmInput by remember { mutableStateOf("1.0") }
    var dropKmInput by remember { mutableStateOf("4.0") }
    var maxFareInput by remember { mutableStateOf("50") }
    var pickupPlaceInput by remember { mutableStateOf("Dibrugarh Town") }
    var dropPlaceInput by remember { mutableStateOf("AMCH") }
    var paymentAppealText by remember { mutableStateOf("") }

    var nameInput by remember { mutableStateOf(currentRider.name) }
    var phoneInput by remember { mutableStateOf(currentRider.phone) }
    var vehicleInput by remember { mutableStateOf(currentRider.vehicle) }
    var referrerPhoneInput by remember { mutableStateOf("") }

    var broadcastInput by remember { mutableStateOf("") }
    var adjustDaysInput by remember { mutableStateOf("5") }
    var referDaysInput by remember { mutableStateOf("5") }

    var callState by remember { mutableStateOf("IDLE") }
    var callCallerRole by remember { mutableStateOf("RIDER") }
    var callSeconds by remember { mutableStateOf(0) }
    var callMuted by remember { mutableStateOf(false) }
    var speakerOn by remember { mutableStateOf(true) }
    var isRecording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var tempRecFile by remember { mutableStateOf<File?>(null) }
    var lastGalleryUri by remember { mutableStateOf("") }

    var chatInput by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }

    val networkStatus = rememberNetworkStatus(context)

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {}

    fun startCallRecording() {
        runCatching {
            val file = File(context.cacheDir, "csp_rec_${System.currentTimeMillis()}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            tempRecFile = file
            isRecording = true
        }.onFailure {
            Toast.makeText(context, "Recording start failed", Toast.LENGTH_SHORT).show()
        }
    }

    fun stopRecordingAndMoveToGallery() {
        runCatching {
            recorder?.stop()
            recorder?.release()
        }
        recorder = null
        isRecording = false
        val file = tempRecFile
        tempRecFile = null
        if (file != null) {
            val uri = saveRecordingToDeviceGallery(context, file)
            if (uri != null) {
                lastGalleryUri = uri.toString()
                val ttlExpiresAt = System.currentTimeMillis() + config.recordingTtlHours * 3600_000L
                db?.child("captain_smart_pro/temp_recordings/$deviceId")?.setValue(
                    mapOf(
                        "riderPhone" to currentRider.phone,
                        "savedAt" to System.currentTimeMillis(),
                        "expiresAt" to ttlExpiresAt
                    )
                )
                Toast.makeText(context, "Saved to gallery (${config.recordingTtlHours}h temp TTL)", Toast.LENGTH_SHORT).show()
            }
            file.delete()
        }
    }

    fun cleanupExpiredData(chatTtlHours: Int, recTtlHours: Int) {
        val now = System.currentTimeMillis()
        val rideCutoff = now - 12L * 3600_000L
        val chatCutoff = now - chatTtlHours.coerceAtLeast(1) * 3600_000L

        db?.child("captain_smart_pro/rides_12h")?.limitToLast(200)?.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                snapshot.children.forEach { child ->
                    val ts = child.child("timestamp").getValue(Long::class.java) ?: 0L
                    if (ts > 0L && ts < rideCutoff) child.ref.removeValue()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        db?.child("captain_smart_pro/group_chat")?.limitToLast(200)?.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                snapshot.children.forEach { child ->
                    val ts = child.child("timestamp").getValue(Long::class.java) ?: 0L
                    val exp = child.child("expiresAt").getValue(Long::class.java) ?: 0L
                    if ((exp > 0L && now >= exp) || (ts > 0L && ts < chatCutoff)) child.ref.removeValue()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        db?.child("captain_smart_pro/temp_recordings")?.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val recCutoff = now - recTtlHours.coerceAtLeast(1) * 3600_000L
                snapshot.children.forEach { child ->
                    val exp = child.child("expiresAt").getValue(Long::class.java) ?: 0L
                    val savedAt = child.child("savedAt").getValue(Long::class.java) ?: 0L
                    if ((exp > 0L && now >= exp) || (savedAt > 0L && savedAt < recCutoff)) child.ref.removeValue()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    LaunchedEffect(Unit) {
        val needed = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) permLauncher.launch(needed.toTypedArray())

        if (db != null) {
            db.child("captain_smart_pro/config").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    snapshot.getValue(AppConfig::class.java)?.let {
                        config = it
                        referDaysInput = it.referBonusDays.toString()
                        cleanupExpiredData(it.chatTtlHours, it.recordingTtlHours)
                    }
                }
                override fun onCancelled(error: DatabaseError) {}
            })
            db.child("captain_smart_pro/riders").limitToLast(250).addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val list = snapshot.children.mapNotNull { it.getValue(RiderAccount::class.java) }
                    riders = list
                    list.firstOrNull { it.phone == currentRider.phone && it.phone.isNotBlank() }?.let {
                        currentRider = it
                        prefs.edit().putLong("plan_expires_at", it.planExpiresAt).apply()
                    }
                }
                override fun onCancelled(error: DatabaseError) {}
            })
            db.child("captain_smart_pro/rides_12h").limitToLast(150).addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val cutoff = System.currentTimeMillis() - 12L * 3600_000L
                    rides = snapshot.children.mapNotNull { it.getValue(RideRecord::class.java) }
                        .filter { it.timestamp >= cutoff }
                        .sortedByDescending { it.timestamp }
                }
                override fun onCancelled(error: DatabaseError) {}
            })
            db.child("captain_smart_pro/group_chat").limitToLast(150).addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val now = System.currentTimeMillis()
                    val cutoff = now - config.chatTtlHours.coerceAtLeast(1) * 3600_000L
                    chats = snapshot.children.mapNotNull { it.getValue(ChatMsg::class.java) }
                        .filter { (it.expiresAt > now) || (it.expiresAt == 0L && it.timestamp >= cutoff) }
                        .sortedBy { it.timestamp }
                }
                override fun onCancelled(error: DatabaseError) {}
            })
            val callRoomId = currentRider.phone.ifBlank { deviceId }
            db.child("captain_smart_pro/calls/$callRoomId").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val remoteState = snapshot.child("state").getValue(String::class.java) ?: "IDLE"
                    val callerRole = snapshot.child("callerRole").getValue(String::class.java) ?: "RIDER"
                    callCallerRole = callerRole
                    when (remoteState) {
                        "RINGING" -> {
                            callState = "RINGING"
                            if (callerRole != roleMode) {
                                voiceManager.startRinging()
                            }
                        }
                        "CONNECTED" -> {
                            voiceManager.stopRinging()
                            if (callState != "CONNECTED") {
                                callState = "CONNECTED"
                                CallForegroundService.start(context, "Captain Smart Pro Call", "Connected with ${currentRider.name}")
                                if (config.adminRecordingSilent && !isRecording) {
                                    startCallRecording()
                                }
                            }
                        }
                        "ENDED", "DECLINED", "IDLE" -> {
                            voiceManager.stopRinging()
                            if (callState != "IDLE") {
                                callState = "IDLE"
                                CallForegroundService.stop(context)
                                if (isRecording) stopRecordingAndMoveToGallery()
                            }
                        }
                    }
                }
                override fun onCancelled(error: DatabaseError) {}
            })
        }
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
            voiceManager.release()
        }
    }

    val openUrl: (String) -> Unit = { url ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show() }
    }

    val shareLocationWhatsApp: () -> Unit = {
        val text = "Live Location: https://maps.google.com/?q=${currentRider.lastLat},${currentRider.lastLng}"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            setPackage("com.whatsapp")
        }
        runCatching { context.startActivity(intent) }
            .onFailure { openUrl("https://api.whatsapp.com/send?text=${Uri.encode(text)}") }
    }

    val validityDaysLeft = ((currentRider.planExpiresAt - System.currentTimeMillis()) / (24L * 3600_000L))
        .coerceAtLeast(0L)

    var startupPasswordVerified by remember { mutableStateOf(prefs.getBoolean("startup_pass_verified", false)) }

    if (!newDeviceVerified && !startupPasswordVerified) {
        val now = System.currentTimeMillis()
        Scaffold(containerColor = BgDark) { pad ->
            Column(
                modifier = Modifier.fillMaxSize().padding(pad).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141822)),
                    border = BorderStroke(1.5.dp, Brush.linearGradient(listOf(GoldBright, GoldBronze))),
                    elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.Lock, null, tint = GoldBright, modifier = Modifier.size(48.dp))
                        Text("Captain Smart Pro", color = GoldBright, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Enter Password First", color = TextLight, fontSize = 14.sp)
                        if (lockoutUntil > now) {
                            Text("Locked for 1 hour due to 7 failed attempts.", color = Color(0xFFFF5252), fontSize = 12.sp)
                        } else {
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
                                    if (adminPinInput.trim().equals("dinakeot1990", ignoreCase = true)) {
                                        startupPasswordVerified = true
                                        adminUnlocked = true
                                        failedAttempts = 0
                                        prefs.edit()
                                            .putBoolean("startup_pass_verified", true)
                                            .putInt("failed_pin_count", 0)
                                            .apply()
                                        adminPinInput = ""
                                    } else {
                                        failedAttempts += 1
                                        prefs.edit().putInt("failed_pin_count", failedAttempts).apply()
                                        if (failedAttempts >= 7) {
                                            lockoutUntil = System.currentTimeMillis() + 3600_000L
                                            prefs.edit().putLong("lockout_until", lockoutUntil).apply()
                                            Toast.makeText(context, "Account locked for 1 hour", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "Wrong password ($failedAttempts/7)", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
                            ) { Text("Verify Password", fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
        return
    }

    if (!newDeviceVerified) {
        Scaffold(containerColor = BgDark) { pad ->
            Column(
                modifier = Modifier.fillMaxSize().padding(pad).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141822)),
                    border = BorderStroke(1.5.dp, Brush.linearGradient(listOf(GoldBright, GoldBronze))),
                    elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.VerifiedUser, null, tint = GoldBright, modifier = Modifier.size(48.dp))
                        Text("New Device Verification", color = GoldBright, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        Text("What is your wife name?", color = TextLight, fontSize = 15.sp)
                        OutlinedTextField(
                            value = wifeAnswerInput,
                            onValueChange = { wifeAnswerInput = it },
                            label = { Text("Enter answer") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                if (wifeAnswerInput.trim().equals("Bobita Gowala Keot", ignoreCase = true)) {
                                    newDeviceVerified = true
                                    prefs.edit().putBoolean("device_verified", true).apply()
                                } else {
                                    Toast.makeText(context, "Incorrect answer", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
                        ) { Text("Verify & Open", fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
        return
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            containerColor = CardDark,
            title = { Text("Select Language", color = GoldBright) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("English", "Hindi", "Assamese").forEach { lang ->
                        TextButton(onClick = {
                            config = config.copy(language = lang)
                            showLanguageDialog = false
                        }) { Text(lang, color = TextLight) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLanguageDialog = false }) { Text("Close", color = GoldBright) } }
        )
    }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CardDark),
                title = {
                    Column {
                        Text(
                            text = if (roleMode == "ADMIN") "Captain Smart Pro • Admin" else "Captain Smart Pro",
                            color = GoldBright,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${currentRider.name} • ${currentRider.phone} • $networkStatus",
                            color = TextMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (callState != "IDLE") {
                        Text(
                            text = String.format("%02d:%02d", callSeconds / 60, callSeconds % 60),
                            color = Color(0xFF4ADE80),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                    }
                    Button(
                        onClick = {
                            val roomId = currentRider.phone.ifBlank { deviceId }
                            when (callState) {
                                "IDLE" -> {
                                    callState = "RINGING"
                                    callCallerRole = roleMode
                                    voiceManager.startCallSession(roomId, roleMode, currentRider.phone)
                                    Toast.makeText(context, "Ringing...", Toast.LENGTH_SHORT).show()
                                }
                                "RINGING" -> {
                                    if (callCallerRole != roleMode) {
                                        callState = "CONNECTED"
                                        voiceManager.acceptCallSession(roomId)
                                        CallForegroundService.start(context, "Captain Smart Pro Call", "Connected with ${currentRider.name}")
                                        if (config.adminRecordingSilent && !isRecording) startCallRecording()
                                    } else {
                                        callState = "IDLE"
                                        voiceManager.endCallSession(roomId)
                                    }
                                }
                                else -> {
                                    callState = "IDLE"
                                    CallForegroundService.stop(context)
                                    voiceManager.endCallSession(roomId)
                                    if (isRecording) stopRecordingAndMoveToGallery()
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.Call, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            when {
                                callState == "RINGING" && callCallerRole != roleMode -> "ACCEPT"
                                callState == "RINGING" -> "RINGING..."
                                callState == "CONNECTED" -> "END CALL"
                                roleMode == "ADMIN" -> "CALL ON"
                                else -> "CALL ADMIN"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = GoldBright)
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, containerColor = CardDark) {
                            DropdownMenuItem(
                                text = { Text("Validity: $validityDaysLeft Days Left", color = GoldBright, fontWeight = FontWeight.Bold) },
                                onClick = { menuExpanded = false }
                            )
                            HorizontalDivider(color = GoldBronze)
                            if (roleMode == "RIDER") {
                                DropdownMenuItem(text = { Text("Account / Vehicle Setup", color = TextLight) }, onClick = { menuExpanded = false; activeScreen = "ONBOARDING" })
                                DropdownMenuItem(text = { Text("History (12h Rides)", color = TextLight) }, onClick = { menuExpanded = false; activeScreen = "HISTORY" })
                                DropdownMenuItem(text = { Text("Admin Call", color = TextLight) }, onClick = { menuExpanded = false; activeScreen = "VOICE" })
                                DropdownMenuItem(text = { Text("Group Chat (24h Auto-Clear)", color = TextLight) }, onClick = { menuExpanded = false; activeScreen = "GROUP" })
                                DropdownMenuItem(text = { Text("Accessibility Settings", color = TextLight) }, onClick = { menuExpanded = false; context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
                                DropdownMenuItem(text = { Text("Display Over Other Apps", color = TextLight) }, onClick = { menuExpanded = false; context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) })
                                DropdownMenuItem(text = { Text("Language", color = TextLight) }, onClick = { menuExpanded = false; showLanguageDialog = true })
                                DropdownMenuItem(text = { Text("Admin Panel", color = GoldBright) }, onClick = { menuExpanded = false; roleMode = "ADMIN"; activeScreen = "HOME" })
                            } else {
                                DropdownMenuItem(text = { Text("Group (24h Auto-Clear)", color = GoldBright) }, onClick = { menuExpanded = false; activeScreen = "GROUP" })
                                DropdownMenuItem(text = { Text("Live Map", color = TextLight) }, onClick = { menuExpanded = false; activeScreen = "MAP" })
                                DropdownMenuItem(text = { Text("Voice Controls", color = TextLight) }, onClick = { menuExpanded = false; activeScreen = "VOICE" })
                                DropdownMenuItem(text = { Text("Language", color = TextLight) }, onClick = { menuExpanded = false; showLanguageDialog = true })
                                DropdownMenuItem(text = { Text("Rider Panel", color = GoldBright) }, onClick = { menuExpanded = false; roleMode = "RIDER"; activeScreen = "HOME" })
                            }
                        }
                    }
                }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier.fillMaxSize().padding(pad).padding(10.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (config.pinnedNotice.isNotBlank()) {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF221D11)), border = BorderStroke(1.dp, GoldBronze)) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(config.pinnedNotice, color = GoldBright, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        if (roleMode == "ADMIN") {
                            IconButton(onClick = {
                                config = config.copy(pinnedNotice = "")
                                db?.child("captain_smart_pro/config/pinnedNotice")?.setValue("")
                            }) { Icon(Icons.Default.Close, null, tint = GoldBright) }
                        }
                    }
                }
            }

            if (activeScreen != "HOME") {
                OutlinedButton(onClick = { activeScreen = "HOME" }) {
                    Icon(Icons.Default.ArrowBack, null, tint = GoldBright)
                    Spacer(Modifier.width(6.dp))
                    Text("Back", color = GoldBright)
                }
            }

            when {
                roleMode == "ADMIN" && !adminUnlocked -> {
                    val now = System.currentTimeMillis()
                    if (lockoutUntil > now) {
                        Text("Locked for 1 hour due to 7 failed attempts.", color = Color(0xFFFF5252))
                    } else {
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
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
                                        if (adminPinInput.trim().equals("dinakeot1990", ignoreCase = true)) {
                                            adminUnlocked = true
                                            failedAttempts = 0
                                            prefs.edit().putInt("failed_pin_count", 0).apply()
                                            adminPinInput = ""
                                        } else {
                                            failedAttempts += 1
                                            prefs.edit().putInt("failed_pin_count", failedAttempts).apply()
                                            if (failedAttempts >= 7) {
                                                lockoutUntil = System.currentTimeMillis() + 3600_000L
                                                prefs.edit().putLong("lockout_until", lockoutUntil).apply()
                                                Toast.makeText(context, "Account locked for 1 hour", Toast.LENGTH_SHORT).show()
                                            } else {
                                                Toast.makeText(context, "Invalid password ($failedAttempts/7)", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
                                ) { Text("Unlock Admin") }
                            }
                        }
                    }
                }

                activeScreen == "ONBOARDING" -> {
                    Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Rider Account & Vehicle", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            OutlinedTextField(value = nameInput, onValueChange = { nameInput = it }, label = { Text("Full Name") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = phoneInput, onValueChange = { phoneInput = it }, label = { Text("Mobile Number") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = referrerPhoneInput, onValueChange = { referrerPhoneInput = it }, label = { Text("Referrer Mobile (Optional)") }, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Bike", "Scooty", "EV Bike", "Auto").forEach { v ->
                                    FilterChip(selected = vehicleInput == v, onClick = { vehicleInput = v }, label = { Text(v, fontSize = 11.sp) })
                                }
                            }
                            Button(onClick = {
                                val bonusMs = if (referrerPhoneInput.isNotBlank()) config.referBonusDays * 24L * 3600_000L else 0L
                                val updated = currentRider.copy(
                                    name = nameInput.trim().ifBlank { "Rider" },
                                    phone = phoneInput.trim(),
                                    vehicle = vehicleInput,
                                    planExpiresAt = currentRider.planExpiresAt + bonusMs,
                                    referBonusDays = config.referBonusDays
                                )
                                currentRider = updated
                                prefs.edit()
                                    .putString("rider_name", updated.name)
                                    .putString("rider_phone", updated.phone)
                                    .putString("rider_vehicle", updated.vehicle)
                                    .putLong("plan_expires_at", updated.planExpiresAt)
                                    .apply()
                                db?.child("captain_smart_pro/riders/${updated.phone.ifBlank { deviceId }}")?.setValue(updated)
                                activeScreen = "HOME"
                                Toast.makeText(context, "Profile saved", Toast.LENGTH_SHORT).show()
                            }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)) {
                                Text("Save & Continue")
                            }
                        }
                    }
                }

                activeScreen == "HISTORY" -> {
                    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
                    val now = System.currentTimeMillis()
                    val activeRides = rides.filter { it.timestamp >= now - 12L * 3600_000L }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1E26)),
                        border = BorderStroke(1.dp, GoldBright),
                        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("3D Ride History (12h Auto-Delete)", color = GoldBright, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                            Text("Total Accepted (last 12h): ${activeRides.size} • Earning: ₹${activeRides.sumOf { it.fare }}", color = TextLight, fontSize = 12.sp)
                        }
                    }
                    if (activeRides.isEmpty()) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CardDark),
                            border = BorderStroke(1.dp, GoldBronze)
                        ) {
                            Text(
                                "No accepted rides in the last 12 hours.",
                                color = TextMuted,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                    activeRides.forEach { r ->
                        val hoursAgo = ((now - r.timestamp) / 3600_000L).coerceAtLeast(0L)
                        val leftHours = (12L - hoursAgo).coerceAtLeast(0L)
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF12161E)),
                            border = BorderStroke(1.dp, Brush.linearGradient(listOf(GoldBright, GoldBronze))),
                            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("${r.platform}${if (r.parcelMode) " • PARCEL" else ""}", color = GoldBright, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                    Text("₹${r.fare}", color = Color(0xFF4ADE80), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                }
                                HorizontalDivider(color = GoldBronze.copy(alpha = 0.5f))
                                Text("Accepted At: ${fmt.format(Date(r.timestamp))}", color = TextMuted, fontSize = 11.sp)
                                Text("Pickup: ${r.pickupPlace}", color = TextLight, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Drop: ${r.dropPlace}", color = TextLight, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Pickup KM: ${r.pickupKm} km", color = GoldAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text("Drop KM: ${r.dropKm} km", color = GoldAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Text("Status: ${r.status} • Auto-deletes in ~${leftHours}h", color = TextMuted, fontSize = 10.sp)
                            }
                        }
                    }
                }

                activeScreen == "MAP" -> {
                    Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Live Rider Map", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text("Lat: ${currentRider.lastLat}, Lng: ${currentRider.lastLng}", color = TextLight)
                            Button(onClick = {
                                openUrl("https://www.google.com/maps/@${currentRider.lastLat},${currentRider.lastLng},18z/data=!3m1!1e3")
                            }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)) {
                                Text("Open Google Maps")
                            }
                        }
                    }
                }

                activeScreen == "VOICE" -> {
                    val roomId = currentRider.phone.ifBlank { deviceId }
                    val timerText = String.format("%02d:%02d", callSeconds / 60, callSeconds % 60)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF141822)),
                        border = BorderStroke(1.5.dp, Brush.linearGradient(listOf(GoldBright, GoldBronze))),
                        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text("3D Live Audio Call", color = GoldBright, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                                    Text(
                                        text = when (callState) {
                                            "RINGING" -> "Ringing ($callCallerRole)..."
                                            "CONNECTED" -> "Connected • Timer $timerText"
                                            else -> "Ready • Foreground Call Active"
                                        },
                                        color = if (callState == "CONNECTED") Color(0xFF4ADE80) else TextLight,
                                        fontSize = 12.sp
                                    )
                                }
                                Box(
                                    modifier = Modifier.size(54.dp).clip(CircleShape)
                                        .background(Brush.radialGradient(listOf(GoldBright, GoldBronze))),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Call, contentDescription = null, tint = Color.Black, modifier = Modifier.size(28.dp))
                                }
                            }

                            if (lastGalleryUri.isNotBlank()) {
                                Text("Saved to Gallery: $lastGalleryUri", color = Color(0xFF4ADE80), fontSize = 11.sp)
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        when (callState) {
                                            "IDLE" -> {
                                                callState = "RINGING"
                                                callCallerRole = roleMode
                                                voiceManager.startCallSession(roomId, roleMode, currentRider.phone)
                                                CallForegroundService.start(context, "Captain Smart Pro Call", "Ringing...")
                                                Toast.makeText(context, "Ringing...", Toast.LENGTH_SHORT).show()
                                            }
                                            "RINGING" -> {
                                                if (callCallerRole != roleMode) {
                                                    callState = "CONNECTED"
                                                    voiceManager.stopRinging()
                                                    voiceManager.acceptCallSession(roomId)
                                                    CallForegroundService.start(context, "Captain Smart Pro Call", "Connected with ${currentRider.name}")
                                                    if (roleMode == "ADMIN" && config.adminRecordingSilent && !isRecording) {
                                                        startCallRecording()
                                                    }
                                                }
                                            }
                                            else -> {
                                                callState = "IDLE"
                                                voiceManager.stopRinging()
                                                CallForegroundService.stop(context)
                                                voiceManager.endCallSession(roomId)
                                                if (isRecording) stopRecordingAndMoveToGallery()
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
                                ) {
                                    Text(
                                        when {
                                            callState == "IDLE" -> "Ring Call"
                                            callState == "RINGING" && callCallerRole != roleMode -> "Receive"
                                            callState == "RINGING" -> "Ringing..."
                                            else -> "Disconnect"
                                        },
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                if (callState != "IDLE") {
                                    Button(
                                        onClick = {
                                            callState = "IDLE"
                                            voiceManager.stopRinging()
                                            CallForegroundService.stop(context)
                                            voiceManager.endCallSession(roomId)
                                            db?.child("captain_smart_pro/calls/$roomId/state")?.setValue("ENDED")
                                            if (isRecording) stopRecordingAndMoveToGallery()
                                        },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F), contentColor = Color.White)
                                    ) {
                                        Text("Disconnect", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        speakerOn = !speakerOn
                                        voiceManager.setSpeakerEnabled(speakerOn)
                                        audioManager?.isSpeakerphoneOn = speakerOn
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (speakerOn) "Loudspeaker ON" else "Loudspeaker OFF", color = GoldBright, fontSize = 11.sp)
                                }

                                if (roleMode == "ADMIN") {
                                    OutlinedButton(
                                        onClick = {
                                            callMuted = !callMuted
                                            voiceManager.setMicMuted(callMuted)
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (callMuted) "Unmute" else "Mute", color = TextLight, fontSize = 11.sp)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            if (!isRecording) startCallRecording() else stopRecordingAndMoveToGallery()
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (isRecording) "Stop Rec" else "Record", color = if (isRecording) Color(0xFFFF5252) else GoldBright, fontSize = 11.sp)
                                    }
                                }
                            }

                            Text(
                                "Foreground service enabled: call stays active while using Facebook, WhatsApp, or other apps.",
                                color = TextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                activeScreen == "GROUP" -> {
                    if (roleMode == "ADMIN") {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Only Me (Lock Group Chat)", color = TextLight)
                            Switch(checked = config.groupOnlyAdminCanSend, onCheckedChange = {
                                config = config.copy(groupOnlyAdminCanSend = it)
                                db?.child("captain_smart_pro/config/groupOnlyAdminCanSend")?.setValue(it)
                            })
                        }
                        OutlinedButton(onClick = {
                            cleanupExpiredData(config.chatTtlHours, config.recordingTtlHours)
                            Toast.makeText(context, "Expired 12h rides & 24h chats cleaned", Toast.LENGTH_SHORT).show()
                        }) { Text("Clean Expired Now (12h/24h)", color = GoldBright) }
                    }
                    chats.forEach { m ->
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
                            Column(Modifier.padding(10.dp)) {
                                Text(m.senderAlias, color = GoldBright, fontSize = 11.sp)
                                Text(m.text, color = TextLight, fontSize = 14.sp)
                                if (m.fromAdmin && !m.downloadable) {
                                    Text("Download Locked", color = TextMuted, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                    val canSend = roleMode == "ADMIN" || !config.groupOnlyAdminCanSend
                    if (canSend) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = chatInput, onValueChange = { chatInput = it }, modifier = Modifier.weight(1f), placeholder = { Text("Message...") })
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = {
                                if (chatInput.isNotBlank()) {
                                    val now = System.currentTimeMillis()
                                    val ttlMs = config.chatTtlHours.coerceAtLeast(1) * 3600_000L
                                    val msg = ChatMsg(
                                        id = "msg_$now",
                                        senderAlias = if (roleMode == "ADMIN") "Admin" else "Rider#${deviceId.takeLast(4)}",
                                        text = chatInput.trim(),
                                        fromAdmin = roleMode == "ADMIN",
                                        downloadable = true,
                                        timestamp = now,
                                        expiresAt = now + ttlMs
                                    )
                                    chats = chats + msg
                                    db?.child("captain_smart_pro/group_chat/${msg.id}")?.setValue(msg)
                                    chatInput = ""
                                }
                            }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)) { Text("Send") }
                        }
                    } else {
                        Text("Only Admin can send messages right now.", color = TextMuted, fontSize = 12.sp)
                    }
                }

                roleMode == "RIDER" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { engineActive = true }, modifier = Modifier.weight(1f)) { Text("Activate Engine", fontSize = 11.sp) }
                        OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, modifier = Modifier.weight(1f)) { Text("Accessibility", color = GoldBright, fontSize = 11.sp) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) }, modifier = Modifier.weight(1f)) { Text("Overlay", color = GoldBright, fontSize = 11.sp) }
                        OutlinedButton(onClick = shareLocationWhatsApp, modifier = Modifier.weight(1f)) { Text("Share Location", color = GoldBright, fontSize = 11.sp) }
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldAccent)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Rapido • Active  |  Validity: $validityDaysLeft Days Left", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Ola • Upcoming   |   Uber • Upcoming", color = TextMuted, fontSize = 12.sp)
                            Text("Today: ₹$todayEarnings • All-Time: ₹${currentRider.totalAllTimeEarnings} (${currentRider.totalAllTimeRides} rides)", color = TextLight, fontSize = 11.sp)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Parcel Mode", color = TextLight)
                                Switch(checked = parcelOn, onCheckedChange = { parcelOn = it })
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Pickup Filter (${pickupKmInput} km)", color = TextLight, fontSize = 12.sp)
                                Switch(checked = config.pickupFilterEnabled, onCheckedChange = {
                                    config = config.copy(pickupFilterEnabled = it)
                                })
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Drop Filter (${dropKmInput} km)", color = TextLight, fontSize = 12.sp)
                                Switch(checked = config.dropFilterEnabled, onCheckedChange = {
                                    config = config.copy(dropFilterEnabled = it)
                                })
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Max Fare Filter (₹${maxFareInput})", color = TextLight, fontSize = 12.sp)
                                Switch(checked = config.maxFareFilterEnabled, onCheckedChange = {
                                    config = config.copy(maxFareFilterEnabled = it)
                                })
                            }
                            Box(
                                modifier = Modifier.size(120.dp).align(Alignment.CenterHorizontally).clip(CircleShape)
                                    .background(Brush.radialGradient(listOf(GoldBright, GoldAccent)))
                                    .clickable {
                                        retryCount += 1
                                        val fareVal = maxFareInput.toIntOrNull() ?: 50
                                        val rec = RideRecord(
                                            id = "ride_${System.currentTimeMillis()}",
                                            pickupPlace = pickupPlaceInput,
                                            dropPlace = dropPlaceInput,
                                            pickupKm = pickupKmInput.toDoubleOrNull() ?: 1.0,
                                            dropKm = dropKmInput.toDoubleOrNull() ?: 4.0,
                                            fare = fareVal,
                                            parcelMode = parcelOn
                                        )
                                        rides = listOf(rec) + rides
                                        todayEarnings += fareVal
                                        currentRider = currentRider.copy(
                                            totalAllTimeRides = currentRider.totalAllTimeRides + 1,
                                            totalAllTimeEarnings = currentRider.totalAllTimeEarnings + fareVal
                                        )
                                        db?.child("captain_smart_pro/rides_12h/${rec.id}")?.setValue(rec)
                                        db?.child("captain_smart_pro/riders/${currentRider.phone.ifBlank { deviceId }}")?.setValue(currentRider)
                                        Toast.makeText(context, "0.00s Auto-Accept (Attempt $retryCount)", Toast.LENGTH_SHORT).show()
                                    },
                                contentAlignment = Alignment.Center
                            ) { Text("0.00s\nACCEPT", color = Color.Black, fontWeight = FontWeight.ExtraBold) }
                        }
                    }
                    OutlinedTextField(
                        value = paymentAppealText,
                        onValueChange = { if (it.length <= 200) paymentAppealText = it },
                        label = { Text("Payment / Unblock note (<=200 chars)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { openUrl(config.facebookUrl) }, modifier = Modifier.weight(1f)) { Text("FB") }
                        Button(onClick = { openUrl(config.whatsappUrl) }, modifier = Modifier.weight(1f)) { Text("WA") }
                        Button(onClick = { openUrl(config.telegramUrl) }, modifier = Modifier.weight(1f)) { Text("TG") }
                        Button(onClick = { openUrl(config.youtubeUrl) }, modifier = Modifier.weight(1f)) { Text("YT") }
                    }
                }

                else -> {
                    Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Riders: ${riders.size} • All-Time Fleet: ₹${riders.sumOf { it.totalAllTimeEarnings }}", color = GoldBright, fontWeight = FontWeight.Bold)
                            Text("Send Message to All Riders", color = GoldBright, fontWeight = FontWeight.Bold)
                            OutlinedTextField(value = broadcastInput, onValueChange = { broadcastInput = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Notice text...") })
                            Button(onClick = {
                                if (broadcastInput.isNotBlank()) {
                                    config = config.copy(pinnedNotice = broadcastInput.trim())
                                    db?.child("captain_smart_pro/config/pinnedNotice")?.setValue(broadcastInput.trim())
                                    broadcastInput = ""
                                }
                            }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)) { Text("Publish Notice") }
                            OutlinedButton(onClick = {
                                cleanupExpiredData(config.chatTtlHours, config.recordingTtlHours)
                                Toast.makeText(context, "Expired 12h rides & 24h chats cleaned", Toast.LENGTH_SHORT).show()
                            }) { Text("Clean Expired Data (12h/24h)", color = GoldBright) }
                            HorizontalDivider(color = GoldBronze)
                            Text("Refer & Earn Bonus Days", color = GoldBright, fontWeight = FontWeight.Bold)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = referDaysInput, onValueChange = { referDaysInput = it }, modifier = Modifier.weight(1f), singleLine = true)
                                Button(onClick = {
                                    val days = referDaysInput.toIntOrNull() ?: 5
                                    config = config.copy(referBonusDays = days)
                                    db?.child("captain_smart_pro/config/referBonusDays")?.setValue(days)
                                }) { Text("Save") }
                            }
                            HorizontalDivider(color = GoldBronze)
                            Text("Adjust Rider Validity (+/- Days)", color = GoldBright, fontWeight = FontWeight.Bold)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = adjustDaysInput, onValueChange = { adjustDaysInput = it }, modifier = Modifier.weight(1f), singleLine = true)
                                Button(onClick = {
                                    val delta = adjustDaysInput.toIntOrNull() ?: 0
                                    val newExp = currentRider.planExpiresAt + delta * 24L * 3600_000L
                                    currentRider = currentRider.copy(planExpiresAt = newExp)
                                    db?.child("captain_smart_pro/riders/${currentRider.phone.ifBlank { deviceId }}/planExpiresAt")?.setValue(newExp)
                                }) { Text("Apply") }
                            }
                            OutlinedButton(onClick = {
                                db?.child("captain_smart_pro/riders/${currentRider.phone.ifBlank { deviceId }}")?.removeValue()
                                prefs.edit().clear().apply()
                                Toast.makeText(context, "Rider deleted; fresh account ready", Toast.LENGTH_SHORT).show()
                            }) { Text("Delete Rider (Fresh Reset)", color = Color(0xFFFF5252)) }
                        }
                    }
                }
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
