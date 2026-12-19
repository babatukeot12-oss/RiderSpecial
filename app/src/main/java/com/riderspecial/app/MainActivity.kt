package com.riderspecial.app

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.FirebaseApp
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.delay
import java.security.MessageDigest

private const val TWELVE_HOURS_MS = 12L * 60L * 60L * 1000L
private const val TWENTY_FOUR_HOURS_MS = 24L * 60L * 60L * 1000L
private const val ONE_HOUR_MS = 60L * 60L * 1000L
private const val MAX_ADMIN_FAILS = 7

// Insert SHA-256 hex digest of your admin password before release build.
private const val ADMIN_PASS_SHA256 = ""

data class RideHistoryEntry(
    val id: String,
    val route: String,
    val pickupKm: Double,
    val dropKm: Double,
    val amountInr: Int,
    val isParcel: Boolean,
    val status: String,
    val timestampMs: Long
)

data class GroupChatItem(
    val id: String,
    val senderAlias: String,
    val text: String,
    val mediaUri: String,
    val expiresAt: Long
)

data class PlanOption(
    val months: Int,
    val label: String,
    val defaultAmount: Int
)

data class RiderRecord(
    val uid: String,
    val name: String,
    val online: Boolean,
    val blocked: Boolean,
    val validityDays: Int,
    val todayRides: Int,
    val todayEarning: Int,
    val totalEarning: Int
)

data class RapidoRuleConfig(
    val enabled: Boolean,
    val parcelMode: Boolean,
    val minFareInr: Int,
    val maxPickupKm: Double,
    val maxDropKm: Double,
    val retryCount: Int,
    val targetCircleColor: String = "YELLOW"
)

data class WebRtcVoipSessionState(
    val roomId: String = "captain-smart-pro-room",
    val transport: String = "WebRTC-VoIP",
    val signalingConnected: Boolean = false,
    val iceState: String = "IDLE",
    val groupAudioActive: Boolean = false
)

object CaptainSmartAppHolder {
    var appContext: Context? = null
    var latestRuleConfig: RapidoRuleConfig = RapidoRuleConfig(
        enabled = true,
        parcelMode = false,
        minFareInr = 80,
        maxPickupKm = 2.5,
        maxDropKm = 6.0,
        retryCount = 4
    )
    var accessibilityTriggerHandler: ((RapidoRuleConfig, (Boolean) -> Unit) -> Unit)? = null
}

private fun sha256Hex(input: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
}

private fun safeDatabase(): FirebaseDatabase? = try {
    val appCtx = CaptainSmartAppHolder.appContext ?: return null
    if (FirebaseApp.getApps(appCtx).isEmpty()) null else FirebaseDatabase.getInstance()
} catch (_: Throwable) {
    null
}

private fun matchesRapidoRules(
    rule: RapidoRuleConfig,
    pickupKm: Double,
    dropKm: Double,
    fareInr: Int,
    isParcel: Boolean
): Boolean {
    if (!rule.enabled) return false
    if (rule.parcelMode && !isParcel) return false
    if (fareInr < rule.minFareInr) return false
    if (pickupKm > rule.maxPickupKm) return false
    if (dropKm > rule.maxDropKm) return false
    return true
}

class MainActivity : ComponentActivity() {

    private var pendingMediaCallback: ((Uri) -> Unit)? = null

    private val pickMediaLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) pendingMediaCallback?.invoke(uri)
        pendingMediaCallback = null
    }

    private val optionalPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Optional on startup; app remains usable if denied. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CaptainSmartAppHolder.appContext = applicationContext

        try {
            FirebaseApp.initializeApp(this)
        } catch (_: Throwable) {
            // Safe fallback if google-services.json is absent.
        }

        val perms = buildList {
            add(android.Manifest.permission.RECORD_AUDIO)
            add(android.Manifest.permission.ACCESS_FINE_LOCATION)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                add(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        optionalPermissionsLauncher.launch(perms)

        setContent {
            CaptainSmartProApp(
                onPickMedia = { mime, cb ->
                    pendingMediaCallback = cb
                    pickMediaLauncher.launch(mime)
                },
                onOpenAccessibility = {
                    startActivity(
                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                },
                onOpenOverlay = {
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                },
                onOpenUpi = { upiId, payeeName, amount ->
                    val uri = Uri.parse("upi://pay").buildUpon()
                        .appendQueryParameter("pa", upiId)
                        .appendQueryParameter("pn", payeeName)
                        .appendQueryParameter("am", amount.toString())
                        .appendQueryParameter("cu", "INR")
                        .build()
                    val intent = Intent(Intent.ACTION_VIEW, uri)
                    try {
                        startActivity(Intent.createChooser(intent, "Pay with UPI"))
                    } catch (_: Throwable) {
                        Toast.makeText(this, "No UPI app found", Toast.LENGTH_SHORT).show()
                    }
                },
                onDialOffline = { phone ->
                    startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
                },
                onOpenExternalUrl = { url ->
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (_: Throwable) {
                        Toast.makeText(this, "Unable to open link", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptainSmartProApp(
    onPickMedia: (String, (Uri) -> Unit) -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlay: () -> Unit,
    onOpenUpi: (String, String, Int) -> Unit,
    onDialOffline: (String) -> Unit,
    onOpenExternalUrl: (String) -> Unit
) {
    val ctx = LocalContext.current
    val db = remember { safeDatabase() }

    val gold = Color(0xFFD4AF37)
    val goldBright = Color(0xFFF5D77F)
    val bgDark = Color(0xFF0B0C0E)
    val panelBg = Color(0xFF16181D)

    var adminMode by remember { mutableStateOf(false) }
    var adminUnlocked by remember { mutableStateOf(false) }
    var showAdminAuthDialog by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }
    var authError by remember { mutableStateOf("") }

    var failCount by remember { mutableIntStateOf(0) }
    var lockUntilMs by remember { mutableStateOf(0L) }

    var validityDays by remember { mutableIntStateOf(28) }
    var referBonusDays by remember { mutableIntStateOf(5) }
    var paymentPendingCheck by remember { mutableStateOf(false) }
    var paymentBanner by remember { mutableStateOf("Active") }
    var paymentAppealText by remember { mutableStateOf("") }

    var upiId by remember { mutableStateOf("fleet@upi") }
    var qrRefText by remember { mutableStateOf("Admin QR Ready") }
    var discountPercent by remember { mutableIntStateOf(10) }
    val plans = remember {
        mutableStateListOf(
            PlanOption(1, "1 Month Plan", 299),
            PlanOption(2, "2 Months Plan", 549),
            PlanOption(3, "3 Months Plan", 749)
        )
    }

    var rapidoAutoAccept by remember { mutableStateOf(true) }
    var parcelMode by remember { mutableStateOf(false) }
    var minFareInput by remember { mutableStateOf("80") }
    var maxPickupKm by remember { mutableStateOf("2.5") }
    var maxDropKm by remember { mutableStateOf("6.0") }
    var autoAcceptRetries by remember { mutableIntStateOf(4) }
    var lastAutoAcceptStatus by remember { mutableStateOf("Idle • Yellow Circle Ready") }

    var broadcastNotice by remember { mutableStateOf("") }
    var broadcastInput by remember { mutableStateOf("") }
    var adEnabled by remember { mutableStateOf(true) }
    var adText by remember { mutableStateOf("Captain Smart Pro • Rapido Priority") }

    var facebookUrl by remember { mutableStateOf("https://facebook.com") }
    var youtubeUrl by remember { mutableStateOf("https://youtube.com") }
    var whatsappUrl by remember { mutableStateOf("https://whatsapp.com") }
    var telegramUrl by remember { mutableStateOf("https://t.me") }

    var groupAdminOnly by remember { mutableStateOf(false) }
    var chatInput by remember { mutableStateOf("") }
    val groupMessages = remember { mutableStateListOf<GroupChatItem>() }

    var voipSession by remember {
        mutableStateOf(
            WebRtcVoipSessionState(
                roomId = "captain-smart-pro-fleet",
                transport = "WebRTC-VoIP",
                signalingConnected = true,
                iceState = "CONNECTED",
                groupAudioActive = false
            )
        )
    }
    var callActive by remember { mutableStateOf(false) }
    var callIncoming by remember { mutableStateOf(false) }
    var callSeconds by remember { mutableIntStateOf(0) }
    var adminMicMuted by remember { mutableStateOf(false) }
    var speakerOn by remember { mutableStateOf(true) }
    var adminRecording by remember { mutableStateOf(false) }

    var activeMenu by remember { mutableStateOf(false) }
    var activeDialog by remember { mutableStateOf<String?>(null) }

    val riders = remember {
        mutableStateListOf(
            RiderRecord("R-101", "Rahul Roy", online = true, blocked = false, validityDays = 28, todayRides = 12, todayEarning = 980, totalEarning = 48070),
            RiderRecord("R-102", "Deep Mandal", online = true, blocked = false, validityDays = 14, todayRides = 7, todayEarning = 540, totalEarning = 22410),
            RiderRecord("R-103", "Bimal Das", online = false, blocked = false, validityDays = 0, todayRides = 0, todayEarning = 0, totalEarning = 9120)
        )
    }

    val rideHistory = remember {
        mutableStateListOf(
            RideHistoryEntry("1", "Chowkidinghee -> Boiragimoth", 1.4, 2.6, 85, false, "Accepted", System.currentTimeMillis()),
            RideHistoryEntry("2", "ASTC -> Milan Nagar", 0.9, 3.2, 110, true, "Accepted", System.currentTimeMillis()),
            RideHistoryEntry("3", "Amolapatty", 1.8, 0.0, 0, false, "Missed", System.currentTimeMillis())
        )
    }

    fun currentRuleConfig(): RapidoRuleConfig = RapidoRuleConfig(
        enabled = rapidoAutoAccept,
        parcelMode = parcelMode,
        minFareInr = minFareInput.toIntOrNull() ?: 0,
        maxPickupKm = maxPickupKm.toDoubleOrNull() ?: 0.0,
        maxDropKm = maxDropKm.toDoubleOrNull() ?: 0.0,
        retryCount = autoAcceptRetries.coerceAtLeast(1)
    )

    fun applySpeaker(enabled: Boolean) {
        speakerOn = enabled
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audio?.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        audio?.isSpeakerphoneOn = enabled
    }

    fun dispatchRapidoYellowCircleAccept() {
        val rule = currentRuleConfig()
        CaptainSmartAppHolder.latestRuleConfig = rule
        val sampleRide = rideHistory.firstOrNull()
        val eligible = sampleRide != null && matchesRapidoRules(
            rule = rule,
            pickupKm = sampleRide.pickupKm,
            dropKm = sampleRide.dropKm,
            fareInr = sampleRide.amountInr,
            isParcel = sampleRide.isParcel
        )
        if (!eligible) {
            lastAutoAcceptStatus = "Skipped • Filter mismatch"
            return
        }
        val bridge = CaptainSmartAppHolder.accessibilityTriggerHandler
        if (bridge != null) {
            bridge(rule) { accepted ->
                lastAutoAcceptStatus = if (accepted) {
                    "Accepted • Yellow Circle (0.00ms)"
                } else {
                    "Retried ${rule.retryCount}x • Pending Service"
                }
            }
        } else {
            lastAutoAcceptStatus = "Armed (${rule.retryCount}x retry) • Enable Accessibility"
        }
    }

    LaunchedEffect(db) {
        db?.reference?.child("admin_security/lock")?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                failCount = (snapshot.child("failCount").getValue(Long::class.java) ?: 0L).toInt()
                lockUntilMs = snapshot.child("lockUntilMs").getValue(Long::class.java) ?: 0L
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        db?.reference?.child("broadcast_notice")?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                broadcastNotice = snapshot.getValue(String::class.java).orEmpty()
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        db?.reference?.child("riders_group_24h")?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val now = System.currentTimeMillis()
                val items = mutableListOf<GroupChatItem>()
                for (child in snapshot.children) {
                    val exp = child.child("expiresAt").getValue(Long::class.java) ?: 0L
                    if (exp > now) {
                        items.add(
                            GroupChatItem(
                                id = child.key.orEmpty(),
                                senderAlias = child.child("senderAlias").getValue(String::class.java) ?: "Rider",
                                text = child.child("text").getValue(String::class.java).orEmpty(),
                                mediaUri = child.child("mediaUri").getValue(String::class.java).orEmpty(),
                                expiresAt = exp
                            )
                        )
                    }
                }
                groupMessages.clear()
                groupMessages.addAll(items)
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    LaunchedEffect(callActive, callIncoming) {
        if (callActive && !callIncoming) {
            while (callActive) {
                delay(1000L)
                callSeconds += 1
            }
        } else if (!callActive) {
            callSeconds = 0
            adminRecording = false
            voipSession = voipSession.copy(groupAudioActive = false)
        }
    }

    val isPlanExpired = validityDays <= 0
    val isLockedNow = System.currentTimeMillis() < lockUntilMs

    Scaffold(
        containerColor = bgDark,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF111318)),
                title = {
                    Column {
                        Text("Captain Smart Pro", color = goldBright, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            if (adminMode) "Admin Panel • Fleet Control" else "Validity: ${validityDays}d left",
                            color = if (isPlanExpired && !adminMode) Color(0xFFFF8A80) else Color(0xFFB0BEC5),
                            fontSize = 12.sp
                        )
                    }
                },
                actions = {
                    if (callActive || callIncoming) {
                        IconButton(onClick = { activeDialog = "call" }) {

