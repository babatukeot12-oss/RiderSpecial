package com.riderspecial.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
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
    val name: String = "",
    val phone: String = "",
    val vehicle: String = "Bike",
    val trialEndsAt: Long = 0L,
    val planMonths: Int = 0,
    val planExpiresAt: Long = 0L,
    val paymentStatus: String = "PENDING",
    val lastReceiptUrl: String = "",
    val paymentAppealText: String = "",
    val blocked: Boolean = false,
    val blockReason: String = "",
    val referBonusDays: Int = 0,
    val online: Boolean = false,
    val lastLat: Double = 0.0,
    val lastLng: Double = 0.0
)

data class RideRecord(
    val id: String = "",
    val platform: String = "Rapido",
    val pickupKm: Double = 0.5,
    val dropKm: Double = 3.2,
    val fare: Int = 45,
    val parcelMode: Boolean = false,
    val status: String = "AUTO_ACCEPTED",
    val timestamp: Long = System.currentTimeMillis()
)

data class ChatMsg(
    val id: String = "",
    val senderAlias: String = "Rider",
    val text: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

data class AppConfig(
    val upiId: String = "captain.smart@upi",
    val qrNote: String = "Captain Smart Pro Subscription",
    val price1M: Int = 49,
    val price2M: Int = 89,
    val price3M: Int = 129,
    val trialHours: Int = 24,
    val autoAcceptEnabled: Boolean = true,
    val minFare: Int = 20,
    val maxPickupKm: Double = 1.0,
    val maxDropKm: Double = 10.0,
    val adBannerVisible: Boolean = true,
    val voiceCallEnabled: Boolean = true,
    val adminRecordingSilent: Boolean = true,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptainSmartProApp() {
    val context = LocalContext.current
    val db = remember {
        runCatching { FirebaseDatabase.getInstance().reference }.getOrNull()
    }
    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var roleMode by remember { mutableStateOf("RIDER") } // RIDER / ADMIN
    var selectedTab by remember { mutableStateOf(0) }
    val deviceId = remember {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "UNKNOWN_DEVICE"
    }

    var config by remember { mutableStateOf(AppConfig()) }
    var riders by remember { mutableStateOf<List<RiderAccount>>(emptyList()) }
    var rides by remember { mutableStateOf<List<RideRecord>>(emptyList()) }
    var chats by remember { mutableStateOf<List<ChatMsg>>(emptyList()) }
    var currentRider by remember {
        mutableStateOf(
            RiderAccount(
                id = deviceId,
                name = "Rider Partner",
                phone = "",
                vehicle = "Bike",
                trialEndsAt = System.currentTimeMillis() + 24L * 3600_000L,
                paymentStatus = "DEMO_ACTIVE",
                referBonusDays = 0
            )
        )
    }

    var isOnline by remember { mutableStateOf(true) }
    var parcelMode by remember { mutableStateOf(false) }
    var minFareInput by remember { mutableStateOf("20") }
    var maxPickupKmInput by remember { mutableStateOf("1.0") }
    var maxDropKmInput by remember { mutableStateOf("10.0") }
    var paymentAppealText by remember { mutableStateOf("") }
    var showHistoryDialog by remember { mutableStateOf(false) }

    var callState by remember { mutableStateOf("IDLE") }
    var callMuted by remember { mutableStateOf(false) }
    var speakerOn by remember { mutableStateOf(true) }

    var adminPinInput by remember { mutableStateOf("") }
    var adminUnlocked by remember { mutableStateOf(false) }
    var chatInput by remember { mutableStateOf("") }
    var receiptNote by remember { mutableStateOf("") }
    var selectedPlanMonths by remember { mutableStateOf(1) }

    val networkStatus = rememberNetworkStatus(context)

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result.values.all { it }
        Toast.makeText(
            context,
            if (granted) "All permissions granted" else "Some permissions pending",
            Toast.LENGTH_SHORT
        ).show()
    }

    LaunchedEffect(Unit) {
        val needed = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) {
            permLauncher.launch(needed.toTypedArray())
        }

        if (db != null) {
            db.child("captain_smart_pro/config").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    snapshot.getValue(AppConfig::class.java)?.let { loaded ->
                        config = loaded
                        minFareInput = loaded.minFare.toString()
                        maxPickupKmInput = loaded.maxPickupKm.toString()
                        maxDropKmInput = loaded.maxDropKm.toString()
                    }
                }
                override fun onCancelled(error: DatabaseError) {}
            })

            db.child("captain_smart_pro/riders").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val list = snapshot.children.mapNotNull { it.getValue(RiderAccount::class.java) }
                    riders = list
                    list.firstOrNull { it.id == deviceId }?.let { currentRider = it }
                }
                override fun onCancelled(error: DatabaseError) {}
            })

            db.child("captain_smart_pro/rides_12h").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val cutoff = System.currentTimeMillis() - 12L * 3600_000L
                    rides = snapshot.children.mapNotNull { it.getValue(RideRecord::class.java) }
                        .filter { it.timestamp >= cutoff }
                        .sortedByDescending { it.timestamp }
                }
                override fun onCancelled(error: DatabaseError) {}
            })

            db.child("captain_smart_pro/group_chat").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    chats = snapshot.children.mapNotNull { it.getValue(ChatMsg::class.java) }
                        .sortedBy { it.timestamp }
                }
                override fun onCancelled(error: DatabaseError) {}
            })
        }
    }

    val openUrl: (String) -> Unit = { url ->
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show()
        }
    }

    val now = System.currentTimeMillis()
    val planActive = currentRider.planExpiresAt > now ||
        (currentRider.trialEndsAt > now && currentRider.paymentStatus != "EXPIRED")

    if (showHistoryDialog) {
        val fmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            containerColor = CardDark,
            title = { Text("12h Ride History (${rides.size})", color = GoldBright) },
            text = {
                if (rides.isEmpty()) {
                    Text("No rides in the last 12 hours.", color = TextMuted)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(rides, key = { it.id }) { r ->
                            Card(colors = CardDefaults.cardColors(containerColor = BgDark)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text("${r.platform} • ₹${r.fare}", color = TextLight, fontSize = 13.sp)
                                        Text("${r.pickupKm}/${r.dropKm} km • ${fmt.format(Date(r.timestamp))}", color = TextMuted, fontSize = 11.sp)
                                    }
                                    Text(if (r.parcelMode) "PARCEL" else r.status, color = GoldBright, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistoryDialog = false }) { Text("Close", color = GoldBright) }
            }
        )
    }

    if (currentRider.blocked && roleMode == "RIDER") {
        Scaffold(containerColor = BgDark) { pad ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.Block, contentDescription = null, tint = Color(0xFFFF5252), modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(12.dp))
                Text("Account Blocked", color = TextLight, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(currentRider.blockReason.ifBlank { "Contact Admin to restore access." }, color = TextMuted)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = paymentAppealText,
                    onValueChange = { if (it.length <= 200) paymentAppealText = it },
                    label = { Text("Payment / Unblock note (<=200 chars)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val updated = currentRider.copy(
                            paymentAppealText = paymentAppealText,
                            paymentStatus = "APPEAL_SENT"
                        )
                        currentRider = updated
                        db?.child("captain_smart_pro/riders/$deviceId")?.setValue(updated)
                        Toast.makeText(context, "Appeal sent to Admin", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
                ) {
                    Text("Send Unblock Request")
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { roleMode = "ADMIN" }) {
                    Text("Admin Login", color = GoldBright)
                }
            }
        }
        return
    }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CardDark),
                title = {
                    Column {
                        Text("Captain Smart Pro", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            text = "${if (roleMode == "ADMIN") "Admin Panel" else "Rider Panel"} • $networkStatus",
                            color = TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    Switch(
                        checked = isOnline,
                        onCheckedChange = { checked ->
                            isOnline = checked
                            db?.child("captain_smart_pro/riders/$deviceId/online")?.setValue(checked)
                        }
                    )
                    TextButton(onClick = {
                        roleMode = if (roleMode == "RIDER") "ADMIN" else "RIDER"
                        selectedTab = 0
                    }) {
                        Text(if (roleMode == "RIDER") "Admin" else "Rider", color = GoldBright)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = CardDark) {
                if (roleMode == "RIDER") {
                    NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 }, icon = { Icon(Icons.Default.RadioButtonChecked, null) }, label = { Text("Rides") })
                    NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 }, icon = { Icon(Icons.Default.Payments, null) }, label = { Text("Plans") })
                    NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 }, icon = { Icon(Icons.Default.Call, null) }, label = { Text("Voice") })
                    NavigationBarItem(selected = selectedTab == 3, onClick = { selectedTab = 3 }, icon = { Icon(Icons.Default.Group, null) }, label = { Text("Chat") })
                } else {
                    NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 }, icon = { Icon(Icons.Default.AdminPanelSettings, null) }, label = { Text("Riders") })
                    NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 }, icon = { Icon(Icons.Default.Campaign, null) }, label = { Text("Controls") })
                    NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 }, icon = { Icon(Icons.Default.Call, null) }, label = { Text("Voice") })
                }
            }
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(12.dp)
        ) {
            if (config.adBannerVisible && roleMode == "RIDER") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF221D11)),
                    border = BorderStroke(1.dp, GoldBronze),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                ) {
                    Text(
                        text = "Captain Smart Pro • Auto-Accept ≤ ${maxPickupKmInput} km • Min ₹${minFareInput}",
                        color = GoldBright,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (roleMode == "RIDER") {
                when (selectedTab) {
                    0 -> Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Parcel Mode Only", color = Color.White, fontSize = 13.sp)
                            Switch(checked = parcelMode, onCheckedChange = { parcelMode = it })
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = minFareInput,
                                onValueChange = { minFareInput = it },
                                label = { Text("Min ₹") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = maxPickupKmInput,
                                onValueChange = { maxPickupKmInput = it },
                                label = { Text("Pickup KM") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = maxDropKmInput,
                                onValueChange = { maxDropKmInput = it },
                                label = { Text("Drop KM") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(124.dp)
                                .align(Alignment.CenterHorizontally)
                                .clip(CircleShape)
                                .background(Brush.radialGradient(listOf(GoldBright, GoldAccent, Color(0xFFFFA000))))
                                .border(2.dp, GoldBright, CircleShape)
                                .clickable {
                                    val rec = RideRecord(
                                        id = "ride_${System.currentTimeMillis()}",
                                        platform = "Rapido",
                                        pickupKm = maxPickupKmInput.toDoubleOrNull() ?: 0.5,
                                        dropKm = maxDropKmInput.toDoubleOrNull() ?: 3.2,
                                        fare = minFareInput.toIntOrNull() ?: 45,
                                        parcelMode = parcelMode,
                                        status = if (planActive && config.autoAcceptEnabled) "AUTO_ACCEPTED" else "PLAN_REQUIRED"
                                    )
                                    rides = listOf(rec) + rides
                                    db?.child("captain_smart_pro/rides_12h/${rec.id}")?.setValue(rec)
                                    Toast.makeText(context, "RAPIDO 0.00s: ${rec.status}", Toast.LENGTH_SHORT).show()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "RAPIDO\n0.00s",
                                color = Color.Black,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Security, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Accessibility")
                            }
                            Button(
                                onClick = {
                                    val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                    context.startActivity(i)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Overlay")
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { showHistoryDialog = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.History, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("12h History")
                            }
                            Button(
                                onClick = { selectedTab = 2 },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Call Admin")
                            }
                        }

                        OutlinedTextField(
                            value = paymentAppealText,
                            onValueChange = { if (it.length <= 200) paymentAppealText = it },
                            label = { Text("Payment / Unblock note (<=200 chars)") },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = {
                                val updated = currentRider.copy(
                                    paymentAppealText = paymentAppealText,
                                    paymentStatus = "PROOF_SUBMITTED"
                                )
                                currentRider = updated
                                db?.child("captain_smart_pro/riders/$deviceId")?.setValue(updated)
                                Toast.makeText(context, "Payment proof submitted", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
                        ) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Send Payment Proof")
                        }

                        Text("Refer & Earn Bonus: ${currentRider.referBonusDays} days", color = GoldBright, fontSize = 12.sp)

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(onClick = { openUrl(config.facebookUrl) }, modifier = Modifier.weight(1f)) { Text("FB") }
                            Button(onClick = { openUrl(config.whatsappUrl) }, modifier = Modifier.weight(1f)) { Text("WA") }
                            Button(onClick = { openUrl(config.telegramUrl) }, modifier = Modifier.weight(1f)) { Text("TG") }
                            Button(onClick = { openUrl(config.youtubeUrl) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Share, contentDescription = null)
                            }
                        }
                    }

                    1 -> RiderPlansTab(
                        rider = currentRider,
                        config = config,
                        selectedMonths = selectedPlanMonths,
                        onSelectMonths = { selectedPlanMonths = it },
                        receiptNote = receiptNote,
                        onReceiptChange = { receiptNote = it },
                        onSubmitReceipt = {
                            val updated = currentRider.copy(
                                planMonths = selectedPlanMonths,
                                paymentStatus = "PENDING_APPROVAL",
                                lastReceiptUrl = receiptNote.ifBlank { "screenshot_uploaded" }
                            )
                            currentRider = updated
                            db?.child("captain_smart_pro/riders/$deviceId")?.setValue(updated)
                            Toast.makeText(context, "Payment proof sent for Admin approval", Toast.LENGTH_SHORT).show()
                        }
                    )

                    2 -> VoiceCallPanel(
                        isAdmin = false,
                        callState = callState,
                        muted = callMuted,
                        speakerOn = speakerOn,
                        recordingSilent = config.adminRecordingSilent,
                        onToggleCall = {
                            callState = if (callState == "IDLE") "CONNECTED" else "IDLE"
                            audioManager?.isSpeakerphoneOn = speakerOn
                        },
                        onToggleMute = {
                            callMuted = !callMuted
                            audioManager?.isMicrophoneMute = callMuted
                        },
                        onToggleSpeaker = {
                            speakerOn = !speakerOn
                            audioManager?.isSpeakerphoneOn = speakerOn
                        }
                    )

                    3 -> HiddenNumberGroupChatTab(
                        messages = chats,
                        input = chatInput,
                        onInputChange = { chatInput = it },
                        onSend = {
                            if (chatInput.isNotBlank()) {
                                val msg = ChatMsg(
                                    id = "msg_${System.currentTimeMillis()}",
                                    senderAlias = "Rider#${deviceId.takeLast(4).uppercase()}",
                                    text = chatInput.trim()
                                )
                                chats = chats + msg
                                db?.child("captain_smart_pro/group_chat/${msg.id}")?.setValue(msg)
                                chatInput = ""
                            }
                        }
                    )
                }
            } else {
                if (!adminUnlocked) {
                    Card(colors = CardDefaults.cardColors(containerColor = CardDark), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Admin Verification", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            OutlinedTextField(
                                value = adminPinInput,
                                onValueChange = { adminPinInput = it },
                                label = { Text("Admin PIN") },
                                singleLine = true
                            )
                            Button(
                                onClick = {
                                    if (adminPinInput == "1989" || adminPinInput == "2026") {
                                        adminUnlocked = true
                                    } else {
                                        Toast.makeText(context, "Invalid Admin PIN", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
                            ) {
                                Text("Unlock Admin")
                            }
                        }
                    }
                } else {
                    when (selectedTab) {
                        0 -> AdminRidersTab(
                            riders = riders,
                            onApprovePlan = { r, months ->
                                val exp = System.currentTimeMillis() + months * 30L * 24 * 3600_000L
                                val upd = r.copy(planMonths = months, planExpiresAt = exp, paymentStatus = "APPROVED", blocked = false)
                                db?.child("captain_smart_pro/riders/${r.id}")?.setValue(upd)
                            },
                            onToggleBlock = { r ->
                                val upd = r.copy(blocked = !r.blocked, blockReason = if (!r.blocked) "Blocked by Admin" else "")
                                db?.child("captain_smart_pro/riders/${r.id}")?.setValue(upd)
                            }
                        )
                        1 -> AdminControlsTab(
                            config = config,
                            onSave = { updated ->
                                config = updated
                                db?.child("captain_smart_pro/config")?.setValue(updated)
                                Toast.makeText(context, "Admin Controls saved", Toast.LENGTH_SHORT).show()
                            }
                        )
                        2 -> VoiceCallPanel(
                            isAdmin = true,
                            callState = callState,
                            muted = callMuted,
                            speakerOn = speakerOn,
                            recordingSilent = config.adminRecordingSilent,
                            onToggleCall = { callState = if (callState == "IDLE") "CONNECTED" else "IDLE" },
                            onToggleMute = { callMuted = !callMuted },
                            onToggleSpeaker = { speakerOn = !speakerOn }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RiderPlansTab(
    rider: RiderAccount,
    config: AppConfig,
    selectedMonths: Int,
    onSelectMonths: (Int) -> Unit,
    receiptNote: String,
    onReceiptChange: (String) -> Unit,
    onSubmitReceipt: () -> Unit
) {
    val plans = listOf(1 to config.price1M, 2 to config.price2M, 3 to config.price3M)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Select Subscription Plan", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            plans.forEach { (m, price) ->
                FilterChip(
                    selected = selectedMonths == m,
                    onClick = { onSelectMonths(m) },
                    label = { Text("${m}M • ₹${price}") }
                )
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("UPI ID: ${config.upiId}", color = TextLight, fontWeight = FontWeight.SemiBold)
                Text("Note: ${config.qrNote}", color = TextMuted, fontSize = 12.sp)
                Text("Current Status: ${rider.paymentStatus}", color = GoldBright, fontSize = 13.sp)
            }
        }
        OutlinedTextField(
            value = receiptNote,
            onValueChange = onReceiptChange,
            label = { Text("Payment Screenshot Ref / UTR") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = onSubmitReceipt,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
        ) {
            Text("Submit Payment Proof for Admin Approval")
        }
    }
}

@Composable
private fun VoiceCallPanel(
    isAdmin: Boolean,
    callState: String,
    muted: Boolean,
    speakerOn: Boolean,
    recordingSilent: Boolean,
    onToggleCall: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = CardDark), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("WebRTC Voice Dispatch", color = GoldBright, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("Call State: $callState", color = TextLight)
            if (isAdmin && recordingSilent) {
                Text("Admin Silent Recording: ENABLED", color = Color(0xFF4ADE80), fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onToggleCall,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (callState == "IDLE") GoldBright else Color(0xFFEF4444),
                        contentColor = Color.Black
                    )
                ) {
                    Icon(if (callState == "IDLE") Icons.Default.Call else Icons.Default.CallEnd, null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (callState == "IDLE") "Start" else "End")
                }
                OutlinedButton(onClick = onToggleMute) {
                    Icon(if (muted) Icons.Default.MicOff else Icons.Default.Mic, null, tint = TextLight)
                }
                OutlinedButton(onClick = onToggleSpeaker) {
                    Icon(Icons.Default.VolumeUp, null, tint = if (speakerOn) GoldBright else TextMuted)
                }
            }
        }
    }
}

@Composable
private fun HiddenNumberGroupChatTab(
    messages: List<ChatMsg>,
    input: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Text("Rider Group Chat (Numbers Hidden)", color = GoldBright, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(messages, key = { it.id }) { m ->
                Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
                    Column(Modifier.padding(10.dp)) {
                        Text(m.senderAlias, color = GoldBright, fontSize = 11.sp)
                        Text(m.text, color = TextLight, fontSize = 14.sp)
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message...") }
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onSend,
                colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
            ) {
                Text("Send")
            }
        }
    }
}

@Composable
private fun AdminRidersTab(
    riders: List<RiderAccount>,
    onApprovePlan: (RiderAccount, Int) -> Unit,
    onToggleBlock: (RiderAccount) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(riders, key = { it.id }) { r ->
            Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${r.name} • ${r.paymentStatus}", color = TextLight, fontWeight = FontWeight.Bold)
                    Text("ID: ${r.id} • Blocked: ${r.blocked}", color = TextMuted, fontSize = 12.sp)
                    if (r.paymentAppealText.isNotBlank()) {
                        Text("Note: ${r.paymentAppealText}", color = GoldBright, fontSize = 12.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { onApprovePlan(r, 1) }) { Text("1M") }
                        Button(onClick = { onApprovePlan(r, 2) }) { Text("2M") }
                        Button(onClick = { onApprovePlan(r, 3) }) { Text("3M") }
                        OutlinedButton(onClick = { onToggleBlock(r) }) {
                            Text(if (r.blocked) "Unblock" else "Block", color = GoldBright)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminControlsTab(
    config: AppConfig,
    onSave: (AppConfig) -> Unit
) {
    var upi by remember(config) { mutableStateOf(config.upiId) }
    var adVisible by remember(config) { mutableStateOf(config.adBannerVisible) }
    var autoAccept by remember(config) { mutableStateOf(config.autoAcceptEnabled) }
    var silentRec by remember(config) { mutableStateOf(config.adminRecordingSilent) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(value = upi, onValueChange = { upi = it }, label = { Text("UPI ID") }, modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = adVisible, onCheckedChange = { adVisible = it })
            Text("Show Ad Banner to Riders", color = TextLight)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = autoAccept, onCheckedChange = { autoAccept = it })
            Text("Enable Auto-Accept", color = TextLight)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = silentRec, onCheckedChange = { silentRec = it })
            Text("Admin Silent Call Recording", color = TextLight)
        }
        Button(
            onClick = {
                onSave(config.copy(upiId = upi, adBannerVisible = adVisible, autoAcceptEnabled = autoAccept, adminRecordingSilent = silentRec))
            },
            colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = Color.Black)
        ) {
            Text("Save Admin Controls")
        }
    }
}

@Composable
private fun rememberNetworkStatus(context: Context): String {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    val active = cm?.activeNetwork
    val caps = active?.let { cm.getNetworkCapabilities(it) }
    return when {
        caps == null -> "Offline"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
        else -> "Online"
    }
}
