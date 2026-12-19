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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Security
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

// Note: Replace with a build-time/server-verified SHA-256 hash instead of a hardcoded literal.
private const val ADMIN_PASS_SHA256 = ""

data class RideHistoryEntry(
    val route: String,
    val pickupKm: String,
    val dropKm: String,
    val amount: String,
    val status: String,
    val timestampMs: Long
)

data class GroupChatItem(
    val senderAlias: String,
    val text: String,
    val expiresAt: Long
)

data class PlanOption(
    val months: Int,
    val label: String,
    val defaultAmount: Int
)

private fun sha256Hex(input: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
}

private fun safeDatabase(): FirebaseDatabase? = try {
    if (FirebaseApp.getApps(com.riderspecial.app.CaptainSmartAppHolder.appContext ?: return null).isEmpty()) {
        null
    } else {
        FirebaseDatabase.getInstance()
    }
} catch (_: Throwable) {
    null
}

object CaptainSmartAppHolder {
    var appContext: Context? = null
}

class MainActivity : ComponentActivity() {

    private var pendingMediaCallback: ((Uri) -> Unit)? = null

    private val pickMediaLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            pendingMediaCallback?.invoke(uri)
        }
        pendingMediaCallback = null
    }

    private val optionalPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Optional on startup; app continues even if denied. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CaptainSmartAppHolder.appContext = applicationContext

        try {
            FirebaseApp.initializeApp(this)
        } catch (_: Throwable) {
            // Safe fallback if google-services.json is missing during early builds.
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
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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
    onDialOffline: (String) -> Unit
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
    var paymentPendingCheck by remember { mutableStateOf(false) }
    var paymentBanner by remember { mutableStateOf("Active") }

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
    var minFareInput by remember { mutableStateOf("80") }
    var maxPickupKm by remember { mutableStateOf("2.5") }
    var maxDropKm by remember { mutableStateOf("6.0") }
    var autoAcceptRetries by remember { mutableIntStateOf(3) }

    var broadcastNotice by remember { mutableStateOf("") }
    var broadcastInput by remember { mutableStateOf("") }
    var adEnabled by remember { mutableStateOf(true) }
    var adText by remember { mutableStateOf("Captain Smart Pro • Rapido Priority") }

    var groupAdminOnly by remember { mutableStateOf(false) }
    var chatInput by remember { mutableStateOf("") }
    val groupMessages = remember { mutableStateListOf<GroupChatItem>() }

    var callActive by remember { mutableStateOf(false) }
    var callIncoming by remember { mutableStateOf(false) }
    var callSeconds by remember { mutableIntStateOf(0) }
    var adminMicMuted by remember { mutableStateOf(false) }
    var speakerOn by remember { mutableStateOf(true) }
    var adminRecording by remember { mutableStateOf(false) }

    var activeMenu by remember { mutableStateOf(false) }
    var activeDialog by remember { mutableStateOf<String?>(null) }

    val rideHistory = remember {
        mutableStateListOf(
            RideHistoryEntry("Chowkidinghee -> Boiragimoth", "1.4 km", "2.6 km", "₹85", "Accepted", System.currentTimeMillis()),
            RideHistoryEntry("ASTC -> Milan Nagar", "0.9 km", "3.2 km", "₹110", "Accepted", System.currentTimeMillis()),
            RideHistoryEntry("Amolapatty", "1.8 km", "0.0 km", "₹0", "Missed", System.currentTimeMillis())
        )
    }

    fun applySpeaker(enabled: Boolean) {
        speakerOn = enabled
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audio?.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        audio?.isSpeakerphoneOn = enabled
    }

    LaunchedEffect(db) {
        val lockRef = db?.reference?.child("admin_security/lock")
        lockRef?.addValueEventListener(object : ValueEventListener {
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
                                senderAlias = child.child("senderAlias").getValue(String::class.java) ?: "Rider",
                                text = child.child("text").getValue(String::class.java).orEmpty(),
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
                            Icon(
                                Icons.Default.Call,
                                contentDescription = "Call Status",
                                tint = if (callIncoming) Color(0xFF69F0AE) else goldBright
                            )
                        }
                    }
                    TextButton(
                        onClick = {
                            if (adminMode) {
                                adminMode = false
                            } else if (adminUnlocked) {
                                adminMode = true
                            } else {
                                authError = ""
                                passwordInput = ""
                                showAdminAuthDialog = true
                            }
                        }
                    ) {
                        Text(if (adminMode) "RIDER" else "ADMIN", color = goldBright, fontWeight = FontWeight.Bold)
                    }
                    Box {
                        IconButton(onClick = { activeMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = gold)
                        }
                        DropdownMenu(expanded = activeMenu, onDismissRequest = { activeMenu = false }) {
                            if (adminMode) {
                                DropdownMenuItem(text = { Text("Subscription & UPI") }, onClick = { activeMenu = false; activeDialog = "plans" })
                                DropdownMenuItem(text = { Text("Broadcast Notice") }, onClick = { activeMenu = false; activeDialog = "broadcast" })
                                DropdownMenuItem(text = { Text("Group (24h)") }, onClick = { activeMenu = false; activeDialog = "group" })
                                DropdownMenuItem(text = { Text("Group Admin-Only: ${if (groupAdminOnly) "ON" else "OFF"}") }, onClick = { activeMenu = false; groupAdminOnly = !groupAdminOnly })
                                DropdownMenuItem(text = { Text("Ad Banner Toggle") }, onClick = { activeMenu = false; adEnabled = !adEnabled })
                            } else {
                                DropdownMenuItem(text = { Text("Subscription Plan") }, onClick = { activeMenu = false; activeDialog = "plans" })
                                DropdownMenuItem(text = { Text("History (12h)") }, onClick = { activeMenu = false; activeDialog = "history" })
                                DropdownMenuItem(text = { Text("Live Chat") }, onClick = { activeMenu = false; activeDialog = "group" })
                                DropdownMenuItem(text = { Text("Auto Accept") }, onClick = { activeMenu = false; rapidoAutoAccept = !rapidoAutoAccept })
                                DropdownMenuItem(text = { Text("Downloaded Apps Accessibility") }, onClick = { activeMenu = false; onOpenAccessibility() })
                                DropdownMenuItem(text = { Text("Display Over Apps") }, onClick = { activeMenu = false; onOpenOverlay() })
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (broadcastNotice.isNotBlank()) {
                Card3D(gold, panelBg) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Campaign, contentDescription = null, tint = goldBright)
                        Text(broadcastNotice, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            broadcastNotice = ""
                            db?.reference?.child("broadcast_notice")?.removeValue()
                        }) { Text("Clear", color = goldBright) }
                    }
                }
            }

            if (adEnabled) {
                Card3D(gold.copy(alpha = 0.7f), Color(0xFF201A0E)) {
                    Text(adText, color = goldBright, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }

            if (adminMode) {
                AdminDashboard(
                    gold = gold,
                    goldBright = goldBright,
                    panelBg = panelBg,
                    validityDays = validityDays,
                    paymentPendingCheck = paymentPendingCheck,
                    paymentBanner = paymentBanner,
                    onApprovePayment = {
                        validityDays += 30
                        paymentPendingCheck = false
                        paymentBanner = "Approved • Active"
                    },
                    onRejectPayment = {
                        paymentPendingCheck = false
                        paymentBanner = "Payment Rejected"
                    },
                    onStartOnlineCall = {
           
