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
    val paymentProofUri: String = "",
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
    val aiHelpEnabled: Boolean = false,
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
    val riderSetupDone = remember { prefs.getBoolean("rider_setup_done", false) }
    var activeScreen by remember { mutableStateOf(if (riderSetupDone) "HOME" else "ONBOARDING") }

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
    var groupCallInvited by remember { mutableStateOf(false) }
    var groupCallJoined by remember { mutableStateOf(false) }
    var groupCallActive by remember { mutableStateOf(false) }
    var groupCallSeconds by remember { mutableStateOf(0) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }

    var paymentProofLabel by remember { mutableStateOf("") }
    var profilePhotoUri by remember { mutableStateOf(prefs.getString("rider_photo_uri", "") ?: "") }
    val galleryPhotoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            profilePhotoUri = uri.toString()
            prefs.edit().putString("rider_photo_uri", profilePhotoUri).apply()
            Toast.makeText(context, "Profile photo selected", Toast.LENGTH_SHORT).show()
        }
    }
    val paymentProofLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            paymentProofLabel = uri.lastPathSegment ?: uri.toString()
            currentRider = currentRider.copy(paymentProofUri = uri.toString(), paymentStatus = "PENDING_REVIEW")
            Toast.makeText(context, "Payment screenshot attached", Toast.LENGTH_SHORT).show()
        }
    }
    val networkStatus = rememberNetworkStatus(context)

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {}
    var pendingMediaType by remember { mutableStateOf("TEXT") }
    var selectedMediaLabel by remember { mutableStateOf("") }
    var isGroupRecording by remember { mutableStateOf(false) }
    var groupRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var groupRecFile by remember { mutableStateOf<File?>(null) }

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedMediaLabel = uri.lastPathSegment ?: uri.toString()
            Toast.makeText(context, "$pendingMediaType attached: $selectedMediaLabel", Toast.LENGTH_SHORT).show()
        }
    }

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

    LaunchedEffect(groupCallActive) {
        groupCallSeconds = 0
        while (groupCallActive) {
            kotlinx.coroutines.delay(1000L)
            groupCallSeconds += 1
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

    val darkGoldColors = darkColorScheme(
        primary = GoldBright,
        onPrimary = Color.Black,
        secondary = GoldAccent,
        onSecondary = Color.Black,
        background = BgDark,
        onBackground = TextLight,
        surface = CardDark,
        onSurface = TextLight
    )

    MaterialTheme(colorScheme = darkGoldColors) {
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
                                    leadingIcon = { Icon(Icons.Default.Verified, null, tint = GoldBright) },
                                    text = { Text("Validity: $validityDaysLeft Days Left", color = GoldBright, fontWeight = FontWeight.Bold) },
                                    onClick = { menuExpanded = false }
                                )
                                HorizontalDivider(color = GoldBronze)
                                if (roleMode == "RIDER") {
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Person, null, tint = GoldAccent) }, text = { Text("Account & Vehicle", color = TextLight) }, onClick = { menuExpanded = false; activeScreen = "ONBOARDING" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.History, null, tint = GoldAccent) }, text = { Text("12h History", color = TextLight) }, onClick = { menuExpanded = false; activeScreen = "HISTORY" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Call, null, tint = GoldAccent) }, text = { Text("Admin Call", color = TextLight) }, onClick = { menuExpanded = false; activeScreen = "VOICE" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Groups, null, tint = GoldAccent) }, text = { Text("Group Chat", color = TextLight) }, onClick = { menuExpanded = false; activeScreen = "GROUP" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Accessibility, null, tint = GoldAccent) }, text = { Text("Accessibility", color = TextLight) }, onClick = { menuExpanded = false; context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Layers, null, tint = GoldAccent) }, text = { Text("Overlay", color = TextLight) }, onClick = { menuExpanded = false; context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Language, null, tint = GoldAccent) }, text = { Text("Language", color = TextLight) }, onClick = { menuExpanded = false; showLanguageDialog = true })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.AdminPanelSettings, null, tint = GoldBright) }, text = { Text("Admin Panel", color = GoldBright) }, onClick = { menuExpanded = false; roleMode = "ADMIN"; activeScreen = "HOME" })
                                } else {
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Groups, null, tint = GoldBright) }, text = { Text("Group Chat", color = GoldBright) }, onClick = { menuExpanded = false; activeScreen = "GROUP" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Map, null, tint = GoldAccent) }, text = { Text("Live Map", color = TextLight) }, onClick = { menuExpanded = false; activeScreen = "MAP" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Call, null, tint = GoldAccent) }, text = { Text("Voice Controls", color = TextLight) }, onClick = { menuExpanded = false; activeScreen = "VOICE" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Language, null, tint = GoldAccent) }, text = { Text("Language", color = TextLight) }, onClick = { menuExpanded = false; showLanguageDialog = true })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.TwoWheeler, null, tint = GoldBright) }, text = { Text("Rider Panel", color = GoldBright) }, onClick = { menuExpanded = false; roleMode = "RIDER"; activeScreen = "HOME" })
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
                        val adminDeviceKey = "admin_device_verified_$deviceId"
                        val isAdminDeviceKnown = prefs.getBoolean(adminDeviceKey, false)
                        var adminPasswordPassed by remember { mutableStateOf(false) }
                        var adminWifeAnswer by remember { mutableStateOf("") }

                        if (lockoutUntil > now) {
                            Text("Locked for 1 hour due to 7 failed attempts.", color = Color(0xFFFF5252))
                        } else if (!adminPasswordPassed) {
                            Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldBronze)) {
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
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                if (adminPinInput.trim() == "dinakeot1990") {
                                                    failedAttempts = 0
                                                    prefs.edit().putInt("failed_pin_count", 0).apply()
                                                    adminPinInput = ""
                                                    if (isAdminDeviceKnown) {
                                                        adminUnlocked = true
                                                    } else {
                                                        adminPasswordPassed = true
                                                    }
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
                                        ) { Text("Continue") }
                                        OutlinedButton(onClick = { roleMode = "RIDER"; activeScreen = "HOME" }) {
                                            Text("Back", color = GoldBright)
                                        }
                                    }
                                }
                            }
                        } else {
                            Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldBronze)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("New Device Verification", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                    Text("What is your wife name?", color = TextLight, fontSize = 14.sp)
                                    OutlinedTextField(
                                        value = adminWifeAnswer,
                                        onValueChange = { adminWifeAnswer = it },
                                        label = { Text("Enter answer") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                if (adminWifeAnswer.trim().equals("Bobita Gowala Keot", ignoreCase = true)) {
                                                    prefs.edit().putBoolean(adminDeviceKey, true).apply()
                                                    adminWifeAnswer = ""
                                                    adminPasswordPassed = false
                                                    adminUnlocked = true
                                                } else {
                                                    Toast.makeText(context, "Incorrect answer", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
                                        ) { Text("Verify & Open Admin") }
                                        OutlinedButton(onClick = { adminPasswordPassed = false; adminWifeAnswer = "" }) {
                                            Text("Back", color = GoldBright)
                                        }
                                    }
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
                                    listOf("Bike", "Scooty", "EV Scooty", "Auto", "E-Rickshaw", "Cab").forEach { v ->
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
                                        .putBoolean("rider_setup_done", true)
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
                        val fmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
                        Text("12h Ride History (${rides.size})", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        rides.forEach { r ->
                            Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
                                Column(Modifier.padding(12.dp)) {
                                    Text("${r.platform} • ₹${r.fare} • ${fmt.format(Date(r.timestamp))}", color = GoldBright, fontWeight = FontWeight.Bold)
                                    Text("${r.pickupPlace} → ${r.dropPlace}", color = TextLight, fontSize = 13.sp)
                                    Text("Pickup ${r.pickupKm} km • Drop ${r.dropKm} km", color = TextMuted, fontSize = 12.sp)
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
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Audio Call • $callState", color = GoldBright, fontWeight = FontWeight.Bold)
                                if (lastGalleryUri.isNotBlank()) {
                                    Text("Saved to Gallery: $lastGalleryUri", color = Color(0xFF4ADE80), fontSize = 11.sp)
                                }
                                if (callState == "RINGING" && callCallerRole != roleMode) {
                                    Text("Incoming call from $callCallerRole", color = GoldBright, fontSize = 13.sp)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        when (callState) {
                                            "IDLE" -> {
                                                callState = "RINGING"
                                                callCallerRole = roleMode
                                                voiceManager.startCallSession(roomId, roleMode, currentRider.phone)
                                            }
                                            "RINGING" -> {
                                                if (callCallerRole != roleMode) {
                                                    callState = "CONNECTED"
                                                    voiceManager.acceptCallSession(roomId)
                                                    CallForegroundService.start(context, "Captain Smart Pro Call", "Connected with ${currentRider.name}")
                                                    if (config.adminRecordingSilent && !isRecording) startCallRecording()
                                                }
                                            }
                                            else -> {
                                                callState = "IDLE"
                                                CallForegroundService.stop(context)
                                                voiceManager.endCallSession(roomId)
                                                if (isRecording) stopRecordingAndMoveToGallery()
                                            }
                                        }
                                    }) {
                                        Text(
                                            when {
                                                callState == "IDLE" -> "Ring"
                                                callState == "RINGING" && callCallerRole != roleMode -> "Accept"
                                                callState == "RINGING" -> "Ringing..."
                                                else -> "End"
                                            }
                                        )
                                    }
                                    if (callState == "RINGING" && callCallerRole != roleMode) {
                                        OutlinedButton(onClick = {
                                            callState = "IDLE"
                                            voiceManager.stopRinging()
                                            db?.child("captain_smart_pro/calls/$roomId/state")?.setValue("DECLINED")
                                        }) { Text("Decline", color = Color(0xFFFF5252)) }
                                    }
                                    OutlinedButton(onClick = { speakerOn = !speakerOn; voiceManager.setSpeakerEnabled(speakerOn) }) {
                                        Text(if (speakerOn) "Speaker ON" else "Speaker OFF", color = TextLight)
                                    }
                                    if (roleMode == "ADMIN") {
                                        OutlinedButton(onClick = { callMuted = !callMuted; voiceManager.setMicMuted(callMuted) }) {
                                            Text(if (callMuted) "Unmute" else "Mute", color = TextLight)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    activeScreen == "GROUP" -> {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1E26)),
                            border = BorderStroke(1.dp, GoldBronze)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text("Captain Smart Pro Group", color = GoldBright, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                        Text(
                                            text = if (groupCallActive) "Group Call Live • ${String.format("%02d:%02d", groupCallSeconds / 60, groupCallSeconds % 60)}" else if (groupCallInvited) "Admin invited all riders to group call" else "Name, Vehicle & Photo visible • Numbers hidden",
                                            color = if (groupCallActive) Color(0xFF4ADE80) else TextMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Icon(Icons.Default.Groups, contentDescription = null, tint = GoldBright)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    if (roleMode == "ADMIN") {
                                        Button(
                                            onClick = {
                                                groupCallInvited = true
                                                groupCallActive = true
                                                groupCallJoined = true
                                                CallForegroundService.start(context, "Captain Smart Pro Group Call", "Admin invited all riders")
                                                db?.child("captain_smart_pro/group_call")?.setValue(
                                                    mapOf("invited" to true, "active" to true, "updatedAt" to System.currentTimeMillis())
                                                )
                                                Toast.makeText(context, "Group call invite sent to all riders", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
                                        ) { Text(if (groupCallActive) "Calling All" else "Invite All", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                    } else {
                                        Button(
                                            onClick = {
                                                groupCallJoined = true
                                                groupCallActive = true
                                                CallForegroundService.start(context, "Captain Smart Pro Group Call", "Connected as ${currentRider.name}")
                                            },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32), contentColor = Color.White)
                                        ) { Text(if (groupCallJoined) "Joined" else "Join Call", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                    }
                                    if (groupCallActive || groupCallJoined) {
                                        Button(
                                            onClick = {
                                                groupCallJoined = false
                                                groupCallActive = false
                                                if (roleMode == "ADMIN") {
                                                    groupCallInvited = false
                                                    db?.child("captain_smart_pro/group_call")?.setValue(
                                                        mapOf("invited" to false, "active" to false, "updatedAt" to System.currentTimeMillis())
                                                    )
                                                }
                                                CallForegroundService.stop(context)
                                            },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828), contentColor = Color.White)
                                        ) { Text("Disconnect", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    riders.take(6).forEach { r ->
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                            Box(
                                                modifier = Modifier.size(34.dp).clip(CircleShape).background(GoldBronze),
                                                contentAlignment = Alignment.Center
                                            ) { Icon(Icons.Default.Person, contentDescription = null, tint = Color.Black, modifier = Modifier.size(20.dp)) }
                                            Text(r.name.substringBefore(" "), color = TextLight, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(r.vehicle, color = GoldAccent, fontSize = 8.sp, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }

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
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        if (!isGroupRecording) {
                                            runCatching {
                                                val file = File(context.cacheDir, "csp_chat_${System.currentTimeMillis()}.m4a")
                                                val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
                                                mr.setAudioSource(MediaRecorder.AudioSource.MIC)
                                                mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                                                mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                                                mr.setOutputFile(file.absolutePath)
                                                mr.prepare()
                                                mr.start()
                                                groupRecorder = mr
                                                groupRecFile = file
                                                isGroupRecording = true
                                                pendingMediaType = "AUDIO_REC"
                                                selectedMediaLabel = file.name
                                            }.onFailure {
                                                Toast.makeText(context, "Audio recording failed", Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            runCatching {
                                                groupRecorder?.stop()
                                                groupRecorder?.release()
                                            }
                                            groupRecorder = null
                                            isGroupRecording = false
                                            val now = System.currentTimeMillis()
                                            val ttlMs = config.chatTtlHours.coerceAtLeast(1) * 3600_000L
                                            val msg = ChatMsg(
                                                id = "msg_$now",
                                                senderAlias = if (roleMode == "ADMIN") "Admin" else "Rider#${deviceId.takeLast(4)}",
                                                text = "[Audio Recording] ${selectedMediaLabel.ifBlank { "voice_note.m4a" }}",
                                                mediaType = "AUDIO_REC",
                                                fromAdmin = roleMode == "ADMIN",
                                                downloadable = true,
                                                timestamp = now,
                                                expiresAt = now + ttlMs
                                            )
                                            chats = chats + msg
                                            db?.child("captain_smart_pro/group_chat/${msg.id}")?.setValue(msg)
                                            selectedMediaLabel = ""
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (isGroupRecording) "Stop Rec" else "Audio Rec", color = if (isGroupRecording) Color(0xFFFF5252) else GoldBright, fontSize = 10.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        pendingMediaType = "AUDIO_FILE"
                                        mediaPickerLauncher.launch("audio/*")
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Audio File", color = GoldBright, fontSize = 10.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        pendingMediaType = "VIDEO_FILE"
                                        mediaPickerLauncher.launch("video/*")
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Video File", color = GoldBright, fontSize = 10.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        pendingMediaType = "IMAGE_FILE"
                                        mediaPickerLauncher.launch("image/*")
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Photo", color = GoldBright, fontSize = 10.sp)
                                }
                            }
                            if (selectedMediaLabel.isNotBlank() && !isGroupRecording) {
                                Text("Attached ($pendingMediaType): $selectedMediaLabel", color = Color(0xFF4ADE80), fontSize = 11.sp)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(value = chatInput, onValueChange = { chatInput = it }, modifier = Modifier.weight(1f), placeholder = { Text("Message...") })
                                Spacer(Modifier.width(8.dp))
                                Button(onClick = {
                                    if (chatInput.isNotBlank() || selectedMediaLabel.isNotBlank()) {
                                        val now = System.currentTimeMillis()
                                        val ttlMs = config.chatTtlHours.coerceAtLeast(1) * 3600_000L
                                        val finalText = when {
                                            chatInput.isNotBlank() && selectedMediaLabel.isNotBlank() -> "${chatInput.trim()} • [$pendingMediaType: $selectedMediaLabel]"
                                            selectedMediaLabel.isNotBlank() -> "[$pendingMediaType] $selectedMediaLabel"
                                            else -> chatInput.trim()
                                        }
                                        val msg = ChatMsg(
                                            id = "msg_$now",
                                            senderAlias = if (roleMode == "ADMIN") "Admin" else "Rider#${deviceId.takeLast(4)}",
                                            text = finalText,
                                            mediaType = if (selectedMediaLabel.isNotBlank()) pendingMediaType else "TEXT",
                                            fromAdmin = roleMode == "ADMIN",
                                            downloadable = true,
                                            timestamp = now,
                                            expiresAt = now + ttlMs
                                        )
                                        chats = chats + msg
                                        db?.child("captain_smart_pro/group_chat/${msg.id}")?.setValue(msg)
                                        chatInput = ""
                                        selectedMediaLabel = ""
                                    }
                                }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)) { Text("Send") }
                            }
                        } else {
                            Text("Only Admin can send messages right now.", color = TextMuted, fontSize = 12.sp)
                        }
                    }

                    roleMode == "RIDER" -> {
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldBronze)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(
                                        modifier = Modifier.size(54.dp).clip(CircleShape).background(GoldBronze)
                                            .clickable { galleryPhotoLauncher.launch("image/*") },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.AddAPhoto, contentDescription = "Gallery Photo", tint = Color.Black)
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(currentRider.name, color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        Text("${currentRider.phone} • ${currentRider.vehicle}", color = TextLight, fontSize = 12.sp)
                                        Text(
                                            if (profilePhotoUri.isNotBlank()) "Gallery Photo Set" else "Tap photo to pick from gallery",
                                            color = if (profilePhotoUri.isNotBlank()) Color(0xFF4ADE80) else TextMuted,
                                            fontSize = 10.sp
                                        )
                                    }
                                    OutlinedButton(onClick = { activeScreen = "ONBOARDING" }) {
                                        Text("Edit ID", color = GoldBright, fontSize = 11.sp)
                                    }
                                }
                            }
                        }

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
                                ) { Text("0.00ms\nRAPIDO", color = Color.Black, fontWeight = FontWeight.ExtraBold) }
                            }
                        }
                        OutlinedTextField(
                            value = paymentAppealText,
                            onValueChange = { if (it.length <= 200) paymentAppealText = it },
                            label = { Text("Payment / Unblock note (<=200 chars)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { paymentProofLauncher.launch("image/*") }, modifier = Modifier.weight(1f)) {
                                Text("Payment Screenshot", color = GoldBright, fontSize = 11.sp)
                            }
                            OutlinedButton(onClick = {
                                if (!isRecording) startCallRecording() else stopRecordingAndMoveToGallery()
                            }, modifier = Modifier.weight(1f)) {
                                Text(if (isRecording) "Stop Audio" else "Audio Proof", color = GoldBright, fontSize = 11.sp)
                            }
                        }
                        if (paymentProofLabel.isNotBlank()) {
                            Text("Proof: $paymentProofLabel • Status: ${currentRider.paymentStatus}", color = Color(0xFF4ADE80), fontSize = 11.sp)
                        }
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
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(onClick = {
                                        val updated = currentRider.copy(paymentStatus = "APPROVED", blocked = false)
                                        currentRider = updated
                                        db?.child("captain_smart_pro/riders/${updated.phone.ifBlank { deviceId }}")?.setValue(updated)
                                        Toast.makeText(context, "Payment Approved", Toast.LENGTH_SHORT).show()
                                    }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32), contentColor = Color.White)) {
                                        Text("Approve Payment", fontSize = 11.sp)
                                    }
                                    Button(onClick = {
                                        val updated = currentRider.copy(paymentStatus = "FAKE_CANCELLED")
                                        currentRider = updated
                                        db?.child("captain_smart_pro/riders/${updated.phone.ifBlank { deviceId }}")?.setValue(updated)
                                        Toast.makeText(context, "Fake Payment Cancelled", Toast.LENGTH_SHORT).show()
                                    }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828), contentColor = Color.White)) {
                                        Text("Cancel Fake", fontSize = 11.sp)
                                    }
                                }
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
