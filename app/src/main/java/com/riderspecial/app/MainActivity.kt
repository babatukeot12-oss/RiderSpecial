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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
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

private val BgDark = Color(0xFF0A0B0D)
private val CardDark = Color(0xFF14161A)
private val CardGoldTint = Color(0xFF1B170C)
private val GoldBright = Color(0xFFFFD54F)
private val GoldAccent = Color(0xFFD4AF37)
private val GoldBorder = Color(0xFFB38B2D)
private val TextWhite = Color(0xFFF5F6F8)
private val TextMuted = Color(0xFFA0A5AC)
private val GreenSave = Color(0xFF28A745)

data class RiderAccount(
    val id: String = "",
    val name: String = "Babatu Keot",
    val phone: String = "",
    val vehicle: String = "Bike",
    val photoUri: String = "",
    val planExpiresAt: Long = 0L,
    val paymentStatus: String = "ACTIVE",
    val blocked: Boolean = false,
    val referBonusDays: Int = 5,
    val online: Boolean = true,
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
    val timestamp: Long = System.currentTimeMillis()
)

data class LiveChatMsg(
    val id: String = "",
    val senderName: String = "Rider",
    val senderPhone: String = "",
    val text: String = "",
    val mediaType: String = "TEXT",
    val mediaLabel: String = "",
    val fromAdmin: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val expiresAt: Long = System.currentTimeMillis() + 12L * 3600_000L
)

data class AppConfig(
    val upiId: String = "captain.smart@upi",
    val price1M: Int = 49,
    val price2M: Int = 89,
    val price3M: Int = 129,
    val trialDays: Int = 1,
    val referBonusDays: Int = 5,
    val aboutText: String = "Captain Smart Pro • Dibrugarh Fleet Dispatcher",
    val pinnedNotice: String = "",
    val language: String = "English",
    val targetEarning: Int = 2000,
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

private fun saveAudioToDeviceGallery(context: Context, tempFile: File): Uri? {
    if (!tempFile.exists()) return null
    val displayName = "CSP_Chat_${System.currentTimeMillis()}.m4a"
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

    var playSoundTts by remember { mutableStateOf(prefs.getBoolean("tts_on", true)) }
    fun speak(msg: String) {
        if (playSoundTts) {
            tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "csp_tts")
        }
    }

    var roleMode by remember { mutableStateOf("RIDER") }
    val riderSetupDone = remember { prefs.getBoolean("rider_setup_done", false) }
    var activeScreen by remember { mutableStateOf(if (riderSetupDone) "HOME" else "ONBOARDING") }

    var config by remember { mutableStateOf(AppConfig()) }
    var riders by remember { mutableStateOf<List<RiderAccount>>(emptyList()) }
    var rides by remember { mutableStateOf<List<RideRecord>>(emptyList()) }
    var liveChats by remember { mutableStateOf<List<LiveChatMsg>>(emptyList()) }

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

    var adminUnlocked by remember { mutableStateOf(false) }
    var adminPinInput by remember { mutableStateOf("") }
    var adminPasswordPassed by remember { mutableStateOf(false) }
    var adminWifeAnswer by remember { mutableStateOf("") }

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

    var nameInput by remember { mutableStateOf(currentRider.name) }
    var phoneInput by remember { mutableStateOf(currentRider.phone) }
    var vehicleInput by remember { mutableStateOf(currentRider.vehicle) }
    var referrerInput by remember { mutableStateOf("") }

    var broadcastInput by remember { mutableStateOf("") }
    var selectedRiderForDialog by remember { mutableStateOf<RiderAccount?>(null) }
    var riderListFilter by remember { mutableStateOf("ALL") }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }

    var chatInput by remember { mutableStateOf("") }
    var pendingMediaType by remember { mutableStateOf("TEXT") }
    var pendingMediaLabel by remember { mutableStateOf("") }
    var isRecordingAudio by remember { mutableStateOf(false) }
    var audioRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var tempAudioFile by remember { mutableStateOf<File?>(null) }

    val galleryProfileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            currentRider = currentRider.copy(photoUri = uri.toString())
            prefs.edit().putString("rider_photo_uri", uri.toString()).apply()
            Toast.makeText(context, "Profile photo selected", Toast.LENGTH_SHORT).show()
        }
    }

    val chatPhotoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            pendingMediaType = "PHOTO"
            pendingMediaLabel = uri.lastPathSegment ?: "photo.jpg"
            Toast.makeText(context, "Photo attached (12h auto-delete)", Toast.LENGTH_SHORT).show()
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    var callState by remember { mutableStateOf("IDLE") }
    var callSeconds by remember { mutableStateOf(0) }
    var speakerOn by remember { mutableStateOf(true) }
    var callMuted by remember { mutableStateOf(false) }

    fun cleanExpired12h() {
        val now = System.currentTimeMillis()
        val cutoff12h = now - 12L * 3600_000L
        rides = rides.filter { it.timestamp >= cutoff12h }
        liveChats = liveChats.filter { it.expiresAt > now }

        db?.child("captain_smart_pro/rides_12h")?.limitToLast(200)?.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                snapshot.children.forEach { child ->
                    val ts = child.child("timestamp").getValue(Long::class.java) ?: 0L
                    if (ts in 1 until cutoff12h) child.ref.removeValue()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
        db?.child("captain_smart_pro/live_chat_12h")?.limitToLast(200)?.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                snapshot.children.forEach { child ->
                    val exp = child.child("expiresAt").getValue(Long::class.java) ?: 0L
                    val ts = child.child("timestamp").getValue(Long::class.java) ?: 0L
                    if ((exp > 0L && now >= exp) || (ts in 1 until cutoff12h)) child.ref.removeValue()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    LaunchedEffect(Unit) {
        val needed = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) permLauncher.launch(needed.toTypedArray())

        cleanExpired12h()

        db?.child("captain_smart_pro/config")?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                snapshot.getValue(AppConfig::class.java)?.let { config = it }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
        db?.child("captain_smart_pro/riders")?.limitToLast(300)?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.mapNotNull { it.getValue(RiderAccount::class.java) }
                riders = list
                list.firstOrNull { it.phone == currentRider.phone && it.phone.isNotBlank() }?.let {
                    currentRider = it
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
        db?.child("captain_smart_pro/rides_12h")?.limitToLast(200)?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val cutoff = System.currentTimeMillis() - 12L * 3600_000L
                rides = snapshot.children.mapNotNull { it.getValue(RideRecord::class.java) }
                    .filter { it.timestamp >= cutoff }
                    .sortedByDescending { it.timestamp }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
        db?.child("captain_smart_pro/live_chat_12h")?.limitToLast(200)?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val now = System.currentTimeMillis()
                liveChats = snapshot.children.mapNotNull { it.getValue(LiveChatMsg::class.java) }
                    .filter { it.expiresAt > now }
                    .sortedBy { it.timestamp }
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

    val openUrl: (String) -> Unit = { url ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show() }
    }

    val validityHoursLeft = ((currentRider.planExpiresAt - System.currentTimeMillis()) / 3600_000L).coerceAtLeast(0L)
    val validityBadgeText = "${validityHoursLeft / 24}d ${validityHoursLeft % 24}h"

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
            AlertDialog(
                onDismissRequest = { showLanguageDialog = false },
                containerColor = CardDark,
                title = { Text("Select Language", color = GoldBright, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("English", "Hindi", "Assamese").forEach { lang ->
                            TextButton(onClick = {
                                config = config.copy(language = lang)
                                showLanguageDialog = false
                                speak("Language set to $lang")
                            }) { Text(lang, color = TextWhite, fontSize = 15.sp) }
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

        selectedRiderForDialog?.let { r ->
            val daysLeft = ((r.planExpiresAt - System.currentTimeMillis()) / (24L * 3600_000L)).coerceAtLeast(0L)
            AlertDialog(
                onDismissRequest = { selectedRiderForDialog = null },
                containerColor = Color(0xFF2B2D31),
                title = { Text("${r.name}\n(${r.phone})...", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 18.sp) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                selectedRiderForDialog = null
                                callState = "CONNECTED"
                                CallForegroundService.start(context, "Captain Smart Pro Call", "Calling ${r.name}")
                                activeScreen = "CALL"
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Mic, null, tint = Color(0xFF4FC3F7))
                            Spacer(Modifier.width(12.dp))
                            Text("Online Call Rider (${r.phone})", color = TextWhite, fontSize = 14.sp)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                selectedRiderForDialog = null
                                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${r.phone}")))
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Call, null, tint = TextMuted)
                            Spacer(Modifier.width(12.dp))
                            Text("Phone Dial (${r.phone})", color = TextWhite, fontSize = 14.sp)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                selectedRiderForDialog = null
                                activeScreen = "LIVE_CHAT"
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Chat, null, tint = TextWhite)
                            Spacer(Modifier.width(12.dp))
                            Text("Chat & Voice Listen", color = TextWhite, fontSize = 14.sp)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                selectedRiderForDialog = null
                                openUrl("https://www.google.com/maps/@${r.lastLat},${r.lastLng},17z")
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.LocationOn, null, tint = Color(0xFFFF5252))
                            Spacer(Modifier.width(12.dp))
                            Text("Open Live Location on Map", color = TextWhite, fontSize = 14.sp)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                val newExp = r.planExpiresAt + 30L * 24L * 3600_000L
                                db?.child("captain_smart_pro/riders/${r.phone}/planExpiresAt")?.setValue(newExp)
                                selectedRiderForDialog = null
                                Toast.makeText(context, "+30 days added", Toast.LENGTH_SHORT).show()
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CreditCard, null, tint = GoldBright)
                            Spacer(Modifier.width(12.dp))
                            Text("Subscription Days (+/-) [Left: ${daysLeft}d]", color = TextWhite, fontSize = 14.sp)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                val next = !r.blocked
                                db?.child("captain_smart_pro/riders/${r.phone}/blocked")?.setValue(next)
                                selectedRiderForDialog = null
                                Toast.makeText(context, if (next) "Rider Blocked" else "Rider Unblocked", Toast.LENGTH_SHORT).show()
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Shield, null, tint = Color(0xFF90CAF9))
                            Spacer(Modifier.width(12.dp))
                            Text("Block / Unblock Rider", color = TextWhite, fontSize = 14.sp)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                db?.child("captain_smart_pro/riders/${r.phone}")?.removeValue()
                                selectedRiderForDialog = null
                                Toast.makeText(context, "Rider Deleted (Fresh Account Allowed)", Toast.LENGTH_SHORT).show()
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Delete, null, tint = Color(0xFFB0BEC5))
                            Spacer(Modifier.width(12.dp))
                            Text("Delete Rider (Allow Fresh Account)", color = TextWhite, fontSize = 14.sp)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { selectedRiderForDialog = null }) {
                        Text("CLOSE", color = Color(0xFF64B5F6), fontWeight = FontWeight.Bold)
                    }
                }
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
                            speak(if (roleMode == "ADMIN") "Admin login" else "Rider panel")
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Shield, null, tint = TextWhite, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("ADMIN", color = TextWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(CardGoldTint)
                                .border(1.dp, GoldBorder, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.TwoWheeler, null, tint = GoldBright, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Captain Smart Pro",
                                color = GoldBright,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                maxLines = 1
                            )
                            Text(
                                text = if (roleMode == "ADMIN") "Admin Panel • Dibrugarh Fleet"
                                else "${currentRider.name} • ${currentRider.phone.ifBlank { "No Number" }} • ${currentRider.vehicle}",
                                color = TextMuted,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (roleMode == "RIDER") {
                                Text("● Admin Online", color = Color(0xFF4ADE80), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    if (roleMode == "ADMIN" && adminUnlocked) {
                        Button(
                            onClick = {
                                callState = if (callState == "CONNECTED") "IDLE" else "CONNECTED"
                                if (callState == "CONNECTED") {
                                    CallForegroundService.start(context, "Captain Smart Pro Call", "Admin Call ON")
                                    activeScreen = "CALL"
                                } else {
                                    CallForegroundService.stop(context)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Icon(Icons.Default.Call, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (callState == "CONNECTED") "END" else "CALL ON", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Box {
                            Surface(
                                color = CardGoldTint,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.5.dp, GoldBorder),
                                modifier = Modifier.clickable { menuExpanded = true }
                            ) {
                                Icon(Icons.Default.MoreVert, null, tint = TextWhite, modifier = Modifier.padding(8.dp))
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                                containerColor = Color(0xFF25282C)
                            ) {
                                if (roleMode == "RIDER") {
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Circle, null, tint = Color(0xFF4ADE80), modifier = Modifier.size(14.dp)) }, text = { Text("Status: Admin Online", color = TextMuted) }, onClick = { menuExpanded = false })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Call, null, tint = GoldBright) }, text = { Text("Admin Call", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "CALL" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.PlayArrow, null, tint = Color(0xFFFFA726)) }, text = { Text("Activate Engine", color = TextWhite) }, onClick = { menuExpanded = false; autoAcceptOn = !autoAcceptOn; speak(if (autoAcceptOn) "Auto accept on" else "Auto accept off") })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.History, null, tint = GoldBright) }, text = { Text("12h Ride History (${rides.size})", color = GoldBright, fontWeight = FontWeight.Bold) }, onClick = { menuExpanded = false; activeScreen = "HISTORY" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.CardGiftcard, null, tint = Color(0xFFEF5350)) }, text = { Text("Refer & Earn", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "ONBOARDING" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Sell, null, tint = GoldBright) }, text = { Text("Subscription Plan", color = TextWhite) }, onClick = { menuExpanded = false; Toast.makeText(context, "1M ₹${config.price1M} • 2M ₹${config.price2M} • 3M ₹${config.price3M}", Toast.LENGTH_LONG).show() })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Accessibility, null, tint = Color(0xFF4FC3F7)) }, text = { Text("Downloaded Apps Accessibility", color = TextWhite) }, onClick = { menuExpanded = false; context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.BatteryChargingFull, null, tint = Color(0xFF66BB6A)) }, text = { Text("Battery Settings", color = TextWhite) }, onClick = { menuExpanded = false; context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Settings, null, tint = TextMuted) }, text = { Text("Settings", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "ONBOARDING" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Language, null, tint = Color(0xFF4FC3F7)) }, text = { Text("Language", color = TextWhite) }, onClick = { menuExpanded = false; showLanguageDialog = true })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Chat, null, tint = TextWhite) }, text = { Text("Live Chat (12h Auto-Delete)", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "LIVE_CHAT" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Share, null, tint = GoldAccent) }, text = { Text("Social Links", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "HOME" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Info, null, tint = Color(0xFF90CAF9)) }, text = { Text("About", color = TextWhite) }, onClick = { menuExpanded = false; showAboutDialog = true })
                                } else {
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.CreditCard, null, tint = GoldBright) }, text = { Text("Subscription (Days +/-)", color = TextWhite) }, onClick = { menuExpanded = false; riderListFilter = "ALL"; activeScreen = "RIDER_LIST" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.CardGiftcard, null, tint = Color(0xFFEF5350)) }, text = { Text("Refer & Earn Settings", color = TextWhite) }, onClick = { menuExpanded = false; Toast.makeText(context, "Bonus: ${config.referBonusDays} days", Toast.LENGTH_SHORT).show() })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Sell, null, tint = GoldBright) }, text = { Text("Plan Prices, Discounts & UPI", color = TextWhite) }, onClick = { menuExpanded = false; Toast.makeText(context, "UPI: ${config.upiId}", Toast.LENGTH_SHORT).show() })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.HourglassBottom, null, tint = Color(0xFF4FC3F7)) }, text = { Text("Free Trial Days (${config.trialDays}d)", color = TextWhite) }, onClick = { menuExpanded = false })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Edit, null, tint = GoldAccent) }, text = { Text("Edit About Text", color = TextWhite) }, onClick = { menuExpanded = false; showAboutDialog = true })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Chat, null, tint = TextWhite) }, text = { Text("Rider Chat & Voice Listen", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "LIVE_CHAT" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Shield, null, tint = Color(0xFF90CAF9)) }, text = { Text("Block / Unblock Rider", color = TextWhite) }, onClick = { menuExpanded = false; riderListFilter = "ALL"; activeScreen = "RIDER_LIST" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.QrCode, null, tint = GoldBright) }, text = { Text("QR Code & Social Links", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "HOME" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.RestartAlt, null, tint = Color(0xFF4FC3F7)) }, text = { Text("Reset Login (Fresh Account)", color = TextWhite) }, onClick = { menuExpanded = false; riderListFilter = "ALL"; activeScreen = "RIDER_LIST" })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Language, null, tint = Color(0xFF4FC3F7)) }, text = { Text("Language (${config.language})", color = TextWhite) }, onClick = { menuExpanded = false; showLanguageDialog = true })
                                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.TwoWheeler, null, tint = Color(0xFFEF5350)) }, text = { Text("Rider Panel", color = GoldBright, fontWeight = FontWeight.Bold) }, onClick = { menuExpanded = false; roleMode = "RIDER"; activeScreen = "HOME" })
                                }
                            }
                        }
                        if (roleMode == "RIDER") {
                            Spacer(Modifier.height(4.dp))
                            Surface(color = GoldBright, shape = RoundedCornerShape(6.dp)) {
                                Text(validityBadgeText, color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                        }
                    }
                }

                if (config.pinnedNotice.isNotBlank()) {
                    Card(colors = CardDefaults.cardColors(containerColor = CardGoldTint), border = BorderStroke(1.dp, GoldBright)) {
                        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(config.pinnedNotice, color = GoldBright, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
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
                        val adminDeviceKey = "admin_device_verified_$deviceId"
                        val isKnownDevice = prefs.getBoolean(adminDeviceKey, false)
                        if (!adminPasswordPassed) {
                            Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldBorder)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Admin Login", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                    OutlinedTextField(
                                        value = adminPinInput,
                                        onValueChange = { adminPinInput = it },
                                        label = { Text("Enter Admin Password", color = TextMuted) },
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = {
                                            if (adminPinInput.trim() == "dinakeot1990") {
                                                adminPinInput = ""
                                                if (isKnownDevice) adminUnlocked = true else adminPasswordPassed = true
                                            } else {
                                                Toast.makeText(context, "Incorrect Password", Toast.LENGTH_SHORT).show()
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
                                    Text("What is your wife name?", color = TextWhite, fontSize = 14.sp)
                                    OutlinedTextField(
                                        value = adminWifeAnswer,
                                        onValueChange = { adminWifeAnswer = it },
                                        label = { Text("Answer", color = TextMuted) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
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
                                        colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black),
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("VERIFY & OPEN ADMIN", fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                    }

                    activeScreen == "ONBOARDING" -> {
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldBorder)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Rider Setup", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Box(
                                    modifier = Modifier.size(68.dp).align(Alignment.CenterHorizontally).clip(CircleShape).background(CardGoldTint).border(1.5.dp, GoldBright, CircleShape).clickable { galleryProfileLauncher.launch("image/*") },
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Default.AddAPhoto, null, tint = GoldBright, modifier = Modifier.size(28.dp)) }
                                Text(if (currentRider.photoUri.isNotBlank()) "Gallery Photo Selected" else "Tap to choose Gallery Photo", color = if (currentRider.photoUri.isNotBlank()) Color(0xFF4ADE80) else TextMuted, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                                OutlinedTextField(value = nameInput, onValueChange = { nameInput = it }, label = { Text("Full Name") }, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = phoneInput, onValueChange = { phoneInput = it }, label = { Text("Mobile Number") }, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = referrerInput, onValueChange = { referrerInput = it }, label = { Text("Referrer Mobile Number (Optional)") }, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    listOf("Bike", "Scooty", "EV Scooty", "Auto", "E-Rickshaw", "Cab").forEach { v ->
                                        FilterChip(selected = vehicleInput == v, onClick = { vehicleInput = v }, label = { Text(v, fontSize = 10.sp) })
                                    }
                                }
                                Button(
                                    onClick = {
                                        val bonusMs = if (referrerInput.isNotBlank()) config.referBonusDays * 24L * 3600_000L else 0L
                                        val updated = currentRider.copy(
                                            name = nameInput.trim().ifBlank { "Rider" },
                                            phone = phoneInput.trim(),
                                            vehicle = vehicleInput,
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
                                        db?.child("captain_smart_pro/riders/${updated.phone.ifBlank { deviceId }}")?.setValue(updated)
                                        activeScreen = "HOME"
                                        speak("Profile saved")
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("SAVE & OPEN APP", fontWeight = FontWeight.Bold) }
                            }
                        }
                    }

                    activeScreen == "HISTORY" -> {
                        val fmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
                        val cutoff = System.currentTimeMillis() - 12L * 3600_000L
                        val list = rides.filter { it.timestamp >= cutoff }
                        Text("12h Ride History (${list.size})", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        if (list.isEmpty()) {
                            Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldBorder)) {
                                Text("No accepted rides in the last 12 hours.", color = TextMuted, modifier = Modifier.padding(16.dp))
                            }
                        } else {
                            list.forEach { r ->
                                Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldBorder)) {
                                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("${r.platform} • ₹${r.fare}", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                            Text(fmt.format(Date(r.timestamp)), color = TextMuted, fontSize = 11.sp)
                                        }
                                        Text("Pickup: ${r.pickupPlace} (${r.pickupKm} km)", color = TextWhite, fontSize = 12.sp)
                                        Text("Drop: ${r.dropPlace} (${r.dropKm} km)", color = TextWhite, fontSize = 12.sp)
                                        Text("Amount: ₹${r.fare} • ${if (r.parcelMode) "Parcel" else "Ride"}", color = Color(0xFF4ADE80), fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    activeScreen == "LIVE_CHAT" -> {
                        Text("Live Chat (Auto-deletes in 12 Hours)", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        liveChats.forEach { m ->
                            Card(colors = CardDefaults.cardColors(containerColor = if (m.fromAdmin) CardGoldTint else CardDark), border = BorderStroke(1.dp, GoldBorder)) {
                                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(if (m.fromAdmin) "Admin" else m.senderName, color = GoldBright, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    if (m.text.isNotBlank()) Text(m.text, color = TextWhite, fontSize = 14.sp)
                                    if (m.mediaType != "TEXT") {
                                        Text("[${m.mediaType}] ${m.mediaLabel} (12h auto-delete)", color = Color(0xFF4ADE80), fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { chatPhotoLauncher.launch("image/*") }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Photo, null, tint = GoldBright, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Photo", color = GoldBright, fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    if (!isRecordingAudio) {
                                        runCatching {
                                            val file = File(context.cacheDir, "chat_${System.currentTimeMillis()}.m4a")
                                            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
                                            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
                                            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                                            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                                            mr.setOutputFile(file.absolutePath)
                                            mr.prepare()
                                            mr.start()
                                            audioRecorder = mr
                                            tempAudioFile = file
                                            isRecordingAudio = true
                                            pendingMediaType = "AUDIO"
                                            pendingMediaLabel = file.name
                                        }
                                    } else {
                                        runCatching { audioRecorder?.stop(); audioRecorder?.release() }
                                        audioRecorder = null
                                        isRecordingAudio = false
                                        tempAudioFile?.let { saveAudioToDeviceGallery(context, it)?.let { u -> pendingMediaLabel = u.lastPathSegment ?: it.name } }
                                        Toast.makeText(context, "Audio recorded (ready to send)", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                border = BorderStroke(1.dp, if (isRecordingAudio) Color(0xFFFF5252) else GoldBorder),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Mic, null, tint = if (isRecordingAudio) Color(0xFFFF5252) else GoldBright, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isRecordingAudio) "Stop" else "Audio Rec", color = if (isRecordingAudio) Color(0xFFFF5252) else GoldBright, fontSize = 12.sp)
                            }
                        }
                        if (pendingMediaLabel.isNotBlank()) {
                            Text("Attached ($pendingMediaType): $pendingMediaLabel", color = Color(0xFF4ADE80), fontSize = 11.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = chatInput, onValueChange = { chatInput = it }, placeholder = { Text("Type message...") }, modifier = Modifier.weight(1f))
                            Button(
                                onClick = {
                                    if (chatInput.isNotBlank() || pendingMediaLabel.isNotBlank()) {
                                        val now = System.currentTimeMillis()
                                        val msg = LiveChatMsg(
                                            id = "lc_$now",
                                            senderName = if (roleMode == "ADMIN") "Admin" else currentRider.name,
                                            senderPhone = currentRider.phone,
                                            text = chatInput.trim(),
                                            mediaType = pendingMediaType,
                                            mediaLabel = pendingMediaLabel,
                                            fromAdmin = roleMode == "ADMIN",
                                            timestamp = now,
                                            expiresAt = now + 12L * 3600_000L
                                        )
                                        liveChats = liveChats + msg
                                        db?.child("captain_smart_pro/live_chat_12h/${msg.id}")?.setValue(msg)
                                        chatInput = ""
                                        pendingMediaType = "TEXT"
                                        pendingMediaLabel = ""
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
                            ) { Text("Send", fontWeight = FontWeight.Bold) }
                        }
                    }

                    activeScreen == "CALL" -> {
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.dp, GoldBorder)) {
                            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Live Audio Call", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Text(String.format("%02d:%02d", callSeconds / 60, callSeconds % 60), color = Color(0xFF4ADE80), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(onClick = { speakerOn = !speakerOn; voiceManager.setSpeakerEnabled(speakerOn) }) {
                                        Text(if (speakerOn) "Speaker ON" else "Speaker OFF", color = TextWhite)
                                    }
                                    if (roleMode == "ADMIN") {
                                        OutlinedButton(onClick = { callMuted = !callMuted; voiceManager.setMicMuted(callMuted) }) {
                                            Text(if (callMuted) "Unmute" else "Mute", color = TextWhite)
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            callState = "IDLE"
                                            CallForegroundService.stop(context)
                                            activeScreen = "HOME"
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828), contentColor = Color.White)
                                    ) { Text("End") }
                                }
                            }
                        }
                    }

                    activeScreen == "RIDER_LIST" -> {
                        val filtered = when (riderListFilter) {
                            "ONLINE" -> riders.filter { it.online }
                            "OFFLINE" -> riders.filter { !it.online }
                            else -> riders
                        }
                        Text("$riderListFilter Riders (${filtered.size})", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        filtered.forEach { r ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = CardDark),
                                border = BorderStroke(1.dp, GoldBorder),
                                modifier = Modifier.fillMaxWidth().clickable { selectedRiderForDialog = r }
                            ) {
                                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text("${r.name} • ${r.vehicle}", color = GoldBright, fontWeight = FontWeight.Bold)
                                        Text("${r.phone} • ${if (r.blocked) "BLOCKED" else if (r.online) "Online" else "Offline"}", color = TextMuted, fontSize = 12.sp)
                                    }
                                    Icon(Icons.Default.MoreVert, null, tint = GoldBright)
                                }
                            }
                        }
                    }

                    roleMode == "RIDER" -> {
                        Card(colors = CardDefaults.cardColors(containerColor = CardGoldTint), border = BorderStroke(1.5.dp, GoldBorder)) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Rides Accepted: ${currentRider.totalAllTimeRides}", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text("| Total Earning: ₹${currentRider.totalAllTimeEarnings} |", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text("Target: ₹${config.targetEarning}", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Card(colors = CardDefaults.cardColors(containerColor = CardGoldTint), border = BorderStroke(1.5.dp, GoldBorder), modifier = Modifier.weight(1f)) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Total Rides Accepted", color = TextWhite, fontSize = 11.sp)
                                    Text("${currentRider.totalAllTimeRides}", color = GoldBright, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                                    Text("Your Rides", color = TextMuted, fontSize = 10.sp)
                                }
                            }
                            Card(colors = CardDefaults.cardColors(containerColor = CardGoldTint), border = BorderStroke(1.5.dp, GoldBorder), modifier = Modifier.weight(1f)) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Total Earning", color = TextWhite, fontSize = 11.sp)
                                    Text("₹${currentRider.totalAllTimeEarnings}", color = GoldBright, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                                    Text("Your Income", color = TextMuted, fontSize = 10.sp)
                                }
                            }
                        }

                        Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.5.dp, GoldBorder)) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Acc: Check  |  Ov: ON  |  No Limit  |  $networkStatus", color = GoldBright, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
                                        Text("DOWNLOADED APPS", color = TextWhite, fontSize = 9.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
                                        Text("BATTERY SETTINGS", color = TextWhite, fontSize = 9.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
                                        Text("DISPLAY OVER APPS", color = TextWhite, fontSize = 9.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.5.dp, GoldBorder)) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text("⚡ Rapido", color = GoldBright, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                                    Text("Dibrugarh Fleet Dispatcher (${currentRider.vehicle})", color = TextWhite, fontSize = 12.sp)
                                    Text(if (autoAcceptOn) "● Active (0.00ms Auto-Accept)" else "❚❚ Standby (Open ⋮ to Activate)", color = if (autoAcceptOn) Color(0xFF4ADE80) else GoldAccent, fontSize = 11.sp)
                                    Text("GPS: Waiting", color = TextMuted, fontSize = 11.sp)
                                }
                                Button(
                                    onClick = {
                                        autoAcceptOn = !autoAcceptOn
                                        prefs.edit().putBoolean("auto_accept_on", autoAcceptOn).apply()
                                        speak(if (autoAcceptOn) "Auto accept on" else "Auto accept off")
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = if (autoAcceptOn) GoldBright else CardGoldTint, contentColor = if (autoAcceptOn) Color.Black else TextWhite),
                                    border = BorderStroke(1.dp, GoldBorder),
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text(if (autoAcceptOn) "⚡ AUTO ACCEPT\nON" else "⚡ AUTO ACCEPT\nOFF", fontSize = 11.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold) }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    val txt = "Live Location: https://maps.google.com/?q=${currentRider.lastLat},${currentRider.lastLng}"
                                    openUrl("https://api.whatsapp.com/send?text=${Uri.encode(txt)}")
                                },
                                border = BorderStroke(1.5.dp, GoldBorder),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text("📍 SHARE LIVE LOCATION", color = TextWhite, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                            OutlinedButton(
                                onClick = {
                                    parcelModeOn = !parcelModeOn
                                    prefs.edit().putBoolean("parcel_on", parcelModeOn).apply()
                                    speak(if (parcelModeOn) "Parcel mode on" else "Parcel mode off")
                                },
                                border = BorderStroke(1.5.dp, GoldBorder),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text(if (parcelModeOn) "📦 PARCEL: ON" else "📦 PARCEL: OFF", color = TextWhite, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                        }

                        Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.5.dp, GoldBorder)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Rider Ride Rules (On/Off Per Filter)", color = TextWhite, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                Text("Open Ride Mode • Accept बटन दिखने पर एक्सेप्ट (Pickup/Drop/Fare OFF)", color = GoldAccent, fontSize = 11.sp)

                                Button(
                                    onClick = {
                                        openRideMode = !openRideMode
                                        if (openRideMode) {
                                            pickupFilterOn = false; dropFilterOn = false; fareFilterOn = false
                                        }
                                        speak(if (openRideMode) "Open ride mode on" else "Open ride mode off")
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = if (openRideMode) GoldBright else CardGoldTint, contentColor = if (openRideMode) Color.Black else TextWhite),
                                    border = BorderStroke(1.dp, GoldBorder),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(if (openRideMode) "⚡ OPEN RIDE MODE: ON" else "⚡ OPEN RIDE MODE", fontWeight = FontWeight.Bold) }

                                RuleFilterRow("Pickup (Km)", pickupKmInput, { pickupKmInput = it }, pickupFilterOn) {
                                    pickupFilterOn = it; speak(if (it) "Pickup filter on" else "Pickup filter off")
                                }
                                RuleFilterRow("Drop / Trip (Km)", dropKmInput, { dropKmInput = it }, dropFilterOn) {
                                    dropFilterOn = it; speak(if (it) "Drop filter on" else "Drop filter off")
                                }
                                RuleFilterRow("Min Fare (₹)", minFareInput, { minFareInput = it }, fareFilterOn) {
                                    fareFilterOn = it; speak(if (it) "Minimum fare filter on" else "Minimum fare filter off")
                                }

                                ToggleRuleRow("⚡ Only Rapido", onlyRapidoOn) { onlyRapidoOn = it; speak(if (it) "Only Rapido on" else "Only Rapido off") }
                                ToggleRuleRow("🔊 Play Sound / TTS", playSoundTts) { playSoundTts = it; if (it) speak("Sound on") }

                                Button(
                                    onClick = {
                                        prefs.edit()
                                            .putBoolean("open_ride_mode", openRideMode)
                                            .putBoolean("pickup_filter_on", pickupFilterOn)
                                            .putString("pickup_km", pickupKmInput)
                                            .putBoolean("drop_filter_on", dropFilterOn)
                                            .putString("drop_km", dropKmInput)
                                            .putBoolean("fare_filter_on", fareFilterOn)
                                            .putString("min_fare", minFareInput)
                                            .putBoolean("only_rapido", onlyRapidoOn)
                                            .putBoolean("tts_on", playSoundTts)
                                            .apply()
                                        speak("Preferences saved")
                                        Toast.makeText(context, "Rider Preferences Saved!", Toast.LENGTH_SHORT).show()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = GreenSave, contentColor = Color.White),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().height(46.dp)
                                ) { Text("SAVE RIDER PREFERENCES", fontWeight = FontWeight.ExtraBold) }
                            }
                        }

                        SocialLinksCard(config, openUrl)
                    }

                    else -> {
                        val onlineCount = riders.count { it.online }
                        val offlineCount = (riders.size - onlineCount).coerceAtLeast(0)
                        val fleetEarning = riders.sumOf { it.totalAllTimeEarnings }
                        val fleetRides = riders.sumOf { it.totalAllTimeRides }

                        Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.5.dp, GoldBorder)) {
                            Text("Rider Audio & Message Alerts: ${liveChats.size} active", color = TextWhite, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.5.dp, GoldBorder)) {
                            Text("Payment Alerts: No pending payment requests", color = TextWhite, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            StatTapCard("Total Riders", "${riders.size}", "Tap List", Modifier.weight(1f)) { riderListFilter = "ALL"; activeScreen = "RIDER_LIST" }
                            StatTapCard("Online Riders", "$onlineCount", "Tap Online", Modifier.weight(1f)) { riderListFilter = "ONLINE"; activeScreen = "RIDER_LIST" }
                            StatTapCard("Offline Riders", "$offlineCount", "Tap All", Modifier.weight(1f)) { riderListFilter = "OFFLINE"; activeScreen = "RIDER_LIST" }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Card(colors = CardDefaults.cardColors(containerColor = CardGoldTint), border = BorderStroke(1.5.dp, GoldBorder), modifier = Modifier.weight(1f)) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Total Earning", color = TextWhite, fontSize = 11.sp)
                                    Text("₹$fleetEarning", color = GoldBright, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                                    Text("All-Time", color = TextMuted, fontSize = 10.sp)
                                }
                            }
                            Card(colors = CardDefaults.cardColors(containerColor = CardGoldTint), border = BorderStroke(1.5.dp, GoldBorder), modifier = Modifier.weight(1f)) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Total Rides", color = TextWhite, fontSize = 11.sp)
                                    Text("$fleetRides", color = GoldBright, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                                    Text("All-Time Accepted", color = TextMuted, fontSize = 10.sp)
                                }
                            }
                        }

                        Card(colors = CardDefaults.cardColors(containerColor = CardGoldTint), border = BorderStroke(1.5.dp, GoldBorder)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Today's Summary", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text("Today Rides: $fleetRides  |  Earnings: ₹$fleetEarning", color = GoldBright, fontSize = 12.sp)
                                Text("All-Time Accepted Rides: $fleetRides  |  Total Earning: ₹$fleetEarning", color = GoldBright, fontSize = 12.sp)
                            }
                        }

                        Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.5.dp, GoldBorder)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Send Message to All Riders", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                OutlinedTextField(value = broadcastInput, onValueChange = { broadcastInput = it }, placeholder = { Text("Type your message here...") }, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = {
                                            if (broadcastInput.isNotBlank()) {
                                                config = config.copy(pinnedNotice = broadcastInput.trim())
                                                db?.child("captain_smart_pro/config/pinnedNotice")?.setValue(broadcastInput.trim())
                                                broadcastInput = ""
                                                Toast.makeText(context, "Notice published to all riders", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        border = BorderStroke(1.5.dp, GoldBorder),
                                        modifier = Modifier.weight(1f)
                                    ) { Text("SEND MESSAGE", color = TextWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                    OutlinedButton(
                                        onClick = { riderListFilter = "ALL"; activeScreen = "RIDER_LIST" },
                                        border = BorderStroke(1.5.dp, GoldBorder),
                                        modifier = Modifier.weight(1f)
                                    ) { Text("ALL RIDERS", color = TextWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                }
                            }
                        }

                        SocialLinksCard(config, openUrl)
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleFilterRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardGoldTint, RoundedCornerShape(10.dp))
            .border(1.dp, GoldBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            modifier = Modifier.width(82.dp).height(48.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(if (checked) "ON" else "OFF", color = if (checked) GoldBright else TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = GoldBright)
        )
    }
}

@Composable
private fun ToggleRuleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardGoldTint, RoundedCornerShape(10.dp))
            .border(1.dp, GoldBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (checked) "ON" else "OFF", color = if (checked) GoldBright else TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(4.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = GoldBright)
            )
        }
    }
}

@Composable
private fun StatTapCard(title: String, value: String, hint: String, modifier: Modifier, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CardGoldTint),
        border = BorderStroke(1.5.dp, GoldBorder),
        modifier = modifier.clickable { onClick() }
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = TextWhite, fontSize = 10.sp, textAlign = TextAlign.Center)
            Text(value, color = GoldBright, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text(hint, color = TextMuted, fontSize = 9.sp)
        }
    }
}

@Composable
private fun SocialLinksCard(config: AppConfig, openUrl: (String) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = CardDark), border = BorderStroke(1.5.dp, GoldBorder)) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Social Links", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { openUrl(config.facebookUrl) }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) {
                    Text("facebook • link", color = TextWhite, fontSize = 10.sp)
                }
                OutlinedButton(onClick = { openUrl(config.whatsappUrl) }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) {
                    Text("whatsapp • link", color = TextWhite, fontSize = 10.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { openUrl(config.telegramUrl) }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) {
                    Text("telegram • link", color = TextWhite, fontSize = 10.sp)
                }
                OutlinedButton(onClick = { openUrl(config.youtubeUrl) }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) {
                    Text("youtube • link", color = TextWhite, fontSize = 10.sp)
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
