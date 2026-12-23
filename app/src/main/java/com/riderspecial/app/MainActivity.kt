package com.riderspecial.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import java.io.OutputStream
import java.util.concurrent.TimeUnit

// ---- Colors (Light + Gold premium look, no "3D" text on UI) ----
private val GoldPrimary = Color(0xFFD4AF37)
private val GoldSoft = Color(0xFFFFF8E1)
private val NavyDark = Color(0xFF0E1A33)
private val NavyCard = Color(0xFF17284B)
private val LockedGray = Color(0xFF4A5568)

enum class MediaKind { TEXT, PHOTO, VIDEO, AUDIO_REC, AUDIO_CALL }
enum class VehicleType(val label: String) {
    BIKE("Bike"), SCOOTY("Scooty"), EV_SCOOTY("EV Scooty"), AUTO("Auto"), CAB("Cab"), E_RICKSHAW("E-Rickshaw")
}

data class RiderRecord(
    val id: String,
    val name: String,
    val phone: String,
    val vehicle: VehicleType,
    val isOnline: Boolean,
    val isPaymentApproved: Boolean,
    val validityDays: Int,
    val gpsText: String,
    val referralBonusDays: Int = 0
)

data class ChatEntry(
    val id: String,
    val senderName: String,
    val senderPhone: String,
    val vehicle: VehicleType,
    val isOnline: Boolean,
    val isGroup: Boolean,
    val kind: MediaKind,
    val content: String,
    val mediaResId: Int? = null,
    val createdAtMillis: Long,
    val paymentStatus: String? = null
)

object AdminPolicyEngine {
    // -10 डालने पर 100 दिन का 90 दिन हो जाएगा; 0 से नीचे नहीं जाएगा
    fun adjustValidityDays(currentDays: Int, deltaDays: Int): Int =
        (currentDays + deltaDays).coerceAtLeast(0)

    fun isRiderActive(rider: RiderRecord): Boolean =
        rider.isPaymentApproved && rider.validityDays > 0

    // Live Chat: 12h | Group Chat: 24h
    fun expiryWindowMillis(isGroup: Boolean): Long =
        TimeUnit.HOURS.toMillis(if (isGroup) 24L else 12L)

    fun isEntryExpired(entry: ChatEntry, nowMillis: Long): Boolean =
        (nowMillis - entry.createdAtMillis) >= expiryWindowMillis(entry.isGroup)

    // Referral bonus: referrer + referee + admin-configured free days
    fun applyReferralBonus(
        referrer: RiderRecord,
        newRider: RiderRecord,
        referrerBonus: Int,
        newRiderBonus: Int,
        adminFreeDays: Int
    ): Pair<RiderRecord, RiderRecord> {
        val updatedReferrer = referrer.copy(
            validityDays = adjustValidityDays(referrer.validityDays, referrerBonus),
            referralBonusDays = referrer.referralBonusDays + referrerBonus
        )
        val updatedNewRider = newRider.copy(
            validityDays = adjustValidityDays(newRider.validityDays, newRiderBonus + adminFreeDays),
            referralBonusDays = newRider.referralBonusDays + newRiderBonus
        )
        return updatedReferrer to updatedNewRider
    }
}

private fun saveBitmapToGallery(context: Context, bitmap: Bitmap, displayName: String): Boolean {
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$displayName.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CaptainSmartPro")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri: Uri? = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { out: OutputStream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            }
            true
        } else false
    } catch (_: Exception) {
        false
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                CaptainSmartProRoot()
            }
        }
    }
}

@Composable
fun CaptainSmartProRoot() {
    val context = LocalContext.current
    val nowMillis = remember { System.currentTimeMillis() }

    var isAdminMode by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf(0) } // 0=Home, 1=Group, 2=LiveChat, 3=AdminAll/Referral
    var adminPresenceFilter by remember { mutableStateOf("ALL") } // ALL, ONLINE, OFFLINE

    // Admin-configurable referral & bonus settings (syncs immediately to rider state)
    var referrerBonusDays by remember { mutableIntStateOf(7) }
    var newRiderBonusDays by remember { mutableIntStateOf(5) }
    var adminFreeDaysInput by remember { mutableStateOf("0") }
    var customDaysInput by remember { mutableStateOf("-10") }

    var riders by remember {
        mutableStateOf(
            listOf(
                RiderRecord("1", "Rahul Roy", "9954012345", VehicleType.BIKE, true, false, 0, "27.4732, 94.9387"),
                RiderRecord("2", "Amit Das", "+919387690483", VehicleType.BIKE, true, true, 100, "27.4810, 94.9120"),
                RiderRecord("3", "Dipak Bora", "6294914051", VehicleType.AUTO, false, true, 25, "27.4655, 94.9401")
            )
        )
    }
    var selectedRiderId by remember { mutableStateOf("1") }
    val currentRider = riders.firstOrNull { it.id == selectedRiderId } ?: riders.first()
    val riderActive = AdminPolicyEngine.isRiderActive(currentRider)

    // Rider operational toggles (HARD-LOCKED when !riderActive)
    var autoAcceptOn by remember { mutableStateOf(false) }
    var gpsLiveOn by remember { mutableStateOf(false) }
    var parcelOnlyOn by remember { mutableStateOf(false) }
    var ttsAlertsOn by remember { mutableStateOf(true) }

    var messages by remember {
        mutableStateOf(
            listOf(
                ChatEntry(
                    "m1", "Admin", "ADMIN", VehicleType.CAB, true,
                    isGroup = false, kind = MediaKind.TEXT,
                    content = "Payment proof bhejein, approve hote hi plan chalu hoga.",
                    createdAtMillis = nowMillis - TimeUnit.HOURS.toMillis(2)
                ),
                ChatEntry(
                    "m2", "Rahul Roy", "9954012345", VehicleType.BIKE, true,
                    isGroup = false, kind = MediaKind.PHOTO,
                    content = "1 Month Plan (₹49) Proof",
                    mediaResId = android.R.drawable.ic_menu_gallery,
                    createdAtMillis = nowMillis - TimeUnit.HOURS.toMillis(1),
                    paymentStatus = "PENDING"
                ),
                ChatEntry(
                    "g1", "Amit Das", "+919387690483", VehicleType.BIKE, true,
                    isGroup = true, kind = MediaKind.TEXT,
                    content = "Dibrugarh side order fast aa rahe hain.",
                    createdAtMillis = nowMillis - TimeUnit.HOURS.toMillis(5)
                )
            )
        )
    }

    var draftText by remember { mutableStateOf("") }
    var pendingDownloadEntry by remember { mutableStateOf<ChatEntry?>(null) }

    // Auto-purge expired entries (12h live, 24h group)
    val validMessages = remember(messages, nowMillis) {
        messages.filterNot { AdminPolicyEngine.isEntryExpired(it, nowMillis) }
    }

    // Enforce hard lock if plan expires or is unapproved
    LaunchedEffect(riderActive) {
        if (!riderActive) {
            autoAcceptOn = false
            gpsLiveOn = false
            parcelOnlyOn = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyDark)
            .padding(12.dp)
    ) {
        // Top Header: Mode Switch + Online/Offline Counts
        val onlineCount = riders.count { it.isOnline }
        val offlineCount = riders.count { !it.isOnline }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Captain Smart Pro", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(
                    if (isAdminMode) "Admin Control • Online $onlineCount | Offline $offlineCount"
                    else "${currentRider.name} • ${currentRider.validityDays}d left",
                    color = Color.White,
                    fontSize = 12.sp
                )
            }
            Button(
                onClick = { isAdminMode = !isAdminMode },
                colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = NavyDark)
            ) {
                Text(if (isAdminMode) "Rider View" else "Admin", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(8.dp))

        // Renewal / Lock Banner (No "3D" word shown)
        if (!isAdminMode && !riderActive) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF7C2D12), GoldPrimary.copy(alpha = 0.35f))))
                    .border(1.dp, GoldPrimary, RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                Column {
                    Text("Recharge / Subscription Required", color = GoldSoft, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        "Plan khatam ya approve nahi hua hai. Sabhi buttons lock hain; Live Chat se payment bhej kar approve karwayein.",
                        color = Color.White,
                        fontSize = 12.sp
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // Navigation Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Home", "Group", "Live Chat", "Admin / Referral").forEachIndexed { idx, title ->
                FilterChip(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    label = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Body
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeTab) {
                0 -> RiderHomePanel(
                    rider = currentRider,
                    active = riderActive,
                    autoAcceptOn = autoAcceptOn,
                    gpsLiveOn = gpsLiveOn,
                    parcelOnlyOn = parcelOnlyOn,
                    ttsAlertsOn = ttsAlertsOn,
                    onToggleAuto = {
                        if (!riderActive) Toast.makeText(context, "Plan recharge karein", Toast.LENGTH_SHORT).show()
                        else autoAcceptOn = !autoAcceptOn
                    },
                    onToggleGps = {
                        if (!riderActive) Toast.makeText(context, "Plan recharge karein", Toast.LENGTH_SHORT).show()
                        else gpsLiveOn = !gpsLiveOn
                    },
                    onToggleParcel = {
                        if (!riderActive) Toast.makeText(context, "Plan recharge karein", Toast.LENGTH_SHORT).show()
                        else parcelOnlyOn = !parcelOnlyOn
                    },
                    onToggleTts = { ttsAlertsOn = !ttsAlertsOn },
                    onOpenSocial = { pkgOrUrl ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(pkgOrUrl)))
                        }
                    }
                )

                1 -> GroupChatPanel(
                    isAdminMode = isAdminMode,
                    riderActive = riderActive,
                    onlineRiders = riders.filter { it.isOnline },
                    entries = validMessages.filter { it.isGroup },
                    onRequestDownload = { pendingDownloadEntry = it }
                )

                2 -> LiveChatPanel(
                    rider = currentRider,
                    isAdminMode = isAdminMode,
                    entries = validMessages.filter { !it.isGroup },
                    draftText = draftText,
                    onDraftChange = { draftText = it },
                    onSendText = {
                        if (draftText.isNotBlank()) {
                            messages = messages + ChatEntry(
                                id = "msg_${System.currentTimeMillis()}",
                                senderName = if (isAdminMode) "Admin" else currentRider.name,
                                senderPhone = if (isAdminMode) "ADMIN" else currentRider.phone,
                                vehicle = currentRider.vehicle,
                                isOnline = currentRider.isOnline,
                                isGroup = false,
                                kind = MediaKind.TEXT,
                                content = draftText.trim(),
                                createdAtMillis = System.currentTimeMillis()
                            )
                            draftText = ""
                        }
                    },
                    onSendProofPhoto = {
                        messages = messages + ChatEntry(
                            id = "p_${System.currentTimeMillis()}",
                            senderName = currentRider.name,
                            senderPhone = currentRider.phone,
                            vehicle = currentRider.vehicle,
                            isOnline = currentRider.isOnline,
                            isGroup = false,
                            kind = MediaKind.PHOTO,
                            content = "Payment Receipt / Photo",
                            mediaResId = android.R.drawable.ic_menu_gallery,
                            createdAtMillis = System.currentTimeMillis(),
                            paymentStatus = "PENDING"
                        )
                    },
                    onTriggerAudioCall = {
                        Toast.makeText(context, "Audio Call connected (Online)", Toast.LENGTH_SHORT).show()
                    },
                    onRequestDownload = { pendingDownloadEntry = it }
                )

                else -> AdminManagementPanel(
                    riders = riders,
                    filter = adminPresenceFilter,
                    onFilterChange = { adminPresenceFilter = it },
                    selectedRider = currentRider,
                    onSelectRider = { selectedRiderId = it },
                    customDaysInput = customDaysInput,
                    onCustomDaysChange = { customDaysInput = it },
                    referrerBonusDays = referrerBonusDays,
                    newRiderBonusDays = newRiderBonusDays,
                    adminFreeDaysInput = adminFreeDaysInput,
                    onAdminFreeDaysChange = { adminFreeDaysInput = it },
                    onAdjustDays = { delta ->
                        riders = riders.map { r ->
                            if (r.id == currentRider.id) r.copy(validityDays = AdminPolicyEngine.adjustValidityDays(r.validityDays, delta))
                            else r
                        }
                    },
                    onApprove = {
                        riders = riders.map { r ->
                            if (r.id == currentRider.id) {
                                val nextDays = if (r.validityDays <= 0) 30 else r.validityDays
                                r.copy(isPaymentApproved = true, validityDays = nextDays)
                            } else r
                        }
                        Toast.makeText(context, "Approved & active", Toast.LENGTH_SHORT).show()
                    },
                    onApplyReferral = {
                        val freeDays = adminFreeDaysInput.toIntOrNull() ?: 0
                        val target = riders.firstOrNull { it.id != currentRider.id } ?: currentRider
                        val (updRef, updNew) = AdminPolicyEngine.applyReferralBonus(
                            currentRider, target, referrerBonusDays, newRiderBonusDays, freeDays
                        )
                        riders = riders.map {
                            when (it.id) {
                                updRef.id -> updRef
                                updNew.id -> updNew
                                else -> it
                            }
                        }
                        Toast.makeText(context, "Referral & free days applied", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }

    // Download-only dialog (NO zoom viewer to prevent hang/crash)
    pendingDownloadEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDownloadEntry = null },
            title = { Text("Download Media") },
            text = {
                Text(
                    if (entry.isGroup) "Group media (24h window): Unlimited downloads allowed."
                    else "Live chat media (12h window): Unlimited downloads allowed."
                )
            },
            confirmButton = {
                Button(onClick = {
                    val bmp = BitmapFactory.decodeResource(
                        context.resources,
                        entry.mediaResId ?: android.R.drawable.ic_menu_gallery
                    )
                    val ok = saveBitmapToGallery(context, bmp, "CSP_${entry.id}")
                    Toast.makeText(
                        context,
                        if (ok) "Saved to Gallery" else "Download failed",
                        Toast.LENGTH_SHORT
                    ).show()
                    pendingDownloadEntry = null
                }) {
                    Text("Download")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDownloadEntry = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun RiderHomePanel(
    rider: RiderRecord,
    active: Boolean,
    autoAcceptOn: Boolean,
    gpsLiveOn: Boolean,
    parcelOnlyOn: Boolean,
    ttsAlertsOn: Boolean,
    onToggleAuto: () -> Unit,
    onToggleGps: () -> Unit,
    onToggleParcel: () -> Unit,
    onToggleTts: () -> Unit,
    onOpenSocial: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Controls: strictly locked when !active
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            LockableControlCard("AUTO ACCEPT", autoAcceptOn, active, Modifier.weight(1f), onToggleAuto)
            LockableControlCard("GPS LIVE", gpsLiveOn, active, Modifier.weight(1f), onToggleGps)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            LockableControlCard("PARCEL ONLY", parcelOnlyOn, active, Modifier.weight(1f), onToggleParcel)
            LockableControlCard("VOICE TTS", ttsAlertsOn, true, Modifier.weight(1f), onToggleTts)
        }

        Spacer(Modifier.weight(1f))

        // Compact bottom social bar (small icons, no "3D" text)
        Text("Connect", color = GoldSoft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(NavyCard)
                .padding(vertical = 8.dp, horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                "FB" to "https://facebook.com",
                "WA" to "https://whatsapp.com",
                "TG" to "https://t.me",
                "YT" to "https://youtube.com",
                "IG" to "https://instagram.com",
                "X" to "https://x.com"
            ).forEach { (label, url) ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onOpenSocial(url) }
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(GoldPrimary.copy(alpha = 0.2f))
                            .border(1.dp, GoldPrimary, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, color = GoldSoft, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun LockableControlCard(
    title: String,
    isOn: Boolean,
    unlocked: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val bg = when {
        !unlocked -> LockedGray.copy(alpha = 0.45f)
        isOn -> GoldPrimary.copy(alpha = 0.28f)
        else -> NavyCard
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, if (unlocked) GoldPrimary.copy(alpha = 0.7f) else Color.Gray, RoundedCornerShape(12.dp))
            .clickable(enabled = unlocked, onClick = onClick)
            .padding(14.dp)
    ) {
        Icon(
            imageVector = if (!unlocked) Icons.Default.Lock else Icons.Default.PowerSettingsNew,
            contentDescription = null,
            tint = if (!unlocked) Color.LightGray else GoldPrimary
        )
        Spacer(Modifier.height(6.dp))
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text(
            when {
                !unlocked -> "LOCKED"
                isOn -> "ON"
                else -> "OFF"
            },
            color = GoldSoft,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun GroupChatPanel(
    isAdminMode: Boolean,
    riderActive: Boolean,
    onlineRiders: List<RiderRecord>,
    entries: List<ChatEntry>,
    onRequestDownload: (ChatEntry) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Online Riders (${onlineRiders.size}) • Group Auto-Delete: 24h",
            color = GoldSoft,
            fontSize = 12.sp
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            onlineRiders.forEach { r ->
                // Rider privacy: name + photo + vehicle ONLY; NO phone, NO account open
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(NavyCard)
                        .padding(8.dp)
                ) {
                    Icon(Icons.Default.DirectionsBike, contentDescription = null, tint = GoldPrimary)
                    Text(r.name, color = Color.White, fontSize = 11.sp, maxLines = 1)
                    Text(r.vehicle.label, color = Color.LightGray, fontSize = 10.sp)
                }
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(entries, key = { it.id }) { item ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(NavyCard)
                        .padding(10.dp)
                ) {
                    Text(
                        if (isAdminMode) "${item.senderName} • ${item.senderPhone} • ${item.vehicle.label}"
                        else "${item.senderName} • ${item.vehicle.label}",
                        color = GoldPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(item.content, color = Color.White, fontSize = 13.sp)
                    if (item.kind == MediaKind.PHOTO) {
                        TextButton(onClick = { onRequestDownload(item) }) {
                            Text("Download Photo", color = GoldSoft)
                        }
                    }
                }
            }
        }
        if (!isAdminMode && !riderActive) {
            Text("Plan active hone par group chat me bhej sakenge.", color = Color.LightGray, fontSize = 12.sp)
        }
    }
}

@Composable
private fun LiveChatPanel(
    rider: RiderRecord,
    isAdminMode: Boolean,
    entries: List<ChatEntry>,
    draftText: String,
    onDraftChange: (String) -> Unit,
    onSendText: () -> Unit,
    onSendProofPhoto: () -> Unit,
    onTriggerAudioCall: () -> Unit,
    onRequestDownload: (ChatEntry) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text("Direct Live Chat (12h auto-delete • Always Open)", color = GoldSoft, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(entries, key = { it.id }) { item ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(NavyCard)
                        .padding(10.dp)
                ) {
                    Text(
                        "${item.senderName} (${item.senderPhone}) • ${item.paymentStatus ?: item.kind.name}",
                        color = GoldPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(item.content, color = Color.White, fontSize = 13.sp)
                    if (item.kind == MediaKind.PHOTO) {
                        TextButton(onClick = { onRequestDownload(item) }) {
                            Text("Download (No Zoom)", color = GoldSoft)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onSendProofPhoto, modifier = Modifier.weight(1f)) {
                Text("Photo", color = Color.White)
            }
            OutlinedButton(onClick = onTriggerAudioCall, modifier = Modifier.weight(1f)) {
                Text(if (isAdminMode) "Call (On/Off)" else "Audio Call", color = Color.White)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = draftText,
                onValueChange = onDraftChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message...") }
            )
            Button(onClick = onSendText, colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = NavyDark)) {
                Text("Send")
            }
        }
    }
}

@Composable
private fun AdminManagementPanel(
    riders: List<RiderRecord>,
    filter: String,
    onFilterChange: (String) -> Unit,
    selectedRider: RiderRecord,
    onSelectRider: (String) -> Unit,
    customDaysInput: String,
    onCustomDaysChange: (String) -> Unit,
    referrerBonusDays: Int,
    newRiderBonusDays: Int,
    adminFreeDaysInput: String,
    onAdminFreeDaysChange: (String) -> Unit,
    onAdjustDays: (Int) -> Unit,
    onApprove: () -> Unit,
    onApplyReferral: () -> Unit
) {
    val filtered = when (filter) {
        "ONLINE" -> riders.filter { it.isOnline }
        "OFFLINE" -> riders.filter { !it.isOnline }
        else -> riders
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL", "ONLINE", "OFFLINE").forEach { mode ->
                    FilterChip(
                        selected = filter == mode,
                        onClick = { onFilterChange(mode) },
                        label = { Text(mode) }
                    )
                }
            }
        }
        items(filtered, key = { it.id }) { r ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (r.id == selectedRider.id) GoldPrimary.copy(alpha = 0.2f) else NavyCard)
                    .clickable { onSelectRider(r.id) }
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("${r.name} • ${r.phone}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("${r.vehicle.label} • ${r.validityDays}d • GPS: ${r.gpsText}", color = GoldSoft, fontSize = 11.sp)
                }
                Text(if (r.isPaymentApproved) "APPROVED" else "PENDING", color = GoldPrimary, fontSize = 11.sp)
            }
        }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(NavyCard)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Selected: ${selectedRider.name} (${selectedRider.validityDays}d)", color = GoldPrimary, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { onAdjustDays(-10) }) { Text("-10d") }
                    Button(onClick = { onAdjustDays(-1) }) { Text("-1d") }
                    Button(onClick = { onAdjustDays(1) }) { Text("+1d") }
                    Button(onClick = { onAdjustDays(30) }) { Text("+30d") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = customDaysInput,
                        onValueChange = onCustomDaysChange,
                        modifier = Modifier.weight(1f),
                        label = { Text("Custom (+/-)") }
                    )
                    Button(onClick = { onAdjustDays(customDaysInput.toIntOrNull() ?: 0) }) {
                        Text("Apply")
                    }
                    Button(onClick = onApprove, colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = NavyDark)) {
                        Text("Approve")
                    }
                }
                HorizontalDivider()
                Text("Referral & Free Bonus (Ref +$referrerBonusDays d, New +$newRiderBonusDays d)", color = GoldSoft, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = adminFreeDaysInput,
                        onValueChange = onAdminFreeDaysChange,
                        modifier = Modifier.weight(1f),
                        label = { Text("Admin Free Days") }
                    )
                    Button(onClick = onApplyReferral) { Text("Grant Bonus") }
                }
            }
        }
    }
}
