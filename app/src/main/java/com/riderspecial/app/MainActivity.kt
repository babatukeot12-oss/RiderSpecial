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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.io.OutputStream
import java.util.concurrent.TimeUnit

private val NavyBg = Color(0xFF0B1936)
private val NavyPanel = Color(0xFF13264F)
private val NavyField = Color(0xFF09142B)
private val GoldAccent = Color(0xFFE0B422)
private val GoldSoft = Color(0xFFFFF3C4)
private val GreenBtn = Color(0xFF1E9E4A)
private val RedBtn = Color(0xFFC62828)
private val BorderGold = Color(0xFFD4AF37)

enum class RiderVehicleType(val label: String) {
    BIKE("Bike"),
    SCOOTY("Scooty"),
    EV_SCOOTY("EV Scooty"),
    AUTO("Auto"),
    CAB("Cab"),
    E_RICKSHAW("E-Rickshaw")
}

enum class AppScreen {
    RIDER_HOME,
    SUBSCRIPTION_QR,
    LIVE_CHAT,
    GROUP_CHAT,
    REFER_EARN,
    HISTORY_12H,
    ADMIN_LOCK,
    ADMIN_DASHBOARD,
    ADMIN_RIDERS
}

enum class ProofStatus { PENDING, APPROVED, REJECTED }

data class RiderAccount(
    val id: String,
    val name: String,
    val phone: String,
    val vehicle: RiderVehicleType,
    val isOnline: Boolean,
    val isApproved: Boolean,
    val validityDays: Int,
    val hoursLeft: Int = 0,
    val earnings: Int = 0,
    val gps: String = "27.4728, 94.912",
    val isBlocked: Boolean = false
)

data class ChatProofItem(
    val id: String,
    val senderName: String,
    val phone: String,
    val tag: String,
    val textOrMedia: String,
    val isAudio: Boolean = false,
    val isPhoto: Boolean = false,
    val mediaResId: Int = android.R.drawable.ic_menu_gallery,
    val isGroup: Boolean = false,
    val createdAtMillis: Long,
    val status: ProofStatus = ProofStatus.PENDING
)

private fun adjustDaysClamped(current: Int, delta: Int): Int = (current + delta).coerceAtLeast(0)

private fun savePhotoToGallery(context: Context, resId: Int, fileName: String): Boolean {
    return try {
        val bmp: Bitmap = BitmapFactory.decodeResource(context.resources, resId)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$fileName.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CaptainSmartPro")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri: Uri? = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { out: OutputStream ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 95, out)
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
                CaptainSmartProApp()
            }
        }
    }
}

@Composable
fun CaptainSmartProApp() {
    val context = LocalContext.current
    val nowMillis = remember { System.currentTimeMillis() }

    var screen by remember { mutableStateOf(AppScreen.RIDER_HOME) }
    var showMenu by remember { mutableStateOf(false) }
    var showLangDialog by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showReferralDialog by remember { mutableStateOf(false) }
    var showTrialDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var selectedLanguage by remember { mutableStateOf("English") }

    var upiId by remember { mutableStateOf("captain.smart@upi") }
    var price1M by remember { mutableStateOf("49") }
    var disc1M by remember { mutableStateOf("0") }
    var price2M by remember { mutableStateOf("89") }
    var disc2M by remember { mutableStateOf("10") }
    var price3M by remember { mutableStateOf("129") }
    var disc3M by remember { mutableStateOf("20") }
    var referralBonusDays by remember { mutableStateOf("5") }
    var freeTrialDays by remember { mutableStateOf("1") }
    var aboutText by remember { mutableStateOf("Captain Smart Pro • Dibrugarh Fleet Dispatcher") }
    var noticeText by remember { mutableStateOf("") }
    var activeNotice by remember { mutableStateOf("") }

    var riders by remember {
        mutableStateOf(
            listOf(
                RiderAccount("1", "Rahul Roy", "9954012345", RiderVehicleType.BIKE, true, false, 0, 0, 0, "27.473273333333335, 94.93870666666665"),
                RiderAccount("2", "Amit Das", "+919387690483", RiderVehicleType.BIKE, true, true, 99, 0, 0, "27.4728, 94.912"),
                RiderAccount("3", "Dipak Bora", "6294914051", RiderVehicleType.AUTO, true, true, 25, 0, 0, "27.4655, 94.9401"),
                RiderAccount("4", "Dina Keot", "9954681428", RiderVehicleType.BIKE, true, true, 32, 0, 0, "27.4785, 94.9150")
            )
        )
    }
    var selectedRiderId by remember { mutableStateOf("1") }
    val currentRider = riders.firstOrNull { it.id == selectedRiderId } ?: riders.first()
    val riderUnlocked = currentRider.isApproved && currentRider.validityDays > 0 && !currentRider.isBlocked

    var pickupMax by remember { mutableStateOf("50") }
    var dropMax by remember { mutableStateOf("100") }
    var minFareTip by remember { mutableStateOf("50") }
    var onlyRapido by remember { mutableStateOf(true) }
    var playSoundTts by remember { mutableStateOf(true) }
    var autoAcceptOn by remember { mutableStateOf(false) }
    var gpsLiveOn by remember { mutableStateOf(false) }
    var parcelOnlyOn by remember { mutableStateOf(false) }
    var openOverlayOn by remember { mutableStateOf(false) }

    var adminPasswordInput by remember { mutableStateOf("") }
    var riderSearchQuery by remember { mutableStateOf("") }
    var riderFilterMode by remember { mutableStateOf("ONLINE") }
    var inspectRider by remember { mutableStateOf<RiderAccount?>(null) }
    var customDaysText by remember { mutableStateOf("30") }
    var adminMsgText by remember { mutableStateOf("") }

    var chatItems by remember {
        mutableStateOf(
            listOf(
                ChatProofItem(
                    "p1", "Rahul Roy", "9954012345", "1 Month Plan (₹49)",
                    "[AUDIO] dir_1798031485851.m4a", isAudio = true,
                    createdAtMillis = nowMillis - TimeUnit.HOURS.toMillis(2),
                    status = ProofStatus.APPROVED
                ),
                ChatProofItem(
                    "p2", "Rahul Roy", "9954012345", "1 Month Plan (₹49)",
                    "[PHOTO] image:1000232697", isPhoto = true,
                    createdAtMillis = nowMillis - TimeUnit.MINUTES.toMillis(25),
                    status = ProofStatus.PENDING
                ),
                ChatProofItem(
                    "g1", "Admin", "ADMIN", "GROUP", "hi",
                    isGroup = true, createdAtMillis = nowMillis - TimeUnit.HOURS.toMillis(4)
                ),
                ChatProofItem(
                    "g2", "Babatu keot", "9954681428", "GROUP", "hi",
                    isGroup = true, createdAtMillis = nowMillis - TimeUnit.HOURS.toMillis(3)
                )
            )
        )
    }
    var draftChat by remember { mutableStateOf("") }
    var attachedPhotoName by remember { mutableStateOf<String?>(null) }

    val activeChatItems = remember(chatItems, nowMillis) {
        chatItems.filter { item ->
            val maxAge = TimeUnit.HOURS.toMillis(if (item.isGroup) 24L else 12L)
            (nowMillis - item.createdAtMillis) < maxAge
        }
    }

    LaunchedEffect(riderUnlocked) {
        if (!riderUnlocked) {
            autoAcceptOn = false
            gpsLiveOn = false
            parcelOnlyOn = false
            AutoAcceptGateConfig.isPlanActive = false
            AutoAcceptGateConfig.autoAcceptEnabled = false
        } else {
            AutoAcceptGateConfig.isPlanActive = true
            AutoAcceptGateConfig.autoAcceptEnabled = autoAcceptOn
        }
    }

    val isAdminScreen = screen == AppScreen.ADMIN_LOCK || screen == AppScreen.ADMIN_DASHBOARD || screen == AppScreen.ADMIN_RIDERS

    Box(modifier = Modifier.fillMaxSize().background(NavyBg)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar (matches video)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NavyPanel)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = GoldAccent,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable {
                            screen = if (isAdminScreen) AppScreen.RIDER_HOME else AppScreen.ADMIN_LOCK
                        }
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = NavyBg, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("ADMIN", color = NavyBg, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                    Column {
                        Text("Captain Smart Pro", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(
                            if (isAdminScreen) "• Admin Online • Mobile Data"
                            else "${currentRider.name} • ID:${currentRider.phone} • ${currentRider.validityDays}d ${currentRider.hoursLeft}h",
                            color = GoldSoft,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isAdminScreen) {
                        Surface(color = NavyField, shape = RoundedCornerShape(6.dp), modifier = Modifier.border(1.dp, BorderGold, RoundedCornerShape(6.dp))) {
                            Text("ONLINE", color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                    }
                    IconButton(onClick = { showMenu = !showMenu }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = Color.White)
                    }
                }
            }

            // Body
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (screen) {
                    AppScreen.RIDER_HOME -> RiderHomeScreen(
                        rider = currentRider,
                        unlocked = riderUnlocked,
                        pickupMax = pickupMax,
                        dropMax = dropMax,
                        minFareTip = minFareTip,
                        onlyRapido = onlyRapido,
                        playSoundTts = playSoundTts,
                        autoAcceptOn = autoAcceptOn,
                        gpsLiveOn = gpsLiveOn,
                        parcelOnlyOn = parcelOnlyOn,
                        openOverlayOn = openOverlayOn,
                        onRechargeClick = { screen = AppScreen.SUBSCRIPTION_QR },
                        onPickupChange = { pickupMax = it },
                        onDropChange = { dropMax = it },
                        onFareChange = { minFareTip = it },
                        onOnlyRapidoChange = { onlyRapido = it },
                        onTtsChange = { playSoundTts = it },
                        onToggleAuto = {
                            if (!riderUnlocked) Toast.makeText(context, "Plan expired. Recharge first.", Toast.LENGTH_SHORT).show()
                            else autoAcceptOn = !autoAcceptOn
                        },
                        onToggleGps = {
                            if (!riderUnlocked) Toast.makeText(context, "Plan expired. Recharge first.", Toast.LENGTH_SHORT).show()
                            else gpsLiveOn = !gpsLiveOn
                        },
                        onToggleParcel = {
                            if (!riderUnlocked) Toast.makeText(context, "Plan expired. Recharge first.", Toast.LENGTH_SHORT).show()
                            else parcelOnlyOn = !parcelOnlyOn
                        },
                        onToggleOverlay = { openOverlayOn = !openOverlayOn },
                        onSavePrefs = {
                            AutoAcceptGateConfig.maxPickupKm = pickupMax.toDoubleOrNull() ?: 5.0
                            AutoAcceptGateConfig.maxDropKm = dropMax.toDoubleOrNull() ?: 15.0
                            AutoAcceptGateConfig.minFareRupees = minFareTip.toIntOrNull() ?: 50
                            AutoAcceptGateConfig.parcelOnlyMode = parcelOnlyOn
                            AutoAcceptGateConfig.ttsEnabled = playSoundTts
                            Toast.makeText(context, "Preferences saved", Toast.LENGTH_SHORT).show()
                        },
                        onOpenSocial = { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
                    )

                    AppScreen.SUBSCRIPTION_QR -> SubscriptionQrScreen(
                        upiId = upiId,
                        price1M = price1M, disc1M = disc1M,
                        price2M = price2M, disc2M = disc2M,
                        price3M = price3M, disc3M = disc3M,
                        onBack = { screen = AppScreen.RIDER_HOME },
                        onCloseApp = { (context as? ComponentActivity)?.finish() },
                        onPayUpi = { planLabel ->
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay?pa=$upiId&pn=CaptainSmartPro&tn=$planLabel"))
                            runCatching { context.startActivity(intent) }.onFailure {
                                Toast.makeText(context, "UPI: $upiId", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onSendProof = { planLabel ->
                            chatItems = chatItems + ChatProofItem(
                                "p_${System.currentTimeMillis()}", currentRider.name, currentRider.phone,
                                planLabel, "[PHOTO] payment_proof.jpg", isPhoto = true,
                                createdAtMillis = System.currentTimeMillis(), status = ProofStatus.PENDING
                            )
                            screen = AppScreen.LIVE_CHAT
                        }
                    )

                    AppScreen.LIVE_CHAT -> LiveChatScreen(
                        title = "Live Chat • Proof: 1 Month Plan (₹$price1M)",
                        autoDeleteNote = "12h auto-delete • Always Open",
                        items = activeChatItems.filter { !it.isGroup },
                        isAdmin = false,
                        draft = draftChat,
                        attachedPhoto = attachedPhotoName,
                        onDraftChange = { draftChat = it },
                        onBack = { screen = AppScreen.RIDER_HOME },
                        onAttachPhoto = {
                            attachedPhotoName = "image:1000232697"
                            Toast.makeText(context, "Photo attached", Toast.LENGTH_SHORT).show()
                        },
                        onAudioRec = {
                            chatItems = chatItems + ChatProofItem(
                                "a_${System.currentTimeMillis()}", currentRider.name, currentRider.phone,
                                "Voice Note", "[AUDIO] rec_${System.currentTimeMillis()}.m4a", isAudio = true,
                                createdAtMillis = System.currentTimeMillis(), status = ProofStatus.PENDING
                            )
                        },
                        onSend = {
                            if (draftChat.isNotBlank() || attachedPhotoName != null) {
                                chatItems = chatItems + ChatProofItem(
                                    "c_${System.currentTimeMillis()}", currentRider.name, currentRider.phone,
                                    "1 Month Plan (₹$price1M)",
                                    if (attachedPhotoName != null) "[PHOTO] $attachedPhotoName" else draftChat.trim(),
                                    isPhoto = attachedPhotoName != null,
                                    createdAtMillis = System.currentTimeMillis(), status = ProofStatus.PENDING
                                )
                                draftChat = ""
                                attachedPhotoName = null
                            }
                        },
                        onDownloadPhoto = { item ->
                            val ok = savePhotoToGallery(context, item.mediaResId, "CSP_${item.id}")
                            Toast.makeText(context, if (ok) "Downloaded to gallery" else "Download failed", Toast.LENGTH_SHORT).show()
                        },
                        onApprove = { _, _ -> },
                        onFakeCancel = { _ -> }
                    )

                    AppScreen.GROUP_CHAT -> LiveChatScreen(
                        title = "Captain Smart Pro Group • Your ID: ${currentRider.phone}",
                        autoDeleteNote = "24h auto-delete • Phone numbers hidden",
                        items = activeChatItems.filter { it.isGroup },
                        isAdmin = false,
                        draft = draftChat,
                        attachedPhoto = attachedPhotoName,
                        onDraftChange = { draftChat = it },
                        onBack = { screen = AppScreen.RIDER_HOME },
                        onAttachPhoto = { attachedPhotoName = "group_photo.jpg" },
                        onAudioRec = {
                            chatItems = chatItems + ChatProofItem(
                                "ga_${System.currentTimeMillis()}", currentRider.name, currentRider.phone,
                                "GROUP", "[AUDIO] voice.m4a", isAudio = true, isGroup = true,
                                createdAtMillis = System.currentTimeMillis()
                            )
                        },
                        onSend = {
                            if (draftChat.isNotBlank() || attachedPhotoName != null) {
                                chatItems = chatItems + ChatProofItem(
                                    "gc_${System.currentTimeMillis()}", currentRider.name, currentRider.phone,
                                    "GROUP", attachedPhotoName?.let { "[PHOTO] $it" } ?: draftChat.trim(),
                                    isPhoto = attachedPhotoName != null, isGroup = true,
                                    createdAtMillis = System.currentTimeMillis()
                                )
                                draftChat = ""
                                attachedPhotoName = null
                            }
                        },
                        onDownloadPhoto = { item ->
                            val ok = savePhotoToGallery(context, item.mediaResId, "GRP_${item.id}")
                            Toast.makeText(context, if (ok) "Downloaded to gallery" else "Download failed", Toast.LENGTH_SHORT).show()
                        },
                        onApprove = { _, _ -> },
                        onFakeCancel = { _ -> }
                    )

                    AppScreen.REFER_EARN -> ReferEarnScreen(
                        code = currentRider.phone,
                        bonusDays = referralBonusDays,
                        onBack = { screen = AppScreen.RIDER_HOME },
                        onShare = {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "Join Captain Smart Pro with Referral Code: ${currentRider.phone} (+$referralBonusDays days)")
                            }
                            runCatching { context.startActivity(Intent.createChooser(share, "Share Refer Code")) }
                        }
                    )

                    AppScreen.HISTORY_12H -> {
                        Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                            OutlinedButton(onClick = { screen = AppScreen.RIDER_HOME }) { Text("← Back", color = Color.White) }
                            Spacer(Modifier.height(10.dp))
                            Text("12h Ride History (0)", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                    }

                    AppScreen.ADMIN_LOCK -> {
                        Column(modifier = Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Admin Password", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                            OutlinedTextField(
                                value = adminPasswordInput,
                                onValueChange = { adminPasswordInput = it },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("Enter Password", color = Color.Gray) },
                                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                            )
                            Button(
                                onClick = {
                                    if (adminPasswordInput.isNotBlank()) screen = AppScreen.ADMIN_DASHBOARD
                                    else Toast.makeText(context, "Password daalein", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg)
                            ) {
                                Text("CONTINUE", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    AppScreen.ADMIN_DASHBOARD -> AdminDashboardScreen(
                        riders = riders,
                        noticeInput = noticeText,
                        onNoticeInputChange = { noticeText = it },
                        onPublishNotice = {
                            activeNotice = noticeText.trim()
                            Toast.makeText(context, "Notice published", Toast.LENGTH_SHORT).show()
                        },
                        onOpenUpiQr = { showQrDialog = true },
                        onOpenLinks = { screen = AppScreen.RIDER_HOME },
                        onOpenRiders = { mode ->
                            riderFilterMode = mode
                            screen = AppScreen.ADMIN_RIDERS
                        },
                        onOpenSocial = { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
                    )

                    AppScreen.ADMIN_RIDERS -> AdminRidersScreen(
                        riders = riders,
                        filterMode = riderFilterMode,
                        query = riderSearchQuery,
                        onQueryChange = { riderSearchQuery = it },
                        onBack = { screen = AppScreen.ADMIN_DASHBOARD },
                        onInspect = {
                            inspectRider = it
                            customDaysText = "30"
                        }
                    )
                }
            }
        }

        // Dropdown Menu (Rider vs Admin)
        if (showMenu) {
            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                containerColor = NavyPanel
            ) {
                if (!isAdminScreen) {
                    MenuRow(Icons.Default.Person, "My Profile / Login") { showMenu = false; screen = AppScreen.RIDER_HOME }
                    MenuRow(Icons.Default.QrCode2, "Subscription Plan & QR") { showMenu = false; screen = AppScreen.SUBSCRIPTION_QR }
                    MenuRow(Icons.Default.Chat, "Live Chat") { showMenu = false; screen = AppScreen.LIVE_CHAT }
                    MenuRow(Icons.Default.Groups, "Captain Smart Group") { showMenu = false; screen = AppScreen.GROUP_CHAT }
                    MenuRow(Icons.Default.Call, "Admin Call") { showMenu = false; Toast.makeText(context, "Calling Admin...", Toast.LENGTH_SHORT).show() }
                    MenuRow(Icons.Default.CardGiftcard, "Refer & Earn (+${referralBonusDays}d)") { showMenu = false; screen = AppScreen.REFER_EARN }
                    MenuRow(Icons.Default.History, "12h Ride History") { showMenu = false; screen = AppScreen.HISTORY_12H }
                    MenuRow(Icons.Default.Language, "Language ($selectedLanguage)") { showMenu = false; showLangDialog = true }
                    MenuRow(Icons.Default.Info, "About") { showMenu = false; showAboutDialog = true }
                } else {
                    MenuRow(Icons.Default.Groups, "Captain Smart Group") { showMenu = false; screen = AppScreen.GROUP_CHAT }
                    MenuRow(Icons.Default.ManageAccounts, "Subscription & Riders") { showMenu = false; riderFilterMode = "ALL"; screen = AppScreen.ADMIN_RIDERS }
                    MenuRow(Icons.Default.QrCode2, "Plans, Discounts, UPI & QR") { showMenu = false; showQrDialog = true }
                    MenuRow(Icons.Default.Link, "Social Media Links") { showMenu = false; screen = AppScreen.RIDER_HOME }
                    MenuRow(Icons.Default.CardGiftcard, "Refer & Earn Settings") { showMenu = false; showReferralDialog = true }
                    MenuRow(Icons.Default.Timer, "Free Trial Days") { showMenu = false; showTrialDialog = true }
                    MenuRow(Icons.Default.Edit, "Edit About Text") { showMenu = false; showAboutDialog = true }
                    MenuRow(Icons.Default.Chat, "Live Chat") { showMenu = false; screen = AppScreen.LIVE_CHAT }
                    MenuRow(Icons.Default.Language, "Language ($selectedLanguage)") { showMenu = false; showLangDialog = true }
                    MenuRow(Icons.Default.DirectionsBike, "Rider Panel") { showMenu = false; screen = AppScreen.RIDER_HOME }
                }
            }
        }

        // Rider Control Dialog (Ring, Track GPS, -7d, -1d, +1d, +30d, Custom Days, Approve, Fake Cancel, Block, Delete ID)
        inspectRider?.let { r ->
            Dialog(onDismissRequest = { inspectRider = null }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(NavyPanel)
                        .border(1.dp, BorderGold, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(r.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("ID: ${r.phone} • ${r.validityDays}d left", color = GoldSoft, fontSize = 12.sp)
                    Text("GPS: ${r.gps}", color = Color(0xFF4ADE80), fontSize = 11.sp)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { Toast.makeText(context, "Ringing ${r.name}", Toast.LENGTH_SHORT).show() }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg)) { Text("Ring") }
                        Button(onClick = { Toast.makeText(context, "GPS: ${r.gps}", Toast.LENGTH_SHORT).show() }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = NavyField, contentColor = GoldSoft)) { Text("Track GPS") }
                    }

                    Text("Adjust Validity Days:", color = Color.White, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(-7, -1, 1, 30).forEach { delta ->
                            OutlinedButton(
                                onClick = {
                                    val next = adjustDaysClamped(r.validityDays, delta)
                                    riders = riders.map { if (it.id == r.id) it.copy(validityDays = next, isApproved = next > 0) else it }
                                    inspectRider = r.copy(validityDays = next)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (delta > 0) "+${delta}d" else "${delta}d", color = GoldSoft, fontSize = 11.sp)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = customDaysText,
                        onValueChange = { customDaysText = it },
                        label = { Text("Custom Days (+/-)", color = GoldSoft) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                val add = customDaysText.toIntOrNull() ?: 0
                                val next = adjustDaysClamped(r.validityDays, add)
                                riders = riders.map { if (it.id == r.id) it.copy(validityDays = next, isApproved = true, isBlocked = false) else it }
                                Toast.makeText(context, "Approved (+${add}d)", Toast.LENGTH_SHORT).show()
                                inspectRider = null
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = GreenBtn)
                        ) { Text("Approve") }
                        Button(
                            onClick = {
                                riders = riders.map { if (it.id == r.id) it.copy(isApproved = false) else it }
                                Toast.makeText(context, "Fake Cancel sent", Toast.LENGTH_SHORT).show()
                                inspectRider = null
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = RedBtn)
                        ) { Text("Fake Cancel") }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                riders = riders.map { if (it.id == r.id) it.copy(isBlocked = !it.isBlocked, isApproved = false) else it }
                                inspectRider = null
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF475569))
                        ) { Text(if (r.isBlocked) "Unblock" else "Block") }
                        Button(
                            onClick = {
                                riders = riders.filterNot { it.id == r.id }
                                inspectRider = null
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7F1D1D))
                        ) { Text("Delete ID") }
                    }

                    OutlinedTextField(
                        value = adminMsgText,
                        onValueChange = { adminMsgText = it },
                        placeholder = { Text("Send message...", color = Color.Gray) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (adminMsgText.isNotBlank()) {
                                chatItems = chatItems + ChatProofItem("adm_${System.currentTimeMillis()}", "Admin", r.phone, "ADMIN", adminMsgText.trim(), createdAtMillis = System.currentTimeMillis())
                                adminMsgText = ""
                            }
                            inspectRider = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg)
                    ) { Text("Send Message", fontWeight = FontWeight.Bold) }
                }
            }
        }

        // Language Dialog
        if (showLangDialog) {
            AlertDialog(
                onDismissRequest = { showLangDialog = false },
                containerColor = NavyPanel,
                title = { Text("Indian Languages", color = GoldAccent) },
                text = {
                    Column {
                        listOf("English", "Hindi", "Assamese", "Bengali", "Marathi", "Tamil", "Telugu", "Kannada", "Malayalam", "Gujarati", "Punjabi").forEach { lang ->
                            TextButton(onClick = { selectedLanguage = lang; showLangDialog = false }) {
                                Text(if (lang == selectedLanguage) "• $lang" else lang, color = Color.White)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showLangDialog = false }) { Text("CLOSE", color = GoldAccent) } }
            )
        }

        // UPI & QR Settings Dialog
        if (showQrDialog) {
            AlertDialog(
                onDismissRequest = { showQrDialog = false },
                containerColor = NavyPanel,
                title = { Text("Plan Prices, Discounts, UPI & QR", color = GoldAccent) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = upiId, onValueChange = { upiId = it }, label = { Text("UPI ID", color = GoldSoft) })
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = price1M, onValueChange = { price1M = it }, modifier = Modifier.weight(1f), label = { Text("1M ₹", color = GoldSoft) })
                            OutlinedTextField(value = disc1M, onValueChange = { disc1M = it }, modifier = Modifier.weight(1f), label = { Text("1M %", color = GoldSoft) })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = price2M, onValueChange = { price2M = it }, modifier = Modifier.weight(1f), label = { Text("2M ₹", color = GoldSoft) })
                            OutlinedTextField(value = disc2M, onValueChange = { disc2M = it }, modifier = Modifier.weight(1f), label = { Text("2M %", color = GoldSoft) })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = price3M, onValueChange = { price3M = it }, modifier = Modifier.weight(1f), label = { Text("3M ₹", color = GoldSoft) })
                            OutlinedTextField(value = disc3M, onValueChange = { disc3M = it }, modifier = Modifier.weight(1f), label = { Text("3M %", color = GoldSoft) })
                        }
                    }
                },
                confirmButton = { Button(onClick = { showQrDialog = false }) { Text("SAVE") } },
                dismissButton = { TextButton(onClick = { showQrDialog = false }) { Text("CANCEL") } }
            )
        }

        if (showReferralDialog) {
            AlertDialog(
                onDismissRequest = { showReferralDialog = false },
                containerColor = NavyPanel,
                title = { Text("Refer & Earn Settings", color = GoldAccent) },
                text = { OutlinedTextField(value = referralBonusDays, onValueChange = { referralBonusDays = it }, label = { Text("Bonus Days (New & Referrer)", color = GoldSoft) }) },
                confirmButton = { Button(onClick = { showReferralDialog = false }) { Text("SAVE") } }
            )
        }

        if (showTrialDialog) {
            AlertDialog(
                onDismissRequest = { showTrialDialog = false },
                containerColor = NavyPanel,
                title = { Text("Free Trial Days", color = GoldAccent) },
                text = { OutlinedTextField(value = freeTrialDays, onValueChange = { freeTrialDays = it }, label = { Text("Days", color = GoldSoft) }) },
                confirmButton = { Button(onClick = { showTrialDialog = false }) { Text("SAVE") } }
            )
        }

        if (showAboutDialog) {
            AlertDialog(
                onDismissRequest = { showAboutDialog = false },
                containerColor = NavyPanel,
                title = { Text("About", color = GoldAccent) },
                text = { OutlinedTextField(value = aboutText, onValueChange = { aboutText = it }) },
                confirmButton = { Button(onClick = { showAboutDialog = false }) { Text("SAVE") } }
            )
        }
    }
}

@Composable
private fun MenuRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, color = Color.White, fontSize = 13.sp) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = GoldAccent) },
        onClick = onClick
    )
}

@Composable
private fun RiderHomeScreen(
    rider: RiderAccount,
    unlocked: Boolean,
    pickupMax: String,
    dropMax: String,
    minFareTip: String,
    onlyRapido: Boolean,
    playSoundTts: Boolean,
    autoAcceptOn: Boolean,
    gpsLiveOn: Boolean,
    parcelOnlyOn: Boolean,
    openOverlayOn: Boolean,
    onRechargeClick: () -> Unit,
    onPickupChange: (String) -> Unit,
    onDropChange: (String) -> Unit,
    onFareChange: (String) -> Unit,
    onOnlyRapidoChange: (Boolean) -> Unit,
    onTtsChange: (Boolean) -> Unit,
    onToggleAuto: () -> Unit,
    onToggleGps: () -> Unit,
    onToggleParcel: () -> Unit,
    onToggleOverlay: () -> Unit,
    onSavePrefs: () -> Unit,
    onOpenSocial: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(NavyPanel).border(1.dp, BorderGold, RoundedCornerShape(10.dp)).padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (unlocked) "Active: ${rider.validityDays}d ${rider.hoursLeft}h remaining."
                else "Validity expired (0d 0h). Tap to recharge.",
                color = if (unlocked) Color(0xFF4ADE80) else GoldSoft,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = onRechargeClick, colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                Text("RECHARGE", fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatBox("Today Rides", "0", "₹0", Modifier.weight(1f))
            StatBox("Total Rides", "${rider.earnings}", "₹0", Modifier.weight(1f))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("Accessibility", "Battery Settings", "Overlay").forEach { label ->
                OutlinedButton(onClick = onToggleOverlay, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) {
                    Text(label, color = Color.White, fontSize = 11.sp, maxLines = 1)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(NavyPanel).padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Rapido • 81% • Mobile Data", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text(if (autoAcceptOn && unlocked) "Active" else "Standby", color = Color.LightGray, fontSize = 11.sp)
            }
            Button(
                onClick = onToggleAuto,
                colors = ButtonDefaults.buttonColors(containerColor = if (autoAcceptOn && unlocked) GreenBtn else GoldAccent, contentColor = if (autoAcceptOn && unlocked) Color.White else NavyBg)
            ) {
                Text(if (autoAcceptOn && unlocked) "AUTO ON" else "AUTO OFF", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            ActionPill("GPS LIVE", gpsLiveOn && unlocked, Modifier.weight(1f), onToggleGps)
            ActionPill(if (parcelOnlyOn && unlocked) "PARCEL ON" else "PARCEL OFF", parcelOnlyOn && unlocked, Modifier.weight(1f), onToggleParcel)
            ActionPill(if (openOverlayOn) "OPEN ON" else "OPEN OFF", openOverlayOn, Modifier.weight(1f), onToggleOverlay)
        }

        PrefFieldRow("Pickup Max (Km)", pickupMax, onPickupChange, unlocked)
        PrefFieldRow("Drop Max (Km)", dropMax, onDropChange, unlocked)
        PrefFieldRow("Min Fare + Tip (₹)", minFareTip, onFareChange, unlocked)

        SwitchRow("Only Rapido", onlyRapido, onOnlyRapidoChange)
        SwitchRow("Play Sound / TTS", playSoundTts, onTtsChange)

        Button(
            onClick = onSavePrefs,
            modifier = Modifier.fillMaxWidth().height(46.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GreenBtn)
        ) {
            Text("SAVE RIDER PREFERENCES", fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.weight(1f))
        SocialRow(onOpenSocial)
    }
}

@Composable
private fun StatBox(title: String, count: String, amt: String, modifier: Modifier) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(10.dp)).background(NavyPanel).border(1.dp, BorderGold.copy(0.6f), RoundedCornerShape(10.dp)).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = Color.LightGray, fontSize = 12.sp)
        Text(count, color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(amt, color = GoldSoft, fontSize = 12.sp)
    }
}

@Composable
private fun ActionPill(label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(if (active) GreenBtn else NavyPanel).border(1.dp, if (active) Color(0xFF4ADE80) else BorderGold.copy(0.5f), RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun PrefFieldRow(label: String, value: String, onChange: (String) -> Unit, unlocked: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(NavyPanel).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            enabled = unlocked,
            singleLine = true,
            modifier = Modifier.width(100.dp)
        )
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(NavyPanel).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.White, fontSize = 13.sp)
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

@Composable
private fun SocialRow(onOpen: (String) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            "FB" to "https://facebook.com",
            "WA" to "https://whatsapp.com",
            "TG" to "https://t.me",
            "YT" to "https://youtube.com",
            "IG" to "https://instagram.com",
            "X" to "https://x.com"
        ).forEach { (lbl, url) ->
            Box(
                modifier = Modifier.weight(1f).widthIn(min = 50.dp).clip(RoundedCornerShape(8.dp)).background(NavyPanel).border(1.dp, BorderGold.copy(0.5f), RoundedCornerShape(8.dp)).clickable { onOpen(url) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(lbl, color = GoldSoft, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun SubscriptionQrScreen(
    upiId: String,
    price1M: String, disc1M: String,
    price2M: String, disc2M: String,
    price3M: String, disc3M: String,
    onBack: () -> Unit,
    onCloseApp: () -> Unit,
    onPayUpi: (String) -> Unit,
    onSendProof: (String) -> Unit
) {
    LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { OutlinedButton(onClick = onBack) { Text("← Back", color = Color.White) } }
        item {
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(NavyPanel).border(1.dp, BorderGold, RoundedCornerShape(14.dp)).padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Subscription Expired - Recharge Needed", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("UPI ID: $upiId", color = Color.White, fontSize = 12.sp)
                Box(modifier = Modifier.size(110.dp).background(Color.White, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.QrCode2, contentDescription = null, tint = NavyBg, modifier = Modifier.size(92.dp))
                }
                Button(onClick = onCloseApp, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = RedBtn)) {
                    Text("CLOSE APP", fontWeight = FontWeight.Bold)
                }
            }
        }
        listOf(
            Triple("1 Month Plan", "Base ₹$price1M → Final ₹$price1M • +30d", "$disc1M% OFF"),
            Triple("2 Month Plan", "Base ₹$price2M → Final ₹80 • +60d", "$disc2M% OFF"),
            Triple("3 Month Plan", "Base ₹$price3M → Final ₹103 • +90d", "$disc3M% OFF")
        ).forEach { (title, sub, badge) ->
            item {
                Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(NavyPanel).border(1.dp, BorderGold, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(title, color = Color.White, fontWeight = FontWeight.Bold)
                        Surface(color = Color(0xFF0F766E), shape = RoundedCornerShape(6.dp)) { Text(badge, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) }
                    }
                    Text(sub, color = GoldSoft, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onPayUpi(title) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = GreenBtn)) { Text("Pay UPI") }
                        Button(onClick = { onSendProof(title) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg)) { Text("Send Proof") }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveChatScreen(
    title: String,
    autoDeleteNote: String,
    items: List<ChatProofItem>,
    isAdmin: Boolean,
    draft: String,
    attachedPhoto: String?,
    onDraftChange: (String) -> Unit,
    onBack: () -> Unit,
    onAttachPhoto: () -> Unit,
    onAudioRec: () -> Unit,
    onSend: () -> Unit,
    onDownloadPhoto: (ChatProofItem) -> Unit,
    onApprove: (ChatProofItem, Int) -> Unit,
    onFakeCancel: (ChatProofItem) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onBack) { Text("← Back", color = Color.White) }
            Column {
                Text(title, color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                Text(autoDeleteNote, color = Color.LightGray, fontSize = 10.sp)
            }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.id }) { item ->
                Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(NavyPanel).border(1.dp, BorderGold.copy(0.6f), RoundedCornerShape(10.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${item.senderName} (${item.phone}) • ${item.status.name}", color = GoldSoft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(item.textOrMedia, color = Color.White, fontSize = 13.sp)
                    if (item.isPhoto) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("View", color = Color(0xFF60A5FA), fontSize = 12.sp, modifier = Modifier.clickable { onDownloadPhoto(item) })
                            Text("Download", color = GoldAccent, fontSize = 12.sp, modifier = Modifier.clickable { onDownloadPhoto(item) })
                        }
                    }
                    if (isAdmin) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onApprove(item, 30) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = GreenBtn)) { Text("Approve") }
                            Button(onClick = { onFakeCancel(item) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = RedBtn)) { Text("Fake Cancel") }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onAttachPhoto, modifier = Modifier.weight(1f)) { Text("Photo / Video", color = Color.White) }
            OutlinedButton(onClick = onAudioRec, modifier = Modifier.weight(1f)) { Text("Audio Rec", color = Color.White) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = draft, onValueChange = onDraftChange, modifier = Modifier.weight(1f), placeholder = { Text(attachedPhoto?.let { "Ready ($it)" } ?: "Write message...", color = Color.Gray) })
            Button(onClick = onSend, colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg)) { Text("Send", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun ReferEarnScreen(code: String, bonusDays: String, onBack: () -> Unit, onShare: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = onBack) { Text("← Back", color = Color.White) }
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(NavyPanel).border(2.dp, BorderGold, RoundedCornerShape(16.dp)).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Refer & Earn", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text("Share your Mobile Number ID. New rider and you both get +$bonusDays Free Days immediately.", color = Color.White, fontSize = 13.sp)
            Box(modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(NavyField).border(1.dp, BorderGold, RoundedCornerShape(10.dp)).padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text("ID / Code: $code", color = GoldSoft, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Button(onClick = onShare, modifier = Modifier.fillMaxWidth().height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg)) {
                Text("SHARE REFER CODE", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun AdminDashboardScreen(
    riders: List<RiderAccount>,
    noticeInput: String,
    onNoticeInputChange: (String) -> Unit,
    onPublishNotice: () -> Unit,
    onOpenUpiQr: () -> Unit,
    onOpenLinks: () -> Unit,
    onOpenRiders: (String) -> Unit,
    onOpenSocial: (String) -> Unit
) {
    val onlineCount = riders.count { it.isOnline }
    val offlineCount = riders.count { !it.isOnline }
    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            AdminStat("Total Riders", "179", "Search", Modifier.weight(1f)) { onOpenRiders("ALL") }
            AdminStat("Online", "$onlineCount", "Active", Modifier.weight(1f)) { onOpenRiders("ONLINE") }
            AdminStat("Offline", "$offlineCount", "Away", Modifier.weight(1f)) { onOpenRiders("OFFLINE") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            AdminStat("Today", "₹0", "", Modifier.weight(1f)) {}
            AdminStat("All-Time", "₹0", "", Modifier.weight(1f)) {}
        }
        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(NavyPanel).border(1.dp, BorderGold, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Publish Notice (Stays Until Removed)", color = GoldAccent, fontWeight = FontWeight.Bold)
            OutlinedTextField(value = noticeInput, onValueChange = onNoticeInputChange, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Type notice here...", color = Color.Gray) })
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = onPublishNotice, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg)) { Text("PUBLISH", fontSize = 11.sp) }
                OutlinedButton(onClick = onOpenUpiQr, modifier = Modifier.weight(1f)) { Text("UPI & QR", color = Color.White, fontSize = 11.sp) }
                OutlinedButton(onClick = onOpenLinks, modifier = Modifier.weight(1f)) { Text("LINKS", color = Color.White, fontSize = 11.sp) }
            }
        }
        Spacer(Modifier.weight(1f))
        SocialRow(onOpenSocial)
    }
}

@Composable
private fun AdminStat(title: String, value: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(10.dp)).background(NavyPanel).border(1.dp, BorderGold.copy(0.6f), RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = Color.LightGray, fontSize = 11.sp)
        Text(value, color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        if (sub.isNotEmpty()) Text(sub, color = Color(0xFF4ADE80), fontSize = 11.sp)
    }
}

@Composable
private fun AdminRidersScreen(
    riders: List<RiderAccount>,
    filterMode: String,
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onInspect: (RiderAccount) -> Unit
) {
    val filtered = riders.filter { r ->
        val matchesMode = when (filterMode) {
            "ONLINE" -> r.isOnline
            "OFFLINE" -> !r.isOnline
            else -> true
        }
        val matchesQuery = query.isBlank() || r.name.contains(query, true) || r.phone.contains(query, true)
        matchesMode && matchesQuery
    }
    Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onBack) { Text("← Back", color = Color.White) }
        OutlinedTextField(value = query, onValueChange = onQueryChange, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Search rider by name or mobile...", color = Color.Gray) })
        Text("$filterMode RIDERS (${filtered.size})", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.id }) { r ->
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(NavyPanel).border(1.dp, BorderGold.copy(0.5f), RoundedCornerShape(10.dp)).clickable { onInspect(r) }.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(modifier = Modifier.size(38.dp).clip(CircleShape).background(NavyField), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.TwoWheeler, contentDescription = null, tint = GoldAccent)
                        }
                        Column {
                            Text("${r.name} • ${r.phone}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("${r.vehicle.label} • Online • ${r.validityDays}d • ₹${r.earnings}", color = GoldSoft, fontSize = 11.sp)
                        }
                    }
                    Icon(Icons.Default.MoreVert, contentDescription = null, tint = Color.LightGray)
                }
            }
        }
    }
}
