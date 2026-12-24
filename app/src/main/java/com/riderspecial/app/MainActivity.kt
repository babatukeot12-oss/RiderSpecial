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
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

private val NavyBg = Color(0xFF0A162E)
private val NavyPanel = Color(0xFF13264F)
private val NavyField = Color(0xFF0E1D3D)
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

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("hi", "IN")
                ttsReady = true
            }
        }
        setContent {
            MaterialTheme {
                CaptainSmartProApp(
                    onSpeak = { msg ->
                        if (ttsReady && AutoAcceptGateConfig.ttsEnabled) {
                            tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "ui_tts")
                        }
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun whiteFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    disabledTextColor = Color(0xFFCBD5E1),
    focusedContainerColor = NavyField,
    unfocusedContainerColor = NavyField,
    disabledContainerColor = NavyField.copy(alpha = 0.6f),
    focusedBorderColor = GoldAccent,
    unfocusedBorderColor = BorderGold.copy(alpha = 0.65f),
    cursorColor = GoldAccent,
    focusedLabelColor = GoldSoft,
    unfocusedLabelColor = Color(0xFFCBD5E1)
)

@Composable
fun CaptainSmartProApp(onSpeak: (String) -> Unit) {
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
                RiderAccount("1", "Rahul Roy", "9954012345", RiderVehicleType.BIKE, true, false, 0, 0, 0, "27.4732, 94.9387"),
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
    var overlayGranted by remember { mutableStateOf(false) }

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

    LaunchedEffect(riderUnlocked, autoAcceptOn, playSoundTts) {
        AutoAcceptGateConfig.isPlanActive = riderUnlocked
        AutoAcceptGateConfig.autoAcceptEnabled = riderUnlocked && autoAcceptOn
        AutoAcceptGateConfig.ttsEnabled = playSoundTts
        if (!riderUnlocked) {
            autoAcceptOn = false
            gpsLiveOn = false
            parcelOnlyOn = false
        }
    }

    val isAdminScreen = screen == AppScreen.ADMIN_LOCK || screen == AppScreen.ADMIN_DASHBOARD || screen == AppScreen.ADMIN_RIDERS

    // Auto-show Recharge Plan screen when rider's validity expires or is unapproved
    LaunchedEffect(riderUnlocked, isAdminScreen) {
        if (!isAdminScreen && !riderUnlocked && screen == AppScreen.RIDER_HOME) {
            screen = AppScreen.SUBSCRIPTION_QR
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(NavyBg)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NavyPanel)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = GoldAccent,
                        shape = RoundedCornerShape(7.dp),
                        modifier = Modifier.clickable {
                            showMenu = false
                            screen = if (isAdminScreen) AppScreen.RIDER_HOME else AppScreen.ADMIN_LOCK
                        }
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = NavyBg, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("ADMIN", color = NavyBg, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                    Column {
                        Text("Captain Smart Pro", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                        Text(
                            if (isAdminScreen) "• Admin Online • Mobile Data"
                            else "${currentRider.name} • ${currentRider.phone} • ${currentRider.validityDays}d",
                            color = GoldSoft,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Box {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (isAdminScreen) {
                            Surface(color = NavyField, shape = RoundedCornerShape(6.dp), modifier = Modifier.border(1.dp, BorderGold, RoundedCornerShape(6.dp))) {
                                Text("ONLINE", color = Color(0xFF4ADE80), fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                            }
                        }
                        IconButton(onClick = { showMenu = true }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = Color.White)
                        }
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }, containerColor = NavyPanel) {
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
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (screen) {
                    AppScreen.RIDER_HOME -> RiderHomeCompactScreen(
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
                        overlayGranted = overlayGranted || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Settings.canDrawOverlays(context)),
                        onRechargeClick = { screen = AppScreen.SUBSCRIPTION_QR },
                        onOpenAccessibility = {
                            runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                        },
                        onOpenBattery = {
                            runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                        },
                        onOpenOverlay = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                runCatching { context.startActivity(intent) }
                                overlayGranted = Settings.canDrawOverlays(context)
                            }
                        },
                        onPickupChange = { pickupMax = it },
                        onDropChange = { dropMax = it },
                        onFareChange = { minFareTip = it },
                        onOnlyRapidoChange = { onlyRapido = it },
                        onTtsChange = { enabled ->
                            playSoundTts = enabled
                            AutoAcceptGateConfig.ttsEnabled = enabled
                            if (enabled) onSpeak("Voice alerts on")
                            Toast.makeText(context, if (enabled) "TTS ON" else "TTS OFF", Toast.LENGTH_SHORT).show()
                        },
                        onToggleAuto = {
                            if (!riderUnlocked) {
                                onSpeak("Plan expired. Recharge first.")
                                screen = AppScreen.SUBSCRIPTION_QR
                            } else {
                                autoAcceptOn = !autoAcceptOn
                                onSpeak(if (autoAcceptOn) "Auto accept on" else "Auto accept off")
                            }
                        },
                        onToggleGps = {
                            if (!riderUnlocked) screen = AppScreen.SUBSCRIPTION_QR
                            else {
                                gpsLiveOn = !gpsLiveOn
                                onSpeak(if (gpsLiveOn) "GPS live on" else "GPS live off")
                            }
                        },
                        onToggleParcel = {
                            if (!riderUnlocked) screen = AppScreen.SUBSCRIPTION_QR
                            else {
                                parcelOnlyOn = !parcelOnlyOn
                                onSpeak(if (parcelOnlyOn) "Parcel mode on" else "Parcel mode off")
                            }
                        },
                        onSavePrefs = {
                            AutoAcceptGateConfig.maxPickupKm = pickupMax.toDoubleOrNull() ?: 50.0
                            AutoAcceptGateConfig.maxDropKm = dropMax.toDoubleOrNull() ?: 100.0
                            AutoAcceptGateConfig.minFareRupees = minFareTip.toIntOrNull() ?: 50
                            AutoAcceptGateConfig.parcelOnlyMode = parcelOnlyOn
                            AutoAcceptGateConfig.ttsEnabled = playSoundTts
                            onSpeak("Preferences saved")
                            Toast.makeText(context, "Preferences saved", Toast.LENGTH_SHORT).show()
                        },
                        onOpenSocial = { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
                    )

                    AppScreen.SUBSCRIPTION_QR -> SubscriptionQrScreen(
                        upiId = upiId, price1M = price1M, disc1M = disc1M, price2M = price2M, disc2M = disc2M, price3M = price3M, disc3M = disc3M,
                        onBack = { screen = AppScreen.LIVE_CHAT },
                        onCloseApp = { (context as? ComponentActivity)?.finish() },
                        onPayUpi = { planLabel ->
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay?pa=$upiId&pn=CaptainSmartPro&tn=$planLabel"))
                            runCatching { context.startActivity(intent) }.onFailure { Toast.makeText(context, "UPI: $upiId", Toast.LENGTH_SHORT).show() }
                        },
                        onSendProof = { planLabel ->
                            chatItems = chatItems + ChatProofItem("p_${System.currentTimeMillis()}", currentRider.name, currentRider.phone, planLabel, "[PHOTO] payment_proof.jpg", isPhoto = true, createdAtMillis = System.currentTimeMillis(), status = ProofStatus.PENDING)
                            screen = AppScreen.LIVE_CHAT
                        }
                    )

                    AppScreen.LIVE_CHAT -> LiveChatScreen(
                        title = "Live Chat • Proof: 1 Month Plan (₹$price1M)",
                        autoDeleteNote = "12h auto-delete • Waiting Admin Approval",
                        items = activeChatItems.filter { !it.isGroup },
                        isAdmin = false, draft = draftChat, attachedPhoto = attachedPhotoName,
                        onDraftChange = { draftChat = it }, onBack = { screen = AppScreen.SUBSCRIPTION_QR },
                        onAttachPhoto = { attachedPhotoName = "image:1000232697" },
                        onAudioRec = { chatItems = chatItems + ChatProofItem("a_${System.currentTimeMillis()}", currentRider.name, currentRider.phone, "Voice Note", "[AUDIO] rec.m4a", isAudio = true, createdAtMillis = System.currentTimeMillis()) },
                        onSend = {
                            if (draftChat.isNotBlank() || attachedPhotoName != null) {
                                chatItems = chatItems + ChatProofItem("c_${System.currentTimeMillis()}", currentRider.name, currentRider.phone, "1 Month Plan (₹$price1M)", attachedPhotoName?.let { "[PHOTO] $it" } ?: draftChat.trim(), isPhoto = attachedPhotoName != null, createdAtMillis = System.currentTimeMillis())
                                draftChat = ""; attachedPhotoName = null
                            }
                        },
                        onDownloadPhoto = { item ->
                            val ok = savePhotoToGallery(context, item.mediaResId, "CSP_${item.id}")
                            Toast.makeText(context, if (ok) "Downloaded" else "Failed", Toast.LENGTH_SHORT).show()
                        },
                        onApprove = { _, _ -> }, onFakeCancel = { _ -> }
                    )

                    AppScreen.GROUP_CHAT -> LiveChatScreen(
                        title = "Captain Smart Pro Group",
                        autoDeleteNote = "24h auto-delete • Numbers hidden",
                        items = activeChatItems.filter { it.isGroup },
                        isAdmin = false, draft = draftChat, attachedPhoto = attachedPhotoName,
                        onDraftChange = { draftChat = it }, onBack = { screen = AppScreen.RIDER_HOME },
                        onAttachPhoto = { attachedPhotoName = "group_photo.jpg" },
                        onAudioRec = { chatItems = chatItems + ChatProofItem("ga_${System.currentTimeMillis()}", currentRider.name, currentRider.phone, "GROUP", "[AUDIO] voice.m4a", isAudio = true, isGroup = true, createdAtMillis = System.currentTimeMillis()) },
                        onSend = {
                            if (draftChat.isNotBlank() || attachedPhotoName != null) {
                                chatItems = chatItems + ChatProofItem("gc_${System.currentTimeMillis()}", currentRider.name, currentRider.phone, "GROUP", attachedPhotoName?.let { "[PHOTO] $it" } ?: draftChat.trim(), isPhoto = attachedPhotoName != null, isGroup = true, createdAtMillis = System.currentTimeMillis())
                                draftChat = ""; attachedPhotoName = null
                            }
                        },
                        onDownloadPhoto = { item ->
                            val ok = savePhotoToGallery(context, item.mediaResId, "GRP_${item.id}")
                            Toast.makeText(context, if (ok) "Downloaded" else "Failed", Toast.LENGTH_SHORT).show()
                        },
                        onApprove = { _, _ -> }, onFakeCancel = { _ -> }
                    )

                    AppScreen.REFER_EARN -> ReferEarnScreen(currentRider.phone, referralBonusDays, { screen = AppScreen.RIDER_HOME }) {
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "Captain Smart Pro Code: ${currentRider.phone} (+$referralBonusDays days)")
                        }
                        runCatching { context.startActivity(Intent.createChooser(share, "Share")) }
                    }

                    AppScreen.HISTORY_12H -> Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                        OutlinedButton(onClick = { screen = AppScreen.RIDER_HOME }) { Text("← Back", color = Color.White, fontSize = 12.sp) }
                        Spacer(Modifier.height(8.dp))
                        Text("12h Ride History (0)", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }

                    AppScreen.ADMIN_LOCK -> Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Admin Password", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        OutlinedTextField(
                            value = adminPasswordInput, onValueChange = { adminPasswordInput = it },
                            modifier = Modifier.fillMaxWidth(), textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                            colors = whiteFieldColors()
                        )
                        Button(onClick = { if (adminPasswordInput.isNotBlank()) screen = AppScreen.ADMIN_DASHBOARD }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg)) {
                            Text("CONTINUE", fontWeight = FontWeight.Bold)
                        }
                    }

                    AppScreen.ADMIN_DASHBOARD -> AdminDashboardScreen(
                        riders = riders, noticeInput = noticeText, onNoticeInputChange = { noticeText = it },
                        onPublishNotice = { activeNotice = noticeText.trim(); Toast.makeText(context, "Published", Toast.LENGTH_SHORT).show() },
                        onOpenUpiQr = { showQrDialog = true }, onOpenLinks = { screen = AppScreen.RIDER_HOME },
                        onOpenRiders = { riderFilterMode = it; screen = AppScreen.ADMIN_RIDERS },
                        onOpenSocial = { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
                    )

                    AppScreen.ADMIN_RIDERS -> AdminRidersScreen(
                        riders = riders, filterMode = riderFilterMode, query = riderSearchQuery,
                        onQueryChange = { riderSearchQuery = it }, onBack = { screen = AppScreen.ADMIN_DASHBOARD },
                        onInspect = { inspectRider = it; customDaysText = "30" }
                    )
                }
            }
        }

        inspectRider?.let { r ->
            Dialog(onDismissRequest = { inspectRider = null }) {
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(NavyPanel).border(1.dp, BorderGold, RoundedCornerShape(14.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(r.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("ID: ${r.phone} • ${r.validityDays}d left", color = GoldSoft, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(-7, -1, 1, 30).forEach { delta ->
                            OutlinedButton(onClick = {
                                val next = adjustDaysClamped(r.validityDays, delta)
                                riders = riders.map { if (it.id == r.id) it.copy(validityDays = next, isApproved = next > 0) else it }
                                inspectRider = r.copy(validityDays = next)
                            }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) {
                                Text(if (delta > 0) "+${delta}d" else "${delta}d", color = GoldSoft, fontSize = 10.sp)
                            }
                        }
                    }
                    OutlinedTextField(value = customDaysText, onValueChange = { customDaysText = it }, textStyle = TextStyle(color = Color.White, fontSize = 13.sp), colors = whiteFieldColors(), modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = {
                            val add = customDaysText.toIntOrNull() ?: 0
                            val next = (if (r.validityDays <= 0 && add == 0) 30 else adjustDaysClamped(r.validityDays, add))
                            riders = riders.map { if (it.id == r.id) it.copy(validityDays = next, isApproved = true, isBlocked = false) else it }
                            inspectRider = null
                        }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = GreenBtn)) { Text("Approve", fontSize = 11.sp) }
                        Button(onClick = {
                            riders = riders.map { if (it.id == r.id) it.copy(isApproved = false) else it }
                            inspectRider = null
                        }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = RedBtn)) { Text("Fake Cancel", fontSize = 11.sp) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { riders = riders.map { if (it.id == r.id) it.copy(isBlocked = !it.isBlocked) else it }; inspectRider = null }, modifier = Modifier.weight(1f)) { Text(if (r.isBlocked) "Unblock" else "Block", fontSize = 11.sp) }
                        Button(onClick = { riders = riders.filterNot { it.id == r.id }; inspectRider = null }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7F1D1D))) { Text("Delete ID", fontSize = 11.sp) }
                    }
                    OutlinedTextField(value = adminMsgText, onValueChange = { adminMsgText = it }, textStyle = TextStyle(color = Color.White, fontSize = 12.sp), colors = whiteFieldColors(), modifier = Modifier.fillMaxWidth())
                    Button(onClick = {
                        if (adminMsgText.isNotBlank()) {
                            chatItems = chatItems + ChatProofItem("adm_${System.currentTimeMillis()}", "Admin", r.phone, "ADMIN", adminMsgText.trim(), createdAtMillis = System.currentTimeMillis())
                            adminMsgText = ""
                        }
                        inspectRider = null
                    }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg)) { Text("Send Message", fontSize = 12.sp) }
                }
            }
        }

        if (showLangDialog) {
            AlertDialog(onDismissRequest = { showLangDialog = false }, containerColor = NavyPanel, title = { Text("Indian Languages", color = GoldAccent, fontSize = 15.sp) }, text = {
                Column { listOf("English", "Hindi", "Assamese", "Bengali", "Marathi", "Tamil", "Telugu", "Kannada", "Malayalam", "Gujarati", "Punjabi").forEach { lang ->
                    TextButton(onClick = { selectedLanguage = lang; showLangDialog = false }) { Text(if (lang == selectedLanguage) "• $lang" else lang, color = Color.White, fontSize = 12.sp) }
                } }
            }, confirmButton = { TextButton(onClick = { showLangDialog = false }) { Text("CLOSE", color = GoldAccent) } })
        }
        if (showQrDialog) {
            AlertDialog(onDismissRequest = { showQrDialog = false }, containerColor = NavyPanel, title = { Text("UPI & Plans", color = GoldAccent, fontSize = 15.sp) }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = upiId, onValueChange = { upiId = it }, textStyle = TextStyle(color = Color.White, fontSize = 12.sp), colors = whiteFieldColors())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = price1M, onValueChange = { price1M = it }, modifier = Modifier.weight(1f), textStyle = TextStyle(color = Color.White, fontSize = 12.sp), colors = whiteFieldColors())
                        OutlinedTextField(value = price2M, onValueChange = { price2M = it }, modifier = Modifier.weight(1f), textStyle = TextStyle(color = Color.White, fontSize = 12.sp), colors = whiteFieldColors())
                        OutlinedTextField(value = price3M, onValueChange = { price3M = it }, modifier = Modifier.weight(1f), textStyle = TextStyle(color = Color.White, fontSize = 12.sp), colors = whiteFieldColors())
                    }
                }
            }, confirmButton = { Button(onClick = { showQrDialog = false }) { Text("SAVE") } })
        }
        if (showReferralDialog) {
            AlertDialog(onDismissRequest = { showReferralDialog = false }, containerColor = NavyPanel, title = { Text("Referral Days", color = GoldAccent, fontSize = 15.sp) }, text = {
                OutlinedTextField(value = referralBonusDays, onValueChange = { referralBonusDays = it }, textStyle = TextStyle(color = Color.White, fontSize = 13.sp), colors = whiteFieldColors())
            }, confirmButton = { Button(onClick = { showReferralDialog = false }) { Text("SAVE") } })
        }
        if (showTrialDialog) {
            AlertDialog(onDismissRequest = { showTrialDialog = false }, containerColor = NavyPanel, title = { Text("Trial Days", color = GoldAccent, fontSize = 15.sp) }, text = {
                OutlinedTextField(value = freeTrialDays, onValueChange = { freeTrialDays = it }, textStyle = TextStyle(color = Color.White, fontSize = 13.sp), colors = whiteFieldColors())
            }, confirmButton = { Button(onClick = { showTrialDialog = false }) { Text("SAVE") } })
        }
        if (showAboutDialog) {
            AlertDialog(onDismissRequest = { showAboutDialog = false }, containerColor = NavyPanel, title = { Text("About", color = GoldAccent, fontSize = 15.sp) }, text = {
                OutlinedTextField(value = aboutText, onValueChange = { aboutText = it }, textStyle = TextStyle(color = Color.White, fontSize = 13.sp), colors = whiteFieldColors())
            }, confirmButton = { Button(onClick = { showAboutDialog = false }) { Text("SAVE") } })
        }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label, color = Color.White, fontSize = 12.sp) }, leadingIcon = { Icon(icon, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(18.dp)) }, onClick = onClick)
}

@Composable
private fun RiderHomeCompactScreen(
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
    overlayGranted: Boolean,
    onRechargeClick: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenOverlay: () -> Unit,
    onPickupChange: (String) -> Unit,
    onDropChange: (String) -> Unit,
    onFareChange: (String) -> Unit,
    onOnlyRapidoChange: (Boolean) -> Unit,
    onTtsChange: (Boolean) -> Unit,
    onToggleAuto: () -> Unit,
    onToggleGps: () -> Unit,
    onToggleParcel: () -> Unit,
    onSavePrefs: () -> Unit,
    onOpenSocial: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(NavyPanel).border(1.dp, BorderGold, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (unlocked) "Active: ${rider.validityDays}d ${rider.hoursLeft}h" else "Plan expired. Recharge & wait for approval.",
                color = if (unlocked) Color(0xFF4ADE80) else GoldSoft, fontSize = 10.sp, modifier = Modifier.weight(1f)
            )
            Button(onClick = onRechargeClick, colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp), modifier = Modifier.height(26.dp)) {
                Text("RECHARGE", fontWeight = FontWeight.Bold, fontSize = 10.sp)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            CompactStat("Today Rides", "0 • ₹0", Modifier.weight(1f))
            CompactStat("Total Rides", "${rider.earnings} • ₹0", Modifier.weight(1f))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onOpenAccessibility, modifier = Modifier.weight(1f).height(30.dp), contentPadding = PaddingValues(2.dp)) { Text("Accessibility", color = Color.White, fontSize = 10.sp, maxLines = 1) }
            OutlinedButton(onClick = onOpenBattery, modifier = Modifier.weight(1f).height(30.dp), contentPadding = PaddingValues(2.dp)) { Text("Battery", color = Color.White, fontSize = 10.sp, maxLines = 1) }
            OutlinedButton(onClick = onOpenOverlay, modifier = Modifier.weight(1f).height(30.dp), contentPadding = PaddingValues(2.dp)) { Text(if (overlayGranted) "Overlay ✓" else "Overlay", color = GoldSoft, fontSize = 10.sp, maxLines = 1) }
        }

        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(NavyPanel).padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Rapido • 81% • Mobile Data", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                Text(if (autoAcceptOn && unlocked) "Active" else "Locked / Standby", color = Color.LightGray, fontSize = 10.sp)
            }
            Button(onClick = onToggleAuto, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), modifier = Modifier.height(28.dp), colors = ButtonDefaults.buttonColors(containerColor = if (autoAcceptOn && unlocked) GreenBtn else GoldAccent, contentColor = if (autoAcceptOn && unlocked) Color.White else NavyBg)) {
                Text(if (autoAcceptOn && unlocked) "AUTO ON" else "AUTO OFF", fontWeight = FontWeight.Bold, fontSize = 10.sp)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            CompactPill("GPS LIVE", gpsLiveOn && unlocked, Modifier.weight(1f), onToggleGps)
            CompactPill(if (parcelOnlyOn && unlocked) "PARCEL ON" else "PARCEL OFF", parcelOnlyOn && unlocked, Modifier.weight(1f), onToggleParcel)
            CompactPill("OVERLAY", overlayGranted, Modifier.weight(1f), onOpenOverlay)
        }

        CompactInputRow("Pickup Max (Km)", pickupMax, onPickupChange, unlocked)
        CompactInputRow("Drop Max (Km)", dropMax, onDropChange, unlocked)
        CompactInputRow("Min Fare + Tip (₹)", minFareTip, onFareChange, unlocked)

        CompactSwitch("Only Rapido", onlyRapido, onOnlyRapidoChange)
        CompactSwitch("Play Sound / TTS", playSoundTts, onTtsChange)

        Button(onClick = onSavePrefs, modifier = Modifier.fillMaxWidth().height(36.dp), colors = ButtonDefaults.buttonColors(containerColor = GreenBtn)) {
            Text("SAVE RIDER PREFERENCES", fontWeight = FontWeight.Bold, fontSize = 11.sp)
        }

        FullNameSocialBar(onOpenSocial)
    }
}

@Composable
private fun CompactStat(title: String, value: String, modifier: Modifier) {
    Column(modifier = modifier.clip(RoundedCornerShape(8.dp)).background(NavyPanel).border(1.dp, BorderGold.copy(0.6f), RoundedCornerShape(8.dp)).padding(vertical = 4.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = Color.LightGray, fontSize = 10.sp)
        Text(value, color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

@Composable
private fun CompactPill(label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier = modifier.clip(RoundedCornerShape(7.dp)).background(if (active) GreenBtn else NavyPanel).border(1.dp, if (active) Color(0xFF4ADE80) else BorderGold.copy(0.5f), RoundedCornerShape(7.dp)).clickable(onClick = onClick).padding(vertical = 5.dp), contentAlignment = Alignment.Center) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun CompactInputRow(label: String, value: String, onChange: (String) -> Unit, unlocked: Boolean) {
    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(NavyPanel).padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f))
        OutlinedTextField(
            value = value, onValueChange = onChange, enabled = unlocked, singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold),
            colors = whiteFieldColors(),
            modifier = Modifier.width(82.dp).height(44.dp)
        )
    }
}

@Composable
private fun CompactSwitch(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(NavyPanel).padding(horizontal = 8.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color.White, fontSize = 11.sp)
        Switch(checked = checked, onCheckedChange = onChecked, modifier = Modifier.height(32.dp))
    }
}

private data class SocialLinkItem(val name: String, val badge: String, val color: Color, val url: String)

@Composable
private fun FullNameSocialBar(onOpen: (String) -> Unit) {
    val links = listOf(
        SocialLinkItem("Facebook", "f", Color(0xFF1877F2), "https://facebook.com"),
        SocialLinkItem("WhatsApp", "W", Color(0xFF25D366), "https://whatsapp.com"),
        SocialLinkItem("Telegram", "T", Color(0xFF229ED9), "https://t.me"),
        SocialLinkItem("YouTube", "Y", Color(0xFFFF0000), "https://youtube.com"),
        SocialLinkItem("Instagram", "I", Color(0xFFE1306C), "https://instagram.com"),
        SocialLinkItem("Twitter", "X", Color(0xFF1DA1F2), "https://x.com")
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(NavyPanel)
            .border(1.dp, BorderGold.copy(0.5f), RoundedCornerShape(8.dp))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            links.take(3).forEach { item -> SocialChip(item, Modifier.weight(1f), onOpen) }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            links.drop(3).forEach { item -> SocialChip(item, Modifier.weight(1f), onOpen) }
        }
    }
}

@Composable
private fun SocialChip(item: SocialLinkItem, modifier: Modifier, onOpen: (String) -> Unit) {
    Row(
        modifier = modifier
            .padding(horizontal = 2.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(Brush.horizontalGradient(listOf(NavyField, item.color.copy(alpha = 0.35f))))
            .border(1.dp, GoldSoft.copy(alpha = 0.45f), RoundedCornerShape(7.dp))
            .clickable { onOpen(item.url) }
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier.size(18.dp).clip(CircleShape).background(item.color),
            contentAlignment = Alignment.Center
        ) {
            Text(item.badge, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp)
        }
        Text(item.name, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SubscriptionQrScreen(upiId: String, price1M: String, disc1M: String, price2M: String, disc2M: String, price3M: String, disc3M: String, onBack: () -> Unit, onCloseApp: () -> Unit, onPayUpi: (String) -> Unit, onSendProof: (String) -> Unit) {
    LazyColumn(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onBack) { Text("Live Chat Proof", color = GoldSoft, fontSize = 11.sp) }
                Button(onClick = onCloseApp, colors = ButtonDefaults.buttonColors(containerColor = RedBtn)) { Text("CLOSE APP", fontSize = 11.sp) }
            }
        }
        item {
            Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(NavyPanel).border(1.dp, BorderGold, RoundedCornerShape(12.dp)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Recharge Required • Admin Approval Needed", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("UPI: $upiId", color = Color.White, fontSize = 11.sp)
                Icon(Icons.Default.QrCode2, contentDescription = null, tint = GoldSoft, modifier = Modifier.size(72.dp))
            }
        }
        listOf(
            Triple("1 Month Plan", "₹$price1M ($disc1M% OFF) • +30d", "1M"),
            Triple("2 Month Plan", "₹$price2M ($disc2M% OFF) • +60d", "2M"),
            Triple("3 Month Plan", "₹$price3M ($disc3M% OFF) • +90d", "3M")
        ).forEach { (title, sub, _) ->
            item {
                Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(NavyPanel).border(1.dp, BorderGold, RoundedCornerShape(10.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("$title • $sub", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { onPayUpi(title) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = GreenBtn)) { Text("Pay UPI", fontSize = 11.sp) }
                        Button(onClick = { onSendProof(title) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg)) { Text("Send Proof", fontSize = 11.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveChatScreen(title: String, autoDeleteNote: String, items: List<ChatProofItem>, isAdmin: Boolean, draft: String, attachedPhoto: String?, onDraftChange: (String) -> Unit, onBack: () -> Unit, onAttachPhoto: () -> Unit, onAudioRec: () -> Unit, onSend: () -> Unit, onDownloadPhoto: (ChatProofItem) -> Unit, onApprove: (ChatProofItem, Int) -> Unit, onFakeCancel: (ChatProofItem) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) { Text("← Back", color = Color.White, fontSize = 11.sp) }
            Column { Text(title, color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1); Text(autoDeleteNote, color = Color.LightGray, fontSize = 10.sp) }
        }
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(items, key = { it.id }) { item ->
                Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(NavyPanel).border(1.dp, BorderGold.copy(0.5f), RoundedCornerShape(8.dp)).padding(8.dp)) {
                    Text("${item.senderName} (${item.phone}) • ${item.status.name}", color = GoldSoft, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(item.textOrMedia, color = Color.White, fontSize = 12.sp)
                    if (item.isPhoto) {
                        Text("Download (No Zoom)", color = GoldAccent, fontSize = 11.sp, modifier = Modifier.clickable { onDownloadPhoto(item) })
                    }
                    if (isAdmin) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(onClick = { onApprove(item, 30) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = GreenBtn)) { Text("Approve", fontSize = 11.sp) }
                            Button(onClick = { onFakeCancel(item) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = RedBtn)) { Text("Fake Cancel", fontSize = 11.sp) }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = onAttachPhoto, modifier = Modifier.weight(1f)) { Text("Photo / Video", color = Color.White, fontSize = 11.sp) }
            OutlinedButton(onClick = onAudioRec, modifier = Modifier.weight(1f)) { Text("Audio Rec", color = Color.White, fontSize = 11.sp) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = draft, onValueChange = onDraftChange, modifier = Modifier.weight(1f), textStyle = TextStyle(color = Color.White, fontSize = 12.sp), colors = whiteFieldColors(), placeholder = { Text(attachedPhoto?.let { "Ready ($it)" } ?: "Message...", color = Color(0xFF94A3B8), fontSize = 11.sp) })
            Button(onClick = onSend, colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg)) { Text("Send", fontSize = 12.sp) }
        }
    }
}

@Composable
private fun ReferEarnScreen(code: String, bonusDays: String, onBack: () -> Unit, onShare: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onBack) { Text("← Back", color = Color.White, fontSize = 12.sp) }
        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(NavyPanel).border(1.dp, BorderGold, RoundedCornerShape(12.dp)).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Refer & Earn (+${bonusDays}d)", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("ID / Code: $code", color = GoldSoft, fontSize = 13.sp)
            Button(onClick = onShare, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg)) { Text("SHARE REFER CODE", fontSize = 12.sp) }
        }
    }
}

@Composable
private fun AdminDashboardScreen(riders: List<RiderAccount>, noticeInput: String, onNoticeInputChange: (String) -> Unit, onPublishNotice: () -> Unit, onOpenUpiQr: () -> Unit, onOpenLinks: () -> Unit, onOpenRiders: (String) -> Unit, onOpenSocial: (String) -> Unit) {
    val onlineCount = riders.count { it.isOnline }
    val offlineCount = riders.count { !it.isOnline }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CompactStat("Total Riders", "179", Modifier.weight(1f))
            CompactStat("Online", "$onlineCount", Modifier.weight(1f))
            CompactStat("Offline", "$offlineCount", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { onOpenRiders("ALL") }, modifier = Modifier.weight(1f)) { Text("All Riders", fontSize = 11.sp) }
            Button(onClick = { onOpenRiders("ONLINE") }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = GreenBtn)) { Text("Online", fontSize = 11.sp) }
        }
        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(NavyPanel).border(1.dp, BorderGold, RoundedCornerShape(10.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Publish Notice", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            OutlinedTextField(value = noticeInput, onValueChange = onNoticeInputChange, modifier = Modifier.fillMaxWidth(), textStyle = TextStyle(color = Color.White, fontSize = 12.sp), colors = whiteFieldColors())
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = onPublishNotice, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyBg)) { Text("PUBLISH", fontSize = 10.sp) }
                OutlinedButton(onClick = onOpenUpiQr, modifier = Modifier.weight(1f)) { Text("UPI & QR", color = Color.White, fontSize = 10.sp) }
                OutlinedButton(onClick = onOpenLinks, modifier = Modifier.weight(1f)) { Text("LINKS", color = Color.White, fontSize = 10.sp) }
            }
        }
        FullNameSocialBar(onOpenSocial)
    }
}

@Composable
private fun AdminRidersScreen(riders: List<RiderAccount>, filterMode: String, query: String, onQueryChange: (String) -> Unit, onBack: () -> Unit, onInspect: (RiderAccount) -> Unit) {
    val filtered = riders.filter { r ->
        val okMode = when (filterMode) { "ONLINE" -> r.isOnline; "OFFLINE" -> !r.isOnline; else -> true }
        val okQuery = query.isBlank() || r.name.contains(query, true) || r.phone.contains(query, true)
        okMode && okQuery
    }
    Column(modifier = Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onClick = onBack) { Text("← Back", color = Color.White, fontSize = 11.sp) }
        OutlinedTextField(value = query, onValueChange = onQueryChange, modifier = Modifier.fillMaxWidth(), textStyle = TextStyle(color = Color.White, fontSize = 12.sp), colors = whiteFieldColors())
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(filtered, key = { it.id }) { r ->
                Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(NavyPanel).border(1.dp, BorderGold.copy(0.5f), RoundedCornerShape(8.dp)).clickable { onInspect(r) }.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("${r.name} • ${r.phone}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text("${r.vehicle.label} • ${r.validityDays}d", color = GoldSoft, fontSize = 10.sp)
                    }
                    Icon(Icons.Default.MoreVert, contentDescription = null, tint = Color.LightGray)
                }
            }
        }
    }
}
