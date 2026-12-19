package com.riderspecial.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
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
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.delay

private const val CHANNEL_ID = "captain_smart_alerts"
private const val TWELVE_HOURS_MS = 12L * 60L * 60L * 1000L
private const val TWENTY_FOUR_HOURS_MS = 24L * 60L * 60L * 1000L

data class GroupChatMsg(
    val senderAlias: String = "Rider",
    val text: String = "",
    val mediaType: String = "TEXT",
    val expiresAt: Long = 0L
)

data class RideHistoryEntry(
    val title: String,
    val status: String,
    val timestampMs: Long
)

data class MediaTransferState(
    val label: String,
    val progress: Float,
    val kbps: Int,
    val sentDone: Boolean,
    val cancelled: Boolean
)

class MainActivity : ComponentActivity() {

    private var pendingUploadCallback: ((Uri) -> Unit)? = null

    private val mediaPicker = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            pendingUploadCallback?.invoke(uri)
        }
        pendingUploadCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ensureAlertChannel()
        requestOptionalPermissions()

        val db = FirebaseDatabase.getInstance()
        val riderMobile = "9876543210"

        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0E1116)
                ) {
                    CaptainSmartProRoot(
                        db = db,
                        riderMobile = riderMobile,
                        onPickMedia = { mime, cb ->
                            pendingUploadCallback = cb
                            mediaPicker.launch(mime)
                        },
                        onOpenAccessibility = {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        onOpenOverlay = {
                            startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:$packageName")
                                )
                            )
                        },
                        onDirectCall = { mobile ->
                            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$mobile")))
                        },
                        onPushNotification = { title, body ->
                            postSystemAlert(title, body)
                        }
                    )
                }
            }
        }
    }

    private fun ensureAlertChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Captain Smart Pro Alerts",
                NotificationManager.IMPORTANCE_HIGH
            )
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(ch)
        }
    }

    private fun requestOptionalPermissions() {
        val perms = mutableListOf<String>()
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
                perms.add(Manifest.permission.READ_MEDIA_IMAGES)
            }
        }
        if (perms.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, perms.toTypedArray(), 202)
        }
    }

    private fun postSystemAlert(title: String, body: String) {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        mgr.notify((System.currentTimeMillis() % 100000).toInt(), notif)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CaptainSmartProRoot(
    db: FirebaseDatabase,
    riderMobile: String,
    onPickMedia: (String, (Uri) -> Unit) -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlay: () -> Unit,
    onDirectCall: (String) -> Unit,
    onPushNotification: (String, String) -> Unit
) {
    val ctx = LocalContext.current
    val gold = Color(0xFFD4AF37)
    val panelBg = Color(0xFF171C24)

    var adminMode by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var activeDialog by remember { mutableStateOf<String?>(null) }

    var validityDays by remember { mutableIntStateOf(14) }
    var paymentApproved by remember { mutableStateOf(false) }
    var paymentBanner by remember { mutableStateOf("Pending Verification") }

    var autoAcceptEnabled by remember { mutableStateOf(false) }
    var minFareInput by remember { mutableStateOf("80") }
    var maxKmInput by remember { mutableStateOf("12") }
    var lastRideStatus by remember { mutableStateOf("Waiting for ride ping...") }

    var adEnabled by remember { mutableStateOf(true) }
    var adText by remember { mutableStateOf("Dibrugarh Rider Fleet • QR Pass Active") }

    var callActive by remember { mutableStateOf(false) }
    var callRinging by remember { mutableStateOf(false) }
    var callSeconds by remember { mutableIntStateOf(0) }
    var speakerOn by remember { mutableStateOf(true) }
    var micMuted by remember { mutableStateOf(false) }
    var networkTag by remember { mutableStateOf("5G") }

    var transfer by remember { mutableStateOf<MediaTransferState?>(null) }
    var inboxBanner by remember { mutableStateOf("No new admin alerts") }
    var chatInput by remember { mutableStateOf("") }

    val groupMessages = remember { mutableStateListOf<GroupChatMsg>() }
    val adminSubmissions = remember { mutableStateListOf<String>() }
    val rideHistory = remember {
        mutableStateListOf(
            RideHistoryEntry("Chowkidinghee -> Boiragimoth", "Auto-Accepted", System.currentTimeMillis() - 3600_000L),
            RideHistoryEntry("ASTC Stand -> Milan Nagar", "Completed", System.currentTimeMillis() - 7200_000L)
        )
    }

    LaunchedEffect(callActive, callRinging) {
        while (callActive) {
            delay(1000L)
            if (!callRinging) {
                callSeconds += 1
            }
        }
    }

    fun setSpeaker(enabled: Boolean) {
        speakerOn = enabled
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        am.isSpeakerphoneOn = enabled
    }

    fun startOnlineCall(netLabel: String) {
        networkTag = netLabel
        callRinging = true
        callActive = true
        callSeconds = 0
        setSpeaker(true)
        db.reference.child("live_calls").child(riderMobile).setValue(
            mapOf(
                "status" to "RINGING",
                "network" to netLabel,
                "at" to System.currentTimeMillis()
            )
        )
        onPushNotification("Live Call", "Ringing ($netLabel)")
    }

    fun acceptCall() {
        callRinging = false
        callActive = true
        callSeconds = 0
        setSpeaker(true)
        db.reference.child("live_calls").child(riderMobile).child("status").setValue("CONNECTED")
    }

    fun endCall() {
        callActive = false
        callRinging = false
        callSeconds = 0
        db.reference.child("live_calls").child(riderMobile).child("status").setValue("ENDED")
    }

    fun startTransfer(label: String) {
        transfer = MediaTransferState(
            label = label,
            progress = 0.15f,
            kbps = 240,
            sentDone = false,
            cancelled = false
        )
    }

    DisposableEffect(riderMobile) {
        val now = System.currentTimeMillis()
        val adRef = db.reference.child("config").child("ad_banner")
        val adListener = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                adEnabled = s.child("enabled").getValue(Boolean::class.java) ?: adEnabled
                adText = s.child("text").getValue(String::class.java) ?: adText
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        adRef.addValueEventListener(adListener)

        val groupRef = db.reference.child("riders_group_24h").limitToLast(40)
        val groupListener = object : ChildEventListener {
            override fun onChildAdded(s: DataSnapshot, prev: String?) {
                val exp = s.child("expiresAt").getValue(Long::class.java) ?: 0L
                if (exp > System.currentTimeMillis()) {
                    groupMessages.add(
                        GroupChatMsg(
                            senderAlias = s.child("senderAlias").getValue(String::class.java) ?: "Rider",
                            text = s.child("text").getValue(String::class.java) ?: "",
                            mediaType = s.child("mediaType").getValue(String::class.java) ?: "TEXT",
                            expiresAt = exp
                        )
                    )
                }
            }
            override fun onChildChanged(s: DataSnapshot, prev: String?) {}
            override fun onChildRemoved(s: DataSnapshot) {}
            override fun onChildMoved(s: DataSnapshot, prev: String?) {}
            override fun onCancelled(error: DatabaseError) {}
        }
        groupRef.addChildEventListener(groupListener)

        val inboxRef = db.reference.child("admin_inbox").limitToLast(20)
        val inboxListener = object : ChildEventListener {
            override fun onChildAdded(s: DataSnapshot, prev: String?) {
                val exp = s.child("expiresAt").getValue(Long::class.java) ?: (now + TWELVE_HOURS_MS)
                if (exp <= System.currentTimeMillis()) return
                val sender = s.child("riderName").getValue(String::class.java) ?: "Rider"
                val type = s.child("type").getValue(String::class.java) ?: "MEDIA"
                inboxBanner = "$sender • $type (12h valid)"
                adminSubmissions.add(0, "$sender sent $type")
                if (adminMode) {
                    onPushNotification("Rider Alert", "$sender sent $type")
                }
            }
            override fun onChildChanged(s: DataSnapshot, prev: String?) {}
            override fun onChildRemoved(s: DataSnapshot) {}
            override fun onChildMoved(s: DataSnapshot, prev: String?) {}
            override fun onCancelled(error: DatabaseError) {}
        }
        inboxRef.addChildEventListener(inboxListener)

        onDispose {
            adRef.removeEventListener(adListener)
            groupRef.removeEventListener(groupListener)
            inboxRef.removeEventListener(inboxListener)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { adminMode = !adminMode },
                    colors = ButtonDefaults.buttonColors(containerColor = gold, contentColor = Color(0xFF120E06)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(if (adminMode) "ADMIN" else "RIDER", fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text("Captain Smart Pro", color = gold, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(
                        if (adminMode) "Admin Panel • Dibrugarh Fleet" else "$riderMobile • ${validityDays}d left",
                        color = Color(0xFFD6C7A3),
                        fontSize = 11.sp
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (callActive) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF16A34A))
                            .clickable { activeDialog = "call" }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        val timer = "${callSeconds / 60}:${(callSeconds % 60).toString().padStart(2, '0')}"
                        Text(
                            if (callRinging) "RING" else timer,
                            color = Color.White,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = gold)
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        if (!adminMode) {
                            DropdownMenuItem(
                                text = { Text("History (12h Rides)") },
                                onClick = { menuExpanded = false; activeDialog = "history" }
                            )
                            DropdownMenuItem(
                                text = { Text("Admin Call") },
                                onClick = { menuExpanded = false; activeDialog = "rider_call" }
                            )
                            DropdownMenuItem(
                                text = { Text("Refer & Earn") },
                                onClick = { menuExpanded = false; activeDialog = "refer" }
                            )
                            DropdownMenuItem(
                                text = { Text("Subscription Plan") },
                                onClick = { menuExpanded = false; activeDialog = "payment" }
                            )
                            DropdownMenuItem(
                                text = { Text("Riders Group (24h)") },
                                onClick = { menuExpanded = false; activeDialog = "group" }
                            )
                            DropdownMenuItem(
                                text = { Text("About") },
                                onClick = { menuExpanded = false; activeDialog = "about" }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("Subscription (+30 Days)") },
                                onClick = { menuExpanded = false; validityDays += 30 }
                            )
                            DropdownMenuItem(
                                text = { Text("Approve Payment & Open ID") },
                                onClick = {
                                    menuExpanded = false
                                    paymentApproved = true
                                    paymentBanner = "Payment Approved • ID Active"
                                }
                            )
                            Dropdo
